package com.teleportpretile.data;

import lombok.Value;

/**
 * The tiles a marked object stands on: a rectangle from its south-west tile (x, y), {@code width} by {@code height}
 * tiles.
 *
 * <p>Object Markers saves an object at the tile under its middle (the object's local location, which for an object N
 * tiles wide is N/2 tiles in from its south-west corner, rounded down to a tile). The object's size comes from the
 * game's object definition, but which way it faces isn't saved: an object that is longer one way than the other could
 * lie either way, so only its saved tile is used for it.
 */
@Value
public class Footprint
{
	int x;
	int y;
	int width;
	int height;

	/**
	 * The footprint of an object saved at tile (x, y) whose definition is {@code sizeX} by {@code sizeY} tiles before
	 * any turn.
	 */
	public static Footprint of(int x, int y, int sizeX, int sizeY)
	{
		if (sizeX != sizeY || sizeX <= 1)
		{
			return new Footprint(x, y, 1, 1);
		}
		int half = sizeX / 2;
		return new Footprint(x - half, y - half, sizeX, sizeX);
	}

	/** Every tile of the footprint, as {x, y} pairs. */
	public int[][] tiles()
	{
		int[][] out = new int[width * height][];
		int i = 0;
		for (int dx = 0; dx < width; dx++)
		{
			for (int dy = 0; dy < height; dy++)
			{
				out[i++] = new int[]{x + dx, y + dy};
			}
		}
		return out;
	}
}
