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
	private int workerThreads = 2;
	private int fadeDurationMs = 180;
	private boolean labelsEnabled = true;
	private boolean buildings3dEnabled = true;
	private boolean gpuRendering;
	private boolean hillshadeEnabled;
	private ElevationProvider elevationProvider;
	private float density = 1f;
	private boolean nightMode;
	private boolean transliterate = true;
	private LocaleProvider localeProvider;
	private net.osmand.render.RenderingRulesStorage renderingRules;

	public boolean isTransliterate() {
		return transliterate;
	}

	public EngineConfig setTransliterate(boolean transliterate) {
		this.transliterate = transliterate;
		return this;
	}

	public LocaleProvider getLocaleProvider() {
		return localeProvider;
	}

	public EngineConfig setLocaleProvider(LocaleProvider localeProvider) {
		this.localeProvider = localeProvider;
		return this;
	}
	private java.io.File diskCacheDir;

	public float getDensity() {
		return density;
	}

	public boolean isNightMode() {
		return nightMode;
	}

	public EngineConfig setNightMode(boolean nightMode) {
		this.nightMode = nightMode;
		return this;
	}

	public EngineConfig setDensity(float density) {
		this.density = Math.max(0.5f, density);
		return this;
	}

	public net.osmand.render.RenderingRulesStorage getRenderingRules() {
		return renderingRules;
	}

	public EngineConfig setRenderingRules(net.osmand.render.RenderingRulesStorage renderingRules) {
		this.renderingRules = renderingRules;
		return this;
	}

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

	public int getWorkerThreads() {
		return workerThreads;
	}

	public EngineConfig setWorkerThreads(int workerThreads) {
		this.workerThreads = Math.max(1, workerThreads);
		return this;
	}

	public int getFadeDurationMs() {
		return fadeDurationMs;
	}

	public EngineConfig setFadeDurationMs(int fadeDurationMs) {
		this.fadeDurationMs = Math.max(0, fadeDurationMs);
		return this;
	}

	public boolean isLabelsEnabled() {
		return labelsEnabled;
	}

	public EngineConfig setLabelsEnabled(boolean labelsEnabled) {
		this.labelsEnabled = labelsEnabled;
		return this;
	}

	public boolean isBuildings3dEnabled() {
		return buildings3dEnabled;
	}

	public EngineConfig setBuildings3dEnabled(boolean buildings3dEnabled) {
		this.buildings3dEnabled = buildings3dEnabled;
		return this;
	}

	public boolean isGpuRendering() {
		return gpuRendering;
	}

	public EngineConfig setGpuRendering(boolean gpuRendering) {
		this.gpuRendering = gpuRendering;
		return this;
	}

	public boolean isHillshadeEnabled() {
		return hillshadeEnabled;
	}

	public EngineConfig setHillshadeEnabled(boolean hillshadeEnabled) {
		this.hillshadeEnabled = hillshadeEnabled;
		return this;
	}

	public ElevationProvider getElevationProvider() {
		return elevationProvider;
	}

	public EngineConfig setElevationProvider(ElevationProvider elevationProvider) {
		this.elevationProvider = elevationProvider;
		return this;
	}

	public long getMemoryCacheBytes() {
		return memoryCacheMb * 1024L * 1024L;
	}

	public long getDiskCacheBytes() {
		return diskCacheMb * 1024L * 1024L;
	}
}
