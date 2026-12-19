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
import net.osmand.engine.render.TileGeometry;
import net.osmand.engine.render.TileRenderResult;
import net.osmand.engine.render.TileRenderer;
import net.osmand.engine.render.ViewportLabelLayer;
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
 *   <li>a viewport-to-tile-cover computation with multi-level ancestor fallback,</li>
 *   <li>a pool of render workers with a priority queue (visible first, prefetch last,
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

	/** Optional GPU/window sink: receives ready tiles instead of the canvas. */
	public interface TileSink {
		void onTile(TileKey key, Bitmap bitmap, float[] corners, int alpha);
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
	private final ViewportLabelLayer labelLayer = new ViewportLabelLayer();

	private final List<Thread> workers = new ArrayList<>();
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
		this.backgroundPaint.setColor(config.isNightMode() ? 0xFF1A1A1A : BACKGROUND);
	}

	public void start() {
		int count = config.getWorkerThreads();
		for (int i = 0; i < count; i++) {
			Thread worker = new Thread(this::workerLoop, "engine-tile-worker-" + i);
			worker.setDaemon(true);
			worker.setPriority(Thread.NORM_PRIORITY - 1);
			worker.start();
			workers.add(worker);
		}
	}

	public EngineStats getStats() {
		return stats;
	}

	public BitmapLruCache getMemoryCache() {
		return memoryCache;
	}

	public boolean draw(Canvas canvas, RotatedTileBox tileBox) {
		return draw(canvas, tileBox, null);
	}

	public boolean draw(Canvas canvas, RotatedTileBox tileBox, TileSink sink) {
		int width = tileBox.getPixWidth();
		int height = tileBox.getPixHeight();
		if (width <= 0 || height <= 0) {
			return false;
		}
		if (sink == null) {
			canvas.drawRect(0, 0, width, height, backgroundPaint);
		}

		QuadRect bounds = tileBox.getLatLonBounds();
		ViewportTileCover cover = ViewportTileCover.compute(bounds,
				(int) Math.round(tileBox.getZoom()), config.getMaxTileZoom(), STYLE_VERSION,
				config.getMaxTileCount(), tileBox.getCenterLatLon(), config.isPrefetchEnabled());
		if (cover.visible.isEmpty()) {
			return false;
		}

		double centerTileX = MapUtils.getTileNumberX(cover.zoom, tileBox.getCenterLatLon().getLongitude());
		double centerTileY = MapUtils.getTileNumberY(cover.zoom, tileBox.getCenterLatLon().getLatitude());

		long signature = cover.signature();
		if (signature != viewportSignature) {
			viewportSignature = signature;
			setWanted(cover.visible, cover.prefetch, centerTileX, centerTileY);
		}

		Set<TileKey> drawnAncestors = new HashSet<>();
		boolean missing = false;
		int drawn = 0;
		int missingCount = 0;
		boolean fading = false;
		long now = System.nanoTime();
		long fadeNanos = config.getFadeDurationMs() * 1_000_000L;
		float zoomFraction = tileBox.getZoom() - cover.zoom;
		int zoomAlpha = zoomFraction > 0.01f && zoomFraction < 0.99f
				? Math.max(40, Math.min(255, (int) (255 * zoomFraction))) : 255;
		for (TileKey key : cover.visible) {
			TileBitmap tile = memoryCache.get(key);
			if (tile != null) {
				int alpha = tile.alpha(now, fadeNanos);
				if (alpha < 255) {
					fading = true;
				}
				int effective = alpha * zoomAlpha / 255;
				if (effective < 255) {
					TileBitmap ancestor = findAncestor(key, 3);
					if (ancestor != null && drawnAncestors.add(ancestor.key)) {
						drawTile(canvas, tileBox, ancestor, 255, sink);
					}
				}
				drawTile(canvas, tileBox, tile, effective, sink);
				drawn++;
				continue;
			}
			missing = true;
			missingCount++;
			TileBitmap ancestor = findAncestor(key, 3);
			if (ancestor != null && drawnAncestors.add(ancestor.key)) {
				drawTile(canvas, tileBox, ancestor, 255, sink);
			}
		}
		if (missing) {
			ensureRequested(cover.visible, centerTileX, centerTileY);
		}
		lastVisibleTiles = cover.visible.size();
		lastDrawnTiles = drawn;
		lastMissingTiles = missingCount;
		if (config.isLabelsEnabled()) {
			labelLayer.draw(canvas, tileBox, cover.visible, memoryCache, config.isNightMode());
		}
		return fading;
	}

	private TileBitmap findAncestor(TileKey key, int maxLevels) {
		TileKey ancestor = key.parent();
		for (int level = 0; ancestor != null && level < maxLevels; level++) {
			TileBitmap tile = memoryCache.get(ancestor);
			if (tile != null) {
				return tile;
			}
			ancestor = ancestor.parent();
		}
		return null;
	}

	/** Re-queues visible tiles that were evicted (or never rendered) while the cover stayed unchanged. */
	private void ensureRequested(List<TileKey> visible, double centerX, double centerY) {
		synchronized (lock) {
			if (stopped) {
				return;
			}
			boolean any = false;
			for (TileKey key : visible) {
				if (!queued.contains(key) && !memoryCache.contains(key)) {
					wanted.add(key);
					queue.add(new TileRequest(key, 0, distance(key, centerX, centerY)));
					queued.add(key);
					stats.recordRequest();
					any = true;
				}
			}
			if (any) {
				lock.notifyAll();
			}
		}
	}

	private void drawTile(Canvas canvas, RotatedTileBox tileBox, TileBitmap tile, int alpha, TileSink sink) {
		if (sink != null) {
			sink.onTile(tile.key, tile.bitmap, screenCorners(tileBox, tile.key), alpha);
			return;
		}
		TileGeometry.tileRect(tileRect, tileBox, tile.key);
		bitmapPaint.setAlpha(alpha);
		canvas.drawBitmap(tile.bitmap, null, tileRect, bitmapPaint);
	}

	private float[] screenCorners(RotatedTileBox tileBox, TileKey key) {
		float x0 = tileBox.getPixXFromTile(key.x, key.y, key.zoom);
		float y0 = tileBox.getPixYFromTile(key.x, key.y, key.zoom);
		float x1 = tileBox.getPixXFromTile(key.x + 1, key.y + 1, key.zoom);
		float y1 = tileBox.getPixYFromTile(key.x + 1, key.y + 1, key.zoom);
		return new float[] {x0, y0, x1, y0, x1, y1, x0, y1};
	}

	private double distance(TileKey key, double centerX, double centerY) {
		double dx = key.x + 0.5 - centerX;
		double dy = key.y + 0.5 - centerY;
		return dx * dx + dy * dy;
	}

	private volatile int lastVisibleTiles;
	private volatile int lastDrawnTiles;
	private volatile int lastMissingTiles;

	public int getLastVisibleTiles() {
		return lastVisibleTiles;
	}

	public int getLastDrawnTiles() {
		return lastDrawnTiles;
	}

	public int getLastMissingTiles() {
		return lastMissingTiles;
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
		TileRenderResult result = null;
		if (fromDisk) {
			stats.recordDiskHit();
		} else {
			QuadRect bounds = tileBounds(key);
			List<BinaryMapDataObject> objects = dataSource.search(bounds, key.zoom);
			long start = SystemClock.elapsedRealtime();
			synchronized (renderer) {
				result = renderer.render(key, bounds, objects);
			}
			stats.recordRender(SystemClock.elapsedRealtime() - start);
			if (result != null) {
				bitmap = result.bitmap;
			}
		}
		if (bitmap == null) {
			return;
		}
		memoryCache.put(new TileBitmap(key, bitmap,
				result != null ? result.labels : Collections.emptyList()));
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
		for (Thread worker : workers) {
			try {
				worker.join(1500);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		workers.clear();
		dataSource.close();
		renderer.close();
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
