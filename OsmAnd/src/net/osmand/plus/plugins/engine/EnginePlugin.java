package net.osmand.plus.plugins.engine;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.osmand.plus.OsmandApplication;
import net.osmand.plus.activities.MapActivity;
import net.osmand.plus.plugins.OsmandPlugin;
import net.osmand.plus.settings.backend.preferences.CommonPreference;
import net.osmand.plus.settings.fragments.SettingsScreenType;
import net.osmand.plus.views.OsmandMapTileView;
import net.osmand.plus.views.layers.MapVectorLayer;

/**
 * Hosts the independent engine. The plugin enable/disable switch is the runtime toggle
 * between the stock renderer and the engine; the preferences tune the engine.
 */
public class EnginePlugin extends OsmandPlugin {

	public static final String ID = "optimized_engine";
	public static final String PREF_MEMORY_MB = "engine_memory_cache_mb";
	public static final String PREF_DISK_MB = "engine_disk_cache_mb";
	public static final String PREF_PREFETCH = "engine_prefetch";
	public static final String PREF_BUILDINGS_3D = "engine_buildings_3d";
	public static final String PREF_LABELS = "engine_labels";
	public static final String PREF_GPU = "engine_gpu_renderer";
	public static final String PREF_GL_WINDOW = "engine_gl_window";
	public static final String PREF_OWN_CAMERA = "engine_own_camera";
	public static final String PREF_HILLSHADE = "engine_hillshade";

	private final CommonPreference<Integer> memoryCacheMb;
	private final CommonPreference<Integer> diskCacheMb;
	private final CommonPreference<Boolean> prefetch;
	private final CommonPreference<Boolean> buildings3d;
	private final CommonPreference<Boolean> labels;
	private final CommonPreference<Boolean> gpuRenderer;
	private final CommonPreference<Boolean> glWindow;
	private final CommonPreference<Boolean> ownCamera;
	private final CommonPreference<Boolean> hillshade;

	private EngineMapLayer layer;

	public EnginePlugin(@NonNull OsmandApplication app) {
		super(app);
		memoryCacheMb = settings.registerIntPreference(PREF_MEMORY_MB, 64).cache();
		diskCacheMb = settings.registerIntPreference(PREF_DISK_MB, 256).cache();
		prefetch = settings.registerBooleanPreference(PREF_PREFETCH, true).cache();
		buildings3d = settings.registerBooleanPreference(PREF_BUILDINGS_3D, true).cache();
		labels = settings.registerBooleanPreference(PREF_LABELS, true).cache();
		gpuRenderer = settings.registerBooleanPreference(PREF_GPU, false).cache();
		glWindow = settings.registerBooleanPreference(PREF_GL_WINDOW, false).cache();
		ownCamera = settings.registerBooleanPreference(PREF_OWN_CAMERA, false).cache();
		hillshade = settings.registerBooleanPreference(PREF_HILLSHADE, false).cache();
		pluginPreferences.add(memoryCacheMb);
		pluginPreferences.add(diskCacheMb);
		pluginPreferences.add(prefetch);
		pluginPreferences.add(buildings3d);
		pluginPreferences.add(labels);
		pluginPreferences.add(gpuRenderer);
		pluginPreferences.add(glWindow);
		pluginPreferences.add(ownCamera);
		pluginPreferences.add(hillshade);
	}

	@Override
	public String getId() {
		return ID;
	}

	@Override
	public String getName() {
		return "Optimized renderer";
	}

	@Override
	public CharSequence getDescription(boolean linksEnabled) {
		return "Independent tile rendering engine with its own caches and frame budget.";
	}

	@Override
	public boolean init(@NonNull OsmandApplication app, @Nullable Activity activity) {
		return true;
	}

	@Override
	public void registerLayers(@NonNull Context context, @Nullable MapActivity mapActivity) {
		ensureLayer(context);
	}

	@Override
	public void updateLayers(@NonNull Context context, @Nullable MapActivity mapActivity) {
		ensureLayer(context);
	}

	private void ensureLayer(@NonNull Context context) {
		OsmandMapTileView mapView = app.getOsmandMap().getMapView();
		if (layer == null) {
			layer = new EngineMapLayer(context);
		}
		if (!mapView.getLayers().contains(layer)) {
			mapView.addLayer(layer, 0.06f);
		}
		MapVectorLayer vectorLayer = app.getOsmandMap().getMapLayers().getMapVectorLayer();
		if (vectorLayer != null) {
			vectorLayer.setVisible(false);
		}
	}

	@Override
	public void disable(@NonNull OsmandApplication app) {
		super.disable(app);
		OsmandMapTileView mapView = app.getOsmandMap().getMapView();
		if (layer != null) {
			mapView.removeLayer(layer);
			layer = null;
		}
		MapVectorLayer vectorLayer = app.getOsmandMap().getMapLayers().getMapVectorLayer();
		if (vectorLayer != null) {
			vectorLayer.setVisible(true);
		}
		mapView.refreshMap();
	}

	@Nullable
	@Override
	public SettingsScreenType getSettingsScreenType() {
		return SettingsScreenType.ENGINE_SETTINGS;
	}

	public CommonPreference<Integer> getMemoryCacheMb() {
		return memoryCacheMb;
	}

	public CommonPreference<Integer> getDiskCacheMb() {
		return diskCacheMb;
	}

	public CommonPreference<Boolean> getPrefetch() {
		return prefetch;
	}

	public CommonPreference<Boolean> getBuildings3d() {
		return buildings3d;
	}

	public CommonPreference<Boolean> getLabels() {
		return labels;
	}

	public CommonPreference<Boolean> getGpuRenderer() {
		return gpuRenderer;
	}

	public CommonPreference<Boolean> getGlWindow() {
		return glWindow;
	}

	public CommonPreference<Boolean> getOwnCamera() {
		return ownCamera;
	}

	public CommonPreference<Boolean> getHillshade() {
		return hillshade;
	}

	@Override
	public void mapActivityCreate(@NonNull MapActivity activity) {
		EngineMapLayer layer = activity.getMapView().getLayerByClass(EngineMapLayer.class);
		if (layer != null && glWindow.get()) {
			layer.attachGlView(activity);
		}
	}

	@Override
	public void mapActivityDestroy(@NonNull MapActivity activity) {
		EngineMapLayer layer = activity.getMapView().getLayerByClass(EngineMapLayer.class);
		if (layer != null) {
			layer.detachGlView();
		}
	}
}
