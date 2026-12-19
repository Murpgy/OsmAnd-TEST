package net.osmand.engine;

/**
 * Identity of a rendered tile. The style version is part of the key so a style change
 * invalidates cached bitmaps instead of showing stale cartography.
 */
public final class TileKey {

	public final int zoom;
	public final int x;
	public final int y;
	public final int styleVersion;

	public TileKey(int zoom, int x, int y, int styleVersion) {
		int n = 1 << zoom;
		this.zoom = zoom;
		this.x = ((x % n) + n) % n;
		this.y = Math.max(0, Math.min(n - 1, y));
		this.styleVersion = styleVersion;
	}

	public TileKey parent() {
		return zoom > 0 ? new TileKey(zoom - 1, x >> 1, y >> 1, styleVersion) : null;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof TileKey other)) {
			return false;
		}
		return zoom == other.zoom && x == other.x && y == other.y && styleVersion == other.styleVersion;
	}

	@Override
	public int hashCode() {
		int result = zoom;
		result = 31 * result + x;
		result = 31 * result + y;
		result = 31 * result + styleVersion;
		return result;
	}

	@Override
	public String toString() {
		return "TileKey{" + zoom + "/" + x + "/" + y + ", style=" + styleVersion + '}';
	}
}
