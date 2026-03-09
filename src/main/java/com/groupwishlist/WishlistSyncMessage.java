package com.groupwishlist;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import net.runelite.client.party.messages.PartyMemberMessage;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class WishlistSyncMessage extends PartyMemberMessage
{
	private String playerName;
	private String itemsCsv;
}
