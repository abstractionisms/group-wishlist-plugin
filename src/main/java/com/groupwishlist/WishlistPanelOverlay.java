package com.groupwishlist;

import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

import javax.inject.Inject;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class WishlistPanelOverlay extends OverlayPanel
{
	private final GroupWishlistPlugin plugin;
	private final GroupWishlistConfig config;

	@Inject
	public WishlistPanelOverlay(GroupWishlistPlugin plugin, GroupWishlistConfig config)
	{
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.TOP_LEFT);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showPanel())
		{
			return null;
		}

		Map<String, Set<String>> wishlists = plugin.getPartyWishlists();
		if (wishlists.isEmpty())
		{
			return null;
		}

		boolean hasAnyItems = false;
		for (Set<String> items : wishlists.values())
		{
			if (!items.isEmpty())
			{
				hasAnyItems = true;
				break;
			}
		}

		if (!hasAnyItems)
		{
			return null;
		}

		panelComponent.getChildren().add(TitleComponent.builder()
			.text("Party Wishlist")
			.color(config.highlightColor())
			.build());

		for (Map.Entry<String, Set<String>> entry : wishlists.entrySet())
		{
			String playerName = entry.getKey();
			Set<String> items = entry.getValue();

			if (items.isEmpty())
			{
				continue;
			}

			for (String item : items)
			{
				// Capitalize first letter of each word for display
				String displayItem = capitalizeWords(item);

				panelComponent.getChildren().add(LineComponent.builder()
					.left(displayItem)
					.right(playerName)
					.leftColor(Color.WHITE)
					.rightColor(config.highlightColor())
					.build());
			}
		}

		return super.render(graphics);
	}

	private String capitalizeWords(String input)
	{
		if (input == null || input.isEmpty())
		{
			return input;
		}

		StringBuilder result = new StringBuilder();
		String[] words = input.split(" ");
		for (int i = 0; i < words.length; i++)
		{
			if (i > 0)
			{
				result.append(" ");
			}
			if (!words[i].isEmpty())
			{
				result.append(Character.toUpperCase(words[i].charAt(0)));
				if (words[i].length() > 1)
				{
					result.append(words[i].substring(1));
				}
			}
		}
		return result.toString();
	}
}
