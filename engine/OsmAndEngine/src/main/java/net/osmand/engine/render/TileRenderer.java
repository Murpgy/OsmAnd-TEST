package net.osmand.engine.render;

import android.graphics.Bitmap;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.data.QuadRect;
import net.osmand.engine.TileKey;

import java.util.List;

/** Turns raw map objects for one tile into a bitmap. Implementations may be CPU or GPU. */
public interface TileRenderer {

	Bitmap render(TileKey key, QuadRect latLonBounds, List<BinaryMapDataObject> objects);

	/** Releases backend resources (GL context, buffers). */
	default void close() {
	}
}
