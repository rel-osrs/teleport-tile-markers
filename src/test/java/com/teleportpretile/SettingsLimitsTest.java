package com.teleportpretile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

/** Checks on the settings, read from the settings file's text (the Plugin Hub doesn't allow reflection). */
public class SettingsLimitsTest
{
	private static String configSource() throws IOException
	{
		return new String(Files.readAllBytes(Paths.get("src/main/java/com/teleportpretile/TeleportPreTileConfig.java")),
			StandardCharsets.UTF_8);
	}

	/** Every setting's key, constants resolved. */
	private static List<String> keys(String source)
	{
		Map<String, String> constants = new HashMap<>();
		Matcher c = Pattern.compile("String (\\w+) = \"([^\"]*)\";").matcher(source);
		while (c.find())
		{
			constants.put(c.group(1), c.group(2));
		}
		List<String> out = new ArrayList<>();
		Matcher k = Pattern.compile("keyName = (?:\"([^\"]*)\"|(\\w+))").matcher(source);
		while (k.find())
		{
			out.add(k.group(1) != null ? k.group(1) : constants.get(k.group(2)));
		}
		return out;
	}

	/** The owner's rule: every number setting goes down to 0 (what 0 means is in its description). */
	@Test
	public void everyNumberSettingGoesDownToZero() throws IOException
	{
		Matcher r = Pattern.compile("@Range\\(min = (-?\\d+)").matcher(configSource());
		int ranges = 0;
		while (r.find())
		{
			assertEquals(r.group(), "0", r.group(1));
			ranges++;
		}
		assertTrue(ranges >= 8);
	}

	/** A retired setting's saved value is cleared at every start: a setting in use must never be on the list. */
	@Test
	public void noSettingInUseIsRetired() throws IOException
	{
		List<String> keys = keys(configSource());
		assertTrue(keys.contains("showTileMarkers"));
		assertTrue(keys.contains("showObjectMarkers"));
		for (String key : keys)
		{
			assertFalse(key, Arrays.asList(TeleportPreTilePlugin.RETIRED_SETTINGS).contains(key));
		}
	}

	@Test
	public void blurDistanceZeroDrawsNoBlur()
	{
		BufferedImage img = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		Polygon square = new Polygon(new int[]{10, 30, 30, 10}, new int[]{10, 10, 30, 30}, 4);
		TeleportPreTileOverlay.drawBlur(g, square, 0, Color.RED, 1, 2);
		g.dispose();
		for (int x = 0; x < 40; x++)
		{
			for (int y = 0; y < 40; y++)
			{
				assertEquals(0, img.getRGB(x, y) >>> 24);
			}
		}
	}
}
