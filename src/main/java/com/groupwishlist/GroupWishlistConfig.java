package com.groupwishlist;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

import java.awt.Color;

@ConfigGroup("groupwishlist")
public interface GroupWishlistConfig extends Config
{
	@ConfigItem(
		keyName = "highlightColor",
		name = "Highlight Color",
		description = "Color used to highlight wished items on the ground",
		position = 1
	)
	default Color highlightColor()
	{
		return Color.CYAN;
	}

	@ConfigItem(
		keyName = "showGroundItemText",
		name = "Show Ground Item Text",
		description = "Show 'Requested by' text above wished ground items",
		position = 2
	)
	default boolean showGroundItemText()
	{
		return true;
	}

	@ConfigItem(
		keyName = "showNotifications",
		name = "Show Notifications",
		description = "Send a RuneLite notification when a wished item drops nearby",
		position = 3
	)
	default boolean showNotifications()
	{
		return true;
	}

	@Range(min = 8, max = 24)
	@ConfigItem(
		keyName = "textSize",
		name = "Text Size",
		description = "Font size for overlay text (8-24)",
		position = 4
	)
	default int textSize()
	{
		return 12;
	}

	@ConfigItem(
		keyName = "showPanel",
		name = "Show Wishlist Panel",
		description = "Show the wishlist summary panel in the top-left corner",
		position = 5
	)
	default boolean showPanel()
	{
		return true;
	}
}
