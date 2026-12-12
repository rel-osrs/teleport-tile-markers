package com.teleportpretile.cache;

import lombok.Getter;

/**
 * What an object's definition in the game cache (config archive 6, one file per object id) says about its 3D model:
 * which models it is built from (for which object types), its size in tiles, and how the models are mirrored, scaled
 * and moved. Everything else in the definition is stepped over.
 *
 * <p>The definition is a list of numbered entries. An entry this class doesn't know can't be stepped over (its length
 * isn't known), so {@link #decode} gives up with null and the object is drawn as its tiles instead.
 */
@Getter
public final class ObjectModelDef
{
	/** Model ids; null when the object has no model. */
	private int[] models;
	/** The object type each model is for; null when all models are one object, used for type 10 only. */
	private int[] types;
	private int sizeX = 1;
	private int sizeY = 1;
	/** Mirror the models (north-south) before turning them. */
	private boolean mirrored;
	/** Scale in 128ths: east-west, height, north-south. */
	private int scaleX = 128;
	private int scaleHeight = 128;
	private int scaleY = 128;
	/** Moved by this many game units after scaling: east, down (height), north. */
	private int offsetX;
	private int offsetHeight;
	private int offsetY;
	/** How far a wall decoration stands out from its wall, in game units. */
	private int decorDisplacement = 16;
	/** -1: the model sits flat at its base height; otherwise each vertex follows the ground under it. */
	private int contouredGround = -1;

	private ObjectModelDef()
	{
	}

	/** Reads an object's definition, or returns null when it holds an entry this class doesn't know. */
	public static ObjectModelDef decode(byte[] file)
	{
		if (file == null)
		{
			return null;
		}
		ObjectModelDef d = new ObjectModelDef();
		CacheBytes in = new CacheBytes(file);
		try
		{
			while (in.hasMore())
			{
				int op = in.u8();
				if (op == 0)
				{
					// the end mark must be the last byte, or an entry was stepped over wrongly
					return in.hasMore() ? null : d;
				}
				if (!d.read(op, in))
				{
					return null;
				}
			}
			return d;
		}
		catch (IllegalArgumentException e)
		{
			return null;
		}
	}

	/** Reads one entry; false for one this class doesn't know. */
	private boolean read(int op, CacheBytes in)
	{
		switch (op)
		{
			case 1:
			case 6:
				readModels(in, true, op == 6);
				return true;
			case 5:
			case 7:
				readModels(in, false, op == 7);
				return true;
			case 2:
				in.skipString(); // name
				return true;
			case 14:
				sizeX = in.u8();
				return true;
			case 15:
				sizeY = in.u8();
				return true;
			case 21:
				contouredGround = 0;
				return true;
			case 28:
				decorDisplacement = in.u8();
				return true;
			case 62:
				mirrored = true;
				return true;
			case 65:
				scaleX = in.u16();
				return true;
			case 66:
				scaleHeight = in.u16();
				return true;
			case 67:
				scaleY = in.u16();
				return true;
			case 70:
				offsetX = in.s16();
				return true;
			case 71:
				offsetHeight = in.s16();
				return true;
			case 72:
				offsetY = in.s16();
				return true;
			case 81:
				contouredGround = in.u8() * 256;
				return true;
			default:
				return skip(op, in);
		}
	}

	private void readModels(CacheBytes in, boolean withTypes, boolean intIds)
	{
		int n = in.u8();
		if (n == 0)
		{
			return;
		}
		int[] m = new int[n];
		int[] t = withTypes ? new int[n] : null;
		for (int i = 0; i < n; i++)
		{
			m[i] = intIds ? in.s32() : in.u16();
			if (t != null)
			{
				t[i] = in.u8();
			}
		}
		models = m;
		types = t;
	}

	/** Steps over an entry whose contents aren't needed; false for one this class doesn't know. */
	private static boolean skip(int op, CacheBytes in)
	{
		if (op >= 30 && op < 35)
		{
			in.skipString(); // a right-click option
			return true;
		}
		switch (op)
		{
			// flags with nothing after them
			case 17:
			case 18:
			case 22:
			case 23:
			case 27:
			case 64:
			case 73:
			case 74:
			case 89:
			case 90:
			case 94:
				return true;
			// one byte
			case 19:
			case 29:
			case 39:
			case 69:
			case 75:
			case 91:
			case 95:
			case 96:
				in.skip(1);
				return true;
			// two bytes
			case 24:
			case 42:
			case 61:
			case 68:
			case 82:
				in.skip(2);
				return true;
			case 40:
			case 41:
				// recolours / retextures: pairs of two-byte values
				in.skip(in.u8() * 4);
				return true;
			case 77:
				in.skip(4); // varbit, varp
				in.skip((in.u8() + 1) * 2);
				return true;
			case 92:
				in.skip(6); // varbit, varp, default
				in.skip((in.u8() + 1) * 2);
				return true;
			// 97 and 98: 77 and 92 with 3-byte object ids, in the cache since late 2026 (worked out from the cache:
			// the same objects hold 77 in older caches and 97 in newer ones; RuneLite's cache reader doesn't know them)
			case 97:
				in.skip(4);
				in.skip((in.u8() + 1) * 3);
				return true;
			case 98:
				in.skip(7);
				in.skip((in.u8() + 1) * 3);
				return true;
			case 78:
				in.skip(4); // sound, distance, retain
				return true;
			case 79:
				in.skip(6); // tick range, distance, retain
				in.skip(in.u8() * 2);
				return true;
			case 93:
				in.skip(6); // fade in and out
				return true;
			case 100:
				in.skip(2); // option, sub-option
				in.skipString();
				return true;
			case 101:
				in.skip(13); // option, varp, varbit, min, max
				in.skipString();
				return true;
			case 102:
				in.skip(15); // option, sub-option (2 bytes), varp, varbit, min, max
				in.skipString();
				return true;
			case 249:
				skipParams(in);
				return true;
			default:
				return false;
		}
	}

	private static void skipParams(CacheBytes in)
	{
		int n = in.u8();
		for (int i = 0; i < n; i++)
		{
			int kind = in.u8();
			in.skip(3); // param id
			if (kind == 1)
			{
				in.skipString();
			}
			else
			{
				in.skip(kind == 2 ? 8 : 4);
			}
		}
	}
}
