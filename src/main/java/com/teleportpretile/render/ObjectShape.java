package com.teleportpretile.render;

import com.teleportpretile.cache.ObjectModelDef;
import java.util.Arrays;

/**
 * A marked object's 3D model placed for the preview, built once when the trip starts so drawing it each frame only
 * projects its points. Vertices are in game units relative to the landing tile: x east and y north from its middle,
 * and height from the landing tile's middle height (more negative is higher, as in the game).
 */
public final class ObjectShape
{
	/** Ground height (game units, more negative is higher) at a world point in game units (128 to a tile). */
	public interface Ground
	{
		double at(double x, double y);
	}

	private float[] x = new float[256];
	private float[] y = new float[256];
	private float[] h = new float[256];
	private int vertices;
	/** Triangles, three vertex indexes each; hidden faces left out. */
	private int[] faces = new int[768];
	private int faceCount;
	/** {@link #bounds()}, worked out by {@link #trim()}. */
	private float[] bounds;

	private final double originX;
	private final double originY;
	private final int middle;

	/**
	 * @param landingX world tile the preview is placed around
	 * @param landingY world tile the preview is placed around
	 * @param middle   the landing tile's middle ground height, which the preview's heights are relative to
	 */
	public ObjectShape(int landingX, int landingY, int middle)
	{
		this.originX = landingX * (double) ObjectPlacement.TILE + ObjectPlacement.TILE / 2.0;
		this.originY = landingY * (double) ObjectPlacement.TILE + ObjectPlacement.TILE / 2.0;
		this.middle = middle;
	}

	/**
	 * Adds one model, turned, mirrored, scaled and moved as the object's definition says, standing at {@code base}
	 * (or following the ground under each point, for models the definition contours to the ground).
	 *
	 * @param vx    the model's vertices as loaded: x east, y height (more negative is higher), z north
	 * @param faces the model's triangles, three vertex indexes each
	 * @param hidden faces the game doesn't draw (may be null)
	 */
	public void add(float[] vx, float[] vy, float[] vz, int vertexCount, int[] faces1, int[] faces2, int[] faces3,
		int faceCount, boolean[] hidden, ObjectModelDef d, ObjectPlacement.Piece piece, double base, Ground ground)
	{
		int first = vertices;
		ensureVertices(vertices + vertexCount);
		double cos = Math.cos(piece.getAngle());
		double sin = Math.sin(piece.getAngle());
		double sx = d.getScaleX() / 128.0;
		double sh = d.getScaleHeight() / 128.0;
		double sy = d.getScaleY() / 128.0;
		boolean contour = d.getContouredGround() >= 0;
		for (int i = 0; i < vertexCount; i++)
		{
			double mx = vx[i];
			double my = piece.isMirrored() ? -vz[i] : vz[i]; // model z points north
			// turned clockwise as seen from above, then scaled and moved
			double rx = (mx * cos + my * sin) * sx + d.getOffsetX();
			double ry = (-mx * sin + my * cos) * sy + d.getOffsetY();
			double wx = piece.getCx() + rx;
			double wy = piece.getCy() + ry;
			double under = contour ? ground.at(wx, wy) : base;
			x[vertices] = (float) (wx - originX);
			y[vertices] = (float) (wy - originY);
			h[vertices] = (float) (under + vy[i] * sh + d.getOffsetHeight() - middle);
			vertices++;
		}
		for (int f = 0; f < faceCount; f++)
		{
			if (hidden != null && hidden[f])
			{
				continue;
			}
			if (this.faces.length < (this.faceCount + 1) * 3)
			{
				this.faces = Arrays.copyOf(this.faces, Math.max((this.faceCount + 1) * 3, this.faces.length * 2));
			}
			this.faces[this.faceCount * 3] = first + faces1[f];
			this.faces[this.faceCount * 3 + 1] = first + faces2[f];
			this.faces[this.faceCount * 3 + 2] = first + faces3[f];
			this.faceCount++;
		}
	}

	private void ensureVertices(int n)
	{
		if (x.length < n)
		{
			int size = Math.max(n, x.length * 2);
			x = Arrays.copyOf(x, size);
			y = Arrays.copyOf(y, size);
			h = Arrays.copyOf(h, size);
		}
	}

	public boolean isEmpty()
	{
		return vertices == 0;
	}

	public int vertexCount()
	{
		return vertices;
	}

	public float x(int i)
	{
		return x[i];
	}

	public float y(int i)
	{
		return y[i];
	}

	public float h(int i)
	{
		return h[i];
	}

	public int faceCount()
	{
		return faceCount;
	}

	/** Vertex index {@code corner} (0-2) of triangle {@code f}. */
	public int face(int f, int corner)
	{
		return faces[f * 3 + corner];
	}

	/**
	 * Done adding models: cuts the arrays to what they hold (they grow by doubling) and works out the bounds once, as
	 * the shape is drawn every frame. Returns this shape.
	 */
	public ObjectShape trim()
	{
		x = Arrays.copyOf(x, vertices);
		y = Arrays.copyOf(y, vertices);
		h = Arrays.copyOf(h, vertices);
		faces = Arrays.copyOf(faces, faceCount * 3);
		bounds = box();
		return this;
	}

	/** Bytes the shape's arrays take. */
	public long bytes()
	{
		return (x.length + y.length + h.length + faces.length) * 4L;
	}

	/**
	 * The box around every vertex: {min x, max x, min y, max y, min height, max height}. Don't change the array (after
	 * {@link #trim()} it is shared).
	 */
	public float[] bounds()
	{
		return bounds != null ? bounds : box();
	}

	private float[] box()
	{
		float[] b = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE,
			-Float.MAX_VALUE};
		for (int i = 0; i < vertices; i++)
		{
			b[0] = Math.min(b[0], x[i]);
			b[1] = Math.max(b[1], x[i]);
			b[2] = Math.min(b[2], y[i]);
			b[3] = Math.max(b[3], y[i]);
			b[4] = Math.min(b[4], h[i]);
			b[5] = Math.max(b[5], h[i]);
		}
		return b;
	}
}
