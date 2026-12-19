package net.osmand.engine.render;

/**
 * Greedy label collision grid. Labels are placed in priority order; a label is
 * accepted only if its padded bounding box does not overlap an already placed one.
 * Pure Java so it can be unit-tested and benchmarked without Android.
 */
public class LabelPlacer {

	private final int width;
	private final int height;
	private final int cellSize;
	private final int padding;
	private final int cols;
	private final int rows;
	private final boolean[] occupied;

	public LabelPlacer(int width, int height, int cellSize, int padding) {
		this.width = width;
		this.height = height;
		this.cellSize = Math.max(1, cellSize);
		this.padding = Math.max(0, padding);
		this.cols = (width + cellSize - 1) / cellSize + 1;
		this.rows = (height + cellSize - 1) / cellSize + 1;
		this.occupied = new boolean[cols * rows];
	}

	public void reset() {
		java.util.Arrays.fill(occupied, false);
	}

	/** Places a label whose top-left corner is (x, y). Returns false on collision. */
	public boolean place(int x, int y, int w, int h) {
		if (w <= 0 || h <= 0) {
			return false;
		}
		int left = Math.max(0, (x - padding) / cellSize);
		int top = Math.max(0, (y - padding) / cellSize);
		int right = Math.min(cols - 1, (x + w + padding) / cellSize);
		int bottom = Math.min(rows - 1, (y + h + padding) / cellSize);
		if (x + w < 0 || y + h < 0 || x > width || y > height) {
			return false;
		}
		for (int cy = top; cy <= bottom; cy++) {
			for (int cx = left; cx <= right; cx++) {
				if (occupied[cy * cols + cx]) {
					return false;
				}
			}
		}
		for (int cy = top; cy <= bottom; cy++) {
			for (int cx = left; cx <= right; cx++) {
				occupied[cy * cols + cx] = true;
			}
		}
		return true;
	}
}
