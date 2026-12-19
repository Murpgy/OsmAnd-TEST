package net.osmand.engine.render;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.binary.BinaryMapIndexReader.MapIndex;
import net.osmand.render.RenderingRulesStorage;

import org.junit.Test;

public class SimpleCanvasRendererTest {

	@Test
	public void fallbackClassifiesWaterAsArea() {
		MapIndex mapIndex = new MapIndex();
		mapIndex.initMapEncodingRule(0, 1, "natural", "water");
		BinaryMapDataObject object = new BinaryMapDataObject(1,
				new int[] {0, 0, 100, 0, 100, 100}, new int[0][],
				RenderingRulesStorage.POLYGON_RULES, true, new int[] {1}, null, 0, 0);
		object.setMapIndex(mapIndex);

		SimpleCanvasRenderer.Styled styled = SimpleCanvasRenderer.styleOf(object);
		assertNotNull(styled);
		assertTrue(styled.area);
		assertEquals(10, styled.rank);
	}

	@Test
	public void fallbackClassifiesHighwayAsRoad() {
		MapIndex mapIndex = new MapIndex();
		mapIndex.initMapEncodingRule(0, 2, "highway", "primary");
		BinaryMapDataObject object = new BinaryMapDataObject(2,
				new int[] {0, 0, 100, 100}, new int[0][],
				RenderingRulesStorage.LINE_RULES, false, new int[] {2}, null, 0, 0);
		object.setMapIndex(mapIndex);

		SimpleCanvasRenderer.Styled styled = SimpleCanvasRenderer.styleOf(object);
		assertNotNull(styled);
		assertTrue(styled.road);
		assertTrue(styled.width > 0);
	}
}
