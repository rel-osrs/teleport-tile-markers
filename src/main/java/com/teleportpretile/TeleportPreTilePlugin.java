package com.teleportpretile;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.inject.Provides;
import com.teleportpretile.data.ClickedName;
import com.teleportpretile.data.DialogKeys;
import com.teleportpretile.cache.CacheGround;
import com.teleportpretile.cache.Locs;
import com.teleportpretile.cache.ObjectModelDef;
import com.teleportpretile.cache.Terrain;
import com.teleportpretile.data.FairyRings;
import com.teleportpretile.data.Footprint;
import com.teleportpretile.data.HouseLayout;
import com.teleportpretile.data.LastDestination;
import com.teleportpretile.data.ObjectStyle;
import com.teleportpretile.data.Teleport;
import com.teleportpretile.data.TeleportCatalog;
import com.teleportpretile.data.TeleportTracker;
import com.teleportpretile.data.TileHeights;
import com.teleportpretile.data.Text;
import com.teleportpretile.render.Blink;
import com.teleportpretile.render.ObjectPlacement;
import com.teleportpretile.render.ObjectShape;
import com.teleportpretile.render.OverrideWhen;
import java.awt.Color;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.inject.Inject;
import lombok.Getter;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.DecorativeObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.GameState;
import net.runelite.api.Model;
import net.runelite.api.ModelData;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ClientTick;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.GraphicChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

@Slf4j
@PluginDescriptor(
	name = "Teleport Tile Markers",
	description = "Draws marked tiles and objects before you arrive",
	tags = {"teleport", "tile", "marker", "ground", "destination", "pre"}
)
public class TeleportPreTilePlugin extends Plugin implements KeyListener
{
	/** Game ticks a dialog or list opened by a teleport item stays open for the choice to count. */
	private static final int CHOICE_TICKS = 100;
	/** A landing further than this from the teleport's destination (in tiles) wasn't that teleport. */
	private static final int LANDING_TILES = 12;
	private static final int HALF_TILE = Perspective.LOCAL_HALF_TILE_SIZE;

	/**
	 * The teleport in progress and the destination markers to draw for it, placed around (centerX, centerY), the tile
	 * the player will land on. For the house or another instance these are scene tiles of it as last seen, not
	 * world tiles. {@code objects}: the marked objects there, in the same tiles. {@code heights}: the ground's height at
	 * the markers, from the game's cache (or learned on an earlier trip where the cache can't be read); null to draw
	 * them flat. {@code complete}: false when some of the game's data wasn't available yet, so the preview is built
	 * again on the next tick ({@code attempt} counts the tries).
	 */
	@Value
	static class Ghost
	{
		TeleportTracker tracker;
		List<GroundMarkerReader.Marker> markers;
		List<ObjectPreview> objects;
		int centerX;
		int centerY;
		TileHeights heights;
		boolean complete;
		int attempt;
	}

	/**
	 * A marked object to draw for a trip: the tiles it stands on, its own colours from the Object Markers plugin (null:
	 * that plugin's defaults), the {@link ObjectStyle} flags to draw it with, and its model placed from the game's
	 * cache (null when it isn't known: then every style is drawn as its tiles).
	 */
	@Value
	static class ObjectPreview
	{
		Footprint footprint;
		Color borderColor;
		Color fillColor;
		int styles;
		ObjectShape shape;
	}

	/**
	 * Most model vertices one preview holds, all its objects together (about 36 bytes each with their triangles, so
	 * under 2 MB); objects past it are drawn as their tiles. An object averages a few hundred vertices; the biggest in
	 * the game has about 5,500.
	 */
	static final int MAX_PREVIEW_VERTICES = 50_000;
	/** Vertices in the preview being built (client thread only). */
	private int previewVertices;

	/** Ticks the preview is built again while some of the game's data isn't available yet. */
	private static final int MAX_ATTEMPTS = 10;


	/**
	 * The destination's markers flashing on their real tiles after a trip on which the plugin learned something (the
	 * house's layout, what a "last destination" means), so the player sees it was saved. Markers in world tiles, or
	 * scene tiles for the house.
	 */
	@Value
	static class Learned
	{
		List<GroundMarkerReader.Marker> markers;
		boolean sceneTiles;
		Blink blink;
	}

	/** Per-account config key for the player's house as last seen (see HouseLayout). */
	private static final String HOUSE_KEY = "houseLayout";
	/**
	 * Per-account config key prefix, then a teleport's id, for the instance that teleport landed in last time (a
	 * HouseLayout with one entry): most instances are built the same way every time, so the player's markers in it
	 * can be placed before arriving, as for the house.
	 */
	private static final String INSTANCE_PREFIX = "instance.";
	private static final String INSTANCE_ENTRY = "arrival";
	/**
	 * Per-account config key prefix, then a landing tile "x_y_plane", for the ground's height at the marked tiles
	 * around it (see TileHeights), learned on arrival.
	 */
	private static final String HEIGHTS_PREFIX = "heights.";

	@Inject
	private Client client;
	@Inject
	private ClientThread clientThread;
	@Inject
	private OverlayManager overlayManager;
	@Inject
	private KeyManager keyManager;
	@Inject
	private ConfigManager configManager;
	@Inject
	private TeleportPreTileConfig config;
	@Inject
	private TeleportPreTileOverlay overlay;
	@Inject
	private TeleportPreTileMinimapOverlay minimapOverlay;
	@Inject
	private GroundMarkerReader groundMarkers;
	@Inject
	private ObjectMarkerReader objectMarkers;
	@Inject
	private MapCache mapCache;
	@Inject
	private Gson gson;


	private TeleportCatalog catalog;

	/** Read by the overlay on the render thread. */
	@Getter
	private volatile Ghost ghost;
	/** Read by the overlay on the render thread. */
	@Getter
	private volatile Learned learned;
	private boolean spotAnimSeen;

	/** Teleports whose dialog or list is open ("Rub" on a glory), waiting for the destination to be picked. */
	private volatile List<Teleport> opened = Collections.emptyList();
	private int openedTick;
	/**
	 * The open chat dialog's texts by child index, and the open list's entries, for picking one with a key; read on
	 * the key thread.
	 */
	private volatile String[] chatEntries;
	private volatile List<String> listEntries = Collections.emptyList();

	@Provides
	TeleportPreTileConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(TeleportPreTileConfig.class);
	}

	@Override
	protected void startUp() throws IOException
	{
		forgetRetiredSettings();
		if (catalog == null)
		{
			try (InputStream in = TeleportPreTilePlugin.class.getResourceAsStream("teleports.tsv"))
			{
				if (in == null)
				{
					throw new IOException("teleports.tsv is missing from the plugin");
				}
				catalog = TeleportCatalog.load(in);
			}
			log.debug("loaded {} teleports", catalog.all().size());
		}
		overlayManager.add(overlay);
		overlayManager.add(minimapOverlay);
		keyManager.registerKeyListener(this);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
		overlayManager.remove(minimapOverlay);
		keyManager.unregisterKeyListener(this);
		ghost = null;
		learned = null;
		settling = null;
		clearOpened();
		groundMarkers.invalidate();
		objectMarkers.invalidate();
		mapCache.clear();
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked e)
	{
		String option = e.getMenuOption();
		int itemId = e.getItemId();
		String target = ClickedName.of(e.getMenuTarget(),
			() -> itemId > 0 ? client.getItemDefinition(itemId).getName() : null,
			() -> e.getWidget() != null ? e.getWidget().getName() : null,
			() -> objectName(e),
			() -> e.getMenuEntry().getNpc() != null ? e.getMenuEntry().getNpc().getName() : null);

		Ghost g = ghost;
		if (g != null && g.getTracker().getTeleport().getKind() != Teleport.Kind.TELEPORT
			&& Text.clean(option).equalsIgnoreCase("Walk here"))
		{
			// walked off instead of boarding; a teleport is kept, as the player may click ahead where they will land
			ghost = null;
		}

		// fairy rings: the dials' code, sent with the interface's Confirm button, or a ring's own option
		String ring = e.getParam1() == InterfaceID.Fairyrings.CONFIRM
			? FairyRings.code(client.getVarbitValue(VarbitID.FAIRYRING_1), client.getVarbitValue(VarbitID.FAIRYRING_2),
				client.getVarbitValue(VarbitID.FAIRYRING_3))
			: FairyRings.codeOfOption(option, target);
		if (ring != null)
		{
			begin(catalog.fairyRing(ring));
			return;
		}

		if (!opened.isEmpty())
		{
			List<String> texts = new ArrayList<>(4);
			texts.add(option);
			texts.add(target);
			Widget w = e.getWidget();
			if (w != null && w.getText() != null)
			{
				texts.add(w.getText());
			}
			if (w != null && w.getName() != null)
			{
				texts.add(w.getName());
			}
			texts.addAll(rowTexts(e.getParam1(), e.getParam0()));
			for (String text : texts)
			{
				List<Teleport> chosen = TeleportCatalog.chosen(opened, text);
				if (!chosen.isEmpty())
				{
					begin(chosen);
					return;
				}
			}
		}

		LastDestination last = LastDestination.clicked(option, target);
		if (last != null)
		{
			Teleport t = catalog.byId(configManager.getConfiguration(TeleportPreTileConfig.GROUP,
				TeleportPreTileConfig.LAST_DESTINATION_PREFIX + last.key(client.getVarbitValue(last.getVarbit()))));
			if (t != null)
			{
				begin(Collections.singletonList(t));
			}
			return;
		}

		List<Teleport> started = nearPlayer(catalog.started(option, target, itemId));
		if (!started.isEmpty())
		{
			begin(started);
			return;
		}

		List<Teleport> opens = nearPlayer(catalog.opened(option, target, itemId));
		if (!opens.isEmpty())
		{
			opened = opens;
			openedTick = client.getTickCount();
			log.debug("click opened {} teleports: '{}' '{}' item {}", opens.size(), option, target, itemId);
			return;
		}
		if (log.isDebugEnabled())
		{
			// what wasn't taken for a teleport, to find clicks the data names differently from the game
			Widget w = e.getWidget();
			log.debug("click not a teleport: '{}' '{}' item {} id {} p0 {} p1 {} widget text '{}' name '{}'{}", option,
				target, itemId, e.getId(), e.getParam0(), e.getParam1(), w == null ? null : w.getText(),
				w == null ? null : w.getName(), opened.isEmpty() ? "" : " (a list of " + opened.size() + " is open)");
		}
	}

	/** The clicked object's name (as the player sees it, for objects that change with varbits), or null. */
	private String objectName(MenuOptionClicked e)
	{
		if (!e.getMenuAction().name().startsWith("GAME_OBJECT_"))
		{
			return null;
		}
		ObjectComposition def = client.getObjectDefinition(e.getId());
		if (def != null && def.getImpostorIds() != null)
		{
			ObjectComposition shown = def.getImpostor();
			def = shown != null ? shown : def;
		}
		return def != null ? def.getName() : null;
	}

	/** Picking a dialog option or list entry with its key, as most players do. */
	@Override
	public void keyPressed(KeyEvent e)
	{
		if (opened.isEmpty())
		{
			return;
		}
		char c = e.getKeyChar();
		// a key the game's list fixes for a choice (the house jewellery box, spirit trees) picks it outright
		List<Teleport> keyed = TeleportCatalog.chosenByKey(opened, c);
		if (!keyed.isEmpty())
		{
			clientThread.invoke(() -> begin(keyed));
			return;
		}
		// either kind may be a leftover from an earlier dialog: the one whose entry is a choice of the opened item wins
		String chat = DialogKeys.chatOption(chatEntries, c);
		String list = DialogKeys.listEntry(listEntries, c);
		if (chat == null && list == null)
		{
			return;
		}
		clientThread.invoke(() ->
		{
			for (String entry : new String[]{chat, list})
			{
				List<Teleport> chosen = entry == null ? Collections.emptyList() : TeleportCatalog.chosen(opened, entry);
				if (!chosen.isEmpty())
				{
					begin(chosen);
					return;
				}
			}
		});
	}

	@Override
	public void keyTyped(KeyEvent e)
	{
	}

	@Override
	public void keyReleased(KeyEvent e)
	{
	}

	@Subscribe
	public void onClientTick(ClientTick e)
	{
		if (opened.isEmpty())
		{
			return;
		}
		// Keep the open dialog's entries ready for the key listener, which runs off the client thread and may run
		// after the game has already closed the dialog.
		String[] chat = byIndex(client.getWidget(InterfaceID.Chatmenu.OPTIONS));
		if (chat != null)
		{
			chatEntries = chat;
		}
		List<String> list = texts(client.getWidget(InterfaceID.Menu.LJ_LAYER1));
		if (list.isEmpty())
		{
			list = texts(client.getWidget(InterfaceID.TelenexusTeleport.TEXT1));
		}
		if (!list.isEmpty())
		{
			listEntries = list;
		}
	}

	/**
	 * The texts shown on the row clicked in a list whose rows are blank click boxes with the texts in a layer of
	 * their own, as in the house portal nexus: the clicked row's own child, and the texts level with it.
	 */
	private List<String> rowTexts(int widgetId, int row)
	{
		List<String> out = new ArrayList<>();
		if (widgetId != InterfaceID.TelenexusTeleport.ROWS1 || row < 0)
		{
			return out;
		}
		Widget rows = client.getWidget(widgetId);
		Widget clicked = rows == null ? null : rows.getChild(row);
		Widget[] texts = children(client.getWidget(InterfaceID.TelenexusTeleport.TEXT1));
		if (texts == null)
		{
			return out;
		}
		if (row < texts.length && texts[row] != null && texts[row].getText() != null)
		{
			out.add(texts[row].getText());
		}
		if (clicked != null)
		{
			int top = clicked.getRelativeY();
			int bottom = top + Math.max(clicked.getHeight(), 1);
			for (Widget t : texts)
			{
				int mid = t == null ? -1 : t.getRelativeY() + t.getHeight() / 2;
				if (t != null && t.getText() != null && mid >= top && mid < bottom)
				{
					out.add(t.getText());
				}
			}
		}
		log.debug("portal nexus row {}: {}", row, out);
		return out;
	}

	private static Widget[] children(Widget parent)
	{
		if (parent == null || parent.isHidden())
		{
			return null;
		}
		return parent.getDynamicChildren();
	}

	/** The children's texts by child index (null where a child has no text), or null when there are none. */
	private static String[] byIndex(Widget parent)
	{
		Widget[] children = children(parent);
		if (children == null || children.length == 0)
		{
			return null;
		}
		String[] out = new String[children.length];
		boolean any = false;
		for (Widget w : children)
		{
			String t = w == null ? null : Text.clean(w.getText());
			if (t != null && !t.isEmpty() && w.getIndex() >= 0 && w.getIndex() < out.length)
			{
				out[w.getIndex()] = t;
				any = true;
			}
		}
		return any ? out : null;
	}

	private static List<String> texts(Widget parent)
	{
		Widget[] children = children(parent);
		if (children == null)
		{
			return Collections.emptyList();
		}
		List<String> out = new ArrayList<>(children.length);
		for (Widget w : children)
		{
			String t = w == null ? null : Text.clean(w.getText());
			if (t != null && !t.isEmpty())
			{
				out.add(t);
			}
		}
		return out;
	}

	@Subscribe
	public void onGraphicChanged(GraphicChanged e)
	{
		if (ghost != null && e.getActor() == client.getLocalPlayer())
		{
			spotAnimSeen = true;
		}
	}

	@Subscribe
	public void onGameTick(GameTick e)
	{
		int tick = client.getTickCount();
		if (!opened.isEmpty() && tick - openedTick > CHOICE_TICKS)
		{
			clearOpened();
		}

		if (settling != null)
		{
			settle(tick);
		}

		Ghost g = ghost;
		Player player = client.getLocalPlayer();
		if (g == null || player == null)
		{
			return;
		}
		WorldPoint at = player.getWorldLocation();
		TeleportTracker.Result result = g.getTracker().tick(tick, at.getX(), at.getY(), at.getPlane(),
			player.getAnimation(), spotAnimSeen);
		if (result == TeleportTracker.Result.ARRIVED)
		{
			ghost = null;
			Teleport t = g.getTracker().getTeleport();
			if (rememberLastDestination(g.getTracker()))
			{
				learned = new Learned(markersFor(t), false, new Blink(System.currentTimeMillis()));
			}
			// the house (and other instances) may first put the player somewhere while it loads and move them a tick
			// or two later: the arrival tile is taken once they stay put
			settling = new Settling(t, t.isHouse() ? HOUSE_KEY : INSTANCE_PREFIX + t.getId(),
				t.isHouse() ? t.getHouseEntry() : INSTANCE_ENTRY, !t.isHouse(), tick);
			settle(tick);
		}
		else if (result == TeleportTracker.Result.CANCELLED)
		{
			ghost = null;
		}
		else if (!g.isComplete() && g.getAttempt() < MAX_ATTEMPTS)
		{
			// some of the game's data wasn't in memory yet; the client loads it on asking
			ghost = ghostFor(g.getTracker(), g.getAttempt() + 1);
		}
	}

	/** A trip's arrival waiting for the player to stay put before the instance and arrival tile are remembered. */
	private static final class Settling
	{
		final Teleport teleport;
		final String key;
		final String entry;
		final boolean forgetIfNot;
		final int startTick;
		int lastX = Integer.MIN_VALUE;
		int lastY = Integer.MIN_VALUE;
		int lastPlane = -1;
		int stillTicks;

		Settling(Teleport teleport, String key, String entry, boolean forgetIfNot, int startTick)
		{
			this.teleport = teleport;
			this.key = key;
			this.entry = entry;
			this.forgetIfNot = forgetIfNot;
			this.startTick = startTick;
		}
	}

	/**
	 * Ticks the player must stay on one tile after arriving for that to be the arrival tile. In game the house puts the
	 * player on a loading tile for one tick and then on the real one, so one still tick is enough.
	 */
	private static final int SETTLE_TICKS = 1;
	/** Gives up on settling after this many ticks (the player walked straight off). */
	private static final int SETTLE_MAX_TICKS = 8;

	private Settling settling;

	private void settle(int tick)
	{
		Settling st = settling;
		Player player = client.getLocalPlayer();
		WorldView wv = client.getTopLevelWorldView();
		if (st == null || player == null || wv == null || player.getLocalLocation() == null
			|| client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		LocalPoint lp = player.getLocalLocation();
		int x = lp.getSceneX();
		int y = lp.getSceneY();
		int plane = wv.getPlane();
		log.debug("{} ({}): tick {} after arriving, scene tile {},{} plane {}{}", st.key, st.entry, tick - st.startTick,
			x, y, plane, wv.isInstance() ? " (instance)" : "");
		boolean jumped = st.lastPlane != plane || Math.max(Math.abs(x - st.lastX), Math.abs(y - st.lastY)) > 0;
		st.lastX = x;
		st.lastY = y;
		st.lastPlane = plane;
		st.stillTicks = jumped ? 0 : st.stillTicks + 1;
		if (st.stillTicks < SETTLE_TICKS && tick - st.startTick < SETTLE_MAX_TICKS)
		{
			return;
		}
		settling = null;
		if (st.stillTicks < SETTLE_TICKS)
		{
			log.debug("{} ({}): the player kept moving after arriving; not saved", st.key, st.entry);
			return;
		}
		if (!st.teleport.isHouse() && !wv.isInstance())
		{
			learnHeights(st.teleport, wv);
		}
		boolean saved = rememberInstance(st.key, st.entry, st.forgetIfNot);
		learnInstanceObjects(st.key, st.entry);
		if (saved)
		{
			HouseLayout layout = loadLayout(st.key);
			int[] arrivedAt = layout == null ? null : layout.entry(st.entry);
			if (arrivedAt != null)
			{
				learned = new Learned(houseMarkers(layout, arrivedAt), true, new Blink(System.currentTimeMillis()));
			}
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		GameState s = e.getGameState();
		if (s == GameState.LOGIN_SCREEN || s == GameState.HOPPING || s == GameState.CONNECTION_LOST)
		{
			ghost = null;
			learned = null;
			settling = null;
			clearOpened();
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (GroundMarkerReader.GROUP.equals(e.getGroup()) && e.getKey().startsWith("region_"))
		{
			groundMarkers.invalidate();
			refreshMarkers();
		}
		else if (ObjectMarkerReader.GROUP.equals(e.getGroup()))
		{
			// a marked object, or Object Markers' default styles
			objectMarkers.invalidate();
			refreshMarkers();
		}
		else if (TeleportPreTileConfig.GROUP.equals(e.getGroup())
			&& ("drawDistance".equals(e.getKey())
			|| TeleportPreTileConfig.SHOW_TILE_MARKERS.equals(e.getKey())
			|| TeleportPreTileConfig.SHOW_OBJECT_MARKERS.equals(e.getKey())))
		{
			refreshMarkers();
		}
		else if (TeleportPreTileConfig.GROUP.equals(e.getGroup()) && TeleportPreTileConfig.FORGET_LEARNED.equals(e.getKey())
			&& "true".equals(e.getNewValue()))
		{
			// the panel has already asked (the setting's warning); forget, then untick the box again
			clientThread.invoke(this::forgetLearned);
		}
	}

	/**
	 * Forgets everything learned on trips for this account: the house's layout, the instances, the ground's heights,
	 * and what each item's "last destination" means. The player's tile markers are not touched.
	 */
	private void forgetLearned()
	{
		String group = TeleportPreTileConfig.GROUP;
		int forgotten = 0;
		String profile = configManager.getRSProfileKey();
		if (profile != null)
		{
			for (String key : configManager.getRSProfileConfigurationKeys(group, profile, ""))
			{
				if (key.equals(HOUSE_KEY) || key.startsWith(INSTANCE_PREFIX) || key.startsWith(HEIGHTS_PREFIX))
				{
					configManager.unsetRSProfileConfiguration(group, key);
					forgotten++;
				}
			}
		}
		for (String full : configManager.getConfigurationKeys(group + "." + TeleportPreTileConfig.LAST_DESTINATION_PREFIX))
		{
			configManager.unsetConfiguration(group, full.substring(group.length() + 1));
			forgotten++;
		}
		ghost = null;
		learned = null;
		settling = null;
		// untick the box again; an open settings panel shows it unticked once it is reopened
		configManager.setConfiguration(group, TeleportPreTileConfig.FORGET_LEARNED, false);
		log.debug("forgot {} learned entries", forgotten);
	}

	/** The candidates with the rides boarded somewhere else than near the player left out. */
	private List<Teleport> nearPlayer(List<Teleport> candidates)
	{
		Player player = client.getLocalPlayer();
		if (player == null || candidates.isEmpty())
		{
			return candidates;
		}
		WorldPoint at = player.getWorldLocation();
		return TeleportCatalog.near(candidates, at.getX(), at.getY(), at.getPlane());
	}

	/** Starts showing the destination of the one teleport these candidates resolve to, if they resolve. */
	private void begin(List<Teleport> candidates)
	{
		clearOpened();
		Teleport t = TeleportCatalog.resolve(candidates, client::getVarbitValue);
		Player player = client.getLocalPlayer();
		if (t == null || player == null)
		{
			return;
		}
		WorldPoint at = player.getWorldLocation();
		TeleportTracker tracker = new TeleportTracker(t, client.getTickCount(), at.getX(), at.getY(), at.getPlane(),
			player.getAnimation());
		spotAnimSeen = false;
		learned = null;
		settling = null;
		ghost = ghostFor(tracker);
		log.debug("teleport {} to {},{},{}", t.getName(), t.getX(), t.getY(), t.getPlane());
	}

	private Ghost ghostFor(TeleportTracker tracker)
	{
		return ghostFor(tracker, 1);
	}

	/** The markers to draw for this trip and the tile they are placed around. Call on the client thread. */
	private Ghost ghostFor(TeleportTracker tracker, int attempt)
	{
		previewVertices = 0;
		Teleport t = tracker.getTeleport();
		if (!t.isHouse())
		{
			// a teleport into an instance: the instance as it was last time, if it went to one before
			HouseLayout instance = loadLayout(INSTANCE_PREFIX + t.getId());
			int[] at = instance == null ? null : instance.entry(INSTANCE_ENTRY);
			if (at != null)
			{
				int missesBefore = mapCache.getMisses();
				List<GroundMarkerReader.Marker> markers = houseMarkers(instance, at);
				List<ObjectPreview> objects = houseObjects(instance, at);
				log.debug("instance: {} markers and {} objects around scene tile {},{} plane {}", markers.size(),
					objects.size(), at[0], at[1], at[2]);
				return new Ghost(tracker, markers, objects, at[0], at[1], null, mapCache.getMisses() == missesBefore,
					attempt);
			}
			return worldGhost(tracker, attempt);
		}
		// the house: the markers of the house as last seen, around the tile the player arrived on then. The first
		// trip shows nothing (tracked all the same, so the layout is learned when the player lands)
		HouseLayout house = loadLayout(HOUSE_KEY);
		int[] at = house == null ? null : house.entry(t.getHouseEntry());
		if (at == null)
		{
			log.debug("house ({}): layout not seen yet, learning it on arrival", t.getHouseEntry());
			return new Ghost(tracker, Collections.emptyList(), Collections.emptyList(), 0, 0, null, true, attempt);
		}
		int missesBefore = mapCache.getMisses();
		List<GroundMarkerReader.Marker> markers = houseMarkers(house, at);
		List<ObjectPreview> objects = houseObjects(house, at);
		log.debug("house ({}): {} markers and {} objects around scene tile {},{} plane {}", t.getHouseEntry(),
			markers.size(), objects.size(), at[0], at[1], at[2]);
		return new Ghost(tracker, markers, objects, at[0], at[1], null, mapCache.getMisses() == missesBefore,
			attempt);
	}

	/**
	 * A teleport to the main map: the markers around its landing tile, with the ground's heights and the marked
	 * objects' models from the game's cache. Where the cache's ground can't be read, heights learned on an earlier trip
	 * are used.
	 */
	private Ghost worldGhost(TeleportTracker tracker, int attempt)
	{
		Teleport t = tracker.getTeleport();
		int missesBefore = mapCache.getMisses();
		CacheGround ground = new CacheGround(mapCache::terrain);
		int plane = t.getPlane();
		Integer middle = TileHeights.middle(t.getX(), t.getY(), (x, y, c) -> ground.corner(x, y, plane, c));
		List<GroundMarkerReader.Marker> markers = markersFor(t);
		List<ObjectPreview> objects = objectsFor(t, ground, middle);
		TileHeights heights;
		if (middle != null)
		{
			List<int[]> tiles = new ArrayList<>();
			for (GroundMarkerReader.Marker m : markers)
			{
				tiles.add(new int[]{m.getX(), m.getY()});
			}
			for (ObjectPreview o : objects)
			{
				Collections.addAll(tiles, o.getFootprint().tiles());
			}
			heights = TileHeights.learn(t.getX(), t.getY(), tiles.toArray(new int[0][]),
				(x, y, c) -> ground.corner(x, y, plane, c));
		}
		else
		{
			heights = loadHeights(t);
		}
		boolean complete = mapCache.getMisses() == missesBefore;
		log.debug("{}: {} markers, {} objects, heights from {}{}", t.getName(), markers.size(), objects.size(),
			middle != null ? "the cache" : heights != null ? "an earlier trip" : "nowhere (flat)",
			complete ? "" : " (some data not in memory yet, try " + attempt + ")");
		return new Ghost(tracker, markers, objects, t.getX(), t.getY(), heights, complete, attempt);
	}

	/**
	 * The player's marked tiles in the house, as scene tiles of the house as last seen: each marker is saved at its
	 * room template's tile, and shows wherever that template is placed (as the Tile Markers plugin draws them).
	 */
	private List<GroundMarkerReader.Marker> houseMarkers(HouseLayout house, int[] at)
	{
		if (!config.showTileMarkers())
		{
			return Collections.emptyList();
		}
		int range = config.drawDistance();
		List<GroundMarkerReader.Marker> out = new ArrayList<>();
		for (HouseLayout.Placement p : house.placements(at[2]))
		{
			for (GroundMarkerReader.Marker m : groundMarkers.around(p.templateX + 3, p.templateY + 3, p.templatePlane, 4))
			{
				if (!p.holds(m.getX(), m.getY(), m.getPlane()))
				{
					continue;
				}
				int[] scene = p.toScene(m.getX(), m.getY());
				if (Math.abs(scene[0] - at[0]) <= range && Math.abs(scene[1] - at[1]) <= range)
				{
					out.add(new GroundMarkerReader.Marker(scene[0], scene[1], at[2], m.getColor(), m.getLabel()));
				}
			}
		}
		return out;
	}

	/**
	 * The player's marked objects in the house (or another instance), in scene tiles of it as last seen: Object Markers
	 * saves them at their room template's tile, as Tile Markers does. An object seen on an earlier visit is drawn with
	 * its model, placed as it was then; one not seen yet as the tiles it stands on. Call on the client thread.
	 */
	private List<ObjectPreview> houseObjects(HouseLayout house, int[] at)
	{
		if (!config.showObjectMarkers())
		{
			return Collections.emptyList();
		}
		int range = config.drawDistance();
		List<ObjectPreview> out = new ArrayList<>();
		for (HouseLayout.Placement p : house.placements(at[2]))
		{
			for (ObjectMarkerReader.Marker m : objectMarkers.around(p.templateX + 3, p.templateY + 3, p.templatePlane, 4))
			{
				if (!p.holds(m.getX(), m.getY(), m.getPlane()))
				{
					continue;
				}
				int[] scene = p.toScene(m.getX(), m.getY());
				if (Math.abs(scene[0] - at[0]) <= range && Math.abs(scene[1] - at[1]) <= range)
				{
					ObjectComposition def = client.getObjectDefinition(m.getObjectId());
					// looked for on an earlier visit and not there: Object Markers doesn't draw it either
					if (shownAsMarked(def, m) && !house.isMissing(m.getObjectId(), scene[0], scene[1], at[2]))
					{
						out.add(houseObject(house, at, m, def, scene[0], scene[1]));
					}
				}
			}
		}
		return out;
	}

	/**
	 * One marked object in an instance, its middle on this scene tile: its model as the player saw it there on an
	 * earlier visit (an instance's objects aren't in the game's map data), or its tiles from its size alone when it
	 * wasn't seen yet.
	 */
	private ObjectPreview houseObject(HouseLayout house, int[] at, ObjectMarkerReader.Marker m, ObjectComposition def,
		int sceneX, int sceneY)
	{
		int styles = styles(m);
		int[] seen = house.object(m.getObjectId(), sceneX, sceneY, at[2]);
		ObjectModelDef baseDef = seen == null ? null : mapCache.object(m.getObjectId());
		if (baseDef == null)
		{
			Footprint f = Footprint.of(sceneX, sceneY, def.getSizeX(), def.getSizeY());
			return new ObjectPreview(f, m.getBorderColor(), m.getFillColor(), styles, null);
		}
		int x = seen[4];
		int y = seen[5];
		int type = seen[6];
		int orientation = seen[7];
		double base = seen[8];
		Footprint f = ObjectPlacement.footprint(baseDef, type, orientation, x, y);
		ObjectShape shape = null;
		if ((styles & ~ObjectStyle.TILE) != 0)
		{
			// an instance's ground is drawn flat: the height it stood at, relative to the arrival tile's
			int middle = at.length > 3 ? at[3] : seen[8];
			shape = model(shownId(m, def), type, orientation, x, y, new ObjectShape(at[0], at[1], middle), base,
				(ux, uy) -> base);
		}
		return new ObjectPreview(f, m.getBorderColor(), m.getFillColor(), styles, shape);
	}

	/** The id of the object as the player sees it now (a multiloc's current form). */
	private static int shownId(ObjectMarkerReader.Marker m, ObjectComposition def)
	{
		ObjectComposition shown = def.getImpostorIds() != null ? def.getImpostor() : def;
		return shown == null ? m.getObjectId() : shown.getId();
	}

	/**
	 * The player's marked objects around this teleport's landing spot, each found among the objects the game's map
	 * places there (for which way it faces) with its model. Call on the client thread.
	 *
	 * @param middle the landing tile's middle height from the cache; null when the cache's ground isn't available
	 */
	private List<ObjectPreview> objectsFor(Teleport t, CacheGround ground, Integer middle)
	{
		if (!config.showObjectMarkers())
		{
			return Collections.emptyList();
		}
		List<ObjectPreview> out = new ArrayList<>();
		for (ObjectMarkerReader.Marker m : objectMarkers.around(t.getX(), t.getY(), t.getPlane(), config.drawDistance()))
		{
			ObjectComposition def = client.getObjectDefinition(m.getObjectId());
			if (!shownAsMarked(def, m))
			{
				continue;
			}
			out.addAll(placed(m, def, t, ground, middle));
		}
		return out;
	}

	/**
	 * Whether Object Markers draws this marked object as it is now: an object that changes with the player's progress
	 * (a multiloc) is drawn only while it has the name it had when it was marked.
	 */
	private static boolean shownAsMarked(ObjectComposition def, ObjectMarkerReader.Marker m)
	{
		if (def == null)
		{
			return false;
		}
		if (def.getImpostorIds() == null)
		{
			return true;
		}
		ObjectComposition shown = def.getImpostor();
		String name = shown == null ? null : shown.getName();
		return name != null && !name.isEmpty() && !"null".equals(name) && name.equals(m.getName());
	}

	/** The styles to draw an object with: its own, or the Object Markers settings. */
	private int styles(ObjectMarkerReader.Marker m)
	{
		int defaults = (objectIndicatorSetting("highlightHull", true) ? ObjectStyle.HULL : 0)
			| (objectIndicatorSetting("highlightOutline", false) ? ObjectStyle.OUTLINE : 0)
			| (objectIndicatorSetting("highlightClickbox", false) ? ObjectStyle.CLICKBOX : 0)
			| (objectIndicatorSetting("highlightTile", false) ? ObjectStyle.TILE : 0);
		return ObjectStyle.shown(m.getStyles(), defaults);
	}

	private boolean objectIndicatorSetting(String key, boolean otherwise)
	{
		Boolean v = configManager.getConfiguration(ObjectMarkerReader.GROUP, key, Boolean.class);
		return v != null ? v : otherwise;
	}

	/**
	 * The marked object as the game's map places it: found among the objects of its region by its id and the tile
	 * Object Markers saved (the tile under its middle), with its model placed. When it isn't found there (an object the
	 * game spawns later, or map data not available), it is drawn as its tiles from its size alone.
	 */
	private List<ObjectPreview> placed(ObjectMarkerReader.Marker m, ObjectComposition def, Teleport t,
		CacheGround ground, Integer middle)
	{
		int styles = styles(m);
		ObjectModelDef baseDef = mapCache.object(m.getObjectId());
		List<ObjectPreview> out = new ArrayList<>();
		if (baseDef != null)
		{
			for (int[] loc : locsAt(m, baseDef))
			{
				int x = loc[0];
				int y = loc[1];
				int type = loc[2];
				int orientation = loc[3];
				Footprint f = ObjectPlacement.footprint(baseDef, type, orientation, x, y);
				ObjectShape shape = null;
				if (middle != null && (styles & ~ObjectStyle.TILE) != 0)
				{
					shape = shape(shownId(m, def), type, orientation, x, y, f, m.getPlane(), t, ground, middle);
				}
				out.add(new ObjectPreview(f, m.getBorderColor(), m.getFillColor(), styles, shape));
			}
		}
		if (out.isEmpty())
		{
			out.add(new ObjectPreview(Footprint.of(m.getX(), m.getY(), def.getSizeX(), def.getSizeY()),
				m.getBorderColor(), m.getFillColor(), styles, null));
		}
		return out;
	}

	/**
	 * The map's placements of this marked object: {world x, world y, type, orientation} of each object with its id
	 * whose middle tile is the saved tile, on the saved plane (bridges counted, as the player saw them).
	 */
	private List<int[]> locsAt(ObjectMarkerReader.Marker m, ObjectModelDef baseDef)
	{
		List<int[]> out = new ArrayList<>();
		// the object's south-west tile is at most its size west and south of its middle
		int reach = Math.max(baseDef.getSizeX(), baseDef.getSizeY());
		for (int rx = (m.getX() - reach) >> 6; rx <= m.getX() >> 6; rx++)
		{
			for (int ry = (m.getY() - reach) >> 6; ry <= m.getY() >> 6; ry++)
			{
				int regionId = rx << 8 | ry;
				Locs locs = mapCache.locs(regionId);
				Terrain terrain = mapCache.terrain(regionId);
				if (locs == null)
				{
					continue;
				}
				for (int i = 0; i < locs.size(); i++)
				{
					if (locs.id(i) != m.getObjectId())
					{
						continue;
					}
					Locs.Loc l = locs.get(i);
					int plane = l.getPlane();
					if (plane > 0 && terrain != null && (terrain.settings(1, l.getX(), l.getY()) & Terrain.BRIDGE) != 0)
					{
						plane--;
					}
					int x = (rx << 6) + l.getX();
					int y = (ry << 6) + l.getY();
					Footprint f = ObjectPlacement.footprint(baseDef, l.getType(), l.getOrientation(), x, y);
					if (plane == m.getPlane() && x + f.getWidth() / 2 == m.getX() && y + f.getHeight() / 2 == m.getY())
					{
						out.add(new int[]{x, y, l.getType(), l.getOrientation()});
					}
				}
			}
		}
		return out;
	}

	/**
	 * The object's models from the game's cache, placed as the map places it, relative to the landing tile; null when
	 * its definition can't be read or it has no model for its type.
	 */
	private ObjectShape shape(int shownId, int type, int orientation, int x, int y, Footprint f, int plane, Teleport t,
		CacheGround ground, int middle)
	{
		// it stands at the mean height of its footprint's corners, just inside them
		Double sw = ground.at(x * 128 + 1, y * 128 + 1, plane);
		Double se = ground.at((x + f.getWidth()) * 128 - 1, y * 128 + 1, plane);
		Double ne = ground.at((x + f.getWidth()) * 128 - 1, (y + f.getHeight()) * 128 - 1, plane);
		Double nw = ground.at(x * 128 + 1, (y + f.getHeight()) * 128 - 1, plane);
		if (sw == null || se == null || ne == null || nw == null)
		{
			return null;
		}
		double base = (sw + se + ne + nw) / 4;
		ObjectShape.Ground under = (ux, uy) ->
		{
			Double h = ground.at(ux, uy, plane);
			return h != null ? h : base;
		};
		return model(shownId, type, orientation, x, y, new ObjectShape(t.getX(), t.getY(), middle), base, under);
	}

	/**
	 * Adds the object's models from the game's cache to {@code shape}, standing at {@code base} (or on {@code under},
	 * for models that follow the ground); null when its definition can't be read or it has no model for its type.
	 */
	private ObjectShape model(int shownId, int type, int orientation, int x, int y, ObjectShape shape, double base,
		ObjectShape.Ground under)
	{
		ObjectModelDef d = mapCache.object(shownId);
		if (d == null)
		{
			return null;
		}
		for (ObjectPlacement.Piece piece : ObjectPlacement.pieces(d, type, orientation, x, y))
		{
			ModelData data = client.loadModelData(piece.getModelId());
			if (data == null)
			{
				mapCache.miss();
				continue;
			}
			Model model = data.light();
			if (model == null)
			{
				continue;
			}
			int[] colours3 = model.getFaceColors3();
			boolean[] hidden = new boolean[model.getFaceCount()];
			for (int i = 0; colours3 != null && i < hidden.length && i < colours3.length; i++)
			{
				hidden[i] = colours3[i] == -2;
			}
			if (previewVertices + model.getVerticesCount() > MAX_PREVIEW_VERTICES)
			{
				log.debug("object {}: over the preview's {} vertices; drawn as its tiles", shownId,
					MAX_PREVIEW_VERTICES);
				return null;
			}
			previewVertices += model.getVerticesCount();
			shape.add(model.getVerticesX(), model.getVerticesY(), model.getVerticesZ(), model.getVerticesCount(),
				model.getFaceIndices1(), model.getFaceIndices2(), model.getFaceIndices3(), model.getFaceCount(), hidden,
				d, piece, base, under);
		}
		return shape.isEmpty() ? null : shape.trim();
	}

	/**
	 * Just arrived in an instance (the house, or any other a teleport goes to) and stayed put: remember where each of
	 * the player's marked objects in sight stands there and which way it faces, so the next trip can draw its model
	 * (an instance's objects aren't in the game's map data). Done on every visit, so moved or rebuilt furniture is
	 * learned again. Call on the client thread, after {@link #rememberInstance}.
	 */
	private void learnInstanceObjects(String key, String entry)
	{
		WorldView wv = client.getTopLevelWorldView();
		HouseLayout layout = loadLayout(key);
		int[] at = layout == null ? null : layout.entry(entry);
		if (!config.showObjectMarkers() || wv == null || !wv.isInstance() || at == null || wv.getPlane() != at[2])
		{
			return;
		}
		int plane = at[2];
		int range = config.drawDistance();
		List<int[]> marked = new ArrayList<>();
		List<int[]> checked = new ArrayList<>();
		List<int[]> found = new ArrayList<>();
		for (HouseLayout.Placement p : layout.placements(plane))
		{
			for (ObjectMarkerReader.Marker m : objectMarkers.around(p.templateX + 3, p.templateY + 3, p.templatePlane, 4))
			{
				if (!p.holds(m.getX(), m.getY(), m.getPlane()))
				{
					continue;
				}
				int[] scene = p.toScene(m.getX(), m.getY());
				marked.add(new int[]{m.getObjectId(), scene[0], scene[1]});
				if (Math.abs(scene[0] - at[0]) > range || Math.abs(scene[1] - at[1]) > range)
				{
					continue;
				}
				checked.add(new int[]{m.getObjectId(), scene[0], scene[1], plane});
				int[] seen = inScene(wv, m.getObjectId(), scene[0], scene[1], plane);
				if (seen != null)
				{
					found.add(seen);
				}
			}
		}
		// sawObjects first: both must run
		boolean changed = layout.sawObjects(checked, found);
		changed |= layout.forgetUnmarked(plane, marked);
		if (changed)
		{
			configManager.setRSProfileConfiguration(TeleportPreTileConfig.GROUP, key, gson.toJson(layout));
			log.debug("{} ({}): {} of {} marked objects in sight seen and saved (the rest aren't there)", key, entry,
				found.size(), checked.size());
		}
	}

	/** How far west or south of its middle an object's south-west tile can be (the biggest objects are 5 or so). */
	private static final int OBJECT_REACH = 6;

	/**
	 * The object with this id in the loaded scene whose middle is on this scene tile, as {@link HouseLayout}'s object
	 * numbers; null when it isn't there.
	 */
	private static int[] inScene(WorldView wv, int id, int middleX, int middleY, int plane)
	{
		Scene scene = wv.getScene();
		Tile[][][] tiles = scene == null ? null : scene.getTiles();
		int[][][] heights = wv.getTileHeights();
		if (tiles == null || heights == null || plane >= tiles.length)
		{
			return null;
		}
		for (int x = Math.max(0, middleX - OBJECT_REACH); x <= middleX && x < tiles[plane].length; x++)
		{
			for (int y = Math.max(0, middleY - OBJECT_REACH); y <= middleY && y < tiles[plane][x].length; y++)
			{
				Tile tile = tiles[plane][x][y];
				if (tile == null)
				{
					continue;
				}
				TileObject match = null;
				int width = 1;
				int length = 1;
				for (GameObject go : tile.getGameObjects())
				{
					if (go == null || go.getId() != id || go.getSceneMinLocation() == null
						|| go.getSceneMinLocation().getX() != x || go.getSceneMinLocation().getY() != y)
					{
						continue;
					}
					int w = go.getSceneMaxLocation().getX() - x + 1;
					int l = go.getSceneMaxLocation().getY() - y + 1;
					if (x + w / 2 == middleX && y + l / 2 == middleY)
					{
						match = go;
						width = w;
						length = l;
						break;
					}
				}
				if (match == null && x == middleX && y == middleY)
				{
					match = sameId(tile.getWallObject(), id);
					if (match == null)
					{
						match = sameId(tile.getDecorativeObject(), id);
					}
					if (match == null)
					{
						match = sameId(tile.getGroundObject(), id);
					}
				}
				if (match == null)
				{
					continue;
				}
				int bits = config(match);
				int[][] h = heights[plane];
				if (x + width >= h.length || y + length >= h[0].length)
				{
					return null;
				}
				int base = Math.round((h[x][y] + h[x + width][y] + h[x + width][y + length] + h[x][y + length]) / 4f);
				return new int[]{id, middleX, middleY, plane, x, y, bits & 31, bits >>> 6 & 3, base};
			}
		}
		return null;
	}

	private static TileObject sameId(TileObject o, int id)
	{
		return o != null && o.getId() == id ? o : null;
	}

	/** The object's type and orientation bits, as the client keeps them. */
	private static int config(TileObject o)
	{
		if (o instanceof GameObject)
		{
			return ((GameObject) o).getConfig();
		}
		if (o instanceof WallObject)
		{
			return ((WallObject) o).getConfig();
		}
		if (o instanceof DecorativeObject)
		{
			return ((DecorativeObject) o).getConfig();
		}
		return ((GroundObject) o).getConfig();
	}

	/** The loaded scene's ground heights at tile corners, in TileHeights' corner order (scene tiles). */
	private static TileHeights.Ground sceneCorners(WorldView wv, int plane)
	{
		return (x, y, corner) ->
		{
			int[][][] h = wv.getTileHeights();
			int cx = x + (corner == 1 || corner == 2 ? 1 : 0);
			int cy = y + (corner >= 2 ? 1 : 0);
			if (h == null || plane >= h.length || cx < 0 || cy < 0 || cx >= h[plane].length || cy >= h[plane][cx].length)
			{
				return null;
			}
			return h[plane][cx][cy];
		};
	}

	/**
	 * Settings earlier versions had, whose saved values would otherwise stay in the player's profile for good. Add a
	 * setting's key here when it is removed.
	 */
	static final String[] RETIRED_SETTINGS = {
		"learnHeights", "logTransports", "pathColour", "pathTiles", "useShortestPath", "useTeleports", "useTransports",
		"overrideThreshold", "objectOverrideThreshold",
	};

	private void forgetRetiredSettings()
	{
		// Override threshold switched off meant "override every marker": Override when's Any does that now
		for (String[] pair : new String[][]{{"overrideThreshold", "overrideWhen"},
			{"objectOverrideThreshold", "objectOverrideWhen"}})
		{
			if ("false".equals(configManager.getConfiguration(TeleportPreTileConfig.GROUP, pair[0])))
			{
				configManager.setConfiguration(TeleportPreTileConfig.GROUP, pair[1], OverrideWhen.ANY);
			}
		}
		for (String key : RETIRED_SETTINGS)
		{
			if (configManager.getConfiguration(TeleportPreTileConfig.GROUP, key) != null)
			{
				configManager.unsetConfiguration(TeleportPreTileConfig.GROUP, key);
			}
		}
	}

	private HouseLayout loadLayout(String key)
	{
		String json = configManager.getRSProfileConfiguration(TeleportPreTileConfig.GROUP, key);
		if (json == null)
		{
			return null;
		}
		try
		{
			return gson.fromJson(json, HouseLayout.class);
		}
		catch (JsonParseException e)
		{
			log.debug("unreadable house layout", e);
			return null;
		}
	}

	/**
	 * After landing in an instance (the house, or any other a teleport goes to): remember its layout (the instance's
	 * template chunks) and where the player arrived for this entry, for the next trip's preview. Saved per account; a
	 * rebuilt house, or an instance built differently, starts afresh.
	 *
	 * @param forgetIfNot when not landing in an instance, forget what was saved (the teleport no longer goes to one)
	 * @return true when something new was saved (a new or rebuilt layout, or a new arrival tile)
	 */
	private boolean rememberInstance(String key, String entry, boolean forgetIfNot)
	{
		WorldView wv = client.getTopLevelWorldView();
		Player player = client.getLocalPlayer();
		if (wv == null || player == null || player.getLocalLocation() == null)
		{
			return false;
		}
		if (!wv.isInstance())
		{
			if (forgetIfNot && configManager.getRSProfileConfiguration(TeleportPreTileConfig.GROUP, key) != null)
			{
				configManager.unsetRSProfileConfiguration(TeleportPreTileConfig.GROUP, key);
			}
			return false;
		}
		int[][][] chunks = wv.getInstanceTemplateChunks();
		HouseLayout house = loadLayout(key);
		if (house == null || !house.sameChunks(chunks))
		{
			house = new HouseLayout(chunks);
		}
		LocalPoint at = player.getLocalLocation();
		int[] before = house.entry(entry);
		Integer middle = TileHeights.middle(at.getSceneX(), at.getSceneY(), sceneCorners(wv, wv.getPlane()));
		int[] now = {at.getSceneX(), at.getSceneY(), wv.getPlane(), middle == null ? 0 : middle};
		if (java.util.Arrays.equals(before, now))
		{
			return false;
		}
		house.arrived(entry, now[0], now[1], now[2], now[3]);
		configManager.setRSProfileConfiguration(TeleportPreTileConfig.GROUP, key, gson.toJson(house));
		log.debug("{} ({}): layout saved, {} room chunks on plane {}, arrived at scene tile {},{}", key, entry,
			house.placements(wv.getPlane()).size(), wv.getPlane(), at.getSceneX(), at.getSceneY());
		return true;
	}

	/** The destination's tile markers to show for this teleport (none when Show tile markers is off). */
	private List<GroundMarkerReader.Marker> markersFor(Teleport t)
	{
		if (!config.showTileMarkers())
		{
			return Collections.emptyList();
		}
		return groundMarkers.around(t.getX(), t.getY(), t.getPlane(), config.drawDistance());
	}

	private static String heightsKey(Teleport t)
	{
		return HEIGHTS_PREFIX + t.getX() + "_" + t.getY() + "_" + t.getPlane();
	}

	/** The ground's heights at this teleport's landing spot from an earlier trip, or null (draw flat). */
	private TileHeights loadHeights(Teleport t)
	{
		return TileHeights.decode(configManager.getRSProfileConfiguration(TeleportPreTileConfig.GROUP, heightsKey(t)));
	}

	/**
	 * Just landed from this teleport on the main map and stayed put: remember the ground's height under the marked
	 * tiles around its landing spot, for the next trip. Done on every trip, so markers added since are learned too.
	 * Only a fallback: where the game's cache has the place's ground (nearly always), nothing is learned.
	 */
	private void learnHeights(Teleport t, WorldView wv)
	{
		Player player = client.getLocalPlayer();
		if (player == null)
		{
			return;
		}
		WorldPoint at = player.getWorldLocation();
		if (at.getPlane() != t.getPlane()
			|| Math.max(Math.abs(at.getX() - t.getX()), Math.abs(at.getY() - t.getY())) > LANDING_TILES)
		{
			return;
		}
		int plane = t.getPlane();
		CacheGround cached = new CacheGround(mapCache::terrain);
		if (TileHeights.middle(t.getX(), t.getY(), (x, y, c) -> cached.corner(x, y, plane, c)) != null)
		{
			// the game's cache has this place's ground: nothing to learn
			return;
		}
		// every marked tile, shown or not, so switching Show tile markers back on finds their heights
		List<GroundMarkerReader.Marker> markers = groundMarkers.around(t.getX(), t.getY(), t.getPlane(),
			config.drawDistance());
		List<int[]> tiles = new ArrayList<>();
		for (GroundMarkerReader.Marker m : markers)
		{
			tiles.add(new int[]{m.getX(), m.getY()});
		}
		// the tiles under marked objects too, so their outlines sit on the ground as well
		for (ObjectPreview o : objectsFor(t, cached, null))
		{
			Collections.addAll(tiles, o.getFootprint().tiles());
		}
		int[][] marked = tiles.toArray(new int[0][]);
		TileHeights heights = TileHeights.learn(t.getX(), t.getY(), marked, (x, y, corner) ->
		{
			LocalPoint lp = LocalPoint.fromWorld(wv, x, y);
			if (lp == null)
			{
				return null;
			}
			int lx = lp.getX() + (corner == 1 || corner == 2 ? HALF_TILE : -HALF_TILE);
			int ly = lp.getY() + (corner >= 2 ? HALF_TILE : -HALF_TILE);
			if (lx < 0 || ly < 0 || (lx >> 7) >= wv.getSizeX() || (ly >> 7) >= wv.getSizeY())
			{
				return null;
			}
			return Perspective.getTileHeight(client, new LocalPoint(lx, ly, wv), plane);
		});
		if (heights == null)
		{
			return;
		}
		String value = heights.encode();
		String key = heightsKey(t);
		String saved = configManager.getRSProfileConfiguration(TeleportPreTileConfig.GROUP, key);
		if (!value.equals(saved))
		{
			configManager.setRSProfileConfiguration(TeleportPreTileConfig.GROUP, key, value);
			log.debug("{}: heights of {} raised or sloped marked tiles saved", key, heights.size());
		}
		if (heights.addsTo(TileHeights.decode(saved)))
		{
			// a height the next trip will use that it didn't know: flash the markers, as for other things learned
			learned = new Learned(markers, false, new Blink(System.currentTimeMillis()));
		}
	}

	private void refreshMarkers()
	{
		clientThread.invoke(() ->
		{
			Ghost g = ghost;
			if (g != null)
			{
				ghost = ghostFor(g.getTracker());
			}
		});
	}

	/**
	 * After landing from a teleport of an item with a "last destination" option, the item's varbit holds this
	 * destination: remember which teleport that value means (see {@link LastDestination}).
	 */
	/** @return true when a new meaning of the item's "last destination" value was saved */
	private boolean rememberLastDestination(TeleportTracker tracker)
	{
		Teleport t = tracker.getTeleport();
		LastDestination last = LastDestination.of(t);
		if (last == null || client.getTopLevelWorldView().isInstance() || tracker.getArrivalPlane() != t.getPlane()
			|| Math.max(Math.abs(tracker.getArrivalX() - t.getX()), Math.abs(tracker.getArrivalY() - t.getY())) > LANDING_TILES)
		{
			return false;
		}
		int value = client.getVarbitValue(last.getVarbit());
		if (value == 0)
		{
			return false;
		}
		String key = TeleportPreTileConfig.LAST_DESTINATION_PREFIX + last.key(value);
		if (t.getId().equals(configManager.getConfiguration(TeleportPreTileConfig.GROUP, key)))
		{
			return false;
		}
		configManager.setConfiguration(TeleportPreTileConfig.GROUP, key, t.getId());
		return true;
	}

	private void clearOpened()
	{
		opened = Collections.emptyList();
		chatEntries = null;
		listEntries = Collections.emptyList();
	}
}
