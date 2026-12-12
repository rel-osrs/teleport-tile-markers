package com.teleportpretile.cache;

import java.util.Arrays;
import lombok.Value;

/**
 * The objects ("locs") placed in one map region, read from its locations file in the game cache (the region's map
 * archive, file 1): each object's id, local tile, stored plane, type (wall, decoration, game object, ground
 * decoration...) and which way it faces.
 *
 * <p>Kept packed, two ints an object, as the plugin keeps several regions at once: the busiest region in the game has
 * over 16,000 objects (128 KB packed, about 4 times that as objects).
 */
public final class Locs
{
	private static final Locs NONE = new Locs(new int[0], 0);

	/** One placed object. {@code x}, {@code y}: its south-west tile in the region (0-63). */
	@Value
	public static class Loc
	{
		int id;
		int x;
		int y;
		int plane;
		int type;
		int orientation;
	}

	/** Per object: its id, then its tile, plane, type and orientation packed into one int. */
	private final int[] packed;
	private final int size;

	private Locs(int[] packed, int size)
	{
		this.packed = packed;
		this.size = size;
	}

	public int size()
	{
		return size;
	}

	/** The i-th object's id, without unpacking the rest. */
	public int id(int i)
	{
		return packed[2 * i];
	}

	public Loc get(int i)
	{
		int p = packed[2 * i + 1];
		return new Loc(packed[2 * i], p & 0x3F, p >> 6 & 0x3F, p >> 12 & 0x3, p >> 14 & 0x1F, p >> 19 & 0x3);
	}

	/**
	 * Reads a region's locations file.
	 *
	 * @throws IllegalArgumentException when the file is shorter than its contents say
	 */
	public static Locs decode(byte[] file)
	{
		if (file == null || file.length == 0)
		{
			return NONE;
		}
		// each object takes at least 2 bytes of the file: room for all of them without growing
		int[] out = new int[file.length];
		int n = 0;
		CacheBytes in = new CacheBytes(file);
		int id = -1;
		int step;
		// ids go up by a step each time; under each id its positions go up by a step, until a step of 0
		while ((step = in.bigSum()) != 0)
		{
			id += step;
			int position = 0;
			int posStep;
			while ((posStep = in.smallOrShort()) != 0)
			{
				position += posStep - 1;
				int attributes = in.u8();
				int x = position >> 6 & 0x3F;
				int y = position & 0x3F;
				int plane = position >> 12 & 0x3;
				out[2 * n] = id;
				out[2 * n + 1] = x | y << 6 | plane << 12 | (attributes >> 2 & 0x1F) << 14 | (attributes & 0x3) << 19;
				n++;
			}
		}
		return new Locs(Arrays.copyOf(out, 2 * n), n);
	}
}
