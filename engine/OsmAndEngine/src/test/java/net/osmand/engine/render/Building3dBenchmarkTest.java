package net.osmand.engine.render;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Locale;

/**
 * JVM benchmark for the 3D building path (mesh generation, not GPU draw).
 * Run with: ./gradlew :engine:OsmAndEngine:test --tests '*Building3dBenchmarkTest*'
 */
public class Building3dBenchmarkTest {

	private static int[][] ring(int points) {
		int[] xs = new int[points];
		int[] ys = new int[points];
		for (int i = 0; i < points; i++) {
			double angle = 2 * Math.PI * i / points;
			xs[i] = (int) Math.round(512 + 400 * Math.cos(angle));
			ys[i] = (int) Math.round(512 + 400 * Math.sin(angle));
		}
		return new int[][] {xs, ys};
	}

	@Test
	public void benchmarkExtrusionByFootprintSize() {
		int warmup = 2_000;
		int iterations = 10_000;
		for (int points : new int[] {4, 8, 16, 32}) {
			int[][] footprint = ring(points);
			int[] xs = footprint[0];
			int[] ys = footprint[1];
			for (int i = 0; i < warmup; i++) {
				BuildingMeshBuilder.build(xs, ys, 80f);
			}
			long bytes = 0;
			long start = System.nanoTime();
			for (int i = 0; i < iterations; i++) {
				bytes += BuildingMeshBuilder.build(xs, ys, 80f).bytes();
			}
			long elapsed = System.nanoTime() - start;
			BuildingMesh sample = BuildingMeshBuilder.build(xs, ys, 80f);
			assertEquals(points * 9, sample.vertexCount);
			System.out.printf(Locale.ROOT,
					"BuildingMesh %2d-gon: %.2f us/op, %.0f bytes/op, %d verts%n",
					points, elapsed / 1000.0 / iterations, bytes / (double) iterations,
					sample.vertexCount);
		}
	}

	@Test
	public void benchmarkTileBatch() {
		int buildingsPerTile = 500;
		int iterations = 1_000;
		int[][] footprint = ring(8);
		int[] xs = footprint[0];
		int[] ys = footprint[1];
		long bytes = 0;
		long start = System.nanoTime();
		for (int i = 0; i < iterations; i++) {
			for (int b = 0; b < buildingsPerTile; b++) {
				bytes += BuildingMeshBuilder.build(xs, ys, 60f + (b % 60)).bytes();
			}
		}
		long elapsed = System.nanoTime() - start;
		double usPerTile = elapsed / 1000.0 / iterations;
		System.out.printf(Locale.ROOT,
				"BuildingMesh tile batch: %.0f us/tile for %d buildings, %.1f MB/tile uncached%n",
				usPerTile, buildingsPerTile, bytes / (double) iterations / (1024 * 1024));
		assertTrue(bytes > 0);
	}
}
