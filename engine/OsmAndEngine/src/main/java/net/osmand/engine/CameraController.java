package net.osmand.engine;

import net.osmand.data.LatLon;
import net.osmand.util.MapUtils;

/**
 * Owns the map camera during gestures: pans, pinch zooms, rotations and
 * frame-rate independent fling inertia. The render/interaction side drives it;
 * OsmAnd's own animation thread is stopped while it is active.
 *
 * Pure Java (no Android), so the motion model is unit-testable.
 */
public class CameraController {

	private static final double FRICTION_PER_SECOND = 4.5;
	private static final double MIN_FLING_VELOCITY = 30;
	private static final float MIN_ZOOM = 3;
	private static final float MAX_ZOOM = 22;

	private double latitude;
	private double longitude;
	private float zoom;
	private float rotate;

	private double velocityX;
	private double velocityY;

	public CameraController(LatLon center, float zoom, float rotate) {
		this.latitude = center.getLatitude();
		this.longitude = center.getLongitude();
		this.zoom = clampZoom(zoom);
		this.rotate = rotate;
	}

	public LatLon getCenter() {
		return new LatLon(latitude, longitude);
	}

	public float getZoom() {
		return zoom;
	}

	public float getRotate() {
		return rotate;
	}

	/** Screen-space drag in pixels: the content follows the finger. */
	public void pan(double dxPixels, double dyPixels) {
		double tileX = MapUtils.getTileNumberX(zoom, longitude) - dxPixels / 256.0;
		double tileY = MapUtils.getTileNumberY(zoom, latitude) - dyPixels / 256.0;
		longitude = MapUtils.getLongitudeFromTile(zoom, tileX);
		latitude = MapUtils.getLatitudeFromTile(zoom, (float) tileY);
	}

	public void zoomBy(float scaleFactor) {
		if (scaleFactor > 0 && !Float.isNaN(scaleFactor) && !Float.isInfinite(scaleFactor)) {
			zoom = clampZoom((float) (zoom + Math.log(scaleFactor) / Math.log(2)));
		}
	}

	public void rotateBy(float degrees) {
		rotate = (float) ((rotate + degrees) % 360);
		if (rotate > 180) {
			rotate -= 360;
		} else if (rotate < -180) {
			rotate += 360;
		}
	}

	public void startFling(double velocityX, double velocityY) {
		this.velocityX = velocityX;
		this.velocityY = velocityY;
	}

	/**
	 * Integrates inertia. Returns true while the camera changed, false once it
	 * has settled (the caller can then stop requesting frames).
	 */
	public boolean update(long deltaNanos) {
		if (velocityX == 0 && velocityY == 0) {
			return false;
		}
		double dt = Math.max(0, Math.min(0.05, deltaNanos / 1_000_000_000.0));
		pan(velocityX * dt, velocityY * dt);
		double decay = Math.exp(-FRICTION_PER_SECOND * dt);
		velocityX *= decay;
		velocityY *= decay;
		if (Math.hypot(velocityX, velocityY) < MIN_FLING_VELOCITY) {
			velocityX = 0;
			velocityY = 0;
			return false;
		}
		return true;
	}

	public boolean isMoving() {
		return velocityX != 0 || velocityY != 0;
	}

	public void stop() {
		velocityX = 0;
		velocityY = 0;
	}

	private static float clampZoom(float value) {
		return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, value));
	}
}
