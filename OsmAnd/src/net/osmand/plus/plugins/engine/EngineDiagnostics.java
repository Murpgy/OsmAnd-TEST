package net.osmand.plus.plugins.engine;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ConfigurationInfo;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Process;

import androidx.annotation.NonNull;

import net.osmand.core.android.NativeCore;
import net.osmand.data.RotatedTileBox;
import net.osmand.plus.OsmandApplication;
import net.osmand.plus.Version;
import net.osmand.plus.plugins.PluginsHelper;
import net.osmand.plus.render.NativeOsmandLibrary;
import net.osmand.plus.settings.backend.OsmandSettings;
import net.osmand.plus.views.OsmandMapTileView;
import net.osmand.plus.views.corenative.NativeCoreContext;
import net.osmand.plus.views.layers.MapTileLayer;
import net.osmand.plus.views.layers.MapVectorLayer;
import net.osmand.render.RenderingRulesStorage;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/** Environment snapshot appended to the engine self-test: build, device, renderer and native state. */
public final class EngineDiagnostics {

	private EngineDiagnostics() {
	}

	public static String collect(@NonNull OsmandApplication app) {
		StringBuilder sb = new StringBuilder("engine diagnostics\n");
		try {
			PackageInfo info = app.getPackageManager().getPackageInfo(app.getPackageName(), 0);
			sb.append("package=").append(app.getPackageName())
					.append(" version=").append(info.versionName)
					.append(" (").append(info.versionCode).append(")\n");
		} catch (Exception e) {
			sb.append("package=").append(app.getPackageName()).append(" version=?\n");
		}
		sb.append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
				.append(" sdk=").append(Build.VERSION.SDK_INT)
				.append(" abis=").append(Arrays.toString(Build.SUPPORTED_ABIS))
				.append(" 64bit=").append(Process.is64Bit()).append('\n');

		OsmandSettings settings = app.getSettings();
		RenderingRulesStorage storage = app.getRendererRegistry().getCurrentSelectedRenderer();
		sb.append("style=").append(storage != null ? storage.getName() : "null").append('\n');
		sb.append("opengl: enabled=").append(settings.isOpenGlRendererEnabled())
				.append(" choice=").append(settings.hasOpenGlRendererChoice())
				.append(" autoDisabled=").append(settings.OPENGL_RENDER_AUTO_DISABLED.get())
				.append(" failures=").append(settings.OPENGL_RENDER_FAILED.get())
				.append(" available=").append(safeOpenGl(app)).append('\n');
		sb.append("safeMode=").append(settings.SAFE_MODE.get())
				.append(" nativeRenderingFailed=").append(settings.NATIVE_RENDERING_FAILED.get())
				.append(" nativeLoaded=").append(NativeOsmandLibrary.isLoaded())
				.append(" nativeSupported=").append(NativeOsmandLibrary.isSupported()).append('\n');
		boolean coreAvailable;
		try {
			coreAvailable = NativeCore.isAvailable();
		} catch (Throwable t) {
			coreAvailable = false;
		}
		sb.append("nativeCore: available=").append(coreAvailable)
				.append(" init=").append(NativeCoreContext.isInit()).append('\n');
		// Probe the legacy library load to surface the exact dlopen error in the report
		// (NativeOsmandLibrary swallows it into logcat).
		try {
			System.loadLibrary("c++_shared");
			System.loadLibrary("osmand");
			sb.append("nativeLoadProbe=ok\n");
		} catch (Throwable t) {
			sb.append("nativeLoadProbe=").append(t.getClass().getSimpleName())
					.append(": ").append(t.getMessage()).append('\n');
		}

		ActivityManager activityManager = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
		if (activityManager != null) {
			ConfigurationInfo configuration = activityManager.getDeviceConfigurationInfo();
			sb.append("glEsVersion=").append(configuration.getGlEsVersion()).append('\n');
		}

		OsmandMapTileView mapView = app.getOsmandMap().getMapView();
		RotatedTileBox box = mapView.getCurrentRotatedTileBox();
		MapVectorLayer vectorLayer = app.getOsmandMap().getMapLayers().getMapVectorLayer();
		MapTileLayer rasterLayer = app.getOsmandMap().getMapLayers().getMapTileLayer();
		sb.append("map: zoom=").append(mapView.getZoom())
				.append(" boxZoom=").append(box.getZoom())
				.append(" rotate=").append(box.getRotate())
				.append(" density=").append(box.getMapDensity())
				.append(" vectorVisible=").append(vectorLayer != null && vectorLayer.isVisible())
				.append(" rasterVisible=").append(rasterLayer != null && rasterLayer.isVisible())
				.append('\n');

		EngineMapLayer engineLayer = mapView.getLayerByClass(EngineMapLayer.class);
		EnginePlugin enginePlugin = PluginsHelper.getPlugin(EnginePlugin.class);
		sb.append("enginePlugin: enabled=").append(enginePlugin != null)
				.append(" layer=").append(engineLayer != null)
				.append(" glWindow=").append(engineLayer != null && engineLayer.isGlWindowActive())
				.append(" ownCamera=").append(engineLayer != null && engineLayer.isOwnCameraActive())
				.append('\n');

		List<File> maps = EngineMapLayer.collectMapFiles(app);
		long mapBytes = 0;
		for (File file : maps) {
			mapBytes += file.length();
		}
		sb.append("maps: files=").append(maps.size())
				.append(" sizeMb=").append(mapBytes / (1024 * 1024)).append('\n');

		Runtime runtime = Runtime.getRuntime();
		sb.append("memory: maxHeapMb=").append(runtime.maxMemory() / (1024 * 1024))
				.append(" usedHeapMb=")
				.append((runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024));
		ActivityManager manager = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);		if (manager != null) {
			ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
			manager.getMemoryInfo(info);
			sb.append(" availRamMb=").append(info.availMem / (1024 * 1024))
					.append(" lowMemory=").append(info.lowMemory);
		}
		sb.append('\n');
		sb.append("storage: usableMb=")
				.append(app.getFilesDir().getUsableSpace() / (1024 * 1024)).append('\n');
		File tileCache = new File(app.getCacheDir(), "engine-tiles");
		long cacheBytes = 0;
		File[] cached = tileCache.listFiles();
		if (cached != null) {
			for (File file : cached) {
				cacheBytes += file.length();
			}
		}
		sb.append("engineTileCacheMb=").append(cacheBytes / (1024 * 1024)).append('\n');
		return sb.toString();
	}

	private static boolean safeOpenGl(@NonNull OsmandApplication app) {
		try {
			return Version.isOpenGlAvailable(app);
		} catch (Throwable t) {
			return false;
		}
	}
}
