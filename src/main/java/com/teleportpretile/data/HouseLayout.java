package com.teleportpretile.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's house as last seen: which room template sits in each 8x8 chunk of the instance, and the tile the
 * player arrived on. The house is an instance, so its tiles don't exist until the player is there; the Tile Markers
 * plugin saves a marker placed in it at the room template's tile, and draws it wherever that template is placed.
 * With the layout from the last visit the same can be done before arriving.
 *
 * <p>Scene coordinates throughout (tiles from the corner of the loaded scene); the chunk data is the client's
 * instance template chunks, decoded and rotated exactly as RuneLite's {@code WorldPoint.toLocalInstance} does.
 */
public final class HouseLayout
{
	/** Where the house portal, a teleport inside, a house tablet or a cape's "Home" puts the player. */
	public static final String PORTAL = "portal";
	/** Where the garden's spirit tree or fairy ring puts the player. */
	public static final String GARDEN = "garden";

	private static final int CHUNK = 8;

	/** The instance's template chunks, [plane][chunk x][chunk y], as the client gives them. */
	int[][][] chunks;
	/**
	 * Arrival tiles by entry ({@link #PORTAL}, {@link #GARDEN}): {scene x, scene y, plane, ground height at the tile's
	 * middle} (the height is missing from layouts saved before it was added).
	 */
	Map<String, int[]> entries = new HashMap<>();
	/**
	 * The player's marked objects as seen on the last visits: an instance's objects aren't in the game's map data, so
	 * where each stands and which way it faces is learned when the player is there. Each is {@link #OBJECT_FIELDS}
	 * numbers: object id, then the scene tile under its middle and its plane (as Object Markers saves it), then its
	 * south-west scene tile, its type, its orientation and the ground's height it stands at.
	 */
	List<int[]> objects = new ArrayList<>();
	/**
	 * Marked objects looked for on the last visits and not there ({id, middle x, middle y, plane}): marked in a room
	 * the house no longer has them in, so the Object Markers plugin doesn't draw them either.
	 */
	List<int[]> missing = new ArrayList<>();

	/** The numbers saved for each object (see {@link #objects}). */
	public static final int OBJECT_FIELDS = 9;

	public HouseLayout()
	{
	}

	public HouseLayout(int[][][] chunks)
	{
		this.chunks = chunks;
	}

	/** Records where the player arrived for this entry, and the ground's height at the tile's middle. */
	public void arrived(String entry, int sceneX, int sceneY, int plane, int height)
	{
		entries.put(entry, new int[]{sceneX, sceneY, plane, height});
	}

	/**
	 * The marked object with this id whose middle is on this scene tile, as last seen: {@link #objects}' numbers, or
	 * null when it wasn't seen.
	 */
	public int[] object(int id, int middleX, int middleY, int plane)
	{
		if (objects == null)
		{
			return null;
		}
		for (int[] o : objects)
		{
			if (o.length == OBJECT_FIELDS && sameObject(o, id, middleX, middleY, plane))
			{
				return o;
			}
		}
		return null;
	}

	/** True when this marked object was looked for on the last visit it was in sight, and wasn't there. */
	public boolean isMissing(int id, int middleX, int middleY, int plane)
	{
		return missing != null && missing.stream().anyMatch(o -> o.length == 4 && sameObject(o, id, middleX, middleY, plane));
	}

	/**
	 * Forgets what was saved for marked objects on this plane that aren't marked any more: {@code marked} holds every
	 * marked object the house has on it now ({id, middle x, middle y}), in sight or not. Keeps the saved list no longer
	 * than the player's markers.
	 *
	 * @return true when anything was forgotten
	 */
	public boolean forgetUnmarked(int plane, List<int[]> marked)
	{
		java.util.function.Predicate<int[]> unmarked = o -> o.length < 4 || o[3] == plane
			&& marked.stream().noneMatch(m -> o[0] == m[0] && o[1] == m[1] && o[2] == m[2]);
		boolean a = objects != null && objects.removeIf(unmarked);
		boolean b = missing != null && missing.removeIf(unmarked);
		return a || b;
	}

	/**
	 * Records the marked objects looked for on this visit: each in {@code checked} ({id, middle x, middle y, plane})
	 * forgets what was saved for it, then each in {@code found} (full {@link #objects} numbers) is saved, and the rest
	 * of {@code checked} are saved as missing. Objects not looked for (out of sight this visit) are kept.
	 *
	 * @return true when anything changed
	 */
	public boolean sawObjects(List<int[]> checked, List<int[]> found)
	{
		if (objects == null)
		{
			objects = new ArrayList<>();
		}
		if (missing == null)
		{
			missing = new ArrayList<>();
		}
		List<int[]> before = new ArrayList<>(objects);
		List<int[]> missingBefore = new ArrayList<>(missing);
		for (int[] c : checked)
		{
			objects.removeIf(o -> o.length != OBJECT_FIELDS || sameObject(o, c[0], c[1], c[2], c[3]));
			missing.removeIf(o -> o.length != 4 || sameObject(o, c[0], c[1], c[2], c[3]));
			if (found.stream().noneMatch(f -> sameObject(f, c[0], c[1], c[2], c[3])))
			{
				missing.add(c);
			}
		}
		objects.addAll(found);
		return !sameRows(before, objects) || !sameRows(missingBefore, missing);
	}

	private static boolean sameRows(List<int[]> a, List<int[]> b)
	{
		if (a.size() != b.size())
		{
			return false;
		}
		for (int[] o : a)
		{
			if (b.stream().noneMatch(n -> java.util.Arrays.equals(n, o)))
			{
				return false;
			}
		}
		return true;
	}

	private static boolean sameObject(int[] o, int id, int middleX, int middleY, int plane)
	{
		return o[0] == id && o[1] == middleX && o[2] == middleY && o[3] == plane;
	}

	/** The arrival tile {scene x, scene y, plane} for this entry, or null when never seen. */
	public int[] entry(String entry)
	{
		return entries == null ? null : entries.get(entry);
	}

	public boolean sameChunks(int[][][] other)
	{
		return java.util.Arrays.deepEquals(chunks, other);
	}

	/** One chunk of the house on a plane: where it is in the scene and which template it shows, how turned. */
	public static final class Placement
	{
		public final int sceneChunkX;
		public final int sceneChunkY;
		/** The template chunk's south-west world tile and plane. */
		public final int templateX;
		public final int templateY;
		public final int templatePlane;
		public final int rotation;

		Placement(int sceneChunkX, int sceneChunkY, int templateX, int templateY, int templatePlane, int rotation)
		{
			this.sceneChunkX = sceneChunkX;
			this.sceneChunkY = sceneChunkY;
			this.templateX = templateX;
			this.templateY = templateY;
			this.templatePlane = templatePlane;
			this.rotation = rotation;
		}

		/** True when the template world tile is in this chunk's template. */
		public boolean holds(int x, int y, int plane)
		{
			return plane == templatePlane && x >= templateX && x < templateX + CHUNK && y >= templateY && y < templateY + CHUNK;
		}

		/** The scene tile {x, y} where this chunk shows the template world tile (x, y). */
		public int[] toScene(int x, int y)
		{
			int px = sceneChunkX * CHUNK + (x & (CHUNK - 1));
			int py = sceneChunkY * CHUNK + (y & (CHUNK - 1));
			return rotate(px, py, rotation);
		}
	}

	/** The house's chunks on this plane that show a room template (empty chunks left out). */
	public List<Placement> placements(int plane)
	{
		List<Placement> out = new ArrayList<>();
		if (chunks == null || plane < 0 || plane >= chunks.length)
		{
			return out;
		}
		for (int x = 0; x < chunks[plane].length; x++)
		{
			for (int y = 0; y < chunks[plane][x].length; y++)
			{
				int data = chunks[plane][x][y];
				if (data <= 0)
				{
					continue;
				}
				int rotation = data >> 1 & 0x3;
				int templateY = (data >> 3 & 0x7FF) * CHUNK;
				int templateX = (data >> 14 & 0x3FF) * CHUNK;
				int templatePlane = data >> 24 & 0x3;
				out.add(new Placement(x, y, templateX, templateY, templatePlane, rotation));
			}
		}
		return out;
	}

	/** RuneLite's chunk rotation ({@code WorldPoint.rotate}): turns a tile within its 8x8 chunk. */
	static int[] rotate(int x, int y, int rotation)
	{
		int chunkX = x & ~(CHUNK - 1);
		int chunkY = y & ~(CHUNK - 1);
		int cx = x & (CHUNK - 1);
		int cy = y & (CHUNK - 1);
		switch (rotation)
		{
			case 1:
				return new int[]{chunkX + cy, chunkY + (CHUNK - 1 - cx)};
			case 2:
				return new int[]{chunkX + (CHUNK - 1 - cx), chunkY + (CHUNK - 1 - cy)};
			case 3:
				return new int[]{chunkX + (CHUNK - 1 - cy), chunkY + cx};
			default:
				return new int[]{x, y};
		}
	}

	/** Packs template chunk data the way the client does (for tests). */
	static int pack(int templateChunkX, int templateChunkY, int templatePlane, int rotation)
	{
		return templatePlane << 24 | templateChunkX << 14 | templateChunkY << 3 | rotation << 1;
	}
}
