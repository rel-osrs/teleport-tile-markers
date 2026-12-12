package com.teleportpretile.render;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.teleportpretile.cache.ObjectModelDef;
import com.teleportpretile.data.Footprint;
import com.teleportpretile.data.ObjectStyle;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.junit.Test;

public class ObjectModelPlacementTest
{
	/** A 3x1 object with a game-object model (type 10) and a wall model (type 0). */
	private static ObjectModelDef def()
	{
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(1);
		out.write(2);
		out.write(0);
		out.write(100);
		out.write(10);
		out.write(0);
		out.write(101);
		out.write(0);
		out.write(14);
		out.write(3);
		out.write(0);
		return ObjectModelDef.decode(out.toByteArray());
	}

	@Test
	public void footprintTurnsWithTheObject()
	{
		ObjectModelDef d = def();
		assertEquals(new Footprint(10, 20, 3, 1), ObjectPlacement.footprint(d, 10, 0, 10, 20));
		assertEquals(new Footprint(10, 20, 1, 3), ObjectPlacement.footprint(d, 10, 1, 10, 20));
		assertEquals(new Footprint(10, 20, 1, 1), ObjectPlacement.footprint(d, 0, 1, 10, 20));
	}

	@Test
	public void piecesUseTheModelsForTheType()
	{
		ObjectModelDef d = def();
		List<ObjectPlacement.Piece> game = ObjectPlacement.pieces(d, 10, 1, 10, 20);
		assertEquals(1, game.size());
		assertEquals(100, game.get(0).getModelId());
		assertEquals(Math.PI / 2, game.get(0).getAngle(), 1e-9);
		// turned a quarter, 1 wide and 3 long: its middle is half a tile east and 1.5 tiles north of its corner
		assertEquals(10 * 128 + 64, game.get(0).getCx(), 1e-9);
		assertEquals(20 * 128 + 192, game.get(0).getCy(), 1e-9);
		// a type 11 object uses the type 10 models, turned a further eighth
		assertEquals(Math.PI / 4, ObjectPlacement.pieces(d, 11, 0, 0, 0).get(0).getAngle(), 1e-9);
		assertEquals(101, ObjectPlacement.pieces(d, 0, 0, 0, 0).get(0).getModelId());
		// a corner wall is two of the wall's models
		assertEquals(0, ObjectPlacement.pieces(d, 2, 0, 0, 0).size());
		assertTrue(ObjectPlacement.pieces(d, 22, 0, 0, 0).isEmpty());
	}

	@Test
	public void modelIsTurnedClockwiseAndPlacedRelativeToTheLanding()
	{
		ObjectModelDef d = def();
		// one vertex 100 units east of the model's middle, 50 up
		float[] vx = {100};
		float[] vy = {-50};
		float[] vz = {0};
		ObjectPlacement.Piece piece = ObjectPlacement.pieces(d, 10, 1, 10, 20).get(0);
		ObjectShape s = new ObjectShape(10, 20, -200);
		s.add(vx, vy, vz, 1, new int[0], new int[0], new int[0], 0, null, d, piece, -240, (x, y) -> 0);
		// a quarter turn clockwise seen from above takes east to south; the model's middle is a tile north of the
		// landing tile's middle
		assertEquals(0, s.x(0), 0.01);
		assertEquals(128 - 100, s.y(0), 0.01);
		// standing at -240, 50 higher, relative to the landing's -200
		assertEquals(-240 - 50 + 200, s.h(0), 0.01);
	}

	@Test
	public void hullLeavesOutInsidePoints()
	{
		Polygon p = Hull.of(new int[]{0, 10, 10, 0, 5}, new int[]{0, 0, 10, 10, 5}, 5);
		assertNotNull(p);
		assertEquals(4, p.npoints);
		assertNull(Hull.of(new int[]{0, 1, 2}, new int[]{0, 1, 2}, 3));
	}

	@Test
	public void silhouetteDrawsJustOutsideTheModel()
	{
		ObjectShape s = new ObjectShape(0, 0, 0);
		ObjectModelDef d = def();
		s.add(new float[]{0, 1, 0}, new float[]{0, 0, 0}, new float[]{0, 0, 1}, 3, new int[]{0}, new int[]{1},
			new int[]{2}, 1, null, d, ObjectPlacement.pieces(d, 10, 0, 0, 0).get(0), 0, (x, y) -> 0);
		BufferedImage img = new BufferedImage(60, 60, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		new Silhouette().draw(g, s, new int[]{20, 40, 20}, new int[]{20, 20, 40}, new boolean[]{true, true, true}, Color.RED, 2);
		g.dispose();
		assertEquals(0, img.getRGB(24, 24) >>> 24); // inside the triangle: left alone
		assertEquals(Color.RED.getRGB(), img.getRGB(18, 25)); // just west of it: the outline
		assertEquals(0, img.getRGB(10, 25) >>> 24); // further out: nothing
	}

	@Test
	public void silhouetteBlurFadesAwayFromTheOutline()
	{
		ObjectShape s = new ObjectShape(0, 0, 0);
		ObjectModelDef d = def();
		s.add(new float[]{0, 1, 0}, new float[]{0, 0, 0}, new float[]{0, 0, 1}, 3, new int[]{0}, new int[]{1},
			new int[]{2}, 1, null, d, ObjectPlacement.pieces(d, 10, 0, 0, 0).get(0), 0, (x, y) -> 0);
		BufferedImage img = new BufferedImage(80, 80, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		new Silhouette().draw(g, s, new int[]{30, 50, 30}, new int[]{30, 30, 50}, new boolean[]{true, true, true}, Color.RED,
			2, 9, 0.6);
		g.dispose();
		assertEquals(Color.RED.getRGB(), img.getRGB(28, 35)); // the outline itself stays sharp
		int near = img.getRGB(27, 35) >>> 24; // one pixel out: about 0.6 of full
		int far = img.getRGB(24, 35) >>> 24;
		assertTrue("glow next to the outline: " + near, near > 100 && near < 160);
		assertTrue("fainter further out: " + far, far > 0 && far < near);
		assertEquals(0, img.getRGB(10, 35) >>> 24); // past the reach: nothing
		assertTrue(img.getRGB(33, 35) >>> 24 > 0); // inside the shape too, as the other styles blur both ways
	}

	@Test
	public void chamferDistances()
	{
		byte[] flags = new byte[25];
		flags[12] = Silhouette.bandFlag(); // the middle of 5x5
		short[] d = new short[25];
		Silhouette.distances(flags, d, 5, 5, 5);
		assertEquals(0, d[12]);
		assertEquals(3, d[13]);
		assertEquals(4, d[18]);
		assertEquals(6, d[14]);
		assertEquals(8, d[24]);
	}

	/** A triangle drawn with its corners at these screen points. */
	private static ObjectShape triangle()
	{
		ObjectShape s = new ObjectShape(0, 0, 0);
		ObjectModelDef d = def();
		s.add(new float[]{0, 1, 0}, new float[]{0, 0, 0}, new float[]{0, 0, 1}, 3, new int[]{0}, new int[]{1},
			new int[]{2}, 1, null, d, ObjectPlacement.pieces(d, 10, 0, 0, 0).get(0), 0, (x, y) -> 0);
		return s;
	}

	@Test
	public void silhouetteBuffersAreReusedCutToTheScreenAndLetGo()
	{
		ObjectShape s = triangle();
		boolean[] all = {true, true, true};
		BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setClip(0, 0, 100, 100);
		Silhouette sil = new Silhouette();
		sil.draw(g, s, new int[]{10, 60, 10}, new int[]{10, 10, 60}, all, Color.RED, 2, 8, 0.6);
		long first = sil.bufferBytes();
		assertTrue(first > 0);
		// the same size again, and smaller: no new buffers
		sil.draw(g, s, new int[]{10, 60, 10}, new int[]{10, 10, 60}, all, Color.RED, 2, 8, 0.6);
		sil.draw(g, s, new int[]{20, 30, 20}, new int[]{20, 20, 30}, all, Color.RED, 2, 8, 0.6);
		assertEquals(first, sil.bufferBytes());
		// a huge object (the camera right next to it): only the visible part and what reaches into it is worked on
		sil.draw(g, s, new int[]{-50000, 50000, -50000}, new int[]{-50000, -50000, 50000}, all, Color.RED, 2, 8, 0.6);
		int pad = 2 + 1 + 8;
		assertTrue(sil.bufferBytes() <= (long) (100 + 2 * pad) * (100 + 2 * pad) * 5);
		g.dispose();
		sil.release();
		assertEquals(0, sil.bufferBytes());
	}

	@Test
	public void stylesComeFromTheObjectOrTheSettings()
	{
		assertEquals(ObjectStyle.OUTLINE | ObjectStyle.TILE, ObjectStyle.own(null, true, false, true));
		assertEquals(ObjectStyle.HULL, ObjectStyle.shown(0, ObjectStyle.HULL));
		assertEquals(ObjectStyle.CLICKBOX, ObjectStyle.shown(ObjectStyle.CLICKBOX, ObjectStyle.HULL));
	}
}
