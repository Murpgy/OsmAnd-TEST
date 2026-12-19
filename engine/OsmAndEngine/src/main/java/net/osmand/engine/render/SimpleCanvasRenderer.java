package net.osmand.engine.render;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Path.FillType;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.binary.BinaryMapIndexReader.TagValuePair;
import net.osmand.data.QuadRect;
import net.osmand.engine.ElevationProvider;
import net.osmand.engine.EngineConfig;
import net.osmand.engine.LocaleProvider;
import net.osmand.engine.TileKey;
import net.osmand.util.MapUtils;
import net.osmand.util.TransliterationHelper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * First-pass CPU renderer: classifies raw OBF objects into a small cartographic
 * palette and draws polygons and lines into a tile bitmap. Deliberately simple -
 * it proves the tile pipeline, not the cartography. A GPU backend implements the
 * same {@link TileRenderer} contract later.
 *
 * Not thread-safe: one instance belongs to one render worker (reused Paint/Path).
 */
public class SimpleCanvasRenderer implements TileRenderer {

	private static final int LAND = 0xFFF2EFE9;
	private static final int WATER = 0xFFAADAFF;
	private static final int FOREST = 0xFFC9E7C0;
	private static final int GRASS = 0xFFDDEFD2;
	private static final int RESIDENTIAL = 0xFFEAE6DF;
	private static final int SAND = 0xFFF3E9C8;
	private static final int BUILDING = 0xFFDDD8D0;
	private static final int BUILDING_CASING = 0xFFC4BDB2;
	private static final int RAILWAY = 0xFF9E9E9E;
	private static final int BOUNDARY = 0xFF8A8A8A;
	private static final int ROAD_CASING = 0xFFC9C3B9;

	private static final int MAX_POINTS = 2000;

	private final EngineConfig config;
	private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path path = new Path();
	private final DashPathEffect boundaryDash = new DashPathEffect(new float[] {6, 4}, 0);

	private final List<Label> labels = new ArrayList<>();
	private final Set<String> labelTexts = new HashSet<>();

	private final Path[] shadePaths = new Path[256];
	private final boolean[] shadeUsed = new boolean[256];
	private final CustomBuildingModels customModels = new CustomBuildingModels();
	private final RuleStyleEvaluator styleEvaluator;
	private IconProvider iconProvider;

	private static final int HILLSHADE_GRID = 32;
	private final Bitmap hillshadeBitmap =
			Bitmap.createBitmap(HILLSHADE_GRID, HILLSHADE_GRID, Bitmap.Config.ARGB_8888);
	private final int[] hillshadePixels = new int[HILLSHADE_GRID * HILLSHADE_GRID];
	private final float[] hillshadeElevation = new float[HILLSHADE_GRID * HILLSHADE_GRID];
	private final Paint hillshadePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final RectF hillshadeRect =
			new RectF(0, 0, EngineConfig.TILE_SIZE, EngineConfig.TILE_SIZE);

	private final Paint iconPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final android.graphics.RectF iconRect = new android.graphics.RectF();

	public CustomBuildingModels getCustomModels() {
		return customModels;
	}

	public void setIconProvider(IconProvider iconProvider) {
		this.iconProvider = iconProvider;
	}

	public SimpleCanvasRenderer(EngineConfig config) {
		this.config = config;
		strokePaint.setStyle(Paint.Style.STROKE);
		strokePaint.setStrokeCap(Paint.Cap.ROUND);
		strokePaint.setStrokeJoin(Paint.Join.ROUND);
		fillPaint.setStyle(Paint.Style.FILL);
		hillshadePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.MULTIPLY));
		styleEvaluator = config.getRenderingRules() != null
				? new RuleStyleEvaluator(config.getRenderingRules()) : null;
	}

	private void drawHillshade(Canvas canvas, TileKey key) {
		ElevationProvider provider = config.getElevationProvider();
		if (provider == null) {
			return;
		}
		for (int gy = 0; gy < HILLSHADE_GRID; gy++) {
			double latitude = MapUtils.getLatitudeFromTile(key.zoom,
					key.y + (gy + 0.5) / HILLSHADE_GRID);
			for (int gx = 0; gx < HILLSHADE_GRID; gx++) {
				double longitude = MapUtils.getLongitudeFromTile(key.zoom,
						key.x + (gx + 0.5) / HILLSHADE_GRID);
				hillshadeElevation[gy * HILLSHADE_GRID + gx] = provider.getElevation(latitude, longitude);
			}
		}
		double latitude = MapUtils.getLatitudeFromTile(key.zoom, key.y + 0.5);
		double metersPerPixel = 156543.03392 * Math.cos(Math.toRadians(latitude))
				/ Math.pow(2, key.zoom);
		byte[] shade = Hillshade.compute(hillshadeElevation, HILLSHADE_GRID, HILLSHADE_GRID,
				metersPerPixel * (EngineConfig.TILE_SIZE / (double) HILLSHADE_GRID), 315, 45);
		for (int i = 0; i < shade.length; i++) {
			int gray = shade[i] & 0xFF;
			hillshadePixels[i] = 0xFF000000 | (gray << 16) | (gray << 8) | gray;
		}
		hillshadeBitmap.setPixels(hillshadePixels, 0, HILLSHADE_GRID, 0, 0,
				HILLSHADE_GRID, HILLSHADE_GRID);
		int save = canvas.saveLayer(hillshadeRect, null);
		canvas.drawBitmap(hillshadeBitmap, null, hillshadeRect, hillshadePaint);
		canvas.restoreToCount(save);
	}

	@Override
	public TileRenderResult render(TileKey key, QuadRect bounds, List<BinaryMapDataObject> objects) {
		int size = EngineConfig.TILE_SIZE;
		Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
		Canvas canvas = new Canvas(bitmap);
		labels.clear();
		labelTexts.clear();
		canvas.drawColor(config.isNightMode() ? 0xFF1A1A1A : LAND);
		if (config.isHillshadeEnabled()) {
			drawHillshade(canvas, key);
		}
		if (objects == null || objects.isEmpty()) {
			return new TileRenderResult(bitmap, new ArrayList<>());
		}

		double span31 = 1L << (31 - key.zoom);
		double scale = size / span31;
		double originX = key.x * span31;
		double originY = key.y * span31;

		List<Styled> primitives = new ArrayList<>();
		for (BinaryMapDataObject object : objects) {
			if (object.getPointsLength() < 2 || object.getPointsLength() > MAX_POINTS) {
				continue;
			}
			if (styleEvaluator != null) {
				primitives.addAll(styleEvaluator.evaluate(object, key.zoom, config.getDensity(),
						config.isNightMode()));
			} else {
				Styled styled = styleOf(object);
				if (styled != null) {
					primitives.add(styled);
				}
			}
		}

		primitives.sort(Comparator.comparingInt(s -> s.rank));

		for (Styled styled : primitives) {
			if (styled.icon != null) {
				drawIcon(canvas, styled, originX, originY, scale);
				collectLabel(styled, originX, originY, scale, key.zoom);
				continue;
			}
			if (styled.area) {
				if (styled.building && config.isBuildings3dEnabled() && key.zoom >= 16) {
					drawBuilding3d(canvas, styled, originX, originY, scale, key);
				} else {
					drawPolygon(canvas, styled, originX, originY, scale);
				}
			} else {
				drawPolyline(canvas, styled, originX, originY, scale);
				if (styled.road && key.zoom >= 16) {
					drawOneWayArrows(canvas, styled.object, originX, originY, scale);
				}
			}
			collectLabel(styled, originX, originY, scale, key.zoom);
		}
		return new TileRenderResult(bitmap, new ArrayList<>(labels));
	}

	static Styled styleOf(BinaryMapDataObject object) {
		int rank = -1;
		int color = 0;
		float width = 0;
		for (int type : object.getTypes()) {
			TagValuePair pair = object.getMapIndex() == null ? null : object.getMapIndex().decodeType(type);
			if (pair == null) {
				continue;
			}
			String tag = pair.tag;
			String value = pair.value;
			int newRank = Integer.MAX_VALUE;
			int newColor = 0;
			float newWidth = 0;
			if ("natural".equals(tag)) {
				if ("water".equals(value) || "bay".equals(value)) {
					newRank = 10;
					newColor = WATER;
				} else if ("wood".equals(value) || "scrub".equals(value) || "wetland".equals(value)) {
					newRank = 5;
					newColor = FOREST;
				} else if ("grassland".equals(value) || "heath".equals(value) || "fell".equals(value)) {
					newRank = 5;
					newColor = GRASS;
				} else if ("sand".equals(value) || "beach".equals(value)) {
					newRank = 6;
					newColor = SAND;
				} else if ("coastline".equals(value)) {
					newRank = 26;
					newColor = WATER;
					newWidth = 1.5f;
				}
			} else if ("waterway".equals(tag)) {
				newRank = 11;
				newColor = WATER;
				newWidth = "river".equals(value) ? 4f : 1.5f;
			} else if ("landuse".equals(tag)) {
				if ("forest".equals(value)) {
					newRank = 5;
					newColor = FOREST;
				} else if ("grass".equals(value) || "meadow".equals(value) || "farmland".equals(value)
						|| "orchard".equals(value) || "vineyard".equals(value)) {
					newRank = 5;
					newColor = GRASS;
				} else if ("residential".equals(value) || "industrial".equals(value)
						|| "commercial".equals(value) || "retail".equals(value) || "cemetery".equals(value)) {
					newRank = 4;
					newColor = RESIDENTIAL;
				} else if ("basin".equals(value) || "reservoir".equals(value)) {
					newRank = 10;
					newColor = WATER;
				}
			} else if ("building".equals(tag)) {
				newRank = 20;
				newColor = BUILDING;
			} else if ("highway".equals(tag)) {
				newRank = roadRank(value);
				newColor = roadColor(value);
				newWidth = roadWidth(value);
			} else if ("railway".equals(tag)) {
				newRank = 28;
				newColor = RAILWAY;
				newWidth = 1.2f;
			} else if ("boundary".equals(tag) && "administrative".equals(value)) {
				newRank = 25;
				newColor = BOUNDARY;
				newWidth = 0.8f;
			}
			if (newRank != Integer.MAX_VALUE && newRank >= rank) {
				rank = newRank;
				color = newColor;
				width = newWidth;
			}
		}
		if (rank == Integer.MAX_VALUE || color == 0) {
			return null;
		}
		return new Styled(object, rank, color, width, object.isArea(), rank == 20, rank >= 30);
	}

	private static int roadRank(String value) {
		return switch (value) {
			case "motorway", "motorway_link", "trunk", "trunk_link" -> 40;
			case "primary", "primary_link" -> 38;
			case "secondary", "secondary_link" -> 36;
			case "tertiary", "tertiary_link" -> 34;
			case "residential", "unclassified", "living_street" -> 32;
			case "service", "track" -> 31;
			default -> 30;
		};
	}

	private static int roadColor(String value) {
		return switch (value) {
			case "motorway", "motorway_link" -> 0xFFF6A02A;
			case "trunk", "trunk_link" -> 0xFFF9B93C;
			case "primary", "primary_link" -> 0xFFFBD35A;
			case "secondary", "secondary_link" -> 0xFFFDE58A;
			default -> 0xFFFFFFFF;
		};
	}

	private static float roadWidth(String value) {
		return switch (value) {
			case "motorway", "motorway_link" -> 5f;
			case "trunk", "trunk_link" -> 4.5f;
			case "primary", "primary_link" -> 4f;
			case "secondary", "secondary_link" -> 3.2f;
			case "tertiary", "tertiary_link" -> 2.6f;
			case "residential", "unclassified", "living_street" -> 2f;
			case "service", "track" -> 1.2f;
			default -> 0.9f;
		};
	}

	private void drawPolygon(Canvas canvas, Styled styled, double originX, double originY, double scale) {
		BinaryMapDataObject object = styled.object;
		path.reset();
		path.setFillType(FillType.WINDING);
		int length = object.getPointsLength();
		for (int i = 0; i < length; i++) {
			float px = (float) ((object.getPoint31XTile(i) - originX) * scale);
			float py = (float) ((object.getPoint31YTile(i) - originY) * scale);
			if (i == 0) {
				path.moveTo(px, py);
			} else {
				path.lineTo(px, py);
			}
		}
		path.close();
		int[][] inner = object.getPolygonInnerCoordinates();
		if (inner != null) {
			path.setFillType(FillType.EVEN_ODD);
			for (int[] ring : inner) {
				for (int i = 0; i + 1 < ring.length; i += 2) {
					float px = (float) ((ring[i] - originX) * scale);
					float py = (float) ((ring[i + 1] - originY) * scale);
					if (i == 0) {
						path.moveTo(px, py);
					} else {
						path.lineTo(px, py);
					}
				}
				path.close();
			}
		}
		fillPaint.setColor(styled.color);
		canvas.drawPath(path, fillPaint);
		if (styled.rank == 20) {
			strokePaint.setColor(BUILDING_CASING);
			strokePaint.setStrokeWidth(0.6f);
			strokePaint.setPathEffect(null);
			canvas.drawPath(path, strokePaint);
		}
	}

	private void drawPolyline(Canvas canvas, Styled styled, double originX, double originY, double scale) {
		BinaryMapDataObject object = styled.object;
		path.reset();
		int length = object.getPointsLength();
		for (int i = 0; i < length; i++) {
			float px = (float) ((object.getPoint31XTile(i) - originX) * scale);
			float py = (float) ((object.getPoint31YTile(i) - originY) * scale);
			if (i == 0) {
				path.moveTo(px, py);
			} else {
				path.lineTo(px, py);
			}
		}
		float width = Math.max(0.6f, styled.width);
		if (styled.rank >= 31 && width >= 3f) {
			strokePaint.setPathEffect(null);
			strokePaint.setColor(ROAD_CASING);
			strokePaint.setStrokeWidth(width + 1.6f);
			canvas.drawPath(path, strokePaint);
		}
		strokePaint.setColor(styled.color);
		strokePaint.setStrokeWidth(width);
		strokePaint.setPathEffect(styled.rank == 25 ? boundaryDash : null);
		canvas.drawPath(path, strokePaint);
		strokePaint.setPathEffect(null);
	}

	private void drawBuilding3d(Canvas canvas, Styled styled, double originX, double originY,
	                            double scale, TileKey key) {
		double latitude = MapUtils.getLatitudeFromTile(key.zoom, key.y + 0.5);
		double metersPerPixel = 156543.03392 * Math.cos(Math.toRadians(latitude))
				/ Math.pow(2, key.zoom);
		float minX = Float.MAX_VALUE;
		float minY = Float.MAX_VALUE;
		float maxX = -Float.MAX_VALUE;
		float maxY = -Float.MAX_VALUE;
		for (int i = 0; i < styled.object.getPointsLength(); i++) {
			float px = (float) ((styled.object.getPoint31XTile(i) - originX) * scale);
			float py = (float) ((styled.object.getPoint31YTile(i) - originY) * scale);
			minX = Math.min(minX, px);
			minY = Math.min(minY, py);
			maxX = Math.max(maxX, px);
			maxY = Math.max(maxY, py);
		}
		float screenPx = Math.max(maxX - minX, maxY - minY);
		BuildingMesh mesh = customModels.get(styled.object.getId(), key.zoom, screenPx);
		if (mesh == null) {
			mesh = BuildingMeshBuilder.build(styled.object, originX, originY, scale,
					(float) Math.max(0.05, metersPerPixel));
		}
		if (mesh.vertexCount == 0) {
			return;
		}
		for (int i = 0; i + 2 < mesh.vertexCount; i += 3) {
			int shade = mesh.shade[i] & 0xFF;
			Path shadePath = shadePaths[shade];
			if (shadePath == null) {
				shadePath = new Path();
				shadePaths[shade] = shadePath;
			}
			shadeUsed[shade] = true;
			for (int v = i; v < i + 3; v++) {
				float x = mesh.xy[v * 2] / 8f;
				float y = mesh.xy[v * 2 + 1] / 8f;
				if (v == i) {
					shadePath.moveTo(x, y);
				} else {
					shadePath.lineTo(x, y);
				}
			}
			shadePath.close();
		}
		for (int shade = 0; shade < 256; shade++) {
			if (shadeUsed[shade]) {
				fillPaint.setColor(shadeColor(shade));
				canvas.drawPath(shadePaths[shade], fillPaint);
				shadePaths[shade].reset();
				shadeUsed[shade] = false;
			}
		}
	}

	static int shadeColor(int shade) {
		int r = 221 * shade / 255;
		int g = 216 * shade / 255;
		int b = 208 * shade / 255;
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	private void drawOneWayArrows(Canvas canvas, BinaryMapDataObject object,
	                              double originX, double originY, double scale) {
		int length = object.getPointsLength();
		if (length < 3 || object.getMapIndex() == null) {
			return;
		}
		int oneway = 0;
		if (object.containsAdditionalType(object.getMapIndex().onewayAttribute)) {
			oneway = 1;
		} else if (object.containsAdditionalType(object.getMapIndex().onewayReverseAttribute)) {
			oneway = -1;
		}
		if (oneway == 0) {
			return;
		}
		fillPaint.setColor(0xFF6E6E6E);
		for (int i = 1; i < length - 1; i += 4) {
			float x1 = (float) ((object.getPoint31XTile(i - 1) - originX) * scale);
			float y1 = (float) ((object.getPoint31YTile(i - 1) - originY) * scale);
			float x2 = (float) ((object.getPoint31XTile(i) - originX) * scale);
			float y2 = (float) ((object.getPoint31YTile(i) - originY) * scale);
			float x3 = (float) ((object.getPoint31XTile(i + 1) - originX) * scale);
			float y3 = (float) ((object.getPoint31YTile(i + 1) - originY) * scale);
			float dx = x3 - x1;
			float dy = y3 - y1;
			float len = (float) Math.hypot(dx, dy);
			if (len < 4) {
				continue;
			}
			dx /= len;
			dy /= len;
			if (oneway < 0) {
				dx = -dx;
				dy = -dy;
			}
			path.reset();
			path.moveTo(x2 + dx * 4, y2 + dy * 4);
			path.lineTo(x2 - dx * 2 - dy * 2.5f, y2 - dy * 2 + dx * 2.5f);
			path.lineTo(x2 - dx * 2 + dy * 2.5f, y2 - dy * 2 - dx * 2.5f);
			path.close();
			canvas.drawPath(path, fillPaint);
		}
	}

	private void drawIcon(Canvas canvas, Styled styled, double originX, double originY, double scale) {
		if (iconProvider == null || styled.icon == null) {
			return;
		}
		Bitmap icon = iconProvider.getIcon(styled.icon);
		if (icon == null) {
			return;
		}
		int length = styled.object.getPointsLength();
		if (length == 0) {
			return;
		}
		float x = 0;
		float y = 0;
		for (int i = 0; i < length; i++) {
			x += (float) ((styled.object.getPoint31XTile(i) - originX) * scale);
			y += (float) ((styled.object.getPoint31YTile(i) - originY) * scale);
		}
		x /= length;
		y /= length;
		float halfW = icon.getWidth() / 2f;
		float halfH = icon.getHeight() / 2f;
		iconRect.set(x - halfW, y - halfH, x + halfW, y + halfH);
		canvas.drawBitmap(icon, null, iconRect, iconPaint);
	}

	private void collectLabel(Styled styled, double originX, double originY, double scale, int zoom) {
		if (!config.isLabelsEnabled() || zoom < 10) {
			return;
		}
		BinaryMapDataObject object = styled.object;
		if (styled.building && zoom >= 18) {
			String number = tagValue(object, "addr:housenumber");
			if (number != null && labelTexts.add(number)) {
				float hx = 0;
				float hy = 0;
				int count = object.getPointsLength();
				for (int i = 0; i < count; i++) {
					hx += (float) ((object.getPoint31XTile(i) - originX) * scale);
					hy += (float) ((object.getPoint31YTile(i) - originY) * scale);
				}
				if (count > 0) {
					labels.add(new Label(number, hx / count, hy / count, 8f, 0xFF555555, 100, 0));
				}
			}
		}
		String name = displayName(object, zoom);
		if (name == null || name.isEmpty() || name.length() > 40 || !labelTexts.add(name)) {
			return;
		}
		String shieldRef = null;
		float x;
		float y;
		float size;
		int color;
		int priority;
		float angle = 0;
		if (styled.icon != null) {
			int count = object.getPointsLength();
			float ix = 0;
			float iy = 0;
			for (int i = 0; i < count; i++) {
				ix += (float) ((object.getPoint31XTile(i) - originX) * scale);
				iy += (float) ((object.getPoint31YTile(i) - originY) * scale);
			}
			x = ix / Math.max(1, count);
			y = iy / Math.max(1, count) + 12f;
			size = 9f;
			color = 0xFF333333;
			priority = 700;
		} else if (styled.road) {
			if (zoom < 13 || object.getPointsLength() < 2) {
				return;
			}
			int middle = object.getPointsLength() / 2;
			int i1 = Math.max(0, middle - 1);
			int i2 = Math.min(object.getPointsLength() - 1, middle + 1);
			float x1 = (float) ((object.getPoint31XTile(i1) - originX) * scale);
			float y1 = (float) ((object.getPoint31YTile(i1) - originY) * scale);
			float x2 = (float) ((object.getPoint31XTile(i2) - originX) * scale);
			float y2 = (float) ((object.getPoint31YTile(i2) - originY) * scale);
			x = (x1 + x2) / 2f;
			y = (y1 + y2) / 2f;
			angle = (float) Math.toDegrees(Math.atan2(y2 - y1, x2 - x1));
			if (angle > 90) {
				angle -= 180;
			} else if (angle < -90) {
				angle += 180;
			}
			size = 10f;
			color = 0xFF4A4A4A;
			priority = 1000 + styled.rank;
			if (object.getMapIndex() != null && object.getMapIndex().refEncodingType != -1) {
				shieldRef = object.getNameByType(object.getMapIndex().refEncodingType);
			}
		} else if (styled.area && !styled.building) {
			int length = object.getPointsLength();
			double sumX = 0;
			double sumY = 0;
			int count = 0;
			for (int i = 0; i < length; i += 4) {
				sumX += object.getPoint31XTile(i);
				sumY += object.getPoint31YTile(i);
				count++;
			}
			if (count == 0) {
				return;
			}
			x = (float) ((sumX / count - originX) * scale);
			y = (float) ((sumY / count - originY) * scale);
			size = 11f;
			color = styled.rank == 10 ? 0xFF3A6B8A : 0xFF4C6B45;
			priority = 500 + styled.rank;
		} else {
			return;
		}
		if (x < 4 || y < 4 || x > EngineConfig.TILE_SIZE - 4 || y > EngineConfig.TILE_SIZE - 4) {
			return;
		}
		labels.add(new Label(name, x, y, size, color, priority, angle));
		if (shieldRef != null && !shieldRef.isEmpty() && labelTexts.add("ref:" + shieldRef)) {
			labels.add(new Label(shieldRef, x, y - 10, 9f, 0xFF1B3A5C, priority + 50, angle, true));
		}
	}

	private String displayName(BinaryMapDataObject object, int zoom) {
		String name = object.getName();
		LocaleProvider provider = config.getLocaleProvider();
		String locale = provider != null ? provider.getLocale(zoom) : null;
		if (locale == null || locale.isEmpty() || object.getMapIndex() == null) {
			return name;
		}
		String localized = nameByTag(object, "name:" + locale);
		if (localized != null) {
			return localized;
		}
		if (config.isTransliterate()) {
			String english = nameByTag(object, "name:en");
			if (english != null) {
				return english;
			}
			if (name != null && !name.isEmpty()) {
				return TransliterationHelper.transliterate(name, object.getMapIndex().getName());
			}
		}
		return name;
	}

	private static String nameByTag(BinaryMapDataObject object, String tag) {
		Integer type = object.getMapIndex().getRule(tag, null);
		if (type == null) {
			return null;
		}
		String name = object.getNameByType(type);
		return name == null || name.isEmpty() ? null : name;
	}

	private static String tagValue(BinaryMapDataObject object, String tag) {
		if (object.getMapIndex() == null) {
			return null;
		}
		for (int type : object.getTypes()) {
			TagValuePair pair = object.getMapIndex().decodeType(type);
			if (pair != null && tag.equals(pair.tag)) {
				return pair.value;
			}
		}
		return null;
	}

	static final class Styled {
		final BinaryMapDataObject object;
		final int rank;
		final int color;
		final float width;
		final boolean area;
		final boolean building;
		final boolean road;
		final String icon;

		Styled(BinaryMapDataObject object, int rank, int color, float width) {
			this(object, rank, color, width, object.isArea(), false, false, null);
		}

		Styled(BinaryMapDataObject object, int rank, int color, float width,
		       boolean area, boolean building, boolean road) {
			this(object, rank, color, width, area, building, road, null);
		}

		Styled(BinaryMapDataObject object, int rank, int color, float width,
		       boolean area, boolean building, boolean road, String icon) {
			this.object = object;
			this.rank = rank;
			this.color = color;
			this.width = width;
			this.area = area;
			this.building = building;
			this.road = road;
			this.icon = icon;
		}
	}
}
