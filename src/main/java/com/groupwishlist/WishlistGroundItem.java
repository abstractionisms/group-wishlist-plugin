package com.groupwishlist;

import lombok.Data;
import net.runelite.api.coords.WorldPoint;

@Data
public class WishlistGroundItem
{
	private final WorldPoint location;
	private final int itemId;
	private final String itemName;
}
