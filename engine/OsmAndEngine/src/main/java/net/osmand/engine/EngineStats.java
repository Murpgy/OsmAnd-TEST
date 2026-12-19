package net.osmand.engine;

import java.util.concurrent.atomic.AtomicLong;

/** Lightweight counters for debugging and for the eventual benchmark harness. */
public class EngineStats {

	private final AtomicLong requested = new AtomicLong();
	private final AtomicLong rendered = new AtomicLong();
	private final AtomicLong memoryHits = new AtomicLong();
	private final AtomicLong diskHits = new AtomicLong();
	private final AtomicLong renderMs = new AtomicLong();
	private final AtomicLong cancelled = new AtomicLong();

	public void recordRequest() {
		requested.incrementAndGet();
	}

	public void recordRender(long ms) {
		rendered.incrementAndGet();
		renderMs.addAndGet(ms);
	}

	public void recordMemoryHit() {
		memoryHits.incrementAndGet();
	}

	public void recordDiskHit() {
		diskHits.incrementAndGet();
	}

	public void recordCancelled() {
		cancelled.incrementAndGet();
	}

	public long getRequested() {
		return requested.get();
	}

	public long getRendered() {
		return rendered.get();
	}

	public long getMemoryHits() {
		return memoryHits.get();
	}

	public long getDiskHits() {
		return diskHits.get();
	}

	public long getAverageRenderMs() {
		long count = rendered.get();
		return count == 0 ? 0 : renderMs.get() / count;
	}

	public long getCancelled() {
		return cancelled.get();
	}

	@Override
	public String toString() {
		return "requested=" + getRequested() + ", rendered=" + getRendered()
				+ ", memHits=" + getMemoryHits() + ", diskHits=" + getDiskHits()
				+ ", cancelled=" + getCancelled() + ", avgMs=" + getAverageRenderMs();
	}
}
