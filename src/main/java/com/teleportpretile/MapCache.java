package com.teleportpretile;

import com.teleportpretile.cache.Locs;
import com.teleportpretile.cache.ObjectModelDef;
import com.teleportpretile.cache.Terrain;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.IndexDataBase;

/**
 * The game's own map and object data for places that aren't loaded yet, read from the client's cache through the
 * RuneLite API ({@link Client#getIndex}, {@link Client#getIndexConfig}): each region's ground and placed objects, and
 * object definitions. Read only. Call on the client thread.
 *
 * <p>The client may not have a file in memory yet: then the read gives nothing this time and is tried again on a later
 * call (the preview is rebuilt for a few ticks until everything has been read). What was read is kept for the most
 * recent regions and objects only.
 */
@Slf4j
@Singleton
class MapCache
{
	/** The cache index of the maps: one archive per region, file 0 its ground and file 1 its placed objects. */
	private static final int MAPS_INDEX = 5;
	/** The config index's archive of object definitions, one file per object id. */
	private static final int OBJECTS_ARCHIVE = 6;
	/**
	 * Regions kept: a preview at the longest draw distance (100 tiles each way) reaches into at most 16. Measured over
	 * the whole game cache, 16 of the busiest regions take about 3 MB kept this way (ground 0.8, objects 2); 16
	 * typical ones under 1.
	 */
	private static final int KEEP_REGIONS = 16;
	/** Object definitions kept: a few dozen bytes each. */
	private static final int KEEP_OBJECTS = 256;

	private final Client client;
	private final Map<Integer, Optional<Terrain>> terrain = recent(KEEP_REGIONS);
	private final Map<Integer, Optional<Locs>> locs = recent(KEEP_REGIONS);
	private final Map<Integer, Optional<ObjectModelDef>> objects = recent(KEEP_OBJECTS);
	/**
	 * How many reads found the client without the file in memory (yet): compared before and after building a preview
	 * to know whether to build it again.
	 */
	@Getter
	private int misses;

	@Inject
	MapCache(Client client)
	{
		this.client = client;
	}

	void clear()
	{
		terrain.clear();
		locs.clear();
		objects.clear();
	}

	/** Counts a read of the game's data (a model) that found nothing in memory yet. */
	void miss()
	{
		misses++;
	}

	/** The region's ground; null when the client hasn't got it (now) or it can't be read. */
	Terrain terrain(int regionId)
	{
		Optional<Terrain> known = terrain.get(regionId);
		if (known != null)
		{
			return known.orElse(null);
		}
		byte[] file = file(MAPS_INDEX, regionId, 0);
		if (file == null)
		{
			return null;
		}
		Terrain t;
		try
		{
			t = Terrain.decode(regionId, file);
		}
		catch (IllegalArgumentException e)
		{
			log.debug("region {}: unreadable ground", regionId, e);
			t = null;
		}
		terrain.put(regionId, Optional.ofNullable(t));
		return t;
	}

	/** The objects placed in the region; null when the client hasn't got them (now) or they can't be read. */
	Locs locs(int regionId)
	{
		Optional<Locs> known = locs.get(regionId);
		if (known != null)
		{
			return known.orElse(null);
		}
		byte[] file = file(MAPS_INDEX, regionId, 1);
		if (file == null)
		{
			return null;
		}
		Locs l;
		try
		{
			l = Locs.decode(file);
		}
		catch (IllegalArgumentException e)
		{
			log.debug("region {}: unreadable objects", regionId, e);
			l = null;
		}
		locs.put(regionId, Optional.ofNullable(l));
		return l;
	}

	/** The object's model details; null when the client hasn't got them (now) or they can't be read. */
	ObjectModelDef object(int objectId)
	{
		Optional<ObjectModelDef> known = objects.get(objectId);
		if (known != null)
		{
			return known.orElse(null);
		}
		byte[] file = load(client.getIndexConfig(), OBJECTS_ARCHIVE, objectId);
		if (file == null)
		{
			misses++;
			return null;
		}
		ObjectModelDef d = ObjectModelDef.decode(file);
		if (d == null)
		{
			log.debug("object {}: definition holds something this plugin can't read; drawn as its tiles", objectId);
		}
		objects.put(objectId, Optional.ofNullable(d));
		return d;
	}

	private byte[] file(int index, int archive, int file)
	{
		byte[] data = load(client.getIndex(index), archive, file);
		if (data == null)
		{
			misses++;
		}
		return data;
	}

	/** A file from the client's cache; null when it isn't there (yet) or the client refuses the read. */
	private static byte[] load(IndexDataBase index, int archive, int file)
	{
		if (index == null)
		{
			return null;
		}
		try
		{
			return index.loadData(archive, file);
		}
		catch (RuntimeException e)
		{
			log.debug("cache read {}/{} failed", archive, file, e);
			return null;
		}
	}

	private static <V> Map<Integer, V> recent(int keep)
	{
		return new LinkedHashMap<Integer, V>(16, 0.75f, true)
		{
			@Override
			protected boolean removeEldestEntry(Map.Entry<Integer, V> eldest)
			{
				return size() > keep;
			}
		};
	}
}
