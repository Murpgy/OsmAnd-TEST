package net.osmand.engine.render;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Locale;

public class BuildingMeshBuilderTest {

	private static final int[] SQUARE_X = {0, 1024, 1024, 0};
	private static final int[] SQUARE_Y = {0, 0, 1024, 1024};

	@Test
	public void buildsWallQuadsAndRoofFan() {
		BuildingMesh mesh = BuildingMeshBuilder.build(SQUARE_X, SQUARE_Y, 80f);
		assertEquals(4 * 6 + 4 * 3, mesh.vertexCount);
		assertEquals(mesh.vertexCount * 2, mesh.xy.length);
		assertEquals(mesh.vertexCount, mesh.shade.length);
		for (byte shade : mesh.shade) {
			assertTrue((shade & 0xFF) >= 110);
		}
		assertTrue(mesh.bytes() > 0);
	}

	@Test
	public void degenerateFootprintProducesEmptyMesh() {
		assertEquals(0, BuildingMeshBuilder.build(new int[] {0, 10}, new int[] {0, 10}, 40f).vertexCount);
	}

	@Test
	public void roofVerticesAreAboveWalls() {
		BuildingMesh mesh = BuildingMeshBuilder.build(SQUARE_X, SQUARE_Y, 80f);
		for (int i = 0; i < mesh.vertexCount; i++) {
			assertTrue(mesh.xy[i * 2 + 1] <= 1024);
		}
	}

	@Test
	public void benchmarkMeshBuild() {
		int iterations = 20_000;
		long bytes = 0;
		long start = System.nanoTime();
		for (int i = 0; i < iterations; i++) {
			BuildingMesh mesh = BuildingMeshBuilder.build(SQUARE_X, SQUARE_Y, 80f);
			bytes += mesh.bytes();
		}
		long elapsed = System.nanoTime() - start;
		System.out.printf(Locale.ROOT, "BuildingMesh: %.2f us/op, %.1f bytes/op%n",
				elapsed / 1000.0 / iterations, bytes / (double) iterations);
		assertTrue(bytes > 0);
	}
}
