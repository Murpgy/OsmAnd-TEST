package net.osmand.engine.render;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import net.osmand.data.RotatedTileBox;
import net.osmand.engine.EngineConfig;
import net.osmand.engine.TileBitmap;
import net.osmand.engine.TileKey;
import net.osmand.engine.cache.BitmapLruCache;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Draws labels once per viewport, in screen space, after the tile bitmaps.
 * One collision grid spans all visible tiles and each text is placed once,
 * which removes the duplicates and priority inversions of per-tile labels.
 */
public class ViewportLabelLayer {

	private final LabelLayoutCache layouts = new LabelLayoutCache();
	private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint shieldPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint shieldBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final RectF tileRect = new RectF();
	private final RectF shieldRect = new RectF();

	public ViewportLabelLayer() {
		textPaint.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));
		haloPaint.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL));
		haloPaint.setStyle(Paint.Style.STROKE);
		haloPaint.setStrokeWidth(2.5f);
		haloPaint.setColor(0xFFFFFFFF);
		shieldPaint.setColor(0xFFFFFFFF);
		shieldBorderPaint.setStyle(Paint.Style.STROKE);
		shieldBorderPaint.setStrokeWidth(1.5f);
		shieldBorderPaint.setColor(0xFF1B3A5C);
	}

	public void draw(Canvas canvas, RotatedTileBox tileBox, List<TileKey> visibleTiles,
	                 BitmapLruCache cache, boolean nightMode) {
		int width = tileBox.getPixWidth();
		int height = tileBox.getPixHeight();
		if (width <= 0 || height <= 0) {
			return;
		}
		LabelPlacer placer = new LabelPlacer(width, height, 24, 2);
		List<ScreenLabel> candidates = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (TileKey key : visibleTiles) {
			TileBitmap tile = cache.get(key);
			if (tile == null || tile.labels.isEmpty()) {
				continue;
			}
			TileGeometry.tileRect(tileRect, tileBox, key);
			float scaleX = tileRect.width() / EngineConfig.TILE_SIZE;
			float scaleY = tileRect.height() / EngineConfig.TILE_SIZE;
			for (Label label : tile.labels) {
				if (!seen.add(label.text)) {
					continue;
				}
				candidates.add(new ScreenLabel(label,
						tileRect.left + label.x * scaleX,
						tileRect.top + label.y * scaleY,
						Math.min(scaleX, scaleY)));
			}
		}
		candidates.sort((a, b) -> Integer.compare(b.label.priority, a.label.priority));
		for (ScreenLabel candidate : candidates) {
			float size = Math.max(8f, candidate.label.size * candidate.scale);
			LabelLayoutCache.Layout layout = layouts.layout(candidate.label.text, size, width - 4);
			int w = (int) Math.ceil(layout.width);
			int h = (int) Math.ceil(layout.height);
			int left = Math.round(candidate.x - w / 2f);
			int top = Math.round(candidate.y - h / 2f);
			if (left < 2 || top < 2 || left + w > width - 2 || top + h > height - 2) {
				continue;
			}
			if (!placer.place(left, top, w, h)) {
				continue;
			}
			int color = nightMode ? lighten(candidate.label.color) : candidate.label.color;
			int save = canvas.save();
			if (candidate.label.angle != 0) {
				canvas.rotate(candidate.label.angle, left + w / 2f, top + h / 2f);
			}
			textPaint.setTextSize(size);
			float baseline = top + layout.baseline;
			if (candidate.label.shield) {
				shieldRect.set(left - 3, top - 1, left + w + 3, top + h + 1);
				canvas.drawRoundRect(shieldRect, 4, 4, shieldPaint);
				canvas.drawRoundRect(shieldRect, 4, 4, shieldBorderPaint);
				textPaint.setColor(0xFF1B3A5C);
				canvas.drawText(layout.text, left, baseline, textPaint);
			} else {
				textPaint.setColor(color);
				haloPaint.setTextSize(size);
				haloPaint.setColor(nightMode ? 0xFF101010 : 0xFFFFFFFF);
				canvas.drawText(layout.text, left, baseline, haloPaint);
				canvas.drawText(layout.text, left, baseline, textPaint);
			}
			canvas.restoreToCount(save);
		}
	}

	private static int lighten(int color) {
		int r = Math.max(0, Math.min(255, 255 - (255 - ((color >> 16) & 0xFF)) / 3));
		int g = Math.max(0, Math.min(255, 255 - (255 - ((color >> 8) & 0xFF)) / 3));
		int b = Math.max(0, Math.min(255, 255 - (255 - (color & 0xFF)) / 3));
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	private static final class ScreenLabel {
		final Label label;
		final float x;
		final float y;
		final float scale;

		ScreenLabel(Label label, float x, float y, float scale) {
			this.label = label;
			this.x = x;
			this.y = y;
			this.scale = scale;
		}
	}
}
