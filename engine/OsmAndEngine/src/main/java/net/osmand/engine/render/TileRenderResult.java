package net.osmand.engine.render;

import android.graphics.Bitmap;

import java.util.Collections;
import java.util.List;

/** Output of one tile render: the cached bitmap plus screen-space label candidates. */
public final class TileRenderResult {

	public final Bitmap bitmap;
	public final List<Label> labels;

	public TileRenderResult(Bitmap bitmap, List<Label> labels) {
		this.bitmap = bitmap;
		this.labels = labels != null ? labels : Collections.emptyList();
	}
}
