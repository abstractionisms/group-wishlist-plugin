package com.groupwishlist;

import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Point;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

import javax.inject.Inject;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.util.List;
import java.util.Set;

public class GroundItemWishlistOverlay extends Overlay
{
	private final Client client;
	private final GroupWishlistPlugin plugin;
	private final GroupWishlistConfig config;

	@Inject
	public GroundItemWishlistOverlay(Client client, GroupWishlistPlugin plugin, GroupWishlistConfig config)
	{
		this.client = client;
		this.plugin = plugin;
		this.config = config;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_SCENE);
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!config.showGroundItemText())
		{
			return null;
		}

		Set<WishlistGroundItem> trackedItems = plugin.getTrackedGroundItems();
		if (trackedItems.isEmpty())
		{
			return null;
		}

		Color highlightColor = config.highlightColor();
		Font font = graphics.getFont().deriveFont((float) config.textSize());
		graphics.setFont(font);

		for (WishlistGroundItem groundItem : trackedItems)
		{
			LocalPoint localPoint = LocalPoint.fromWorld(client, groundItem.getLocation());
			if (localPoint == null)
			{
				continue;
			}

			List<String> requesters = plugin.getRequesters(groundItem.getItemId());
			if (requesters.isEmpty())
			{
				continue;
			}

			String requesterNames = String.join(", ", requesters);
			String itemLine = groundItem.getItemName();
			String requesterLine = "Requested by " + requesterNames;

			Point canvasPoint = Perspective.getCanvasTextLocation(client, graphics, localPoint, itemLine, 40);
			if (canvasPoint == null)
			{
				continue;
			}

			// Draw item name
			OverlayUtil.renderTextLocation(graphics, canvasPoint, itemLine, highlightColor);

			// Draw "Requested by" line below the item name
			Point requesterPoint = new Point(canvasPoint.getX(), canvasPoint.getY() + config.textSize() + 4);
			OverlayUtil.renderTextLocation(graphics, requesterPoint, requesterLine, highlightColor);
		}

		return null;
	}
}
