package net.osmand.engine;

/**
 * Adaptive frame pacing for map interaction. Frames are only produced when the map is
 * actually moving, and the target rate scales with how much motion there is: idle drops
 * to zero frames, slow pans run at a low rate, fast pans/zooms/flings ramp up to the
 * display maximum. A moving average avoids flapping between rates.
 *
 * Pure Java and time-injected, so it is deterministic in unit tests.
 */
public class AdaptiveFrameRateController {

	private final int maxFps;
	private final int minFps;
	private final double idleMotion;
	private final double fullSpeedMotion;
	private final double smoothing;

	private double motion;
	private long lastFrameNanos;

	public AdaptiveFrameRateController(int maxFps, int minFps, double idleMotion,
	                                   double fullSpeedMotion, double smoothing) {
		this.maxFps = Math.max(1, maxFps);
		this.minFps = Math.max(1, Math.min(minFps, maxFps));
		this.idleMotion = idleMotion;
		this.fullSpeedMotion = Math.max(idleMotion + 0.001, fullSpeedMotion);
		this.smoothing = Math.max(0, Math.min(1, smoothing));
	}

	/** Defaults tuned for phone map interaction at a 60 Hz display. */
	public static AdaptiveFrameRateController forDisplay(int refreshRate) {
		return new AdaptiveFrameRateController(refreshRate, 20, 1.5, 32, 0.35);
	}

	/**
	 * Feeds one frame's worth of movement. Pixels are screen-space displacement of the
	 * map content; zoom and rotation are converted into comparable pixel units.
	 */
	public void onMotion(double pixels, double zoomDelta, double rotateDegrees) {
		double instant = Math.abs(pixels) + Math.abs(zoomDelta) * 512 + Math.abs(rotateDegrees) * 4;
		motion = motion * (1 - smoothing) + instant * smoothing;
	}

	/** Current target, 0 meaning "do not draw until something moves". */
	public int getTargetFps() {
		if (motion <= idleMotion) {
			return 0;
		}
		if (motion >= fullSpeedMotion) {
			return maxFps;
		}
		double t = (motion - idleMotion) / (fullSpeedMotion - idleMotion);
		return Math.max(minFps, Math.min(maxFps, (int) Math.round(minFps + t * (maxFps - minFps))));
	}

	/** True when a frame is due; call once per candidate frame with a monotonic clock. */
	public boolean shouldRenderFrame(long nowNanos) {
		int target = getTargetFps();
		if (target <= 0) {
			return false;
		}
		long interval = 1_000_000_000L / target;
		if (lastFrameNanos != 0 && nowNanos - lastFrameNanos < interval) {
			return false;
		}
		lastFrameNanos = nowNanos;
		return true;
	}

	public double getMotion() {
		return motion;
	}

	public void reset() {
		motion = 0;
		lastFrameNanos = 0;
	}
}
