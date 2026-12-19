package net.osmand.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.osmand.data.LatLon;

import org.junit.Test;

public class CameraControllerTest {

	private static final LatLon BERLIN = new LatLon(52.52, 13.40);

	@Test
	public void draggingRightMovesCenterWest() {
		CameraController camera = new CameraController(BERLIN, 15, 0);
		double before = camera.getCenter().getLongitude();
		camera.pan(100, 0);
		assertTrue(camera.getCenter().getLongitude() < before);
	}

	@Test
	public void draggingDownMovesCenterNorth() {
		CameraController camera = new CameraController(BERLIN, 15, 0);
		double before = camera.getCenter().getLatitude();
		camera.pan(0, 100);
		assertTrue(camera.getCenter().getLatitude() > before);
	}

	@Test
	public void draggingUpMovesCenterSouth() {
		CameraController camera = new CameraController(BERLIN, 15, 0);
		double before = camera.getCenter().getLatitude();
		camera.pan(0, -100);
		assertTrue(camera.getCenter().getLatitude() < before);
	}

	@Test
	public void zoomIsClamped() {
		CameraController camera = new CameraController(BERLIN, 15, 0);
		camera.zoomBy(1000000f);
		assertEquals(22f, camera.getZoom(), 0.0001f);
		camera.zoomBy(0.0000001f);
		assertEquals(3f, camera.getZoom(), 0.0001f);
	}

	@Test
	public void zoomScalesLogarithmically() {
		CameraController camera = new CameraController(BERLIN, 10, 0);
		camera.zoomBy(2f);
		assertEquals(11f, camera.getZoom(), 0.0001f);
		camera.zoomBy(0.5f);
		assertEquals(10f, camera.getZoom(), 0.0001f);
	}

	@Test
	public void rotationWraps() {
		CameraController camera = new CameraController(BERLIN, 15, 0);
		camera.rotateBy(270);
		assertEquals(-90f, camera.getRotate(), 0.0001f);
		camera.rotateBy(-180);
		assertEquals(90f, camera.getRotate(), 0.0001f);
	}

	@Test
	public void flingDecaysToRest() {
		CameraController camera = new CameraController(BERLIN, 15, 0);
		camera.startFling(2000, 0);
		assertTrue(camera.isMoving());
		int frames = 0;
		while (camera.update(16_666_667L) && frames < 1000) {
			frames++;
		}
		assertFalse(camera.isMoving());
		assertTrue("fling should last several frames", frames > 5);
	}
}
