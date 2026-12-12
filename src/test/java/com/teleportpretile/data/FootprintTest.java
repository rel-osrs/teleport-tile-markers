package com.teleportpretile.data;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class FootprintTest
{
	@Test
	public void oneTileObjectIsItsSavedTile()
	{
		assertEquals(new Footprint(3200, 3200, 1, 1), Footprint.of(3200, 3200, 1, 1));
	}

	@Test
	public void evenSizedObjectIsSavedNorthEastOfItsMiddle()
	{
		// a 2x2 object from 3200,3200 has its middle on the corner of 3201,3201, the tile Object Markers saves
		assertEquals(new Footprint(3200, 3200, 2, 2), Footprint.of(3201, 3201, 2, 2));
		// 4x4 from 3200,3200: middle on the corner of 3202,3202
		assertEquals(new Footprint(3200, 3200, 4, 4), Footprint.of(3202, 3202, 4, 4));
	}

	@Test
	public void oddSizedObjectIsSavedAtItsMiddleTile()
	{
		assertEquals(new Footprint(3200, 3200, 3, 3), Footprint.of(3201, 3201, 3, 3));
	}

	@Test
	public void objectLongerOneWayShowsOnlyItsSavedTile()
	{
		// which way it faces isn't saved, so its other tiles can't be known
		assertEquals(new Footprint(3201, 3200, 1, 1), Footprint.of(3201, 3200, 1, 3));
		assertEquals(new Footprint(3201, 3200, 1, 1), Footprint.of(3201, 3200, 2, 1));
	}

	@Test
	public void noSizeCountsAsOneTile()
	{
		assertEquals(new Footprint(10, 20, 1, 1), Footprint.of(10, 20, 0, 0));
	}

	@Test
	public void tilesListsEveryTile()
	{
		assertArrayEquals(new int[][]{{5, 5}, {5, 6}, {6, 5}, {6, 6}}, new Footprint(5, 5, 2, 2).tiles());
	}
}
