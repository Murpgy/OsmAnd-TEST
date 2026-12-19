package net.osmand.engine;

/**
 * Tuning knobs for the independent map engine. Immutable values are read once when an
 * engine instance starts; a settings change recreates the engine.
 */
public class EngineConfig {

	public static final int MIN_TILE_ZOOM = 3;
	public static final int DEFAULT_TILE_ZOOM = 17;
	public static final int TILE_SIZE = 256;

	private int memoryCacheMb = 64;
	private int diskCacheMb = 256;
	private boolean diskCacheEnabled = true;
	private boolean prefetchEnabled = true;
	private int maxTileZoom = DEFAULT_TILE_ZOOM;
	private int maxTileCount = 400;
	private java.io.File diskCacheDir;

	public java.io.File getDiskCacheDir() {
		return diskCacheDir;
	}

	public EngineConfig setDiskCacheDir(java.io.File diskCacheDir) {
		this.diskCacheDir = diskCacheDir;
		return this;
	}

	public int getMemoryCacheMb() {
		return memoryCacheMb;
	}

	public EngineConfig setMemoryCacheMb(int memoryCacheMb) {
		this.memoryCacheMb = memoryCacheMb;
		return this;
	}

	public int getDiskCacheMb() {
		return diskCacheMb;
	}

	public EngineConfig setDiskCacheMb(int diskCacheMb) {
		this.diskCacheMb = diskCacheMb;
		return this;
	}

	public boolean isDiskCacheEnabled() {
		return diskCacheEnabled;
	}

	public EngineConfig setDiskCacheEnabled(boolean diskCacheEnabled) {
		this.diskCacheEnabled = diskCacheEnabled;
		return this;
	}

	public boolean isPrefetchEnabled() {
		return prefetchEnabled;
	}

	public EngineConfig setPrefetchEnabled(boolean prefetchEnabled) {
		this.prefetchEnabled = prefetchEnabled;
		return this;
	}

	public int getMaxTileZoom() {
		return maxTileZoom;
	}

	public EngineConfig setMaxTileZoom(int maxTileZoom) {
		this.maxTileZoom = maxTileZoom;
		return this;
	}

	public int getMaxTileCount() {
		return maxTileCount;
	}

	public long getMemoryCacheBytes() {
		return memoryCacheMb * 1024L * 1024L;
	}

	public long getDiskCacheBytes() {
		return diskCacheMb * 1024L * 1024L;
	}
}
