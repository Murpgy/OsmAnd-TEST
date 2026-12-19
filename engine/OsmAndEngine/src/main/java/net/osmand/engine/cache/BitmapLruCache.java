package net.osmand.engine.cache;

import net.osmand.engine.TileBitmap;
import net.osmand.engine.TileKey;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Byte-budgeted LRU cache of rendered tiles. Access order is tracked by
 * {@link LinkedHashMap}; entries are evicted oldest-first until the budget fits.
 */
public class BitmapLruCache {

	private final LinkedHashMap<TileKey, TileBitmap> map;
	private final long maxBytes;
	private long bytes;

	public BitmapLruCache(long maxBytes) {
		this.maxBytes = Math.max(0, maxBytes);
		this.map = new LinkedHashMap<>(64, 0.75f, true);
	}

	public synchronized TileBitmap get(TileKey key) {
		TileBitmap tile = map.get(key);
		if (tile != null) {
			tile.touch();
		}
		return tile;
	}

	public synchronized boolean contains(TileKey key) {
		return map.containsKey(key);
	}

	public synchronized void put(TileBitmap tile) {
		TileBitmap old = map.put(tile.key, tile);
		if (old != null) {
			bytes -= old.bytes;
		}
		bytes += tile.bytes;
		evict();
	}

	private void evict() {
		Iterator<Map.Entry<TileKey, TileBitmap>> iterator = map.entrySet().iterator();
		while (bytes > maxBytes && iterator.hasNext()) {
			Map.Entry<TileKey, TileBitmap> eldest = iterator.next();
			bytes -= eldest.getValue().bytes;
			iterator.remove();
		}
	}

	public synchronized void clear() {
		map.clear();
		bytes = 0;
	}

	public synchronized long sizeBytes() {
		return bytes;
	}

	public synchronized int size() {
		return map.size();
	}

	public long maxBytes() {
		return maxBytes;
	}
}
