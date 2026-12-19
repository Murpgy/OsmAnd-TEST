package net.osmand.plus.plugins.engine;

import android.content.Context;
import android.graphics.Canvas;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import net.osmand.IndexConstants;
import net.osmand.data.LatLon;
import net.osmand.data.RotatedTileBox;
import net.osmand.engine.AdaptiveFrameRateController;
import net.osmand.engine.EngineConfig;
import net.osmand.engine.MapEngine;
import net.osmand.engine.VsyncFrameScheduler;
import net.osmand.engine.data.ObfMapDataSource;
import net.osmand.engine.render.GlMapView;
import net.osmand.engine.render.GlTileRenderer;
import net.osmand.engine.render.SimpleCanvasRenderer;
import net.osmand.engine.render.TileRenderer;
import net.osmand.plus.OsmandApplication;
import net.osmand.plus.R;
import net.osmand.plus.activities.MapActivity;
import net.osmand.plus.plugins.PluginsHelper;
import net.osmand.plus.render.RenderingIcons;
import net.osmand.plus.views.OsmandMapTileView;
import net.osmand.plus.views.layers.base.OsmandMapLayer;
import net.osmand.util.MapUtils;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Bridges the independent engine into OsmAnd's layer stack. Everything engine-specific
 * stays behind {@link MapEngine}; this class only feeds it the viewport and map files.
 */
public class EngineMapLayer extends OsmandMapLayer {

	private static final String TAG = "EngineMapLayer";

	private MapEngine engine;
	private AdaptiveFrameRateController frameRate;
	private VsyncFrameScheduler vsync;
	private LatLon lastCenter;
	private double lastZoom;
	private float lastRotate;
	private boolean forceNextFrame;
	private boolean fadingNow;
	private long fadeStartedNanos;
	private GlMapView glView;
	private final List<GlMapView.DrawTile> glTiles = new ArrayList<>();
	private final net.osmand.engine.FrameMetrics drawMetrics = new net.osmand.engine.FrameMetrics(240);
	private View hiddenStockView;
	private View inputOverlay;
	private long lastStatsLog;

	public EngineMapLayer(@NonNull Context context) {
		super(context);
		vsync = new VsyncFrameScheduler(this::onVsyncFrame);
	}

	@Override
	public void initLayer(@NonNull OsmandMapTileView view) {
		super.initLayer(view);
		OsmandApplication app = getApplication();
		EnginePlugin plugin = PluginsHelper.getPlugin(EnginePlugin.class);
		boolean smallMemory = !android.os.Process.is64Bit()
				|| Runtime.getRuntime().maxMemory() < 256L * 1024 * 1024;

		EngineConfig config = new EngineConfig()
				.setMemoryCacheMb(smallMemory ? 32 : (plugin != null ? plugin.getMemoryCacheMb().get() : 64))
				.setDiskCacheMb(smallMemory ? 128 : (plugin != null ? plugin.getDiskCacheMb().get() : 256))
				.setWorkerThreads(smallMemory ? 1 : 2)
				.setPrefetchEnabled(plugin != null && plugin.getPrefetch().get())
				.setLabelsEnabled(plugin == null || plugin.getLabels().get())
				.setBuildings3dEnabled(plugin == null || plugin.getBuildings3d().get())
				.setGpuRendering(plugin != null && plugin.getGpuRenderer().get())
				.setHillshadeEnabled(plugin != null && plugin.getHillshade().get())
				.setDensity(view.getDensity())
				.setLocaleProvider(zoom -> net.osmand.plus.render.MapRenderRepositories.getMapPreferredLocale(app, zoom))
				.setNightMode(app.getDaynightHelper().isNightMode(app.getSettings().getApplicationMode(),
						net.osmand.plus.settings.enums.ThemeUsageContext.MAP, true))
				.setRenderingRules(app.getRendererRegistry().getCurrentSelectedRenderer())
				.setDiskCacheDir(new File(app.getCacheDir(), "engine-tiles"));
		if (config.isHillshadeEnabled()) {
			config.setElevationProvider(
					new net.osmand.engine.HgtElevationProvider(app.getAppPath(IndexConstants.SRTM_INDEX_DIR)));
		}

		List<File> mapFiles = collectMapFiles(app);
		frameRate = AdaptiveFrameRateController.forDisplay(60);
		lastCenter = null;
		try {
			ObfMapDataSource dataSource = new ObfMapDataSource(mapFiles, config.getWorkerThreads());
			TileRenderer renderer;
			if (config.isGpuRendering()) {
				renderer = new GlTileRenderer();
			} else {
				SimpleCanvasRenderer canvasRenderer = new SimpleCanvasRenderer(config);
				canvasRenderer.setIconProvider(resId -> RenderingIcons.getIcon(app, resId, true));
				renderer = canvasRenderer;
			}
			engine = new MapEngine(config, dataSource, renderer, () -> {
				// Content changed: allow exactly one frame even when the camera is idle.
				forceNextFrame = true;
				long nowMs = android.os.SystemClock.elapsedRealtime();
				if (nowMs - lastStatsLog > 5000 && engine != null) {
					lastStatsLog = nowMs;
					Log.i(TAG, engine.getStats() + ", tiles v/d/m=" + engine.getLastVisibleTiles()
							+ "/" + engine.getLastDrawnTiles() + "/" + engine.getLastMissingTiles()
							+ ", cache=" + engine.getMemoryCache().size()
							+ " tiles/" + (engine.getMemoryCache().sizeBytes() / 1024 / 1024)
							+ " MB, draw " + drawMetrics.summary()
							+ ", glWindow=" + (glView != null)
							+ ", ownCamera=" + (inputOverlay != null));
				}
				view.refreshMap();
			});
			engine.start();
			Log.i(TAG, "Engine started with " + dataSource.getReaderSetCount() + " reader sets");
		} catch (IOException e) {
			Log.e(TAG, "Engine failed to open map files", e);
		}
	}

	public static List<File> collectMapFiles(@NonNull OsmandApplication app) {
		List<File> result = new ArrayList<>();
		collect(app.getAppPath(IndexConstants.MAPS_PATH), result);
		return result;
	}

	private static void collect(@NonNull File dir, @NonNull List<File> out) {
		File[] children = dir.listFiles();
		if (children == null) {
			return;
		}
		for (File child : children) {
			if (child.isDirectory()) {
				collect(child, out);
			} else if (child.getName().endsWith(IndexConstants.BINARY_MAP_INDEX_EXT)) {
				out.add(child);
			}
		}
	}

	@Override
	public void onDraw(Canvas canvas, RotatedTileBox tileBox, DrawSettings settings) {
		net.osmand.plus.views.layers.MapTileLayer rasterLayer =
				getApplication().getOsmandMap().getMapLayers().getMapTileLayer();
		if (rasterLayer != null && rasterLayer.isVisible()) {
			// Raster map sources keep the stock layer; the engine only owns vector rendering.
			return;
		}
		long now = System.nanoTime();
		LatLon center = tileBox.getCenterLatLon();
		if (frameRate != null && lastCenter != null) {
			double dx = tileBox.getPixXFromLatLon(lastCenter.getLatitude(), lastCenter.getLongitude())
					- tileBox.getCenterPixelX();
			double dy = tileBox.getPixYFromLatLon(lastCenter.getLatitude(), lastCenter.getLongitude())
					- tileBox.getCenterPixelY();
			frameRate.onMotion(Math.hypot(dx, dy), tileBox.getZoom() - lastZoom,
					MapUtils.unifyRotationDiff(tileBox.getRotate(), lastRotate));
		}
		lastCenter = center;
		lastZoom = tileBox.getZoom();
		lastRotate = tileBox.getRotate();

		boolean force = forceNextFrame;
		forceNextFrame = false;
		if (!force && frameRate != null && !frameRate.shouldRenderFrame(now)) {
			return;
		}
		MapEngine current = engine;
		if (current != null) {
			long drawStart = System.nanoTime();
			GlMapView gl = glView;
			if (gl != null) {
				glTiles.clear();
				fadingNow = current.draw(canvas, tileBox,
						(key, bitmap, corners, alpha) ->
								glTiles.add(new GlMapView.DrawTile(key, bitmap, corners, alpha)));
				OsmandApplication app = getApplication();
				gl.submit(tileBox.getPixWidth(), tileBox.getPixHeight(),
						app.getDaynightHelper().isNightMode(app.getSettings().getApplicationMode(),
								net.osmand.plus.settings.enums.ThemeUsageContext.MAP, true),
						glTiles);
			} else {
				fadingNow = current.draw(canvas, tileBox);
			}
			drawMetrics.record(System.nanoTime() - drawStart);
			if (fadingNow && !vsync.isRunning()) {
				fadeStartedNanos = now;
				vsync.start();
			}
		}
	}

	private void onVsyncFrame(long frameTimeNanos) {
		if (view == null) {
			vsync.stop();
			return;
		}
		forceNextFrame = true;
		view.refreshMap();
		if (fadingNow && frameTimeNanos - fadeStartedNanos < 600_000_000L) {
			vsync.requestFrame();
		} else {
			vsync.stop();
		}
	}

	@Override
	public boolean drawInScreenPixels() {
		return false;
	}

	@Override
	public void destroyLayer() {
		detachGlView();
		MapEngine current = engine;
		engine = null;
		if (current != null) {
			current.close();
		}
		super.destroyLayer();
	}

	/**
	 * Inserts the GL window renderer above the stock map surface and below the canvas
	 * overlay. Input is forwarded to OsmAnd's map view, so camera ownership stays with
	 * the existing interaction loop while drawing happens on the GPU.
	 */
	public void attachGlView(@NonNull MapActivity activity) {
		if (glView != null || !getApplication().useOpenGlRenderer()) {
			return;
		}
		View mapSurface = activity.findViewById(R.id.MapView);
		if (mapSurface == null || !(mapSurface.getParent() instanceof ViewGroup)) {
			return;
		}
		ViewGroup parent = (ViewGroup) mapSurface.getParent();
		GlMapView gl = new GlMapView(activity);
		gl.setOnTouchListener((v, event) -> view != null && view.onTouchEvent(event));
		int index = Math.min(1, parent.getChildCount());
		parent.addView(gl, index, new ViewGroup.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
		glView = gl;
		View stock = activity.findViewById(R.id.atlasMapRendererView);
		if (stock != null && stock.getVisibility() == View.VISIBLE) {
			stock.setVisibility(View.GONE);
			hiddenStockView = stock;
		}
		EnginePlugin enginePlugin = PluginsHelper.getPlugin(EnginePlugin.class);
		View overlay = activity.findViewById(R.id.MapLayersView);
		if (overlay != null && enginePlugin != null && enginePlugin.getOwnCamera().get()) {
			overlay.setOnTouchListener(new EngineGestureHandler(view));
			inputOverlay = overlay;
		}
	}

	public void detachGlView() {
		if (inputOverlay != null) {
			inputOverlay.setOnTouchListener(null);
			inputOverlay = null;
		}
		GlMapView gl = glView;
		glView = null;
		if (gl != null && gl.getParent() instanceof ViewGroup) {
			((ViewGroup) gl.getParent()).removeView(gl);
		}
		View stock = hiddenStockView;
		hiddenStockView = null;
		if (stock != null) {
			stock.setVisibility(View.VISIBLE);
		}
	}

	public void reloadEngine() {
		MapEngine current = engine;
		engine = null;
		if (current != null) {
			current.close();
		}
		if (view != null) {
			initLayer(view);
		}
	}

	public MapEngine getEngine() {
		return engine;
	}

	public boolean isGlWindowActive() {
		return glView != null;
	}

	public boolean isOwnCameraActive() {
		return inputOverlay != null;
	}
}
