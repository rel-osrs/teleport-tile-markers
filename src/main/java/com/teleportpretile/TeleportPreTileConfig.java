package com.teleportpretile;

import com.teleportpretile.render.OverrideWhen;
import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

/**
 * The plugin's settings. Descriptions are the panel's tooltips, which don't wrap on their own; RuneLite shows them as
 * HTML, so they carry a line break every 50 or so characters.
 */
@ConfigGroup(TeleportPreTileConfig.GROUP)
public interface TeleportPreTileConfig extends Config
{
	String GROUP = "teleportpretile";
	/** Config key prefix for the learned meaning of "last destination" varbit values (see LastDestination). */
	String LAST_DESTINATION_PREFIX = "lastDestination.";
	/** The Forget learned data checkbox: ticking it asks, then forgets, then unticks itself. */
	String FORGET_LEARNED = "forgetLearned";
	String SHOW_TILE_MARKERS = "showTileMarkers";
	String SHOW_OBJECT_MARKERS = "showObjectMarkers";

	@ConfigItem(
		keyName = "showOnClick",
		name = "Show on click",
		description = "Show the destination's tile markers as soon as you<br>"
			+ "click the teleport. When off, they show once the<br>teleport animation starts.",
		position = 1
	)
	default boolean showOnClick()
	{
		return true;
	}

	@ConfigItem(
		keyName = "drawDistance",
		name = "Draw distance",
		description = "Show tile markers up to this many tiles from<br>where you will land. 0: only the landing tile.",
		position = 2
	)
	@Range(min = 0, max = 100)
	default int drawDistance()
	{
		return 32;
	}

	@ConfigItem(
		keyName = "snapToTrueTile",
		name = "Snap to true tile",
		description = "Place the markers from the tile you are really on<br>"
			+ "(your true tile), so they jump a tile at a time<br>"
			+ "while you move. When off, they follow your<br>character smoothly.",
		position = 3
	)
	default boolean snapToTrueTile()
	{
		return false;
	}

	@ConfigItem(
		keyName = "blurRandom",
		name = "Blur random landings",
		description = "For teleports that land on a random tile near the<br>"
			+ "destination, draw the markers with a soft blur<br>"
			+ "around a sharp outline. They are placed as if<br>"
			+ "you land in the middle of the area. Other<br>"
			+ "teleports land exactly on their tile.",
		position = 4
	)
	default boolean blurRandom()
	{
		return true;
	}

	@ConfigItem(
		keyName = "blurDistance",
		name = "Blur distance",
		description = "How far the blur of random landings fades out<br>"
			+ "from each marker's outline, as a share of a<br>"
			+ "tile's width. The outline itself stays sharp.<br>0: no blur.",
		position = 5
	)
	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	default int blurDistance()
	{
		return 30;
	}

	@ConfigItem(
		keyName = "hideUncertain",
		name = "Hide uncertain landings",
		description = "Don't show the markers for teleports that can<br>"
			+ "land the number of tiles below or more from<br>"
			+ "where they are drawn. Zones whose size isn't<br>known yet are still shown.",
		position = 6
	)
	default boolean hideUncertain()
	{
		return false;
	}

	@ConfigItem(
		keyName = "hideOffBy",
		name = "Hide when off by",
		description = "With Hide uncertain landings on: hide the markers<br>"
			+ "when the landing could be this many tiles or<br>more from where they are drawn. 0: hide every<br>"
			+ "teleport that lands on a random tile.",
		position = 7
	)
	@Range(min = 0, max = 20)
	@Units(" tiles")
	default int hideOffBy()
	{
		return 2;
	}

	@ConfigItem(
		keyName = "flashWhenLearned",
		name = "Flash when learned",
		description = "When a trip teaches the plugin something new<br>"
			+ "(your house's layout, an instance, the ground's<br>"
			+ "height, or where an item's last destination<br>"
			+ "goes), flash the destination's markers 3 times<br>"
			+ "when you land: in the override colour, or each<br>"
			+ "marker's own colour inverted.",
		position = 8
	)
	default boolean flashWhenLearned()
	{
		return true;
	}

	@ConfigItem(
		keyName = FORGET_LEARNED,
		name = "Forget learned data",
		description = "Forget everything the plugin has learned on this<br>"
			+ "account: your house's layout and objects,<br>"
			+ "instances, ground heights and items' last<br>destinations. Asks first;<br>"
			+ "it can't be undone, and the next trip to each<br>"
			+ "place shows nothing (or flat markers) until it's<br>learned again.",
		position = 9,
		warning = "Forget everything Teleport Tile Markers has learned (your house's layout and objects, instances, ground heights"
			+ " and items' last destinations)?\nThis can't be undone."
	)
	default boolean forgetLearned()
	{
		return false;
	}

	@ConfigSection(
		name = "Tile markers",
		description = "How the tiles you marked with the Tile Markers<br>"
			+ "plugin are shown at the destination. This only<br>"
			+ "changes how this plugin draws them; your tile<br>markers are never changed.",
		position = 10
	)
	String TILES = "tiles";

	@ConfigItem(
		keyName = SHOW_TILE_MARKERS,
		name = "Show tile markers",
		description = "Show the destination's tile markers (from the<br>"
			+ "Tile Markers plugin) during a teleport.",
		position = 14,
		section = TILES
	)
	default boolean showTileMarkers()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showOnMinimap",
		name = "Show on minimap",
		description = "Also draw the destination's tile markers on the<br>"
			+ "minimap, where they will be once you land.",
		position = 15,
		section = TILES
	)
	default boolean showOnMinimap()
	{
		return true;
	}

	@ConfigItem(
		keyName = "opacity",
		name = "Opacity",
		description = "How strongly the destination's tile markers are<br>"
			+ "drawn, compared with normal tile markers.<br>0: not drawn.",
		position = 16,
		section = TILES
	)
	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	default int opacity()
	{
		return 100;
	}

	@ConfigItem(
		keyName = "lineThickness",
		name = "Line thickness",
		description = "How thick the destination's marker outlines are<br>"
			+ "drawn, in pixels. 0 uses the Tile Markers<br>plugin's border width.",
		position = 17,
		section = TILES
	)
	@Range(min = 0, max = 10)
	@Units(Units.PIXELS)
	default int lineThickness()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "overrideColour",
		name = "Override marker colour",
		description = "Draw every destination marker's outline and<br>label in the colour below.",
		position = 18,
		section = TILES
	)
	default boolean overrideColour()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "markerColour",
		name = "Marker colour",
		description = "The outline and label colour used when Override<br>marker colour is on.",
		position = 19,
		section = TILES
	)
	default Color markerColour()
	{
		return new Color(0, 200, 255, 255);
	}

	@ConfigItem(
		keyName = "overrideFill",
		name = "Override fill colour",
		description = "Fill every destination marker with the colour<br>below.",
		position = 20,
		section = TILES
	)
	default boolean overrideFill()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "fillColour",
		name = "Fill colour",
		description = "The fill colour used when Override fill colour is<br>on.",
		position = 21,
		section = TILES
	)
	default Color fillColour()
	{
		return new Color(0, 200, 255, 10);
	}

	@ConfigItem(
		keyName = "overrideText",
		name = "Override text colour",
		description = "Draw every destination marker's label in the<br>colour below.",
		position = 22,
		section = TILES
	)
	default boolean overrideText()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "textColour",
		name = "Text colour",
		description = "The label colour used when Override text colour<br>is on.",
		position = 23,
		section = TILES
	)
	default Color textColour()
	{
		return Color.WHITE;
	}

	@ConfigItem(
		keyName = "overrideWhen",
		name = "Override when",
		description = "Which markers the colour overrides apply to:<br>"
			+ "Any overrides every marker; the others only<br>"
			+ "markers whose own outline opacity is above,<br>"
			+ "below or exactly the threshold.",
		position = 24,
		section = TILES
	)
	default OverrideWhen overrideWhen()
	{
		return OverrideWhen.ANY;
	}

	@ConfigItem(
		keyName = "threshold",
		name = "Threshold",
		description = "The outline opacity (alpha, 0-255 as in the<br>"
			+ "colour pickers) that \"Override when\" compares<br>with.",
		position = 25,
		section = TILES
	)
	@Range(min = 0, max = 255)
	default int threshold()
	{
		// about 10%
		return 26;
	}

	@ConfigSection(
		name = "Object markers",
		description = "The objects you marked with the Object Markers<br>"
			+ "plugin, shown at the destination in the style<br>"
			+ "you chose for each (hull, outline, clickbox or<br>"
			+ "tile). These settings are their own; your object<br>markers are never changed.",
		position = 26
	)
	String OBJECTS = "objects";

	@ConfigItem(
		keyName = SHOW_OBJECT_MARKERS,
		name = "Show object markers",
		description = "Also show the destination's marked objects, in<br>"
			+ "the style chosen for each in Object Markers,<br>"
			+ "from the game's own map and model data.",
		position = 27,
		section = OBJECTS
	)
	default boolean showObjectMarkers()
	{
		return true;
	}

	@ConfigItem(
		keyName = "objectOpacity",
		name = "Opacity",
		description = "How strongly the destination's object markers<br>are drawn. 0: not drawn.",
		position = 28,
		section = OBJECTS
	)
	@Range(min = 0, max = 100)
	@Units(Units.PERCENT)
	default int objectOpacity()
	{
		return 100;
	}

	@ConfigItem(
		keyName = "objectLineThickness",
		name = "Line thickness",
		description = "How thick the object markers' outlines are drawn,<br>"
			+ "in pixels. 0 uses the Object Markers plugin's<br>border width.",
		position = 29,
		section = OBJECTS
	)
	@Range(min = 0, max = 10)
	@Units(Units.PIXELS)
	default int objectLineThickness()
	{
		return 0;
	}

	@ConfigItem(
		keyName = "overrideObjectColour",
		name = "Override outline colour",
		description = "Draw every destination object marker's outline<br>in the colour below.",
		position = 30,
		section = OBJECTS
	)
	default boolean overrideObjectColour()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "objectColour",
		name = "Outline colour",
		description = "The object markers' outline colour used when<br>Override outline colour is on.",
		position = 31,
		section = OBJECTS
	)
	default Color objectColour()
	{
		return new Color(0, 200, 255, 255);
	}

	@ConfigItem(
		keyName = "overrideObjectFill",
		name = "Override fill colour",
		description = "Fill every destination object marker with the<br>colour below.",
		position = 32,
		section = OBJECTS
	)
	default boolean overrideObjectFill()
	{
		return true;
	}

	@Alpha
	@ConfigItem(
		keyName = "objectFillColour",
		name = "Fill colour",
		description = "The object markers' fill colour used when<br>Override fill colour is on.",
		position = 33,
		section = OBJECTS
	)
	default Color objectFillColour()
	{
		return new Color(0, 200, 255, 10);
	}

	@ConfigItem(
		keyName = "objectOverrideWhen",
		name = "Override when",
		description = "Which objects the colour overrides apply to:<br>"
			+ "Any overrides every object; the others only<br>"
			+ "objects whose own outline opacity is above,<br>"
			+ "below or exactly the threshold.",
		position = 34,
		section = OBJECTS
	)
	default OverrideWhen objectOverrideWhen()
	{
		return OverrideWhen.ANY;
	}

	@ConfigItem(
		keyName = "objectThreshold",
		name = "Threshold",
		description = "The outline opacity (alpha, 0-255 as in the<br>"
			+ "colour pickers) that the objects' \"Override<br>when\" compares with.",
		position = 35,
		section = OBJECTS
	)
	@Range(min = 0, max = 255)
	default int objectThreshold()
	{
		// about 10%
		return 26;
	}
}
