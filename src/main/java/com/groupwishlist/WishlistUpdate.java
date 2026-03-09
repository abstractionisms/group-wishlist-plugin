package com.groupwishlist;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import net.runelite.client.party.messages.PartyMemberMessage;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class WishlistUpdate extends PartyMemberMessage
{
	private String itemName;
	private String playerName;
	private boolean adding;
}
