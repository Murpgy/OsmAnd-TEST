package net.osmand.engine.render;

/**
 * A label produced while rendering a tile. Coordinates are tile-local pixels
 * (256 px tile); the viewport layer projects them to screen space and resolves
 * collisions globally, so text never duplicates at tile seams.
 */
public final class Label {

	public final String text;
	public final float x;
	public final float y;
	public final float size;
	public final int color;
	public final int priority;
	public final float angle;
	public final boolean shield;

	public Label(String text, float x, float y, float size, int color, int priority, float angle) {
		this(text, x, y, size, color, priority, angle, false);
	}

	public Label(String text, float x, float y, float size, int color, int priority,
	             float angle, boolean shield) {
		this.text = text;
		this.x = x;
		this.y = y;
		this.size = size;
		this.color = color;
		this.priority = priority;
		this.angle = angle;
		this.shield = shield;
	}
}
