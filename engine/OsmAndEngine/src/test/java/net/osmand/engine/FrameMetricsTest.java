package net.osmand.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FrameMetricsTest {

	@Test
	public void percentilesOfKnownSamples() {
		FrameMetrics metrics = new FrameMetrics(100);
		for (int i = 1; i <= 100; i++) {
			metrics.record(i * 1_000_000L); // 1..100 ms
		}
		assertEquals(100, metrics.count());
		assertEquals(50_000_000L, metrics.percentile(50));
		assertEquals(95_000_000L, metrics.percentile(95));
		assertEquals(99_000_000L, metrics.percentile(99));
		assertTrue(metrics.summary().contains("p95="));
	}

	@Test
	public void ringBufferKeepsLatestSamples() {
		FrameMetrics metrics = new FrameMetrics(3);
		metrics.record(10);
		metrics.record(20);
		metrics.record(30);
		metrics.record(40);
		assertEquals(3, metrics.count());
		assertEquals(20, metrics.percentile(1));
		assertEquals(40, metrics.percentile(100));
	}

	@Test
	public void emptyMetricsAreZero() {
		FrameMetrics metrics = new FrameMetrics(8);
		assertEquals(0, metrics.count());
		assertEquals(0, metrics.percentile(95));
	}
}
