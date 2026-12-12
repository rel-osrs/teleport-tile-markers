package com.teleportpretile;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.teleportpretile.data.ObjectStyle;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;

/**
 * Reads the objects marked with RuneLite's Object Markers plugin, for any region, straight from the config where that
 * plugin saves them, as {@link GroundMarkerReader} does for tile markers: the destination of a teleport isn't loaded
 * until the player gets there.
 *
 * <p>Read only, always: nothing in this plugin writes to the Object Markers config.
 */
@Slf4j
@Singleton
class ObjectMarkerReader
{
	static final String GROUP = "objectindicators";
	private static final String REGION_PREFIX = "region_";

	/**
	 * A marked object: the tile Object Markers saved it at (the tile under the middle of the object) in world
	 * coordinates, its object id and name, and its own colours and styles.
	 */
	@Value
	static class Marker
	{
		int x;
		int y;
		int plane;
		int objectId;
		/** The name it had when marked: an object that changes (a multiloc) is drawn only while it still has it. */
		@Nullable
		String name;
		/** Null: the Object Markers default colour applies. */
		@Nullable
		Color borderColor;
		/** Null: Object Markers' fill for objects without their own. */
		@Nullable
		Color fillColor;
		/** Its own {@link ObjectStyle} flags; 0 to use the Object Markers settings. */
		int styles;
	}

	/** The fields of the Object Markers plugin's saved object (its ObjectPoint) that this plugin uses. */
	private static final class SavedObject
	{
		int id = -1;
		String name;
		int regionId;
		int regionX;
		int regionY;
		int z;
		Color color;
		Color fillColor;
		Boolean hull;
		Boolean outline;
		Boolean clickbox;
		Boolean tile;
	}

	private final ConfigManager configManager;
	private final Gson gson;
	private final Map<Integer, List<Marker>> cache = new HashMap<>();

	@Inject
	ObjectMarkerReader(ConfigManager configManager, Gson gson)
	{
		this.configManager = configManager;
		this.gson = gson;
	}

	/** Forget what was read, after the Object Markers config changes. */
	synchronized void invalidate()
	{
		cache.clear();
	}

	/** Every marked object on {@code plane} whose saved tile is within {@code range} tiles (Chebyshev) of (x, y). */
	synchronized List<Marker> around(int x, int y, int plane, int range)
	{
		List<Marker> out = new ArrayList<>();
		for (int rx = (x - range) >> 6; rx <= (x + range) >> 6; rx++)
		{
			for (int ry = (y - range) >> 6; ry <= (y + range) >> 6; ry++)
			{
				for (Marker m : region((rx << 8) | ry))
				{
					if (m.plane == plane && Math.abs(m.x - x) <= range && Math.abs(m.y - y) <= range)
					{
						out.add(m);
					}
				}
			}
		}
		return out;
	}

	private List<Marker> region(int regionId)
	{
		return cache.computeIfAbsent(regionId, this::load);
	}

	private List<Marker> load(int regionId)
	{
		String json = configManager.getConfiguration(GROUP, REGION_PREFIX + regionId);
		if (json == null || json.isEmpty())
		{
			return Collections.emptyList();
		}
		List<SavedObject> saved;
		try
		{
			saved = gson.fromJson(json, new TypeToken<List<SavedObject>>()
			{
			}.getType());
		}
		catch (JsonParseException e)
		{
			log.debug("unreadable object markers for region {}", regionId, e);
			return Collections.emptyList();
		}
		if (saved == null)
		{
			return Collections.emptyList();
		}
		List<Marker> out = new ArrayList<>(saved.size());
		for (SavedObject o : saved)
		{
			if (o == null || o.id < 0)
			{
				continue;
			}
			int id = o.regionId != 0 ? o.regionId : regionId;
			int worldX = ((id >>> 8) << 6) + o.regionX;
			int worldY = ((id & 0xFF) << 6) + o.regionY;
			out.add(new Marker(worldX, worldY, o.z, o.id, o.name, o.color, o.fillColor,
				ObjectStyle.own(o.hull, o.outline, o.clickbox, o.tile)));
		}
		return out;
	}
}
