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
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Reads raw OSM objects directly from .obf files. A BinaryMapIndexReader owns
 * mutable read state, so the class hands out a bounded pool of independent
 * reader sets - one per render worker - instead of sharing one reader.
 */
public class ObfMapDataSource implements MapDataSource {

	private static final String TAG = "ObfMapDataSource";

	private final List<File> files;
	private final BlockingQueue<ReaderSet> pool;
	private volatile boolean closed;

	public ObfMapDataSource(List<File> files, int poolSize) throws IOException {
		this.files = files;
		this.pool = new ArrayBlockingQueue<>(Math.max(1, poolSize));
		for (int i = 0; i < Math.max(1, poolSize); i++) {
			pool.add(openSet());
		}
	}

	private ReaderSet openSet() throws IOException {
		ReaderSet set = new ReaderSet();
		for (File file : files) {
			set.readers.add(new BinaryMapIndexReader(new RandomAccessFile(file, "r"), file));
		}
		return set;
	}

	public int getReaderSetCount() {
		return pool.size();
	}

	@Override
	public List<BinaryMapDataObject> search(QuadRect box, int zoom) {
		if (closed) {
			return Collections.emptyList();
		}
		ReaderSet set = null;
		try {
			set = pool.take();
			if (closed) {
				return Collections.emptyList();
			}
			return set.search(box, zoom);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return Collections.emptyList();
		} finally {
			if (set != null) {
				if (closed) {
					set.close();
				} else {
					pool.add(set);
				}
			}
		}
	}

	@Override
	public void close() {
		closed = true;
		ReaderSet set;
		while ((set = pool.poll()) != null) {
			set.close();
		}
	}

	private static final class ReaderSet {

		private final List<BinaryMapIndexReader> readers = new ArrayList<>();

		List<BinaryMapDataObject> search(QuadRect box, int zoom) {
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

		void close() {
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
}
