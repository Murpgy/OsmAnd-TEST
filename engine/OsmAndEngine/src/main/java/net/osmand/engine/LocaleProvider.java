package net.osmand.engine;

/** Resolves the map language for a zoom level (the host app owns the setting). */
public interface LocaleProvider {

	String getLocale(int zoom);
}
