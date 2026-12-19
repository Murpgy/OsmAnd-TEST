package net.osmand.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AdaptiveFrameRateControllerTest {

	@Test
	public void idleRendersNoFrames() {
		AdaptiveFrameRateController controller = new AdaptiveFrameRateController(60, 20, 1.5, 32, 1.0);
		assertEquals(0, controller.getTargetFps());
		assertFalse(controller.shouldRenderFrame(0));
		assertFalse(controller.shouldRenderFrame(1_000_000_000L));
	}

	@Test
	public void fastMotionReachesMaxAndRespectsInterval() {
		AdaptiveFrameRateController controller = new AdaptiveFrameRateController(60, 20, 1.5, 32, 1.0);
		controller.onMotion(100, 0, 0);
		assertEquals(60, controller.getTargetFps());
		assertTrue(controller.shouldRenderFrame(1_000_000_000L));
		assertFalse(controller.shouldRenderFrame(1_000_000_000L + 5_000_000L));
		assertTrue(controller.shouldRenderFrame(1_000_000_000L + 20_000_000L));
	}

	@Test
	public void mediumMotionInterpolatesBetweenMinAndMax() {
		AdaptiveFrameRateController controller = new AdaptiveFrameRateController(60, 20, 1.5, 32, 1.0);
		controller.onMotion(16, 0, 0);
		int fps = controller.getTargetFps();
		assertTrue("fps=" + fps, fps >= 20 && fps <= 60);
	}

	@Test
	public void smoothingDampsSpikes() {
		AdaptiveFrameRateController controller = new AdaptiveFrameRateController(60, 20, 1.5, 32, 0.35);
		controller.onMotion(100, 0, 0);
		assertTrue(controller.getMotion() < 100);
		controller.onMotion(0, 0, 0);
		assertTrue(controller.getMotion() > 0 && controller.getMotion() < 100);
	}

	@Test
	public void zoomAndRotationContributeMotion() {
		AdaptiveFrameRateController controller = new AdaptiveFrameRateController(60, 20, 1.5, 32, 1.0);
		controller.onMotion(0, 1, 0);
		assertTrue(controller.getMotion() >= 512);
		controller.reset();
		controller.onMotion(0, 0, 90);
		assertTrue(controller.getMotion() >= 360);
	}
}
