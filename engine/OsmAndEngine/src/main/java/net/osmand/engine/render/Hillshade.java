package net.osmand.engine.render;

/**
 * Standard hillshade: slope and aspect from a north-up elevation grid, shaded by a
 * fixed sun. Pure Java and unit-testable; the renderer samples the elevation
 * provider into a small grid and upscales the result.
 */
public final class Hillshade {

	private Hillshade() {
	}

	/**
	 * @param elevation  row-major, row 0 = north, NaN = unknown
	 * @param metersPerPixel horizontal resolution
	 * @param azimuthDeg sun direction, clockwise from north (315 = north-west)
	 * @param altitudeDeg sun altitude above the horizon
	 * @return one 0..255 shade value per cell
	 */
	public static byte[] compute(float[] elevation, int width, int height, double metersPerPixel,
	                             float azimuthDeg, float altitudeDeg) {
		byte[] shade = new byte[width * height];
		double azimuth = Math.toRadians(360 - azimuthDeg + 90);
		double zenith = Math.toRadians(90 - altitudeDeg);
		double cosZenith = Math.cos(zenith);
		double sinZenith = Math.sin(zenith);
		double pixel = Math.max(0.5, metersPerPixel);
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				float left = at(elevation, width, height, x - 1, y);
				float right = at(elevation, width, height, x + 1, y);
				float up = at(elevation, width, height, x, y - 1);
				float down = at(elevation, width, height, x, y + 1);
				if (Float.isNaN(left) || Float.isNaN(right) || Float.isNaN(up) || Float.isNaN(down)) {
					shade[y * width + x] = (byte) 128;
					continue;
				}
				double dzdx = (right - left) / (2 * pixel);
				double dzdy = (down - up) / (2 * pixel);
				double slope = Math.atan(Math.hypot(dzdx, dzdy));
				double aspect = Math.atan2(dzdy, -dzdx);
				double value = cosZenith * Math.cos(slope)
						+ sinZenith * Math.sin(slope) * Math.cos(azimuth - aspect);
				int gray = (int) Math.round(128 + 127 * value);
				shade[y * width + x] = (byte) Math.max(0, Math.min(255, gray));
			}
		}
		return shade;
	}

	private static float at(float[] elevation, int width, int height, int x, int y) {
		int cx = Math.max(0, Math.min(width - 1, x));
		int cy = Math.max(0, Math.min(height - 1, y));
		return elevation[cy * width + cx];
	}
}
