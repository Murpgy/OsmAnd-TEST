package net.osmand.engine.data;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.data.QuadRect;

import java.util.List;

/** Supplies raw map objects for a geographic area. Implementations must be thread-safe. */
public interface MapDataSource {

	List<BinaryMapDataObject> search(QuadRect latLonBounds, int zoom);

	void close();
}
