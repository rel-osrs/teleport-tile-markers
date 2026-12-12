package com.teleportpretile.render;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.IndexColorModel;
import java.awt.image.WritableRaster;
import java.util.Arrays;

/**
 * A model's outline on screen, as the Object Markers plugin's outline style draws one: a band {@code width} pixels
 * wide just outside the shape covered by the model's triangles, with an optional soft glow around it.
 *
 * <p>Drawn every frame, so its working buffers are kept and reused: 5 bytes a pixel of the part of the screen the
 * object covers (cut to what is visible), grown when a bigger object is drawn and let go by {@link #release()} once no
 * preview is shown. One per overlay; draw from one thread.
 */
public final class Silhouette
{
	/** Larger than this (pixels across, after cutting to the screen) isn't drawn. */
	private static final int MAX_SIZE = 4096;

	private static final byte IN = 1;
	private static final byte ACROSS = 2;
	private static final byte GROWN = 4;
	/** Chamfer distances (thirds of a pixel) are kept as shorts: anything this far or more counts as far. */
	private static final short FAR = 30000;

	/** Buffer width (the row stride of every buffer) and height. */
	private int capW;
	private int capH;
	private BufferedImage mask;
	private byte[] maskPixels;
	private byte[] flags;
	private short[] dist;
	/** The output's pixels: each the opacity (0-255) to draw the colour at. */
	private WritableRaster outRaster;
	private byte[] outPixels;

	/** Lets go of the working buffers (none is drawing now). */
	public void release()
	{
		capW = 0;
		capH = 0;
		mask = null;
		maskPixels = null;
		flags = null;
		dist = null;
		outRaster = null;
		outPixels = null;
	}

	/** Bytes of working buffers held now. */
	long bufferBytes()
	{
		return (long) capW * capH * 5;
	}

	/** Draws the outline with no blur. */
	public void draw(Graphics2D g, ObjectShape shape, int[] px, int[] py, boolean[] shown, Color color, int width)
	{
		draw(g, shape, px, py, shown, color, width, 0, 0);
	}

	/**
	 * Draws the outline of the triangles whose corners are on screen. {@code px}, {@code py}: each vertex's screen
	 * point; {@code shown[i]} false for a vertex behind the camera (triangles using it are left out).
	 *
	 * @param blurReach how far a soft glow around the outline reaches, in pixels (0: none): as for the other shapes, it
	 *                  fades like a bell curve from {@code peak} times the outline's opacity next to it
	 */
	public void draw(Graphics2D g, ObjectShape shape, int[] px, int[] py, boolean[] shown, Color color, int width,
		double blurReach, double peak)
	{
		if (width <= 0 || color.getAlpha() == 0)
		{
			return;
		}
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		for (int i = 0; i < shape.vertexCount(); i++)
		{
			if (shown[i])
			{
				minX = Math.min(minX, px[i]);
				minY = Math.min(minY, py[i]);
				maxX = Math.max(maxX, px[i]);
				maxY = Math.max(maxY, py[i]);
			}
		}
		if (minX > maxX)
		{
			return;
		}
		int pad = width + 1 + (int) Math.ceil(blurReach);
		int ox = minX - pad;
		int oy = minY - pad;
		int ex = maxX + pad + 1;
		int ey = maxY + pad + 1;
		// only what can show: the visible area, and as far around it as the outline and glow reach into it
		Rectangle clip = g.getClipBounds();
		if (clip != null)
		{
			ox = Math.max(ox, clip.x - pad);
			oy = Math.max(oy, clip.y - pad);
			ex = Math.min(ex, clip.x + clip.width + pad);
			ey = Math.min(ey, clip.y + clip.height + pad);
		}
		int w = ex - ox;
		int h = ey - oy;
		if (w <= 0 || h <= 0 || w > MAX_SIZE || h > MAX_SIZE)
		{
			return;
		}
		ensure(w, h);
		int stride = capW;

		// the covered pixels
		for (int y = 0; y < h; y++)
		{
			Arrays.fill(maskPixels, y * stride, y * stride + w, (byte) 0);
			Arrays.fill(outPixels, y * stride, y * stride + w, (byte) 0);
		}
		Graphics2D mg = mask.createGraphics();
		mg.setClip(0, 0, w, h);
		mg.setColor(Color.WHITE);
		int[] tx = new int[3];
		int[] ty = new int[3];
		for (int f = 0; f < shape.faceCount(); f++)
		{
			int a = shape.face(f, 0);
			int b = shape.face(f, 1);
			int c = shape.face(f, 2);
			if (!shown[a] || !shown[b] || !shown[c])
			{
				continue;
			}
			tx[0] = px[a] - ox;
			ty[0] = py[a] - oy;
			tx[1] = px[b] - ox;
			ty[1] = py[b] - oy;
			tx[2] = px[c] - ox;
			ty[2] = py[c] - oy;
			mg.fillPolygon(tx, ty, 3);
			mg.drawPolygon(tx, ty, 3); // thin triangles still cover their pixels
		}
		mg.dispose();
		for (int y = 0; y < h; y++)
		{
			for (int x = 0, i = y * stride; x < w; x++, i++)
			{
				flags[i] = maskPixels[i] != 0 ? IN : 0;
			}
		}

		// grown by the width (across, then up and down), less the shape itself, is the outline
		grow(flags, w, h, stride, width, IN, ACROSS, true);
		grow(flags, w, h, stride, width, ACROSS, GROWN, false);
		byte alpha = (byte) color.getAlpha();
		for (int y = 0; y < h; y++)
		{
			for (int x = 0, i = y * stride; x < w; x++, i++)
			{
				if (isBand(flags[i]))
				{
					outPixels[i] = alpha;
				}
			}
		}
		if (blurReach > 0)
		{
			glow(w, h, stride, color.getAlpha(), blurReach, peak);
		}
		BufferedImage out = new BufferedImage(colours(color), outRaster, false, null);
		g.drawImage(out, ox, oy, ox + w, oy + h, 0, 0, w, h, null);
	}

	private static boolean isBand(byte f)
	{
		return (f & GROWN) != 0 && (f & IN) == 0;
	}

	/** Makes the buffers at least w by h. */
	private void ensure(int w, int h)
	{
		if (w <= capW && h <= capH)
		{
			return;
		}
		capW = Math.max(capW, w);
		capH = Math.max(capH, h);
		mask = new BufferedImage(capW, capH, BufferedImage.TYPE_BYTE_GRAY);
		maskPixels = ((DataBufferByte) mask.getRaster().getDataBuffer()).getData();
		flags = new byte[capW * capH];
		dist = new short[capW * capH];
		outRaster = colours(Color.BLACK).createCompatibleWritableRaster(capW, capH);
		outPixels = ((DataBufferByte) outRaster.getDataBuffer()).getData();
	}

	/** The colour at each of 256 opacities: the output's pixel values are opacities. */
	private static IndexColorModel colours(Color color)
	{
		byte[] r = new byte[256];
		byte[] gr = new byte[256];
		byte[] b = new byte[256];
		byte[] a = new byte[256];
		Arrays.fill(r, (byte) color.getRed());
		Arrays.fill(gr, (byte) color.getGreen());
		Arrays.fill(b, (byte) color.getBlue());
		for (int i = 0; i < 256; i++)
		{
			a[i] = (byte) i;
		}
		return new IndexColorModel(8, 256, r, gr, b, a);
	}

	/**
	 * Sets bit {@code to} on every pixel within {@code by} of one with bit {@code from}, along rows or columns: two
	 * sweeps, each remembering the last pixel with the bit.
	 */
	private static void grow(byte[] f, int w, int h, int stride, int by, byte from, byte to, boolean rows)
	{
		int lines = rows ? h : w;
		int length = rows ? w : h;
		int step = rows ? 1 : stride;
		for (int line = 0; line < lines; line++)
		{
			int start = rows ? line * stride : line;
			int last = Integer.MIN_VALUE / 2;
			for (int k = 0; k < length; k++)
			{
				int i = start + k * step;
				if ((f[i] & from) != 0)
				{
					last = k;
				}
				if (k - last <= by)
				{
					f[i] |= to;
				}
			}
			last = Integer.MAX_VALUE / 2;
			for (int k = length - 1; k >= 0; k--)
			{
				int i = start + k * step;
				if ((f[i] & from) != 0)
				{
					last = k;
				}
				if (last - k <= by)
				{
					f[i] |= to;
				}
			}
		}
	}

	/**
	 * Fills the pixels around the outline band, on both sides, with the colour faded by their distance from the band:
	 * {@code peak} times its opacity times exp(-d²/2σ²), σ a third of the reach, nothing past the reach.
	 */
	private void glow(int w, int h, int stride, int alpha, double reach, double peak)
	{
		distances(flags, dist, w, h, stride);
		double sigma = reach / 3;
		// opacity by distance in thirds of a pixel, worked out once
		int steps = (int) Math.min(FAR, Math.floor(reach * 3) + 1);
		byte[] byDistance = new byte[steps];
		for (int d = 0; d < steps; d++)
		{
			double r = d / 3.0;
			byDistance[d] = (byte) Math.round(alpha * peak * Math.exp(-0.5 * (r / sigma) * (r / sigma)));
		}
		for (int y = 0; y < h; y++)
		{
			for (int x = 0, i = y * stride; x < w; x++, i++)
			{
				int d = dist[i];
				if (d > 0 && d < steps)
				{
					outPixels[i] = byDistance[d];
				}
			}
		}
	}

	/**
	 * Each pixel's distance to the nearest outline band pixel, in thirds of a pixel (a 3-4 chamfer distance: close to
	 * the true distance, from two passes over the image), at most {@link #FAR}.
	 */
	static void distances(byte[] f, short[] d, int w, int h, int stride)
	{
		for (int y = 0; y < h; y++)
		{
			for (int x = 0, i = y * stride; x < w; x++, i++)
			{
				d[i] = isBand(f[i]) ? 0 : FAR;
			}
		}
		for (int y = 0; y < h; y++)
		{
			for (int x = 0; x < w; x++)
			{
				int i = y * stride + x;
				int v = d[i];
				if (x > 0)
				{
					v = Math.min(v, d[i - 1] + 3);
				}
				if (y > 0)
				{
					v = Math.min(v, d[i - stride] + 3);
					if (x > 0)
					{
						v = Math.min(v, d[i - stride - 1] + 4);
					}
					if (x < w - 1)
					{
						v = Math.min(v, d[i - stride + 1] + 4);
					}
				}
				d[i] = (short) Math.min(v, FAR);
			}
		}
		for (int y = h - 1; y >= 0; y--)
		{
			for (int x = w - 1; x >= 0; x--)
			{
				int i = y * stride + x;
				int v = d[i];
				if (x < w - 1)
				{
					v = Math.min(v, d[i + 1] + 3);
				}
				if (y < h - 1)
				{
					v = Math.min(v, d[i + stride] + 3);
					if (x < w - 1)
					{
						v = Math.min(v, d[i + stride + 1] + 4);
					}
					if (x > 0)
					{
						v = Math.min(v, d[i + stride - 1] + 4);
					}
				}
				d[i] = (short) Math.min(v, FAR);
			}
		}
	}

	/** For tests: the flag that, alone, marks a pixel as outline band. */
	static byte bandFlag()
	{
		return GROWN;
	}
}
