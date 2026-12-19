package net.osmand.engine;

import android.graphics.Bitmap;

/** A rendered tile plus its cache bookkeeping. */
public final class TileBitmap {

	public final TileKey key;
	public final Bitmap bitmap;
	public final long bytes;

	private volatile long lastUsed;

	public TileBitmap(TileKey key, Bitmap bitmap) {
		this.key = key;
		this.bitmap = bitmap;
		this.bytes = bitmap.getByteCount();
		touch();
	}

	public void touch() {
		lastUsed = System.nanoTime();
	}

	public long lastUsed() {
		return lastUsed;
	}
}
