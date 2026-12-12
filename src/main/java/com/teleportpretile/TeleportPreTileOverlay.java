package com.teleportpretile;

import com.teleportpretile.data.Footprint;
import com.teleportpretile.data.ObjectStyle;
import com.teleportpretile.data.Teleport;
import com.teleportpretile.data.TileHeights;
import com.teleportpretile.render.Hull;
import com.teleportpretile.render.ObjectShape;
import com.teleportpretile.render.Projector;
import com.teleportpretile.render.Silhouette;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Draws the destination's tile markers while the player teleports. The camera follows the player, so a tile N tiles
 * east of the landing spot will be drawn N tiles east of where the player stands once they land; each marker is
 * therefore drawn that far from the player now. The ground is taken as flat at the player's height.
 */
class TeleportPreTileOverlay extends Overlay
{
	private static final int TILE = Perspective.LOCAL_TILE_SIZE;
	private static final int HALF_TILE = Perspective.LOCAL_HALF_TILE_SIZE;
	/** JAU14 to radians, for the camera angles outside GPU mode. */
	private static final double JAU14 = 2 * Math.PI / 16384;
	/** How opaque the blur is right next to the outline, compared with the outline itself. */
	private static final double BLUR_PEAK = 0.6;
	/** Most layers one marker's blur is drawn with. */
	private static final int BLUR_LAYERS = 12;

	private final Client client;
	private final TeleportPreTilePlugin plugin;
	private final TeleportPreTileConfig config;
	private final ConfigManager configManager;
	/** Draws outline-style objects, keeping its buffers while a preview is shown. */
	private final Silhouette silhouette = new Silhouette();
	/** Each object's points on screen this frame, kept and reused while a preview is shown. */
	private Projected projected;
	private final double[] point = new double[2];

	@Inject
	TeleportPreTileOverlay(Client client, TeleportPreTilePlugin plugin, TeleportPreTileConfig config,
		ConfigManager configManager)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		this.configManager = configManager;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
		setPriority(PRIORITY_LOW);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		renderLearned(g);
		return renderGhost(g);
	}

	/**
	 * After a trip on which the plugin saved something new, flash the destination's markers on their real tiles: drawn
	 * by this plugin on top, the player's tile markers are never changed.
	 */
	private void renderLearned(Graphics2D g)
	{
		TeleportPreTilePlugin.Learned learned = plugin.getLearned();
		long now = System.currentTimeMillis();
		if (learned == null || !config.flashWhenLearned() || !learned.getBlink().visible(now))
		{
			return;
		}
		WorldView wv = client.getTopLevelWorldView();
		if (wv == null)
		{
			return;
		}
		Style style = style();
		Stroke stroke = new BasicStroke(style.width + 1);
		Object aa = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		for (GroundMarkerReader.Marker m : learned.getMarkers())
		{
			if (m.getPlane() != wv.getPlane())
			{
				continue;
			}
			LocalPoint lp = learned.isSceneTiles() ? LocalPoint.fromScene(m.getX(), m.getY(), wv)
				: LocalPoint.fromWorld(wv, m.getX(), m.getY());
			Polygon poly = lp == null ? null : Perspective.getCanvasTilePoly(client, lp);
			if (poly == null)
			{
				continue;
			}
			Color own = m.getColor() != null ? m.getColor() : style.defaultColor;
			// with no colour override for this marker, flash in its own colour inverted, so it stands out from the
			// player's tile marker drawn on the same tile
			boolean overrideOutline = overridden(own) && config.overrideColour();
			boolean overrideFill = overridden(own) && config.overrideFill();
			Color color = overrideOutline ? config.markerColour() : inverted(own);
			g.setColor(overrideFill ? config.fillColour() : withAlpha(inverted(own), style.fillAlpha));
			g.fill(poly);
			g.setStroke(stroke);
			g.setColor(withAlpha(color, Math.max(color.getAlpha(), 160)));
			g.draw(poly);
		}
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, aa);
	}

	/** The colour with its red, green and blue inverted (white for black, blue for yellow); alpha kept. */
	static Color inverted(Color c)
	{
		return new Color(255 - c.getRed(), 255 - c.getGreen(), 255 - c.getBlue(), c.getAlpha());
	}

	/** The Tile Markers plugin's look: default colour, border width (or this plugin's Line thickness) and fill opacity. */
	static final class Style
	{
		Color defaultColor;
		float width;
		int fillAlpha;
	}

	Style style()
	{
		Style s = new Style();
		Color defaultColor = configManager.getConfiguration(GroundMarkerReader.GROUP, "markerColor", Color.class);
		s.defaultColor = defaultColor == null ? Color.YELLOW : defaultColor;
		Double width = configManager.getConfiguration(GroundMarkerReader.GROUP, "borderWidth", Double.class);
		s.width = config.lineThickness() > 0 ? config.lineThickness() : width == null ? 2f : width.floatValue();
		Integer fillOpacity = configManager.getConfiguration(GroundMarkerReader.GROUP, "fillOpacity", Integer.class);
		s.fillAlpha = fillOpacity == null ? 50 : fillOpacity;
		return s;
	}

	/** Whether the colour overrides apply to a marker with this outline colour (see Override when). */
	private boolean overridden(Color own)
	{
		return config.overrideWhen().matches(own.getAlpha(), config.threshold());
	}

	/** The outline colour drawn for a marker of this colour; overrides change only this plugin's drawing. */
	Color outline(Color own)
	{
		return overridden(own) && config.overrideColour() ? config.markerColour() : own;
	}

	/** The label colour drawn for a marker of this colour, whose outline is drawn in {@code outline}. */
	Color label(Color own, Color outline)
	{
		return overridden(own) && config.overrideText() ? config.textColour() : withAlpha(outline, 255);
	}

	/** The fill colour drawn for a marker of this colour. */
	private Color fill(Color own, int fillAlpha)
	{
		return overridden(own) && config.overrideFill() ? config.fillColour() : new Color(0, 0, 0, fillAlpha);
	}

	/**
	 * The teleport preview to draw now, or null: nothing to show, not shown until the teleport starts (Show on click
	 * off), hidden as an uncertain landing, or the player isn't on the main map. Used by the minimap overlay too.
	 */
	TeleportPreTilePlugin.Ghost shownGhost()
	{
		TeleportPreTilePlugin.Ghost ghost = plugin.getGhost();
		if (ghost == null || (ghost.getMarkers().isEmpty() && ghost.getObjects().isEmpty())
			|| (!config.showOnClick() && !ghost.getTracker().isStarted()))
		{
			return null;
		}
		Teleport teleport = ghost.getTracker().getTeleport();
		if (config.hideUncertain() && teleport.couldBeOffBy(config.hideOffBy()))
		{
			return null;
		}
		Player player = client.getLocalPlayer();
		if (player == null || player.getWorldView() == null || !player.getWorldView().isTopLevel()
			|| player.getLocalLocation() == null)
		{
			return null;
		}
		return ghost;
	}

	/**
	 * Where the preview is placed from: the player's true tile (the tile the server has them on) with Snap to true
	 * tile on, otherwise their smoothly moving position. Call only when {@link #shownGhost()} isn't null.
	 */
	LocalPoint anchor()
	{
		Player player = client.getLocalPlayer();
		LocalPoint smooth = player.getLocalLocation();
		if (!config.snapToTrueTile())
		{
			return smooth;
		}
		LocalPoint trueTile = LocalPoint.fromWorld(client.getTopLevelWorldView(), player.getWorldLocation());
		return trueTile != null ? trueTile : smooth;
	}

	private Dimension renderGhost(Graphics2D g)
	{
		TeleportPreTilePlugin.Ghost ghost = shownGhost();
		if (ghost == null)
		{
			// no preview: let go of the outline drawing's and the points' buffers
			silhouette.release();
			projected = null;
			return null;
		}
		LocalPoint here = anchor();

		int z = Perspective.getTileHeight(client, here, client.getTopLevelWorldView().getPlane());
		Projector projector = projector();
		Teleport teleport = ghost.getTracker().getTeleport();
		boolean blur = config.blurRandom() && teleport.isRandomLanding();
		double blurTiles = config.blurDistance() / 100.0;

		List<GroundMarkerReader.Marker> markers = ghost.getMarkers();

		double opacity = config.opacity() / 100.0;
		Style style = style();
		Color defaultColor = style.defaultColor;
		Stroke stroke = new BasicStroke(style.width);
		int fillAlpha = style.fillAlpha;

		Object aa = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

		// objects first, so tile markers on the same tiles are drawn on top
		renderObjects(g, ghost, here, z, projector, blur, blurTiles);

		for (GroundMarkerReader.Marker m : markers)
		{
			double dx = m.getX() - ghost.getCenterX();
			double dy = m.getY() - ghost.getCenterY();
			double cx = here.getX() + dx * TILE;
			double cy = here.getY() + dy * TILE;
			// overrides only change how these preview markers are drawn; the Tile Markers data is only ever read
			Color own = m.getColor() != null ? m.getColor() : defaultColor;
			Color color = outline(own);
			Color fill = fill(own, fillAlpha);

			int[] rise = ghost.getHeights() == null ? null
				: ghost.getHeights().at(m.getX() - ghost.getCenterX(), m.getY() - ghost.getCenterY());
			Polygon center = tile(projector, cx, cy, z, rise);
			if (center == null)
			{
				continue;
			}
			g.setColor(withAlpha(fill, fill.getAlpha() * opacity));
			g.fill(center);
			if (blur)
			{
				drawBlur(g, center, blurTiles * tileSize(center), color, opacity, style.width);
			}
			g.setStroke(stroke);
			g.setColor(withAlpha(color, color.getAlpha() * opacity));
			g.draw(center);
			if (m.getLabel() != null && !m.getLabel().isEmpty())
			{
				Color text = label(own, color);
				drawLabel(g, center, m.getLabel(), withAlpha(text, text.getAlpha() * opacity));
			}
		}
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, aa);
		return null;
	}

	/**
	 * The destination's marked objects, each drawn in the styles chosen for it in Object Markers (its model's hull,
	 * outline or click box, or its tiles), with the object settings' opacity, thickness and colour overrides. An object
	 * whose model isn't known is drawn as its tiles whatever its style. The Object Markers data is only ever read.
	 */
	private void renderObjects(Graphics2D g, TeleportPreTilePlugin.Ghost ghost, LocalPoint here, int z,
		Projector projector, boolean blur, double blurTiles)
	{
		List<TeleportPreTilePlugin.ObjectPreview> objects = ghost.getObjects();
		if (objects.isEmpty())
		{
			return;
		}
		double opacity = config.objectOpacity() / 100.0;
		Color defaultColor = configManager.getConfiguration(ObjectMarkerReader.GROUP, "markerColor", Color.class);
		if (defaultColor == null)
		{
			defaultColor = Color.YELLOW;
		}
		float width = config.objectLineThickness();
		if (width <= 0)
		{
			Double saved = configManager.getConfiguration(ObjectMarkerReader.GROUP, "borderWidth", Double.class);
			width = saved == null ? 2f : saved.floatValue();
		}
		Stroke stroke = new BasicStroke(width);
		// Object Markers draws tiles no thicker than 2 pixels
		Stroke tileStroke = new BasicStroke(Math.min(width, 2));
		for (TeleportPreTilePlugin.ObjectPreview o : objects)
		{
			Color own = o.getBorderColor() != null ? o.getBorderColor() : defaultColor;
			boolean overridden = config.objectOverrideWhen().matches(own.getAlpha(), config.objectThreshold());
			Color color = overridden && config.overrideObjectColour() ? config.objectColour() : own;
			Color drawn = withAlpha(color, color.getAlpha() * opacity);
			boolean fillOverride = overridden && config.overrideObjectFill();
			// Object Markers' fills for objects without their own: the hull a faint black, the rest the border colour
			// at 1/12 its opacity
			Color hullFill = fillOverride ? config.objectFillColour()
				: o.getFillColor() != null ? o.getFillColor() : new Color(0, 0, 0, 50);
			Color boxFill = fillOverride ? config.objectFillColour()
				: o.getFillColor() != null ? o.getFillColor() : withAlpha(own, own.getAlpha() / 12.0);

			int styles = o.getStyles();
			ObjectShape shape = o.getShape();
			Projected p = shape == null ? null : project(projector, here, z, shape);
			Polygon foot = footprint(projector, here, ghost, o.getFootprint(), z);
			// the blur reaches a share of a tile's size on screen
			double reach = foot == null ? 0 : blurTiles * tileSize(foot) / o.getFootprint().getWidth();
			if (p != null && (styles & ObjectStyle.HULL) != 0)
			{
				shapeOutline(g, Hull.of(p.x, p.y, p.n), hullFill, drawn, stroke, opacity, blur, reach, width);
			}
			if (p != null && (styles & ObjectStyle.CLICKBOX) != 0)
			{
				shapeOutline(g, clickbox(projector, here, z, shape), boxFill, drawn, stroke, opacity, blur, reach,
					width);
			}
			if (p != null && (styles & ObjectStyle.OUTLINE) != 0)
			{
				silhouette.draw(g, shape, p.allX, p.allY, p.shown, drawn, Math.max(1, Math.round(width)),
					blur ? reach : 0, BLUR_PEAK);
			}
			if ((styles & ObjectStyle.TILE) != 0 || p == null)
			{
				shapeOutline(g, foot, boxFill, drawn, tileStroke, opacity, blur, reach, Math.min(width, 2));
			}
		}
	}

	/** Fills a shape, blurs it (random landings) and draws its outline. */
	private static void shapeOutline(Graphics2D g, Polygon poly, Color fill, Color outline, Stroke stroke,
		double opacity, boolean blur, double blurReach, float width)
	{
		if (poly == null)
		{
			return;
		}
		g.setColor(withAlpha(fill, fill.getAlpha() * opacity));
		g.fill(poly);
		if (blur)
		{
			// the outline colour already has the opacity in it
			drawBlur(g, poly, blurReach, outline, 1, width);
		}
		g.setStroke(stroke);
		g.setColor(outline);
		g.draw(poly);
	}

	/**
	 * A model's vertices on screen: all of them by index ({@code shown} false behind the camera), and the shown ones.
	 * Arrays at least as long as the model's vertices (reused from object to object and frame to frame).
	 */
	private static final class Projected
	{
		final int[] allX;
		final int[] allY;
		final boolean[] shown;
		final int[] x;
		final int[] y;
		int n;

		Projected(int size)
		{
			allX = new int[size];
			allY = new int[size];
			shown = new boolean[size];
			x = new int[size];
			y = new int[size];
		}
	}

	/**
	 * The model's vertices on screen, placed from the player as the tiles are; null when none is in front. The result
	 * is reused: use it before projecting the next object.
	 */
	private Projected project(Projector projector, LocalPoint here, int z, ObjectShape s)
	{
		int count = s.vertexCount();
		if (projected == null || projected.allX.length < count)
		{
			projected = new Projected(count);
		}
		Projected p = projected;
		p.n = 0;
		double[] c = point;
		for (int i = 0; i < count; i++)
		{
			p.shown[i] = projector.project(here.getX() + s.x(i), here.getY() + s.y(i), z + s.h(i), c);
			if (!p.shown[i])
			{
				continue;
			}
			int sx = (int) Math.round(c[0]);
			int sy = (int) Math.round(c[1]);
			p.allX[i] = sx;
			p.allY[i] = sy;
			p.x[p.n] = sx;
			p.y[p.n] = sy;
			p.n++;
		}
		return p.n == 0 ? null : p;
	}

	/** The click box: the hull of the 8 corners of the box around the model, as the game's own click box is made. */
	private static Polygon clickbox(Projector projector, LocalPoint here, int z, ObjectShape s)
	{
		float[] b = s.bounds();
		int[] xs = new int[8];
		int[] ys = new int[8];
		int n = 0;
		for (int i = 0; i < 8; i++)
		{
			double[] c = projector.project(here.getX() + b[(i & 1)], here.getY() + b[2 + (i >> 1 & 1)],
				z + b[4 + (i >> 2 & 1)]);
			if (c != null)
			{
				xs[n] = (int) Math.round(c[0]);
				ys[n] = (int) Math.round(c[1]);
				n++;
			}
		}
		return Hull.of(xs, ys, n);
	}

	/**
	 * The outline on screen of the footprint's tiles, placed from the player as the tile markers are, its corners
	 * raised or lowered by the learned heights of the corner tiles (flat where none were learned).
	 */
	private static Polygon footprint(Projector projector, LocalPoint here, TeleportPreTilePlugin.Ghost ghost, Footprint f,
		int z)
	{
		int dx0 = f.getX() - ghost.getCenterX();
		int dy0 = f.getY() - ghost.getCenterY();
		int dx1 = dx0 + f.getWidth() - 1;
		int dy1 = dy0 + f.getHeight() - 1;
		double west = here.getX() + dx0 * TILE - HALF_TILE;
		double south = here.getY() + dy0 * TILE - HALF_TILE;
		double east = here.getX() + dx1 * TILE + HALF_TILE;
		double north = here.getY() + dy1 * TILE + HALF_TILE;
		TileHeights h = ghost.getHeights();
		// TileHeights' corner order: (-x,-y), (+x,-y), (+x,+y), (-x,+y)
		int sw = h == null ? 0 : h.at(dx0, dy0)[0];
		int se = h == null ? 0 : h.at(dx1, dy0)[1];
		int ne = h == null ? 0 : h.at(dx1, dy1)[2];
		int nw = h == null ? 0 : h.at(dx0, dy1)[3];
		double[] a = projector.project(west, south, z + sw);
		double[] b = projector.project(east, south, z + se);
		double[] c = projector.project(east, north, z + ne);
		double[] d = projector.project(west, north, z + nw);
		if (a == null || b == null || c == null || d == null)
		{
			return null;
		}
		Polygon p = new Polygon();
		p.addPoint((int) Math.round(a[0]), (int) Math.round(a[1]));
		p.addPoint((int) Math.round(b[0]), (int) Math.round(b[1]));
		p.addPoint((int) Math.round(c[0]), (int) Math.round(c[1]));
		p.addPoint((int) Math.round(d[0]), (int) Math.round(d[1]));
		return p;
	}

	/**
	 * A soft glow around the outline that fades out like a bell curve (a gaussian blur) over {@code reachPx} pixels on
	 * each side. It is drawn as the outline with ever narrower strokes on top of each other, the widest the faintest,
	 * with each stroke's opacity worked out so the piled-up strokes give the curve's opacity at that distance. The
	 * sharp outline is drawn over it afterwards.
	 */
	static void drawBlur(Graphics2D g, Polygon outline, double reachPx, Color color, double opacity, float lineWidth)
	{
		if (reachPx <= 0)
		{
			// a blur distance of 0: no blur
			return;
		}
		double[] a = blurLayerAlphas(reachPx);
		int n = a.length;
		int baseAlpha = color.getAlpha();
		for (int k = n; k >= 1; k--)
		{
			int alpha = (int) Math.round(baseAlpha * opacity * a[k - 1]);
			if (alpha <= 0)
			{
				continue;
			}
			float width = (float) (lineWidth + 2 * reachPx * k / n);
			g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha));
			g.draw(outline);
		}
	}

	/**
	 * The opacity of each blur layer, nearest the outline first, for a blur reaching {@code reachPx} pixels. Layer k
	 * (of n) covers out to k/n of the reach, so the band between layers k-1 and k starts (k-1)/n of the reach out; the
	 * layers covering a band pile up to the bell curve's opacity at its start: peak * exp(-d²/2σ²) with σ a third of
	 * the reach, so it is strongest against the outline and has all but faded at the far edge.
	 */
	static double[] blurLayerAlphas(double reachPx)
	{
		int n = (int) Math.max(1, Math.min(BLUR_LAYERS, Math.round(reachPx / 1.5)));
		double sigma = 1 / 3.0;
		double[] target = new double[n + 2];
		for (int k = 1; k <= n; k++)
		{
			double d = (k - 1) / (double) n;
			target[k] = BLUR_PEAK * Math.exp(-0.5 * (d / sigma) * (d / sigma));
		}
		double[] a = new double[n];
		for (int k = n; k >= 1; k--)
		{
			// layers k..n together give target[k]: 1 - (1 - a_k)(1 - target[k + 1]) = target[k]
			a[k - 1] = Math.max(0, 1 - (1 - target[k]) / (1 - target[k + 1]));
		}
		return a;
	}

	/** Roughly how many pixels one tile is across on screen, from its drawn outline. */
	private static double tileSize(Polygon p)
	{
		double sum = 0;
		for (int i = 0; i < p.npoints; i++)
		{
			int j = (i + 1) % p.npoints;
			sum += Math.hypot(p.xpoints[j] - p.xpoints[i], p.ypoints[j] - p.ypoints[i]);
		}
		return sum / p.npoints;
	}

	private static Polygon tile(Projector projector, double cx, double cy, int z)
	{
		return tile(projector, cx, cy, z, null);
	}

	/**
	 * The tile's outline on screen, with its corners raised or lowered by {@code rise} (heights relative to the
	 * landing spot, in TileHeights' corner order), or flat at {@code z} when null.
	 */
	private static Polygon tile(Projector projector, double cx, double cy, int z, int[] rise)
	{
		int[] r = rise != null ? rise : new int[4];
		double[] sw = projector.project(cx - HALF_TILE, cy - HALF_TILE, z + r[0]);
		double[] nw = projector.project(cx + HALF_TILE, cy - HALF_TILE, z + r[1]);
		double[] ne = projector.project(cx + HALF_TILE, cy + HALF_TILE, z + r[2]);
		double[] se = projector.project(cx - HALF_TILE, cy + HALF_TILE, z + r[3]);
		if (sw == null || nw == null || ne == null || se == null)
		{
			return null;
		}
		Polygon p = new Polygon();
		p.addPoint((int) Math.round(sw[0]), (int) Math.round(sw[1]));
		p.addPoint((int) Math.round(nw[0]), (int) Math.round(nw[1]));
		p.addPoint((int) Math.round(ne[0]), (int) Math.round(ne[1]));
		p.addPoint((int) Math.round(se[0]), (int) Math.round(se[1]));
		return p;
	}

	private static void drawLabel(Graphics2D g, Polygon tile, String label, Color color)
	{
		int sx = 0;
		int sy = 0;
		for (int i = 0; i < tile.npoints; i++)
		{
			sx += tile.xpoints[i];
			sy += tile.ypoints[i];
		}
		FontMetrics fm = g.getFontMetrics();
		int x = sx / tile.npoints - fm.stringWidth(label) / 2;
		int y = sy / tile.npoints + fm.getAscent() / 2;
		g.setColor(withAlpha(Color.BLACK, color.getAlpha()));
		g.drawString(label, x + 1, y + 1);
		g.setColor(color);
		g.drawString(label, x, y);
	}

	private Projector projector()
	{
		if (client.isGpu())
		{
			return new Projector(client.getCameraFpX(), client.getCameraFpY(), client.getCameraFpZ(),
				client.getCameraFpPitch(), client.getCameraFpYaw(), client.getScale(), client.getViewportWidth(),
				client.getViewportHeight(), client.getViewportXOffset(), client.getViewportYOffset());
		}
		return new Projector(client.getCameraX(), client.getCameraY(), client.getCameraZ(),
			client.getCameraPitch() * JAU14, client.getCameraYaw() * JAU14, client.getScale(),
			client.getViewportWidth(), client.getViewportHeight(), client.getViewportXOffset(),
			client.getViewportYOffset());
	}

	static Color withAlpha(Color c, double alpha)
	{
		int a = (int) Math.round(Math.max(0, Math.min(255, alpha)));
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), a);
	}
}
