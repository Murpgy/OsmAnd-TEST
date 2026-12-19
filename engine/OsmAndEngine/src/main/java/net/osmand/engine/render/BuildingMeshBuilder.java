package net.osmand.engine.render;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.binary.BinaryMapIndexReader.TagValuePair;

/**
 * Turns a building footprint into a cheap extruded mesh:
 * <ul>
 *   <li>flat-shaded wall quads, one brightness per face baked from a fixed light direction,</li>
 *   <li>a flat roof fan at constant height,</li>
 *   <li>quantized positions (1/8 px) and 8-bit shade - no textures, normals, shadows or lights.</li>
 * </ul>
 * The result is intended to be batched per tile and cached, so the GPU only uploads
 * a static buffer once.
 */
public final class BuildingMeshBuilder {

	private static final float FIXED_POINT = 8f;
	private static final float LIGHT_X = -0.45f;
	private static final float LIGHT_Y = -0.89f;
	private static final int MAX_POINTS = 128;
	private static final byte ROOF_SHADE = (byte) 225;

	private BuildingMeshBuilder() {
	}

	public static BuildingMesh build(BinaryMapDataObject object, double originX, double originY,
	                                 double scale, float metersPerPixel) {
		int length = Math.min(object.getPointsLength(), MAX_POINTS);
		if (length < 3) {
			return BuildingMesh.EMPTY;
		}
		int[] xs = new int[length];
		int[] ys = new int[length];
		for (int i = 0; i < length; i++) {
			xs[i] = (int) Math.round((object.getPoint31XTile(i) - originX) * scale * FIXED_POINT);
			ys[i] = (int) Math.round((object.getPoint31YTile(i) - originY) * scale * FIXED_POINT);
		}
		float heightPx = Math.max(2f, Math.min(64f,
				heightMeters(object) / Math.max(0.01f, metersPerPixel)));
		return build(xs, ys, heightPx * FIXED_POINT);
	}

	/**
	 * @param xs footprint x in fixed-point pixels
	 * @param ys footprint y in fixed-point pixels
	 * @param heightPxFixed extrusion height in the same fixed-point units
	 */
	public static BuildingMesh build(int[] xs, int[] ys, float heightPxFixed) {
		int length = Math.min(Math.min(xs.length, ys.length), MAX_POINTS);
		if (length < 3) {
			return BuildingMesh.EMPTY;
		}
		float heightPx = Math.max(2f * FIXED_POINT, Math.min(64f * FIXED_POINT, heightPxFixed));
		int wallVertices = length * 6;
		int roofVertices = length * 3;
		short[] xy = new short[(wallVertices + roofVertices) * 2];
		byte[] shade = new byte[wallVertices + roofVertices];
		int vertex = 0;

		for (int i = 0; i < length; i++) {
			int j = (i + 1) % length;
			float x1 = xs[i];
			float y1 = ys[i];
			float x2 = xs[j];
			float y2 = ys[j];
			float nx = -(y2 - y1);
			float ny = x2 - x1;
			float len = (float) Math.hypot(nx, ny);
			if (len > 0.0001f) {
				nx /= len;
				ny /= len;
			}
			float brightness = 0.5f + 0.5f * Math.max(0f, nx * LIGHT_X + ny * LIGHT_Y);
			byte faceShade = (byte) (110 + (int) (110 * brightness));

			vertex = put(xy, shade, vertex, x1, y1, faceShade);
			vertex = put(xy, shade, vertex, x2, y2, faceShade);
			vertex = put(xy, shade, vertex, x2, y2 - heightPx, faceShade);
			vertex = put(xy, shade, vertex, x1, y1, faceShade);
			vertex = put(xy, shade, vertex, x2, y2 - heightPx, faceShade);
			vertex = put(xy, shade, vertex, x1, y1 - heightPx, faceShade);
		}

		float centerX = 0;
		float centerY = 0;
		for (int i = 0; i < length; i++) {
			centerX += xs[i];
			centerY += ys[i];
		}
		centerX /= length;
		centerY /= length;

		for (int i = 0; i < length; i++) {
			int j = (i + 1) % length;
			vertex = put(xy, shade, vertex, centerX, centerY - heightPx, ROOF_SHADE);
			vertex = put(xy, shade, vertex, xs[i], ys[i] - heightPx, ROOF_SHADE);
			vertex = put(xy, shade, vertex, xs[j], ys[j] - heightPx, ROOF_SHADE);
		}
		return new BuildingMesh(xy, shade, vertex);
	}

	private static int put(short[] xy, byte[] shade, int vertex, float x, float y, byte s) {
		xy[vertex * 2] = (short) Math.round(x);
		xy[vertex * 2 + 1] = (short) Math.round(y);
		shade[vertex] = s;
		return vertex + 1;
	}

	public static float heightMeters(BinaryMapDataObject object) {
		float height = -1;
		float levels = -1;
		if (object.getMapIndex() == null) {
			return 8f;
		}
		for (int type : object.getTypes()) {
			TagValuePair pair = object.getMapIndex().decodeType(type);
			if (pair == null) {
				continue;
			}
			if ("height".equals(pair.tag)) {
				height = parseNumber(pair.value);
			} else if ("building:levels".equals(pair.tag)) {
				levels = parseNumber(pair.value);
			}
		}
		if (height > 0) {
			return Math.min(80f, height);
		}
		if (levels > 0) {
			return Math.min(80f, levels * 3.2f);
		}
		return 8f;
	}

	private static float parseNumber(String value) {
		int end = 0;
		while (end < value.length()
				&& (Character.isDigit(value.charAt(end)) || value.charAt(end) == '.')) {
			end++;
		}
		if (end == 0) {
			return -1;
		}
		try {
			return Float.parseFloat(value.substring(0, end));
		} catch (NumberFormatException e) {
			return -1;
		}
	}
}
