package net.osmand.engine;

import android.graphics.Bitmap;

/** A rendered tile plus its cache bookkeeping. */
public final class TileBitmap {

	public final TileKey key;
	public final Bitmap bitmap;
	public final long bytes;
	public final java.util.List<net.osmand.engine.render.Label> labels;

	private volatile long lastUsed;

	private final long createdNanos = System.nanoTime();

	public TileBitmap(TileKey key, Bitmap bitmap) {
		this(key, bitmap, java.util.Collections.emptyList());
	}

	public TileBitmap(TileKey key, Bitmap bitmap,
	                  java.util.List<net.osmand.engine.render.Label> labels) {
		this.key = key;
		this.bitmap = bitmap;
		this.labels = labels != null ? labels : java.util.Collections.emptyList();
		this.bytes = bitmap.getByteCount();
		touch();
	}

	/** 0..255 fade-in alpha; fully opaque once the fade window has passed. */
	public int alpha(long nowNanos, long fadeNanos) {
		if (fadeNanos <= 0) {
			return 255;
		}
		long age = nowNanos - createdNanos;
		if (age >= fadeNanos) {
			return 255;
		}
		return (int) Math.max(0, Math.min(255, age * 255 / fadeNanos));
	}

	public void touch() {
		lastUsed = System.nanoTime();
	}

	public long lastUsed() {
		return lastUsed;
	}
}
