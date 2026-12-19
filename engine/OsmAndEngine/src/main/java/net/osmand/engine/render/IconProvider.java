package net.osmand.engine.render;

import android.graphics.Bitmap;

/**
 * Supplies map icons by style resource id ("poi_...", "shield_..."). The engine has no
 * access to the app's drawable resources, so the host app implements this.
 */
public interface IconProvider {

	Bitmap getIcon(String resId);
}
