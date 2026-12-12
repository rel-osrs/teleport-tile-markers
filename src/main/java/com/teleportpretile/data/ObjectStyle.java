package com.teleportpretile.data;

/**
 * The ways the Object Markers plugin can draw a marked object, as bit flags: its model's convex hull, the outline of
 * its model, its click box, and the tiles it stands on. Each object can have its own choice (set from its right-click
 * menu); an object with none uses the plugin's settings.
 */
public final class ObjectStyle
{
	public static final int HULL = 1;
	public static final int OUTLINE = 2;
	public static final int CLICKBOX = 4;
	public static final int TILE = 8;

	private ObjectStyle()
	{
	}

	/** An object's own choice, from the true/false/unset values Object Markers saves for it. */
	public static int own(Boolean hull, Boolean outline, Boolean clickbox, Boolean tile)
	{
		return (Boolean.TRUE.equals(hull) ? HULL : 0)
			| (Boolean.TRUE.equals(outline) ? OUTLINE : 0)
			| (Boolean.TRUE.equals(clickbox) ? CLICKBOX : 0)
			| (Boolean.TRUE.equals(tile) ? TILE : 0);
	}

	/** The styles drawn: the object's own choice, or the plugin's settings when it has none. */
	public static int shown(int own, int defaults)
	{
		return own != 0 ? own : defaults;
	}
}
