package net.osmand.engine.render;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.LruCache;

/**
 * Caches measured/ellipsized label text. Measurement with a Paint is one of the
 * more expensive per-label operations and the same strings repeat across tiles,
 * so the layout (fitted text, width, height, baseline) is memoized.
 */
public class LabelLayoutCache {

	public static final class Layout {
		public final String text;
		public final float width;
		public final float height;
		public final float baseline;

		Layout(String text, float width, float height, float baseline) {
			this.text = text;
			this.width = width;
			this.height = height;
			this.baseline = baseline;
		}
	}

	private final LruCache<String, Layout> cache = new LruCache<>(256);
	private final TextPaint measurePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

	public LabelLayoutCache() {
		measurePaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
	}

	public Layout layout(String text, float textSize, float maxWidth) {
		String key = textSize + "|" + maxWidth + "|" + text;
		Layout layout = cache.get(key);
		if (layout != null) {
			return layout;
		}
		measurePaint.setTextSize(textSize);
		String fitted = TextUtils.ellipsize(text, measurePaint, maxWidth, TextUtils.TruncateAt.END).toString();
		float width = measurePaint.measureText(fitted);
		Paint.FontMetrics metrics = measurePaint.getFontMetrics();
		float height = metrics.descent - metrics.ascent;
		layout = new Layout(fitted, width, height, -metrics.ascent);
		cache.put(key, layout);
		return layout;
	}
}
