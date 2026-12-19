package net.osmand.engine;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.data.QuadRect;
import net.osmand.data.RotatedTileBox;
import net.osmand.engine.cache.BitmapLruCache;
import net.osmand.engine.cache.TileDiskCache;
import net.osmand.engine.data.MapDataSource;
import net.osmand.engine.render.TileRenderer;
import net.osmand.util.MapUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Independent tile engine. Owns:
 * <ul>
 *   <li>a viewport-to-tile-cover computation with parent-tile fallback,</li>
 *   <li>a single render worker with a priority queue (visible first, prefetch last,
 *       cancellable when the viewport moves),</li>
 *   <li>a byte-budgeted memory LRU and a persistent disk cache, so panning never
 *       re-renders what is already cached,</li>
 *   <li>an on-demand notification path: no timers, no continuous invalidation.</li>
 * </ul>
 * Draw calls only touch the memory cache; all expensive work happens off the UI thread.
 */
public class MapEngine {

	private static final String TAG = "MapEngine";
	private static final int STYLE_VERSION = 1;
	private static final int BACKGROUND = 0xFFF2EFE9;

	public interface Listener {
		void onTilesUpdated();
	}

	private final EngineConfig config;
	private final MapDataSource dataSource;
	private final TileRenderer renderer;
	private final BitmapLruCache memoryCache;
	private final TileDiskCache diskCache;
	private final Listener listener;
	private final EngineStats stats = new EngineStats();
	private final Handler mainHandler = new Handler(Looper.getMainLooper());
	private final AtomicBoolean notificationScheduled = new AtomicBoolean();

	private final Object lock = new Object();
	private final TreeSet<TileRequest> queue = new TreeSet<>();
	private final Set<TileKey> queued = new HashSet<>();
	private final Set<TileKey> wanted = new HashSet<>();
	private final Set<TileKey> visibleKeys = new HashSet<>();

	private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final Paint backgroundPaint = new Paint();
	private final RectF tileRect = new RectF();

	private Thread worker;
	private volatile boolean stopped;
	private long viewportSignature = Long.MIN_VALUE;

	public MapEngine(EngineConfig config, MapDataSource dataSource, TileRenderer renderer, Listener listener) {
		this.config = config;
		this.dataSource = dataSource;
		this.renderer = renderer;
		this.listener = listener;
		this.memoryCache = new BitmapLruCache(config.getMemoryCacheBytes());
		this.diskCache = config.isDiskCacheEnabled() && config.getDiskCacheDir() != null
				? new TileDiskCache(config.getDiskCacheDir(), config.getDiskCacheBytes()) : null;
		this.backgroundPaint.setColor(BACKGROUND);
	}

	public void start() {
		worker = new Thread(this::workerLoop, "engine-tile-worker");
		worker.setDaemon(true);
		worker.setPriority(Thread.NORM_PRIORITY - 1);
		worker.start();
	}

	public EngineStats getStats() {
		return stats;
	}

	public BitmapLruCache getMemoryCache() {
		return memoryCache;
	}

	public void draw(Canvas canvas, RotatedTileBox tileBox) {
		int width = tileBox.getPixWidth();
		int height = tileBox.getPixHeight();
		if (width <= 0 || height <= 0) {
			return;
		}
		canvas.drawRect(0, 0, width, height, backgroundPaint);

		int zoom = Math.max(EngineConfig.MIN_TILE_ZOOM,
				Math.min(config.getMaxTileZoom(), (int) Math.round(tileBox.getZoom())));
		QuadRect bounds = tileBox.getLatLonBounds();

		int minX = 0;
		int maxX = 0;
		int minY = 0;
		int maxY = 0;
		while (true) {
			minX = (int) Math.floor(MapUtils.getTileNumberX(zoom, bounds.left));
			maxX = (int) Math.floor(MapUtils.getTileNumberX(zoom, bounds.right));
			minY = (int) Math.floor(MapUtils.getTileNumberY(zoom, bounds.top));
			maxY = (int) Math.floor(MapUtils.getTileNumberY(zoom, bounds.bottom));
			long count = (long) (maxX - minX + 1) * (maxY - minY + 1);
			if (count <= config.getMaxTileCount() || zoom <= EngineConfig.MIN_TILE_ZOOM) {
				break;
			}
			zoom--;
		}

		int n = 1 << zoom;
		minX = Math.max(0, minX);
		maxX = Math.min(n - 1, maxX);
		minY = Math.max(0, minY);
		maxY = Math.min(n - 1, maxY);
		if (maxX < minX || maxY < minY) {
			return;
		}

		double centerTileX = MapUtils.getTileNumberX(zoom, tileBox.getCenterLatLon().getLongitude());
		double centerTileY = MapUtils.getTileNumberY(zoom, tileBox.getCenterLatLon().getLatitude());

		List<TileKey> visible = new ArrayList<>();
		for (int y = minY; y <= maxY; y++) {
			for (int x = minX; x <= maxX; x++) {
				visible.add(new TileKey(zoom, x, y, STYLE_VERSION));
			}
		}
		Collections.sort(visible, (a, b) -> Double.compare(distance(a, centerTileX, centerTileY),
				distance(b, centerTileX, centerTileY)));

		List<TileKey> prefetch = new ArrayList<>();
		if (config.isPrefetchEnabled()) {
			for (int y = Math.max(0, minY - 1); y <= Math.min(n - 1, maxY + 1); y++) {
				for (int x = Math.max(0, minX - 1); x <= Math.min(n - 1, maxX + 1); x++) {
					if (x < minX || x > maxX || y < minY || y > maxY) {
						prefetch.add(new TileKey(zoom, x, y, STYLE_VERSION));
					}
				}
			}
		}

		long signature = ((long) zoom << 40) ^ ((long) minX << 30) ^ ((long) maxX << 20)
				^ ((long) minY << 10) ^ maxY;
		if (signature != viewportSignature) {
			viewportSignature = signature;
			setWanted(visible, prefetch, centerTileX, centerTileY);
		}

		for (TileKey key : visible) {
			TileBitmap tile = memoryCache.get(key);
			if (tile == null) {
				TileKey parentKey = key.parent();
				tile = parentKey == null ? null : memoryCache.get(parentKey);
			}
			if (tile != null) {
				drawTile(canvas, tileBox, tile);
			}
		}
	}

	private void drawTile(Canvas canvas, RotatedTileBox tileBox, TileBitmap tile) {
		int z = tile.key.zoom;
		float left = tileBox.getPixXFromLonNoRot(MapUtils.getLongitudeFromTile(z, tile.key.x));
		float right = tileBox.getPixXFromLonNoRot(MapUtils.getLongitudeFromTile(z, tile.key.x + 1));
		float top = tileBox.getPixYFromLatNoRot(MapUtils.getLatitudeFromTile(z, tile.key.y));
		float bottom = tileBox.getPixYFromLatNoRot(MapUtils.getLatitudeFromTile(z, tile.key.y + 1));
		tileRect.set(left, top, right, bottom);
		canvas.drawBitmap(tile.bitmap, null, tileRect, bitmapPaint);
	}

	private double distance(TileKey key, double centerX, double centerY) {
		double dx = key.x + 0.5 - centerX;
		double dy = key.y + 0.5 - centerY;
		return dx * dx + dy * dy;
	}

	private void setWanted(List<TileKey> visible, List<TileKey> prefetch, double centerX, double centerY) {
		synchronized (lock) {
			if (stopped) {
				return;
			}
			Set<TileKey> next = new HashSet<>(visible.size() + prefetch.size());
			next.addAll(visible);
			next.addAll(prefetch);
			if (next.equals(wanted)) {
				return;
			}
			wanted.clear();
			wanted.addAll(next);
			visibleKeys.clear();
			visibleKeys.addAll(visible);

			Iterator<TileRequest> iterator = queue.iterator();
			while (iterator.hasNext()) {
				TileRequest request = iterator.next();
				if (!wanted.contains(request.key)) {
					iterator.remove();
					queued.remove(request.key);
					stats.recordCancelled();
				}
			}
			for (TileKey key : visible) {
				enqueue(key, 0, centerX, centerY);
			}
			for (TileKey key : prefetch) {
				enqueue(key, 1, centerX, centerY);
			}
			lock.notifyAll();
		}
	}

	private void enqueue(TileKey key, int priority, double centerX, double centerY) {
		if (queued.contains(key) || memoryCache.contains(key)) {
			return;
		}
		queue.add(new TileRequest(key, priority, distance(key, centerX, centerY)));
		queued.add(key);
		stats.recordRequest();
	}

	private void workerLoop() {
		while (true) {
			TileRequest request;
			synchronized (lock) {
				while (!stopped && queue.isEmpty()) {
					try {
						lock.wait();
					} catch (InterruptedException e) {
						if (stopped) {
							return;
						}
					}
				}
				if (stopped) {
					return;
				}
				request = queue.pollFirst();
				if (request == null) {
					continue;
				}
				queued.remove(request.key);
				if (!wanted.contains(request.key)) {
					stats.recordCancelled();
					continue;
				}
			}
			try {
				renderTile(request.key);
			} catch (Throwable t) {
				Log.e(TAG, "Render failed for " + request.key, t);
			}
		}
	}

	private void renderTile(TileKey key) {
		if (memoryCache.contains(key)) {
			stats.recordMemoryHit();
			return;
		}
		Bitmap bitmap = diskCache != null ? diskCache.get(key) : null;
		boolean fromDisk = bitmap != null;
		if (fromDisk) {
			stats.recordDiskHit();
		} else {
			QuadRect bounds = tileBounds(key);
			List<BinaryMapDataObject> objects = dataSource.search(bounds, key.zoom);
			long start = SystemClock.elapsedRealtime();
			bitmap = renderer.render(key, bounds, objects);
			stats.recordRender(SystemClock.elapsedRealtime() - start);
		}
		if (bitmap == null) {
			return;
		}
		memoryCache.put(new TileBitmap(key, bitmap));
		if (diskCache != null && !fromDisk) {
			diskCache.put(key, bitmap);
		}
		boolean notify;
		synchronized (lock) {
			notify = visibleKeys.contains(key);
		}
		if (notify) {
			notifyTilesUpdated();
		}
	}

	private void notifyTilesUpdated() {
		if (notificationScheduled.compareAndSet(false, true)) {
			mainHandler.post(() -> {
				notificationScheduled.set(false);
				listener.onTilesUpdated();
			});
		}
	}

	private QuadRect tileBounds(TileKey key) {
		return new QuadRect(
				MapUtils.getLongitudeFromTile(key.zoom, key.x),
				MapUtils.getLatitudeFromTile(key.zoom, key.y),
				MapUtils.getLongitudeFromTile(key.zoom, key.x + 1),
				MapUtils.getLatitudeFromTile(key.zoom, key.y + 1));
	}

	public void close() {
		stopped = true;
		synchronized (lock) {
			lock.notifyAll();
		}
		if (worker != null) {
			try {
				worker.join(1500);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			worker = null;
		}
		dataSource.close();
		if (diskCache != null) {
			diskCache.close();
		}
		memoryCache.clear();
	}

	private static final class TileRequest implements Comparable<TileRequest> {
		final TileKey key;
		final int priority;
		final double distance;

		TileRequest(TileKey key, int priority, double distance) {
			this.key = key;
			this.priority = priority;
			this.distance = distance;
		}

		@Override
		public int compareTo(TileRequest other) {
			int byPriority = Integer.compare(priority, other.priority);
			if (byPriority != 0) {
				return byPriority;
			}
			int byDistance = Double.compare(distance, other.distance);
			if (byDistance != 0) {
				return byDistance;
			}
			int byZoom = Integer.compare(key.zoom, other.key.zoom);
			if (byZoom != 0) {
				return byZoom;
			}
			int byX = Integer.compare(key.x, other.key.x);
			return byX != 0 ? byX : Integer.compare(key.y, other.key.y);
		}
	}
}
