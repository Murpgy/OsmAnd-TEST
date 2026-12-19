package net.osmand.engine.render;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Locale;

public class LabelPlacerTest {

	@Test
	public void overlappingLabelsAreRejected() {
		LabelPlacer placer = new LabelPlacer(256, 256, 16, 1);
		assertTrue(placer.place(10, 10, 50, 12));
		assertFalse(placer.place(20, 12, 50, 12));
		assertFalse(placer.place(12, 14, 10, 10));
		assertTrue(placer.place(10, 40, 50, 12));
		assertTrue(placer.place(120, 10, 50, 12));
	}

	@Test
	public void resetClearsOccupancy() {
		LabelPlacer placer = new LabelPlacer(256, 256, 16, 0);
		assertTrue(placer.place(0, 0, 80, 20));
		assertFalse(placer.place(0, 0, 80, 20));
		placer.reset();
		assertTrue(placer.place(0, 0, 80, 20));
	}

	@Test
	public void labelsOutsideTileAreRejected() {
		LabelPlacer placer = new LabelPlacer(256, 256, 16, 0);
		assertFalse(placer.place(300, 10, 40, 10));
		assertFalse(placer.place(10, -40, 40, 10));
	}

	@Test
	public void benchmarkPlacement() {
		int iterations = 10_000;
		int labelsPerIteration = 200;
		LabelPlacer placer = new LabelPlacer(256, 256, 16, 1);
		long placed = 0;
		long start = System.nanoTime();
		for (int i = 0; i < iterations; i++) {
			placer.reset();
			for (int l = 0; l < labelsPerIteration; l++) {
				int x = (l * 37) % 220;
				int y = (l * 53) % 240;
				if (placer.place(x, y, 40, 10)) {
					placed++;
				}
			}
		}
		long elapsed = System.nanoTime() - start;
		System.out.printf(Locale.ROOT, "LabelPlacer: %.2f us/op, %.1f placed/op of %d%n",
				elapsed / 1000.0 / iterations, placed / (double) iterations, labelsPerIteration);
		assertTrue(placed > 0);
	}
}
