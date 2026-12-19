package net.osmand.plus.plugins.engine;

import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.VelocityTracker;
import android.view.View;

import androidx.annotation.NonNull;

import net.osmand.data.LatLon;
import net.osmand.data.RotatedTileBox;
import net.osmand.engine.CameraController;
import net.osmand.engine.VsyncFrameScheduler;
import net.osmand.plus.views.OsmandMapTileView;

/**
 * Experimental input/camera ownership for the GL window path. While installed it
 * consumes map gestures itself (pan, pinch, twist, fling) and drives OsmAnd's map
 * view camera, instead of letting OsmAnd's Java animation thread interpolate.
 * Taps are replayed to the map view so the rest of the UI keeps working.
 */
public class EngineGestureHandler implements View.OnTouchListener,
		ScaleGestureDetector.OnScaleGestureListener {

	private static final long FRAME_NANOS = 16_666_667L;
	private static final float TOUCH_SLOP = 4f;
	private static final long TAP_TIMEOUT_MS = 300;

	private final OsmandMapTileView mapView;
	private final ScaleGestureDetector scaleDetector;
	private final VelocityTracker velocityTracker;
	private final VsyncFrameScheduler vsync;

	private CameraController camera;
	private float lastX;
	private float lastY;
	private float lastAngle;
	private boolean moved;
	private long downTime;

	public EngineGestureHandler(@NonNull OsmandMapTileView mapView) {
		this.mapView = mapView;
		this.scaleDetector = new ScaleGestureDetector(mapView.getApplication(), this);
		this.velocityTracker = VelocityTracker.obtain();
		this.vsync = new VsyncFrameScheduler(this::onFrame);
	}

	@Override
	public boolean onTouch(View v, MotionEvent event) {
		velocityTracker.addMovement(event);
		scaleDetector.onTouchEvent(event);
		switch (event.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
				mapView.getAnimatedDraggingThread().stopAnimating();
				RotatedTileBox box = mapView.getCurrentRotatedTileBox();
				camera = new CameraController(box.getCenterLatLon(),
						(float) (box.getZoom() + box.getZoomFloatPart()), box.getRotate());
				lastX = event.getX();
				lastY = event.getY();
				lastAngle = 0;
				moved = false;
				downTime = event.getEventTime();
				break;
			case MotionEvent.ACTION_POINTER_DOWN:
				lastX = event.getX();
				lastY = event.getY();
				lastAngle = angle(event);
				break;
			case MotionEvent.ACTION_MOVE:
				if (camera != null) {
					if (event.getPointerCount() == 1 && !scaleDetector.isInProgress()) {
						float dx = event.getX() - lastX;
						float dy = event.getY() - lastY;
						if (Math.abs(dx) + Math.abs(dy) > TOUCH_SLOP) {
							moved = true;
						}
						camera.pan(dx, dy);
						lastX = event.getX();
						lastY = event.getY();
					} else if (event.getPointerCount() >= 2) {
						float angle = angle(event);
						if (lastAngle != 0) {
							// fingers clockwise -> map content rotates counter-clockwise
							camera.rotateBy(lastAngle - angle);
							moved = true;
						}
						lastAngle = angle;
					}
					applyCamera();
				}
				break;
			case MotionEvent.ACTION_POINTER_UP:
				lastX = event.getX();
				lastY = event.getY();
				lastAngle = 0;
				break;
			case MotionEvent.ACTION_UP:
				if (camera != null) {
					if (!moved && event.getEventTime() - downTime < TAP_TIMEOUT_MS) {
						replayTap(event);
					} else {
						velocityTracker.computeCurrentVelocity(1000);
						camera.startFling(velocityTracker.getXVelocity(), velocityTracker.getYVelocity());
						if (camera.isMoving()) {
							vsync.start();
						}
					}
				}
				velocityTracker.clear();
				break;
			case MotionEvent.ACTION_CANCEL:
				if (camera != null) {
					camera.stop();
				}
				vsync.stop();
				break;
			default:
				break;
		}
		return true;
	}

	private void onFrame(long frameTimeNanos) {
		if (camera == null) {
			vsync.stop();
			return;
		}
		if (camera.update(FRAME_NANOS)) {
			applyCamera();
			vsync.requestFrame();
		} else {
			vsync.stop();
		}
	}

	private void applyCamera() {
		LatLon center = camera.getCenter();
		mapView.setLatLon(center.getLatitude(), center.getLongitude());
		int base = (int) Math.floor(camera.getZoom());
		mapView.setZoomWithFloatPart(base, camera.getZoom() - base);
		mapView.setRotate(camera.getRotate(), true);
	}

	private void replayTap(MotionEvent up) {
		long down = up.getDownTime();
		MotionEvent downEvent = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN,
				up.getX(), up.getY(), 0);
		MotionEvent upEvent = MotionEvent.obtain(down, up.getEventTime(), MotionEvent.ACTION_UP,
				up.getX(), up.getY(), 0);
		mapView.onTouchEvent(downEvent);
		mapView.onTouchEvent(upEvent);
		downEvent.recycle();
		upEvent.recycle();
	}

	private static float angle(MotionEvent event) {
		if (event.getPointerCount() < 2) {
			return 0;
		}
		float dx = event.getX(1) - event.getX(0);
		float dy = event.getY(1) - event.getY(0);
		return (float) Math.toDegrees(Math.atan2(dy, dx));
	}

	@Override
	public boolean onScale(ScaleGestureDetector detector) {
		if (camera != null) {
			camera.zoomBy(detector.getScaleFactor());
			moved = true;
			applyCamera();
		}
		return true;
	}

	@Override
	public boolean onScaleBegin(ScaleGestureDetector detector) {
		return true;
	}

	@Override
	public void onScaleEnd(ScaleGestureDetector detector) {
	}
}
