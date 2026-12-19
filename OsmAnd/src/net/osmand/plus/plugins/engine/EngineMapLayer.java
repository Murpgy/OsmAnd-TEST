package net.osmand.plus.plugins.engine;

import android.content.Context;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import net.osmand.IndexConstants;
import net.osmand.data.LatLon;
import net.osmand.data.RotatedTileBox;
import net.osmand.engine.AdaptiveFrameRateController;
import net.osmand.engine.EngineConfig;
import net.osmand.engine.MapEngine;
import net.osmand.engine.data.ObfMapDataSource;
import net.osmand.engine.render.SimpleCanvasRenderer;
import net.osmand.plus.OsmandApplication;
import net.osmand.plus.plugins.PluginsHelper;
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
	private static final long FADE_FRAME_MS = 16;

	private MapEngine engine;
	private AdaptiveFrameRateController frameRate;
	private LatLon lastCenter;
	private double lastZoom;
	private float lastRotate;
	private boolean forceNextFrame;
	private boolean fadeScheduled;
	private final Handler uiHandler = new Handler(Looper.getMainLooper());

	public EngineMapLayer(@NonNull Context context) {
		super(context);
	}

	@Override
	public void initLayer(@NonNull OsmandMapTileView view) {
		super.initLayer(view);
		OsmandApplication app = getApplication();
		EnginePlugin plugin = PluginsHelper.getPlugin(EnginePlugin.class);

		EngineConfig config = new EngineConfig()
				.setMemoryCacheMb(plugin != null ? plugin.getMemoryCacheMb().get() : 64)
				.setDiskCacheMb(plugin != null ? plugin.getDiskCacheMb().get() : 256)
				.setPrefetchEnabled(plugin != null && plugin.getPrefetch().get())
				.setDiskCacheDir(new File(app.getCacheDir(), "engine-tiles"));

		List<File> mapFiles = collectMapFiles(app);
		frameRate = AdaptiveFrameRateController.forDisplay(60);
		lastCenter = null;
		try {
			ObfMapDataSource dataSource = new ObfMapDataSource(mapFiles, config.getWorkerThreads());
			SimpleCanvasRenderer renderer = new SimpleCanvasRenderer(config);
			engine = new MapEngine(config, dataSource, renderer, () -> {
				// Content changed: allow exactly one frame even when the camera is idle.
				forceNextFrame = true;
				view.refreshMap();
			});
			engine.start();
			Log.i(TAG, "Engine started with " + dataSource.getReaderCount() + " map files");
		} catch (IOException e) {
			Log.e(TAG, "Engine failed to open map files", e);
		}
	}

	private static List<File> collectMapFiles(@NonNull OsmandApplication app) {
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
			boolean fading = current.draw(canvas, tileBox);
			if (fading) {
				scheduleFadeFrame();
			}
		}
	}

	private void scheduleFadeFrame() {
		if (fadeScheduled) {
			return;
		}
		fadeScheduled = true;
		uiHandler.postDelayed(() -> {
			fadeScheduled = false;
			if (view != null) {
				forceNextFrame = true;
				view.refreshMap();
			}
		}, FADE_FRAME_MS);
	}

	@Override
	public boolean drawInScreenPixels() {
		return false;
	}

	@Override
	public void destroyLayer() {
		MapEngine current = engine;
		engine = null;
		if (current != null) {
			current.close();
		}
		super.destroyLayer();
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
}
