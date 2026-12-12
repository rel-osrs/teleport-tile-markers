package com.teleportpretile.cache;

/**
 * The game's generated ground height for plane-0 tiles that have no height of their own in the map: smoothed value
 * noise at three scales, as the client computes it when it loads a region. Returns 10 to 60; the client stores it as
 * -8 times that.
 */
final class RollingGround
{
	/** The client's cosine table (2048 steps to a turn, 16.16 fixed point), for the noise's smooth blend. */
	private static final int[] COSINE = new int[2048];

	static
	{
		for (int i = 0; i < COSINE.length; i++)
		{
			COSINE[i] = (int) (65536.0 * Math.cos(i * 2 * Math.PI / 2048));
		}
	}

	private RollingGround()
	{
	}

	static int at(int x, int y)
	{
		int v = blended(x + 45365, y + 91923, 4) - 128
			+ (blended(x + 10294, y + 37821, 2) - 128 >> 1)
			+ (blended(x, y, 1) - 128 >> 2);
		v = 35 + (int) (v * 0.3);
		return Math.max(10, Math.min(60, v));
	}

	/** Smoothed noise at a grid of {@code step} tiles, blended between its grid points. */
	private static int blended(int x, int y, int step)
	{
		int gx = x / step;
		int gy = y / step;
		int fx = x & step - 1;
		int fy = y & step - 1;
		int south = blend(smoothed(gx, gy), smoothed(gx + 1, gy), fx, step);
		int north = blend(smoothed(gx, gy + 1), smoothed(gx + 1, gy + 1), fx, step);
		return blend(south, north, fy, step);
	}

	private static int smoothed(int x, int y)
	{
		int corners = noise(x - 1, y - 1) + noise(x + 1, y - 1) + noise(x - 1, y + 1) + noise(x + 1, y + 1);
		int sides = noise(x - 1, y) + noise(x + 1, y) + noise(x, y - 1) + noise(x, y + 1);
		return noise(x, y) / 4 + sides / 8 + corners / 16;
	}

	private static int noise(int x, int y)
	{
		int n = x + y * 57;
		n ^= n << 13;
		return ((n * (n * n * 15731 + 789221) + 1376312589) & Integer.MAX_VALUE) >> 19 & 0xFF;
	}

	/** Cosine blend from {@code a} to {@code b}, {@code part} of {@code whole} of the way. */
	private static int blend(int a, int b, int part, int whole)
	{
		int f = 65536 - COSINE[1024 * part / whole] >> 1;
		return (f * b >> 16) + (a * (65536 - f) >> 16);
	}
}
