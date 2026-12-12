package com.teleportpretile.cache;

/**
 * The ground's height anywhere on the map from the regions' terrain in the game cache, as the client sees it once the
 * region is loaded: on a bridge tile the plane above is shown one plane down, so its heights are used.
 */
public final class CacheGround
{
	/** Gives a region's terrain, or null when it isn't available. */
	public interface Regions
	{
		Terrain terrain(int regionId);
	}

	private final Regions regions;
	private boolean missing;

	public CacheGround(Regions regions)
	{
		this.regions = regions;
	}

	/** True once a height was asked for in a region whose terrain wasn't available. */
	public boolean isMissing()
	{
		return missing;
	}

	/**
	 * The height of one corner of world tile (x, y) on plane {@code plane} (corners in the order (-x,-y), (+x,-y),
	 * (+x,+y), (-x,+y)); null when the tile's region isn't available.
	 */
	public Integer corner(int x, int y, int plane, int corner)
	{
		Terrain t = region(x, y);
		if (t == null)
		{
			return null;
		}
		int z = storedPlane(t, plane, x & 63, y & 63);
		int vx = x + (corner == 1 || corner == 2 ? 1 : 0);
		int vy = y + (corner >= 2 ? 1 : 0);
		Terrain vt = (vx >> 6 == x >> 6 && vy >> 6 == y >> 6) ? t : region(vx, vy);
		if (vt == null)
		{
			// the next region isn't available: use this region's edge
			return t.height(z, Math.min(vx - (x & ~63), 63), Math.min(vy - (y & ~63), 63));
		}
		return vt.height(z, vx & 63, vy & 63);
	}

	/**
	 * The height at a world point in game units (128 to a tile) on plane {@code plane}, blended between its tile's
	 * corners; null when the tile's region isn't available.
	 */
	public Double at(double ux, double uy, int plane)
	{
		int tx = (int) Math.floor(ux / 128);
		int ty = (int) Math.floor(uy / 128);
		Integer sw = corner(tx, ty, plane, 0);
		Integer se = corner(tx, ty, plane, 1);
		Integer ne = corner(tx, ty, plane, 2);
		Integer nw = corner(tx, ty, plane, 3);
		if (sw == null || se == null || ne == null || nw == null)
		{
			return null;
		}
		double u = ux / 128 - tx;
		double v = uy / 128 - ty;
		return sw * (1 - u) * (1 - v) + se * u * (1 - v) + ne * u * v + nw * (1 - u) * v;
	}

	/** Which stored plane holds plane {@code plane} at a tile: one up where plane 1 marks a bridge. */
	public static int storedPlane(Terrain t, int plane, int lx, int ly)
	{
		return plane < 3 && (t.settings(1, lx, ly) & Terrain.BRIDGE) != 0 ? plane + 1 : plane;
	}

	private Terrain region(int x, int y)
	{
		if (x < 0 || y < 0)
		{
			return null;
		}
		Terrain t = regions.terrain((x >> 6) << 8 | (y >> 6));
		if (t == null)
		{
			missing = true;
		}
		return t;
	}
}
