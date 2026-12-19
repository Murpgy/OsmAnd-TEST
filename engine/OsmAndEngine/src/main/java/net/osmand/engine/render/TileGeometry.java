package net.osmand.engine.render;

import android.graphics.RectF;

import net.osmand.data.RotatedTileBox;
import net.osmand.engine.TileKey;
import net.osmand.util.MapUtils;

/** Shared tile-to-screen geometry (map frame, before the canvas rotation). */
public final class TileGeometry {

	private TileGeometry() {
	}

	public static void tileRect(RectF out, RotatedTileBox tileBox, TileKey key) {
		int z = key.zoom;
		float left = tileBox.getPixXFromLonNoRot(MapUtils.getLongitudeFromTile(z, key.x));
		float right = tileBox.getPixXFromLonNoRot(MapUtils.getLongitudeFromTile(z, key.x + 1));
		float top = tileBox.getPixYFromLatNoRot(MapUtils.getLatitudeFromTile(z, key.y));
		float bottom = tileBox.getPixYFromLatNoRot(MapUtils.getLatitudeFromTile(z, key.y + 1));
		out.set(left, top, right, bottom);
	}
}
