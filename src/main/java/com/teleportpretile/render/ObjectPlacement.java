package com.teleportpretile.render;

import com.teleportpretile.cache.ObjectModelDef;
import com.teleportpretile.data.Footprint;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import lombok.Value;

/**
 * Where a placed object's models go, as the game builds them when it loads the map: which of the object's models are
 * used for its type, how each is turned and mirrored, and where its middle is. The same rules as the Best Path Data
 * Tool's map pictures.
 *
 * <p>Object types: 0-3 walls (2 is a corner made of two models), 4-8 wall decorations (5 stands out from the wall, 6-8
 * are turned a further eighth), 9 a diagonal wall, 10 a game object, 11 a game object turned a further eighth, 12-21
 * roofs, 22 a ground decoration.
 */
public final class ObjectPlacement
{
	/** Game units in a tile. */
	public static final int TILE = 128;
	/** Direction from a wall on side o (0 west, 1 north, 2 east, 3 south) into its tile. */
	private static final int[][] WALL_NORMAL = {{1, 0}, {0, -1}, {-1, 0}, {0, 1}};

	/** One model of the object, placed: turned {@code angle} clockwise seen from above, its middle at (cx, cy). */
	@Value
	public static class Piece
	{
		int modelId;
		double angle;
		boolean mirrored;
		/** World position of the model's middle, in game units (128 to a tile). */
		double cx;
		double cy;
	}

	private ObjectPlacement()
	{
	}

	/** The tiles the object stands on: game objects (types 10, 11) cover their size, turned; the rest one tile. */
	public static Footprint footprint(ObjectModelDef d, int type, int orientation, int x, int y)
	{
		if (type != 10 && type != 11)
		{
			return new Footprint(x, y, 1, 1);
		}
		boolean turned = (orientation & 1) == 1;
		return new Footprint(x, y, turned ? d.getSizeY() : d.getSizeX(), turned ? d.getSizeX() : d.getSizeY());
	}

	/** The object's models placed at its south-west tile (x, y); empty when it has none for its type. */
	public static List<Piece> pieces(ObjectModelDef d, int type, int orientation, int x, int y)
	{
		if (d.getModels() == null)
		{
			return Collections.emptyList();
		}
		int o = orientation & 3;
		Footprint f = footprint(d, type, o, x, y);
		double cx = x * TILE + f.getWidth() * TILE / 2.0;
		double cy = y * TILE + f.getHeight() * TILE / 2.0;
		List<Piece> out = new ArrayList<>();
		switch (type)
		{
			case 11:
				add(out, d, 10, o, false, cx, cy, Math.PI / 4);
				break;
			case 2:
				add(out, d, 2, o, true, cx, cy, 0);
				add(out, d, 2, (o + 1) & 3, false, cx, cy, 0);
				break;
			case 5:
			{
				int[] n = WALL_NORMAL[o];
				int push = d.getDecorDisplacement();
				add(out, d, 4, o, false, cx + n[0] * push, cy + n[1] * push, 0);
				break;
			}
			case 6:
			case 7:
			case 8:
				add(out, d, 4, o, false, cx, cy, Math.PI / 4);
				break;
			default:
				add(out, d, type, o, false, cx, cy, 0);
		}
		return out;
	}

	private static void add(List<Piece> out, ObjectModelDef d, int type, int o, boolean extraMirror, double cx,
		double cy, double extraAngle)
	{
		int[] models = d.getModels();
		int[] types = d.getTypes();
		double angle = o * Math.PI / 2 + extraAngle;
		boolean mirrored = d.isMirrored() ^ extraMirror;
		if (types == null)
		{
			// one set of models, for game objects only
			if (type == 10)
			{
				for (int m : models)
				{
					out.add(new Piece(m, angle, mirrored, cx, cy));
				}
			}
			return;
		}
		for (int i = 0; i < types.length && i < models.length; i++)
		{
			if (types[i] == type)
			{
				out.add(new Piece(models[i], angle, mirrored, cx, cy));
			}
		}
	}
}
