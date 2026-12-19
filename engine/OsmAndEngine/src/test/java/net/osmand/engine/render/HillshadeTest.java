package net.osmand.engine.render;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Locale;

public class HillshadeTest {

	@Test
	public void flatGridHasUniformShade() {
		float[] grid = new float[16 * 16];
		Arrays.fill(grid, 100f);
		byte[] shade = Hillshade.compute(grid, 16, 16, 10, 315, 45);
		for (byte value : shade) {
			assertEquals(shade[0], value);
		}
	}

	@Test
	public void slopeChangesShade() {
		float[] flat = new float[16 * 16];
		float[] slope = new float[16 * 16];
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				slope[y * 16 + x] = y * 20f;
			}
		}
		byte[] flatShade = Hillshade.compute(flat, 16, 16, 10, 315, 45);
		byte[] slopeShade = Hillshade.compute(slope, 16, 16, 10, 315, 45);
		assertNotEquals(flatShade[8 * 16 + 8], slopeShade[8 * 16 + 8]);
	}

	@Test
	public void nanCellsAreNeutral() {
		float[] grid = new float[16 * 16];
		Arrays.fill(grid, Float.NaN);
		byte[] shade = Hillshade.compute(grid, 16, 16, 10, 315, 45);
		assertEquals(128, shade[0] & 0xFF);
	}

	@Test
	public void benchmarkHillshade() {
		float[] grid = new float[32 * 32];
		for (int i = 0; i < grid.length; i++) {
			grid[i] = (i % 32) * 5f;
		}
		int iterations = 2_000;
		for (int i = 0; i < 100; i++) {
			Hillshade.compute(grid, 32, 32, 8, 315, 45);
		}
		long start = System.nanoTime();
		for (int i = 0; i < iterations; i++) {
			Hillshade.compute(grid, 32, 32, 8, 315, 45);
		}
		System.out.printf(Locale.ROOT, "Hillshade 32x32: %.2f us/op%n",
				(System.nanoTime() - start) / 1000.0 / iterations);
	}
}
