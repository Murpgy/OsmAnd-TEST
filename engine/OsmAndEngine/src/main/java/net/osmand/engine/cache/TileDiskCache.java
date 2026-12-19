package net.osmand.engine.cache;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import net.osmand.engine.TileKey;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Persistent tile cache. Reads happen on the render worker, writes on a private
 * single I/O thread so rendering never waits for the disk. The directory is pruned
 * to a byte budget on construction.
 */
public class TileDiskCache {

	private static final String TAG = "TileDiskCache";

	private final File dir;
	private final long maxBytes;
	private final ExecutorService ioExecutor;

	public TileDiskCache(File dir, long maxBytes) {
		this.dir = dir;
		this.maxBytes = maxBytes;
		this.ioExecutor = Executors.newSingleThreadExecutor(r -> {
			Thread thread = new Thread(r, "engine-disk-cache");
			thread.setDaemon(true);
			return thread;
		});
		if (!dir.exists() && !dir.mkdirs()) {
			Log.w(TAG, "Cannot create cache dir " + dir);
		}
		prune();
	}

	private File fileFor(TileKey key) {
		return new File(dir, key.zoom + "_" + key.x + "_" + key.y + "_" + key.styleVersion + ".png");
	}

	public Bitmap get(TileKey key) {
		if (maxBytes <= 0) {
			return null;
		}
		File file = fileFor(key);
		if (!file.exists()) {
			return null;
		}
		try {
			return BitmapFactory.decodeFile(file.getAbsolutePath());
		} catch (Throwable t) {
			Log.w(TAG, "Failed to read " + file, t);
			return null;
		}
	}

	public void put(TileKey key, Bitmap bitmap) {
		if (maxBytes <= 0) {
			return;
		}
		ioExecutor.execute(() -> {
			File file = fileFor(key);
			File tmp = new File(file.getAbsolutePath() + ".tmp");
			try (FileOutputStream out = new FileOutputStream(tmp)) {
				if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
					tmp.delete();
					return;
				}
			} catch (IOException e) {
				tmp.delete();
				Log.w(TAG, "Failed to write " + file, e);
				return;
			}
			if (!tmp.renameTo(file)) {
				tmp.delete();
			}
		});
	}

	private void prune() {
		File[] files = dir.listFiles((d, name) -> name.endsWith(".png"));
		if (files == null || files.length == 0) {
			return;
		}
		Arrays.sort(files, Comparator.comparingLong(File::lastModified));
		long total = 0;
		for (File file : files) {
			total += file.length();
		}
		for (File file : files) {
			if (total <= maxBytes) {
				break;
			}
			long length = file.length();
			if (file.delete()) {
				total -= length;
			}
		}
	}

	public long sizeBytes() {
		long total = 0;
		File[] files = dir.listFiles();
		if (files != null) {
			for (File file : files) {
				total += file.length();
			}
		}
		return total;
	}

	public void clear() {
		ioExecutor.execute(() -> {
			File[] files = dir.listFiles();
			if (files != null) {
				for (File file : files) {
					file.delete();
				}
			}
		});
	}

	public void close() {
		ioExecutor.shutdown();
	}
}
