# Teleport Tile Markers

Shows your **existing Tile Markers** at a teleport's destination *while you're still teleporting*, so your mouse is in place
before you land.

For example: mark the tile in front of the Edgeville bank, Teleport to Edgeville, and the marker appears straight away
where it will be when you arrive.

[![Rubbing a glory to Edgeville](docs/glory.png)](docs/glory.gif)\
[GIF: Rubbing a glory to Edgeville](docs/glory.gif)

[![A fairy ring trip](docs/fairy-ring.png)](docs/fairy-ring.gif)\
[GIF: A fairy ring trip](docs/fairy-ring.gif)

[![The flash when a place is learned](docs/learning.png)](docs/learning.gif)\
[GIF: The flash when a place is learned](docs/learning.gif)

[![Object markers, teleporting home and then to the Grand Tree](docs/object-markers.png)](docs/object-markers.gif)\
[GIF: Object markers, teleporting home and then to the Grand Tree](docs/object-markers.gif)

## Usage tips

Mark tiles with an invisible black outline and use the color override to make tiles only noticeable while teleporting.

Use *Override when* and *Threshold* to signal to the plugin what tiles you want to show or not. 
Adjust the opacity of your ground marker tiles to fit within, or outside of the threshold you set.

## Feedback and support

Bugs, wrong tiles or ideas: join the Discord server at [https://discord.gg/E6tRDDzYxW](https://discord.gg/E6tRDDzYxW).

## Settings

| Setting&emsp; | Default&emsp; | What it does |
| --- | --- | --- |
| Show on click&emsp; | on&emsp; | Show markers as soon as you click. Off: wait for the teleport animation. |
| Draw distance&emsp; | 32&emsp; | Show markers up to this many tiles from where you land (0-100; 0 is the landing tile only). |
| Snap to true tile&emsp; | off&emsp; | Move the markers a tile at a time with your true tile, instead of smoothly. |
| Blur random landings&emsp; | on&emsp; | Blur the markers of teleports that land on a random tile nearby. |
| Blur distance&emsp; | 30%&emsp; | How far the blur fades out, as a share of a tile (0: no blur). |
| Hide uncertain landings&emsp; | off&emsp; | Hide teleports that can land *Hide when off by* tiles or more away. |
| Hide when off by&emsp; | 2 tiles&emsp; | How far off a landing can be before it's hidden (0: every random landing). |
| Flash when learned&emsp; | on&emsp; | Flash the markers when a trip teaches the plugin something new. |
| Forget learned data&emsp; | off&emsp; | Forget everything learned on this account, such as your house's layout and objects (asks first). |
| **Tile markers** | | |
| Show tile markers&emsp; | on&emsp; | Show the destination's tile markers. |
| Show on minimap&emsp; | on&emsp; | Also show the tile markers on the minimap. |
| Opacity&emsp; | 100%&emsp; | How strongly the tile markers are drawn (0-100%). |
| Line thickness&emsp; | 0 px&emsp; | Outline thickness. 0 uses the Tile Markers plugin's border width. |
| Override marker colour&emsp; | on&emsp; | Draw preview outlines and labels in *Marker colour* (light blue). |
| Override fill colour&emsp; | on&emsp; | Fill preview markers with *Fill colour* (faint light blue). |
| Override text colour&emsp; | on&emsp; | Draw preview labels in *Text colour* (white). |
| Override when&emsp; | Any&emsp; | Which markers the overrides apply to: Any (every marker), or above, below or equal to *Threshold*. |
| Threshold&emsp; | 26&emsp; | The opacity (0-255) to compare with. |
| **Object markers** | | |
| Show object markers&emsp; | on&emsp; | Also show your Object Markers, in the style you chose for each (hull, outline, clickbox or tile). |
| Opacity&emsp; | 100%&emsp; | How strongly the object markers are drawn (0-100%). |
| Line thickness&emsp; | 0 px&emsp; | Outline thickness. 0 uses the Object Markers plugin's border width. |
| Override outline colour&emsp; | on&emsp; | Draw object outlines in *Outline colour* (light blue). |
| Override fill colour&emsp; | on&emsp; | Fill object markers with *Fill colour* (faint light blue). |
| Override when&emsp; | Any&emsp; | Which objects the overrides apply to: Any (every object), or above, below or equal to *Threshold*. |
| Threshold&emsp; | 26&emsp; | The opacity (0-255) to compare with. |

Your tile markers are only ever read, never changed.

## How it works

- **It reads your clicks.** Spells, tablets, scrolls, jewellery and capes (worn, in the inventory or from a
  sub-menu), item dialogs, fairy rings, spirit trees, gliders, quetzals, minecarts, your house's jewellery box,
  portal nexus and mounted glory, and rides like boats, levers and carpets. About 1,440 destinations in all.
- **Random landings:** about 200 teleports have a random destination tile. An approximation will be given in this
  case and your tiles will appear with a fuzzy outline.
- **It learns as you go:**
  - your house and other instances will learn the exact location of the tiles after one trip inside. Marked
    objects there show as tiles until then; on later trips they show in their chosen style, placed as you last saw
    them.
  - the ground's height comes from the game's own map data from the first trip (learned after one visit only
    where that can't be read).
  - where "last destination" items (quetzal whistle, Ring of the elements, Pharaoh's sceptre) go, after you've used
    their normal options.

  The first trip shows nothing. The markers flash when something was learned.
- **Toggle teleports** (Varrock/GE, Camelot/Seers', Watchtower/Yanille, house tablet) follow your current setting.
- **Object markers** show in the style you chose for each object in the Object Markers plugin: its hull, outline,
  clickbox or tile. The object's model and the ground's height come from the game's own map data, so this works
  on the first trip.
- The markers disappear when you land and the Tile Markers plugin takes over.


## Building

```
./gradlew build          # compile and run the tests
./gradlew run            # start a development RuneLite with the plugin
```

## Licence

BSD 2-Clause, see [LICENSE](LICENSE). Teleport data comes partly from the OSRS Wiki (CC BY-NC-SA 3.0), see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). The plugin never contacts the Wiki.
