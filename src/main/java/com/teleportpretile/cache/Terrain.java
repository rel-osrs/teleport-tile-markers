package com.teleportpretile.cache;

/**
 * One 64x64 map region's ground, read from its terrain file in the game cache (the region's map archive, file 0): the
 * height of every tile's south-west corner on each of the 4 stored planes, and each tile's settings (bit 2 on plane 1
 * marks a bridge: what is stored on the planes above is shown one plane down).
 *
 * <p>Heights are in the game's units (128 to a tile, more negative is higher), as the client builds them when it loads
 * the region: a tile with no height of its own gets the game's generated rolling ground on plane 0, and sits 240 above
 * the plane below on the others.
 */
public final class Terrain
{
	public static final int SIZE = 64;
	public static final int PLANES = 4;
	/** The tile setting bit for a bridge, on plane 1. */
	public static final int BRIDGE = 2;

	/**
	 * Heights and settings by {@link #index}: flat arrays, as the plugin keeps several regions at once (48 KB a region;
	 * the lowest possible height, 4 planes of the highest steps, fits a short).
	 */
	private final short[] heights = new short[PLANES * SIZE * SIZE];
	private final byte[] settings = new byte[PLANES * SIZE * SIZE];

	private Terrain()
	{
	}

	/** Height of the south-west corner of local tile (x, y) on stored plane z. */
	public int height(int z, int x, int y)
	{
		return heights[index(z, x, y)];
	}

	public int settings(int z, int x, int y)
	{
		return settings[index(z, x, y)];
	}

	private static int index(int z, int x, int y)
	{
		return (z * SIZE + x) * SIZE + y;
	}

	/**
	 * Reads region {@code regionId}'s terrain file.
	 *
	 * @throws IllegalArgumentException when the file is shorter than its contents say
	 */
	public static Terrain decode(int regionId, byte[] file)
	{
		int baseX = (regionId >> 8 & 0xFF) << 6;
		int baseY = (regionId & 0xFF) << 6;
		Terrain t = new Terrain();
		CacheBytes in = new CacheBytes(file);
		for (int z = 0; z < PLANES; z++)
		{
			for (int x = 0; x < SIZE; x++)
			{
				for (int y = 0; y < SIZE; y++)
				{
					t.heights[index(z, x, y)] = (short) t.readTile(in, z, x, y, baseX, baseY);
				}
			}
		}
		return t;
	}

	/** Reads one tile's entries up to its height (or the end of the tile) and returns its corner's height. */
	private int readTile(CacheBytes in, int z, int x, int y, int baseX, int baseY)
	{
		int below = z == 0 ? 0 : heights[index(z - 1, x, y)];
		while (true)
		{
			int op = in.u16();
			if (op == 0)
			{
				// no height of its own
				return z == 0 ? -RollingGround.at(baseX + x + 0xe3b7b, baseY + y + 0x87cce) * 8 : below - 240;
			}
			if (op == 1)
			{
				int h = in.u8();
				if (h == 1)
				{
					h = 0;
				}
				return z == 0 ? -h * 8 : below - h * 8;
			}
			if (op <= 49)
			{
				in.skip(2); // overlay
			}
			else if (op <= 81)
			{
				settings[index(z, x, y)] = (byte) (op - 49);
			}
			// above 81: the underlay, not needed
		}
	}
}
