package net.osmand.engine.render;

import net.osmand.RenderingContext;
import net.osmand.binary.BinaryMapDataObject;
import net.osmand.binary.BinaryMapIndexReader.TagValuePair;
import net.osmand.render.RenderingRuleSearchRequest;
import net.osmand.render.RenderingRulesStorage;

import java.util.ArrayList;
import java.util.List;

/**
 * Lifted from OsmAndRenderer's ordering/paint logic: evaluates the real OsmAnd rendering
 * rules for one object and returns the primitives to draw (one object can produce several,
 * e.g. a casing and a fill).
 *
 * Not thread-safe - one evaluator belongs to one render worker.
 */
public class RuleStyleEvaluator {

	private final RenderingRuleSearchRequest request;
	private final RenderingContext context = new RenderingContext();

	public RuleStyleEvaluator(RenderingRulesStorage storage) {
		this.request = new RenderingRuleSearchRequest(storage);
	}

	public List<SimpleCanvasRenderer.Styled> evaluate(BinaryMapDataObject object, int zoom, float density,
	                                                  boolean nightMode) {
		List<SimpleCanvasRenderer.Styled> result = new ArrayList<>(2);
		int points = object.getPointsLength();
		if (points == 0 || object.getMapIndex() == null) {
			return result;
		}
		context.zoom = zoom;
		context.setDensityValue(density);
		request.clearState();
		request.setBooleanFilter(request.ALL.R_NIGHT_MODE, nightMode);
		for (int j = 0; j < object.getTypes().length; j++) {
			int wholeType = object.getTypes()[j];
			int layer = points > 1 ? object.getSimpleLayer() : 0;
			TagValuePair pair = object.getMapIndex().decodeType(wholeType);
			if (pair == null) {
				continue;
			}
			request.setTagValueZoomLayer(pair.tag, pair.value, zoom, layer, object);
			request.setBooleanFilter(request.ALL.R_AREA, object.isArea());
			request.setBooleanFilter(request.ALL.R_POINT, points == 1);
			request.setBooleanFilter(request.ALL.R_CYCLE, object.isCycle());
			if (!request.search(RenderingRulesStorage.ORDER_RULES)) {
				continue;
			}
			int objectType = request.getIntPropertyValue(request.ALL.R_OBJECT_TYPE);
			int order = request.getIntPropertyValue(request.ALL.R_ORDER);
			if (objectType == 1) {
				request.setInitialTagValueZoom(pair.tag, pair.value, zoom, object);
				request.setIntFilter(request.ALL.R_TEXT_LENGTH, object.getName().length());
				request.search(RenderingRulesStorage.POINT_RULES);
				String icon = request.getStringPropertyValue(request.ALL.R_ICON);
				if (icon != null) {
					result.add(new SimpleCanvasRenderer.Styled(object, order, 0, 0,
							false, false, false, icon));
				}
				continue;
			}
			boolean area = objectType == 3 && object.isArea();
			request.setInitialTagValueZoom(pair.tag, pair.value, zoom, object);
			int state = area ? RenderingRulesStorage.POLYGON_RULES : RenderingRulesStorage.LINE_RULES;
			if (!request.search(state)) {
				continue;
			}
			if (area) {
				if (!request.isSpecified(request.ALL.R_COLOR)
						&& !request.isSpecified(request.ALL.R_SHADER)) {
					continue;
				}
				int color = request.getIntPropertyValue(request.ALL.R_COLOR);
				result.add(new SimpleCanvasRenderer.Styled(object, order, color, 0,
						true, hasTag(object, "building"), false));
			} else {
				if (!request.isSpecified(request.ALL.R_STROKE_WIDTH)) {
					continue;
				}
				float width = context.getComplexValue(request, request.ALL.R_STROKE_WIDTH);
				if (width <= 0) {
					continue;
				}
				int color = request.getIntPropertyValue(request.ALL.R_COLOR);
				result.add(new SimpleCanvasRenderer.Styled(object, order, color, width,
						false, false, hasTag(object, "highway")));
			}
		}
		return result;
	}

	private static boolean hasTag(BinaryMapDataObject object, String tag) {
		if (object.getMapIndex() == null) {
			return false;
		}
		for (int type : object.getTypes()) {
			TagValuePair pair = object.getMapIndex().decodeType(type);
			if (pair != null && tag.equals(pair.tag)) {
				return true;
			}
		}
		return false;
	}
}
