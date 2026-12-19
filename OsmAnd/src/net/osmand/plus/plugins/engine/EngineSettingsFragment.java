package net.osmand.plus.plugins.engine;

import androidx.preference.Preference;

import net.osmand.engine.EngineSelfTest;
import net.osmand.plus.settings.fragments.BaseSettingsFragment;
import net.osmand.plus.settings.preferences.ListPreferenceEx;
import net.osmand.plus.views.OsmandMapTileView;

/** Engine tuning. Values are read when the engine layer is (re)created. */
public class EngineSettingsFragment extends BaseSettingsFragment {

	@Override
	protected void setupPreferences() {
		setupCachePreference(EnginePlugin.PREF_MEMORY_MB);
		setupCachePreference(EnginePlugin.PREF_DISK_MB);
	}

	private void setupCachePreference(String key) {
		Integer[] values = {32, 64, 128, 256, 512};
		String[] entries = new String[values.length];
		for (int i = 0; i < values.length; i++) {
			entries[i] = values[i] + " MB";
		}
		ListPreferenceEx preference = findPreference(key);
		if (preference != null) {
			preference.setEntries(entries);
			preference.setEntryValues(values);
		}
	}

	@Override
	public boolean onPreferenceChange(Preference preference, Object newValue) {
		boolean handled = super.onPreferenceChange(preference, newValue);
		OsmandMapTileView mapView = app.getOsmandMap().getMapView();
		EngineMapLayer layer = mapView.getLayerByClass(EngineMapLayer.class);
		if (layer != null) {
			layer.reloadEngine();
		}
		return handled;
	}

	@Override
	public boolean onPreferenceClick(Preference preference) {
		if ("engine_self_test".equals(preference.getKey())) {
			runSelfTest();
			return true;
		}
		return super.onPreferenceClick(preference);
	}

	private void runSelfTest() {
		new Thread(() -> {
			String report = EngineDiagnostics.collect(app) + "\n" + EngineSelfTest.run();
			android.util.Log.i("EngineSelfTest", report);
			app.runInUIThread(() -> {
				android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
						app.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
				if (clipboard != null) {
					clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
							"Engine self-test", report));
				}
				android.widget.Toast.makeText(app,
						"Engine self-test copied to clipboard (logcat: EngineSelfTest)",
						android.widget.Toast.LENGTH_LONG).show();
			});
		}, "engine-self-test").start();
	}
}
