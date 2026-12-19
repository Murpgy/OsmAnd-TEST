package net.osmand.engine;

import android.view.Choreographer;

/**
 * Vsync-aligned frame loop. Frames are requested one at a time (never a free-running
 * loop) and delivered on the Choreographer callback, so pacing follows the display
 * instead of a sleep interval. Must be created on a Looper thread.
 */
public class VsyncFrameScheduler {

	public interface Callback {
		void onFrame(long frameTimeNanos);
	}

	private final Callback callback;
	private final Choreographer choreographer;
	private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
		@Override
		public void doFrame(long frameTimeNanos) {
			scheduled = false;
			if (running) {
				callback.onFrame(frameTimeNanos);
			}
		}
	};

	private boolean scheduled;
	private boolean running;

	public VsyncFrameScheduler(Callback callback) {
		this.callback = callback;
		this.choreographer = Choreographer.getInstance();
	}

	public void start() {
		running = true;
		requestFrame();
	}

	public void stop() {
		running = false;
	}

	public boolean isRunning() {
		return running;
	}

	public void requestFrame() {
		if (running && !scheduled) {
			scheduled = true;
			choreographer.postFrameCallback(frameCallback);
		}
	}
}
