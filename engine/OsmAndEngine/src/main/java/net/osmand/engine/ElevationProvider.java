package net.osmand.engine;

/** Elevation source for hillshade/terrain. Returns meters or NaN when unknown. */
public interface ElevationProvider {

	float getElevation(double latitude, double longitude);
}
