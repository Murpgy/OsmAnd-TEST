package net.osmand.engine;

import net.osmand.data.LatLon;
import net.osmand.data.QuadRect;
import net.osmand.util.MapUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java viewport to tile-cover computation: which tiles are visible, which are
 * worth prefetching, and in what order (center first). Extracted from the drawing
 * code so it can be unit-tested and benchmarked on the JVM without Android.
 */
public final class ViewportTileCover {

	public final int zoom;
	public final int minX;
	public final int maxX;
	public final int minY;
	public final int maxY;
	public final List<TileKey> visible;
	public final List<TileKey> prefetch;

	private ViewportTileCover(int zoom, int minX, int maxX, int minY, int maxY,
	                          List<TileKey> visible, List<TileKey> prefetch) {
		this.zoom = zoom;
		this.minX = minX;
		this.maxX = maxX;
		this.minY = minY;
		this.maxY = maxY;
		this.visible = visible;
		this.prefetch = prefetch;
	}

	public static ViewportTileCover compute(QuadRect latLonBounds, int requestedZoom, int maxZoom,
	                                        int styleVersion, int maxTiles, LatLon center,
	                                        boolean prefetchEnabled) {
		int zoom = Math.max(EngineConfig.MIN_TILE_ZOOM, Math.min(maxZoom, requestedZoom));
		int minX;
		int maxX;
		int minY;
		int maxY;
		while (true) {
			double rawLeft = MapUtils.getTileNumberX(zoom, latLonBounds.left);
			double rawRight = MapUtils.getTileNumberX(zoom, latLonBounds.right);
			if (rawRight < rawLeft) {
				// viewport crosses the antimeridian: unwrap the right edge
				rawRight += 1 << zoom;
			}
			minX = (int) Math.floor(rawLeft);
			maxX = (int) Math.floor(rawRight);
			minY = (int) Math.floor(MapUtils.getTileNumberY(zoom, latLonBounds.top));
			maxY = (int) Math.floor(MapUtils.getTileNumberY(zoom, latLonBounds.bottom));
			long count = (long) (maxX - minX + 1) * (maxY - minY + 1);
			if (count <= maxTiles || zoom <= EngineConfig.MIN_TILE_ZOOM) {
				break;
			}
			zoom--;
		}

		int n = 1 << zoom;
		minY = Math.max(0, minY);
		maxY = Math.min(n - 1, maxY);

		List<TileKey> visible = new ArrayList<>();
		if (maxX >= minX && maxY >= minY) {
			double centerX = MapUtils.getTileNumberX(zoom, center.getLongitude());
			double centerY = MapUtils.getTileNumberY(zoom, center.getLatitude());
			for (int y = minY; y <= maxY; y++) {
				for (int x = minX; x <= maxX; x++) {
					visible.add(new TileKey(zoom, x, y, styleVersion));
				}
			}
			Collections.sort(visible, (a, b) -> Double.compare(distance(a, centerX, centerY, n),
					distance(b, centerX, centerY, n)));
		}

		List<TileKey> prefetch = new ArrayList<>();
		if (prefetchEnabled && maxX >= minX && maxY >= minY) {
			for (int y = Math.max(0, minY - 1); y <= Math.min(n - 1, maxY + 1); y++) {
				for (int x = minX - 1; x <= maxX + 1; x++) {
					if (x < minX || x > maxX || y < minY || y > maxY) {
						prefetch.add(new TileKey(zoom, x, y, styleVersion));
					}
				}
			}
		}
		return new ViewportTileCover(zoom, minX, maxX, minY, maxY, visible, prefetch);
	}

	private static double distance(TileKey key, double centerX, double centerY, int n) {
		double dx = key.x + 0.5 - centerX;
		if (dx > n / 2.0) {
			dx -= n;
		} else if (dx < -n / 2.0) {
			dx += n;
		}
		double dy = key.y + 0.5 - centerY;
		return dx * dx + dy * dy;
	}

	/** Cheap identity of the cover, used to avoid re-scheduling on every frame. */
	public long signature() {
		long hash = 1125899906842597L;
		hash = hash * 31 + zoom;
		hash = hash * 31 + minX;
		hash = hash * 31 + maxX;
		hash = hash * 31 + minY;
		hash = hash * 31 + maxY;
		return hash;
	}
}
