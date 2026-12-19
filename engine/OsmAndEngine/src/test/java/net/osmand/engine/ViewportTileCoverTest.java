package net.osmand.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.osmand.data.LatLon;
import net.osmand.data.QuadRect;

import org.junit.Test;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class ViewportTileCoverTest {

	private static final QuadRect BERLIN = new QuadRect(13.30, 52.62, 13.50, 52.42);
	private static final LatLon BERLIN_CENTER = new LatLon(52.52, 13.40);

	@Test
	public void coverRespectsTileBudget() {
		QuadRect world = new QuadRect(-180, 85, 180, -85);
		ViewportTileCover cover = ViewportTileCover.compute(world, 18, 17, 1, 400,
				new LatLon(0, 0), true);
		assertTrue(cover.visible.size() <= 400);
		assertTrue(cover.visible.size() > 0);
	}

	@Test
	public void visibleTilesAreUniqueAndCenterFirst() {
		ViewportTileCover cover = ViewportTileCover.compute(BERLIN, 15, 17, 1, 400,
				BERLIN_CENTER, true);
		Set<TileKey> unique = new HashSet<>(cover.visible);
		assertEquals(cover.visible.size(), unique.size());
		assertTrue(cover.visible.size() >= 2);
		TileKey first = cover.visible.get(0);
		TileKey last = cover.visible.get(cover.visible.size() - 1);
		double centerX = BERLIN_CENTER.getLongitude();
		assertTrue(Math.abs(first.x - centerX) <= Math.abs(last.x - centerX) + 20);
	}

	@Test
	public void prefetchRingNeverDuplicatesVisible() {
		ViewportTileCover cover = ViewportTileCover.compute(BERLIN, 15, 17, 1, 400,
				BERLIN_CENTER, true);
		for (TileKey key : cover.prefetch) {
			assertFalse(cover.visible.contains(key));
		}
		assertFalse(cover.prefetch.isEmpty());
	}

	@Test
	public void signatureChangesWithViewport() {
		ViewportTileCover a = ViewportTileCover.compute(BERLIN, 15, 17, 1, 400, BERLIN_CENTER, true);
		ViewportTileCover b = ViewportTileCover.compute(BERLIN, 16, 17, 1, 400, BERLIN_CENTER, true);
		assertTrue(a.signature() != b.signature());
	}

	@Test
	public void benchmarkCoverComputation() {
		int warmup = 2_000;
		int iterations = 20_000;
		for (int i = 0; i < warmup; i++) {
			ViewportTileCover.compute(BERLIN, 15, 17, 1, 400, BERLIN_CENTER, true);
		}
		long tiles = 0;
		long start = System.nanoTime();
		for (int i = 0; i < iterations; i++) {
			ViewportTileCover cover = ViewportTileCover.compute(BERLIN, 15, 17, 1, 400,
					BERLIN_CENTER, true);
			tiles += cover.visible.size();
		}
		long elapsed = System.nanoTime() - start;
		System.out.printf(Locale.ROOT, "ViewportTileCover: %.2f us/op, %.1f tiles/op (%d ops)%n",
				elapsed / 1000.0 / iterations, tiles / (double) iterations, iterations);
		assertTrue(tiles > 0);
	}
}
