package net.osmand.engine.data;

import android.util.Log;

import net.osmand.binary.BinaryMapDataObject;
import net.osmand.binary.BinaryMapIndexReader;
import net.osmand.data.QuadRect;
import net.osmand.util.MapUtils;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads raw OSM objects directly from .obf files. A single BinaryMapIndexReader
 * owns mutable read state, so searches are serialized; the engine runs one render
 * worker for the same reason.
 */
public class ObfMapDataSource implements MapDataSource {

	private static final String TAG = "ObfMapDataSource";

	private final List<BinaryMapIndexReader> readers = new ArrayList<>();

	public ObfMapDataSource(List<File> files) throws IOException {
		for (File file : files) {
			readers.add(new BinaryMapIndexReader(new RandomAccessFile(file, "r"), file));
		}
	}

	public int getReaderCount() {
		return readers.size();
	}

	@Override
	public synchronized List<BinaryMapDataObject> search(QuadRect box, int zoom) {
		List<BinaryMapDataObject> result = new ArrayList<>();
		if (readers.isEmpty()) {
			return result;
		}
		int leftX = MapUtils.get31TileNumberX(box.left);
		int rightX = MapUtils.get31TileNumberX(box.right);
		int topY = MapUtils.get31TileNumberY(box.top);
		int bottomY = MapUtils.get31TileNumberY(box.bottom);
		BinaryMapIndexReader.SearchRequest<BinaryMapDataObject> request =
				BinaryMapIndexReader.buildSearchRequest(leftX, rightX, topY, bottomY, zoom, null);
		for (BinaryMapIndexReader reader : readers) {
			try {
				request.clearSearchResults();
				List<BinaryMapDataObject> objects = reader.searchMapIndex(request);
				if (objects != null) {
					result.addAll(objects);
				}
			} catch (IOException e) {
				Log.w(TAG, "Search failed in " + reader.getFile().getName(), e);
			}
		}
		return result;
	}

	@Override
	public synchronized void close() {
		for (BinaryMapIndexReader reader : readers) {
			try {
				reader.close();
			} catch (IOException e) {
				Log.w(TAG, "Close failed", e);
			}
		}
		readers.clear();
	}
}
