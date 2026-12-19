package net.osmand.engine.render;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Path.FillType;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.binary.BinaryMapIndexReader.TagValuePair;
import net.osmand.data.QuadRect;
import net.osmand.engine.EngineConfig;
import net.osmand.engine.TileKey;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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

	public SimpleCanvasRenderer(EngineConfig config) {
		this.config = config;
		strokePaint.setStyle(Paint.Style.STROKE);
		strokePaint.setStrokeCap(Paint.Cap.ROUND);
		strokePaint.setStrokeJoin(Paint.Join.ROUND);
		fillPaint.setStyle(Paint.Style.FILL);
	}

	@Override
	public Bitmap render(TileKey key, QuadRect bounds, List<BinaryMapDataObject> objects) {
		int size = EngineConfig.TILE_SIZE;
		Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
		Canvas canvas = new Canvas(bitmap);
		canvas.drawColor(LAND);
		if (objects == null || objects.isEmpty()) {
			return bitmap;
		}

		double span31 = 1L << (31 - key.zoom);
		double scale = size / span31;
		double originX = key.x * span31;
		double originY = key.y * span31;

		List<Styled> polygons = new ArrayList<>();
		List<Styled> lines = new ArrayList<>();
		for (BinaryMapDataObject object : objects) {
			if (object.getPointsLength() < 2 || object.getPointsLength() > MAX_POINTS) {
				continue;
			}
			Styled styled = styleOf(object);
			if (styled == null) {
				continue;
			}
			(object.isArea() ? polygons : lines).add(styled);
		}

		Comparator<Styled> byRank = Comparator.comparingInt(s -> s.rank);
		polygons.sort(byRank);
		lines.sort(byRank);

		for (Styled styled : polygons) {
			drawPolygon(canvas, styled, originX, originY, scale);
		}
		for (Styled styled : lines) {
			drawPolyline(canvas, styled, originX, originY, scale);
		}
		return bitmap;
	}

	private Styled styleOf(BinaryMapDataObject object) {
		int rank = Integer.MAX_VALUE;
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
			if (newRank >= rank) {
				rank = newRank;
				color = newColor;
				width = newWidth;
			}
		}
		if (rank == Integer.MAX_VALUE || color == 0) {
			return null;
		}
		return new Styled(object, rank, color, width);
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

	private static final class Styled {
		final BinaryMapDataObject object;
		final int rank;
		final int color;
		final float width;

		Styled(BinaryMapDataObject object, int rank, int color, float width) {
			this.object = object;
			this.rank = rank;
			this.color = color;
			this.width = width;
		}
	}
}
