package net.osmand.engine.render;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Registry of hand-made, high-quality building models (churches, landmarks) keyed by
 * OSM id. Several LODs can be registered per building; the best one that fits the
 * current zoom wins, otherwise the renderer falls back to procedural extrusion.
 *
 * Models are plain {@link BuildingMesh} buffers so the GPU backend can upload them
 * like any other building geometry - no special-case draw path.
 */
public class CustomBuildingModels {

	private final Map<Long, List<BuildingModel>> models = new HashMap<>();

	public synchronized void register(long osmId, int minZoom, BuildingMesh mesh) {
		register(osmId, minZoom, 0, mesh);
	}

	public synchronized void register(long osmId, int minZoom, float minScreenPx, BuildingMesh mesh) {
		if (mesh == null || mesh.vertexCount == 0) {
			return;
		}
		List<BuildingModel> list = models.computeIfAbsent(osmId, k -> new ArrayList<>());
		list.add(new BuildingModel(minZoom, minScreenPx, mesh));
		list.sort((a, b) -> {
			int byZoom = Integer.compare(b.minZoom, a.minZoom);
			return byZoom != 0 ? byZoom : Float.compare(b.minScreenPx, a.minScreenPx);
		});
	}

	/** Best model for zoom and on-screen size, or null when the procedural path should be used. */
	public synchronized BuildingMesh get(long osmId, int zoom, float screenPx) {
		List<BuildingModel> list = models.get(osmId);
		if (list == null) {
			return null;
		}
		for (BuildingModel model : list) {
			if (zoom >= model.minZoom && screenPx >= model.minScreenPx) {
				return model.mesh;
			}
		}
		return null;
	}

	public synchronized BuildingMesh get(long osmId, int zoom) {
		return get(osmId, zoom, Float.MAX_VALUE);
	}

	public synchronized int size() {
		return models.size();
	}

	public synchronized void clear() {
		models.clear();
	}

	public static final class BuildingModel {
		public final int minZoom;
		public final float minScreenPx;
		public final BuildingMesh mesh;

		BuildingModel(int minZoom, float minScreenPx, BuildingMesh mesh) {
			this.minZoom = minZoom;
			this.minScreenPx = minScreenPx;
			this.mesh = mesh;
		}
	}
}
