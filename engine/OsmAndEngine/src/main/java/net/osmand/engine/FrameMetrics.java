package net.osmand.engine;

import java.util.Arrays;
import java.util.Locale;

/**
 * Ring buffer of frame durations with percentile summaries. Used by the on-device
 * benchmark path (draw time per frame) and unit-testable on the JVM.
 */
public class FrameMetrics {

	private final long[] samples;
	private int index;
	private int count;

	public FrameMetrics(int capacity) {
		this.samples = new long[Math.max(1, capacity)];
	}

	public synchronized void record(long nanos) {
		samples[index] = nanos;
		index = (index + 1) % samples.length;
		count = Math.min(count + 1, samples.length);
	}

	public synchronized int count() {
		return count;
	}

	public synchronized long percentile(double percentile) {
		if (count == 0) {
			return 0;
		}
		long[] copy = new long[count];
		System.arraycopy(samples, 0, copy, 0, count);
		Arrays.sort(copy);
		int rank = (int) Math.ceil(percentile / 100.0 * count) - 1;
		return copy[Math.max(0, Math.min(count - 1, rank))];
	}

	/** p50/p95/p99 in milliseconds, for log lines. */
	public synchronized String summary() {
		return String.format(Locale.ROOT, "p50=%.2fms p95=%.2fms p99=%.2fms n=%d",
				percentile(50) / 1_000_000.0, percentile(95) / 1_000_000.0,
				percentile(99) / 1_000_000.0, count);
	}

	public synchronized void reset() {
		index = 0;
		count = 0;
	}
}
