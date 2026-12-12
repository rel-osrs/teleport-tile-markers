package com.teleportpretile.cache;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import org.junit.Test;

/**
 * The cache decoders on small hand-made files. They were also checked against RuneLite's own cache reader over two
 * whole game caches (#2735 and #2777: every region's ground and objects, every object definition) with no difference.
 */
public class CacheDecodeTest
{
	@Test
	public void rollingGroundMatchesTheGame()
	{
		// values from RuneLite's cache reader (HeightCalc) for the same points
		assertEquals(43, RollingGround.at(0, 0));
		assertEquals(31, RollingGround.at(3222 + 0xe3b7b, 3218 + 0x87cce));
		assertEquals(26, RollingGround.at(3093 + 0xe3b7b, 3493 + 0x87cce));
		assertEquals(30, RollingGround.at(1, 57));
		assertEquals(37, RollingGround.at(12345, 6789));
	}

	@Test
	public void terrainHeightsAndSettings()
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		for (int z = 0; z < 4; z++)
		{
			for (int x = 0; x < 64; x++)
			{
				for (int y = 0; y < 64; y++)
				{
					if (z == 0 && x == 1 && y == 2)
					{
						u16(out, 5); // an overlay
						u16(out, 77);
						u16(out, 82); // an underlay
						u16(out, 1); // its own height: 10
						out.write(10);
					}
					else if (z == 1 && x == 1 && y == 2)
					{
						u16(out, 49 + 2); // the bridge setting
						u16(out, 1);
						out.write(1); // 1 means 0
					}
					else
					{
						u16(out, 0);
					}
				}
			}
		}
		int region = 50 << 8 | 50;
		Terrain t = Terrain.decode(region, out.toByteArray());
		assertEquals(-80, t.height(0, 1, 2));
		assertEquals(-80, t.height(1, 1, 2));
		assertEquals(2, t.settings(1, 1, 2));
		// no height of its own: the generated ground, and 240 above it on the next plane
		int generated = -RollingGround.at(50 * 64 + 0xe3b7b, 50 * 64 + 3 + 0x87cce) * 8;
		assertEquals(generated, t.height(0, 0, 3));
		assertEquals(generated - 240, t.height(1, 0, 3));
	}

	@Test(expected = IllegalArgumentException.class)
	public void shortTerrainFails()
	{
		Terrain.decode(0, new byte[]{0, 0, 0, 0});
	}

	@Test
	public void locs()
	{
		byte[] b = new byte[]{
			11, // id step from -1: id 10
			(byte) 0x81, (byte) 0x48, // two-byte position step 0x8148 - 0x8000 = 328 = (x 5, y 7) + 1
			(byte) (10 << 2 | 3), // type 10, orientation 3
			0, // no more positions
			(byte) 0x80, (byte) 0x0F, // two-byte id step 15: id 25
			(byte) 0x90, (byte) 0x01, // position step 0x1001 = plane 1 at 0,0, + 1
			(byte) (0 << 2 | 1), // type 0 (wall), orientation 1
			0,
			0 // no more ids
		};
		Locs locs = Locs.decode(b);
		assertEquals(2, locs.size());
		assertEquals(new Locs.Loc(10, 5, 7, 0, 10, 3), locs.get(0));
		assertEquals(new Locs.Loc(25, 0, 0, 1, 0, 1), locs.get(1));
	}

	@Test
	public void objectDefinition()
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(1); // models with types
		out.write(2);
		u16(out, 1000);
		out.write(10);
		u16(out, 1001);
		out.write(22);
		out.write(2); // name
		writeString(out, "Bank booth");
		out.write(14);
		out.write(3);
		out.write(30); // an option
		writeString(out, "Bank");
		out.write(62); // mirrored
		out.write(65);
		u16(out, 256);
		out.write(70);
		u16(out, -16 & 0xFFFF);
		out.write(97); // changes with a varbit, 3-byte ids
		u16(out, 1234);
		u16(out, 0xFFFF);
		out.write(1);
		out.write(new byte[]{0, 0, 5, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF}, 0, 6);
		out.write(249); // params: one int, one string
		out.write(2);
		out.write(0);
		out.write(new byte[]{0, 0, 1, 0, 0, 0, 9}, 0, 7);
		out.write(1);
		out.write(new byte[]{0, 0, 2}, 0, 3);
		writeString(out, "x");
		out.write(0);
		ObjectModelDef d = ObjectModelDef.decode(out.toByteArray());
		assertArrayEquals(new int[]{1000, 1001}, d.getModels());
		assertArrayEquals(new int[]{10, 22}, d.getTypes());
		assertEquals(3, d.getSizeX());
		assertEquals(1, d.getSizeY());
		assertTrue(d.isMirrored());
		assertEquals(256, d.getScaleX());
		assertEquals(128, d.getScaleY());
		assertEquals(-16, d.getOffsetX());
		assertEquals(16, d.getDecorDisplacement());
		assertEquals(-1, d.getContouredGround());
	}

	@Test
	public void unknownEntryOrLeftoverBytesGiveNothing()
	{
		assertNull(ObjectModelDef.decode(new byte[]{(byte) 200, 0}));
		assertNull(ObjectModelDef.decode(new byte[]{14, 2, 0, 5}));
		assertNull(ObjectModelDef.decode(new byte[]{65, 1})); // cut short
		ObjectModelDef plain = ObjectModelDef.decode(new byte[]{0});
		assertNull(plain.getModels());
		assertFalse(plain.isMirrored());
	}

	@Test
	public void groundUsesThePlaneAboveOnBridges()
	{
		// region 0,0: flat at -96 on plane 0 and -416 on plane 1; tile 3,3 is a bridge
		Terrain t = flat(0, -96, -416, 3, 3);
		CacheGround ground = new CacheGround(id -> id == 0 ? t : null);
		assertEquals(Integer.valueOf(-96), ground.corner(2, 2, 0, 0));
		assertEquals(Integer.valueOf(-416), ground.corner(3, 3, 0, 2));
		assertEquals(-96, ground.at(2 * 128 + 64, 2 * 128 + 64, 0), 0.001);
		assertFalse(ground.isMissing());
		// the east edge's corners are in the next region, which isn't there: this region's edge is used
		assertEquals(Integer.valueOf(-96), ground.corner(63, 10, 0, 1));
		assertTrue(ground.isMissing());
		assertNull(new CacheGround(id -> null).corner(5, 5, 0, 0));
	}

	/** A region whose ground is level on planes 0 and 1, with one bridge tile. */
	private static Terrain flat(int region, int h0, int h1, int bridgeX, int bridgeY)
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		for (int z = 0; z < 4; z++)
		{
			for (int x = 0; x < 64; x++)
			{
				for (int y = 0; y < 64; y++)
				{
					if (z == 1 && x == bridgeX && y == bridgeY)
					{
						u16(out, 49 + 2);
					}
					if (z == 0)
					{
						u16(out, 1);
						out.write(-h0 / 8);
					}
					else if (z == 1)
					{
						u16(out, 1);
						out.write((h0 - h1) / 8);
					}
					else
					{
						u16(out, 0);
					}
				}
			}
		}
		return Terrain.decode(region, out.toByteArray());
	}

	private static void u16(ByteArrayOutputStream out, int v)
	{
		out.write(v >> 8);
		out.write(v);
	}

	private static void writeString(ByteArrayOutputStream out, String s)
	{
		for (char c : s.toCharArray())
		{
			out.write(c);
		}
		out.write(0);
	}
}
