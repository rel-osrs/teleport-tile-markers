package com.teleportpretile.render;

import java.awt.Polygon;
import java.util.Arrays;

/** The convex hull of points on screen: the smallest convex outline around them all. */
public final class Hull
{
	private Hull()
	{
	}

	/**
	 * The hull of the first {@code n} points, counter-clockwise on screen; null for fewer than 3 points or when they
	 * all lie on one line.
	 */
	public static Polygon of(int[] xs, int[] ys, int n)
	{
		if (n < 3)
		{
			return null;
		}
		// points sorted by x then y, each packed into one long (no object a point: drawn every frame)
		long[] sorted = new long[n];
		for (int i = 0; i < n; i++)
		{
			sorted[i] = (long) xs[i] << 32 | (ys[i] ^ 0x80000000L) & 0xFFFFFFFFL;
		}
		Arrays.sort(sorted);
		int[] px = new int[n];
		int[] py = new int[n];
		for (int i = 0; i < n; i++)
		{
			px[i] = (int) (sorted[i] >> 32);
			py[i] = (int) (sorted[i] ^ 0x80000000L);
		}
		int[] hull = new int[2 * n];
		int k = 0;
		// lower then upper chain (Andrew's monotone chain)
		for (int i = 0; i < n; i++)
		{
			while (k >= 2 && cross(px, py, hull[k - 2], hull[k - 1], i) <= 0)
			{
				k--;
			}
			hull[k++] = i;
		}
		for (int i = n - 2, lower = k + 1; i >= 0; i--)
		{
			while (k >= lower && cross(px, py, hull[k - 2], hull[k - 1], i) <= 0)
			{
				k--;
			}
			hull[k++] = i;
		}
		k--; // the first point is repeated at the end
		if (k < 3)
		{
			return null;
		}
		Polygon p = new Polygon();
		for (int i = 0; i < k; i++)
		{
			p.addPoint(px[hull[i]], py[hull[i]]);
		}
		return p;
	}

	private static long cross(int[] xs, int[] ys, int o, int a, int b)
	{
		return (long) (xs[a] - xs[o]) * (ys[b] - ys[o]) - (long) (ys[a] - ys[o]) * (xs[b] - xs[o]);
	}
}
