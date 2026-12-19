package net.osmand.engine.render;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.data.QuadRect;
import net.osmand.engine.TileKey;

import java.util.List;

/** Turns raw map objects for one tile into a bitmap plus label candidates. */
public interface TileRenderer {

	TileRenderResult render(TileKey key, QuadRect latLonBounds, List<BinaryMapDataObject> objects);

	/** Releases backend resources (GL context, buffers). */
	default void close() {
	}
}
