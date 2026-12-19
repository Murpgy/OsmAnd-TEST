package net.osmand.engine;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Reads SRTM .hgt tiles (the public 1-degree big-endian elevation grids, 1201 or
 * 3601 samples per side) with a small LRU of decoded grids. Note that OsmAnd's own
 * SRTM downloads are .srtm.obf files, which are only readable through the native
 * core; this provider works with .hgt data placed in the directory.
 */
public class HgtElevationProvider implements ElevationProvider {

	private static final int CACHE_SIZE = 6;
	private static final short NO_DATA = -32768;

	private final File directory;
	private final Map<String, short[]> cache = new LinkedHashMap<>(8, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, short[]> eldest) {
			return size() > CACHE_SIZE;
		}
	};

	public HgtElevationProvider(File directory) {
		this.directory = directory;
	}

	@Override
	public float getElevation(double latitude, double longitude) {
		if (directory == null) {
			return Float.NaN;
		}
		int latBase = (int) Math.floor(latitude);
		int lonBase = (int) Math.floor(longitude);
		File file = findFile(latBase, lonBase);
		if (file == null) {
			return Float.NaN;
		}
		short[] grid;
		synchronized (cache) {
			grid = cache.get(file.getName());
			if (grid == null) {
				grid = read(file);
				if (grid == null) {
					return Float.NaN;
				}
				cache.put(file.getName(), grid);
			}
		}
		int size = (int) Math.sqrt(grid.length);
		double fx = (longitude - lonBase) * (size - 1);
		double fy = (latBase + 1 - latitude) * (size - 1);
		int x = clamp((int) fx, size);
		int y = clamp((int) fy, size);
		int x2 = Math.min(size - 1, x + 1);
		int y2 = Math.min(size - 1, y + 1);
		float tx = (float) (fx - x);
		float ty = (float) (fy - y);
		float v00 = value(grid[y * size + x]);
		float v10 = value(grid[y * size + x2]);
		float v01 = value(grid[y2 * size + x]);
		float v11 = value(grid[y2 * size + x2]);
		return (v00 * (1 - tx) + v10 * tx) * (1 - ty) + (v01 * (1 - tx) + v11 * tx) * ty;
	}

	private static float value(short raw) {
		return raw == NO_DATA ? 0f : raw;
	}

	private static int clamp(int value, int size) {
		return Math.max(0, Math.min(size - 1, value));
	}

	private File findFile(int latBase, int lonBase) {
		String name = String.format(Locale.US, "%c%02d%c%03d",
				latBase >= 0 ? 'N' : 'S', Math.abs(latBase),
				lonBase >= 0 ? 'E' : 'W', Math.abs(lonBase));
		for (String extension : new String[] {".hgt", ".HGT"}) {
			File file = new File(directory, name + extension);
			if (file.exists()) {
				return file;
			}
		}
		return null;
	}

	private static short[] read(File file) {
		long length = file.length();
		double samples = Math.sqrt(length / 2.0);
		int size = (int) Math.round(samples);
		if (size <= 1 || (long) size * size * 2 != length) {
			return null;
		}
		short[] grid = new short[size * size];
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
			for (int i = 0; i < grid.length; i++) {
				grid[i] = in.readShort();
			}
			return grid;
		} catch (IOException e) {
			return null;
		}
	}
}
