package com.groupwishlist;

import com.google.inject.Provides;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.ItemComposition;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.CommandExecuted;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.ItemSpawned;
import net.runelite.client.Notifier;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.party.PartyService;
import net.runelite.client.party.WSClient;
import net.runelite.client.party.events.UserJoin;
import net.runelite.client.party.events.UserPart;
import net.runelite.client.events.PartyChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

import javax.inject.Inject;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@PluginDescriptor(
	name = "Group Item Wishlist",
	description = "Share item wishlists with your RuneLite party - highlights requested items on the ground",
	tags = {"party", "group", "wishlist", "items", "ground", "highlight", "loot", "share"}
)
public class GroupWishlistPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private PartyService partyService;

	@Inject
	private WSClient wsClient;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private Notifier notifier;

	@Inject
	private GroupWishlistConfig config;

	@Inject
	private GroundItemWishlistOverlay groundItemOverlay;

	@Inject
	private WishlistPanelOverlay panelOverlay;

	/**
	 * Map of playerName -> set of wished item names (all lowercase).
	 * This contains wishlists from ALL party members including the local player.
	 */
	@Getter
	private final Map<String, Set<String>> partyWishlists = new ConcurrentHashMap<>();

	/**
	 * Ground items currently on the ground that match a wishlist entry.
	 */
	@Getter
	private final Set<WishlistGroundItem> trackedGroundItems = ConcurrentHashMap.newKeySet();

	/**
	 * Cache mapping lowercase item name -> set of item IDs, built lazily.
	 * Avoids scanning all item definitions on every ground item spawn.
	 */
	private final Map<String, Set<Integer>> itemNameToIds = new ConcurrentHashMap<>();

	/**
	 * Reverse cache: item ID -> lowercase item name.
	 */
	private final Map<Integer, String> itemIdToName = new ConcurrentHashMap<>();

	@Override
	protected void startUp()
	{
		wsClient.registerMessage(WishlistUpdate.class);
		wsClient.registerMessage(WishlistSyncMessage.class);
		overlayManager.add(groundItemOverlay);
		overlayManager.add(panelOverlay);
		log.info("Group Item Wishlist started");
	}

	@Override
	protected void shutDown()
	{
		wsClient.unregisterMessage(WishlistUpdate.class);
		wsClient.unregisterMessage(WishlistSyncMessage.class);
		overlayManager.remove(groundItemOverlay);
		overlayManager.remove(panelOverlay);
		partyWishlists.clear();
		trackedGroundItems.clear();
		itemNameToIds.clear();
		itemIdToName.clear();
		log.info("Group Item Wishlist stopped");
	}

	@Provides
	GroupWishlistConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GroupWishlistConfig.class);
	}

	// =========================================================================
	// Chat command handling
	// =========================================================================

	@Subscribe
	public void onCommandExecuted(CommandExecuted event)
	{
		if (!event.getCommand().equalsIgnoreCase("wish"))
		{
			return;
		}

		String[] args = event.getArguments();
		if (args.length == 0)
		{
			sendChatMessage("Usage: ::wish add <item>, ::wish remove <item>, ::wish list, ::wish clear");
			return;
		}

		String subCommand = args[0].toLowerCase();

		switch (subCommand)
		{
			case "add":
				handleWishAdd(args);
				break;
			case "remove":
				handleWishRemove(args);
				break;
			case "list":
				handleWishList();
				break;
			case "clear":
				handleWishClear();
				break;
			default:
				sendChatMessage("Unknown wish command: " + subCommand + ". Use add/remove/list/clear.");
				break;
		}
	}

	private void handleWishAdd(String[] args)
	{
		if (args.length < 2)
		{
			sendChatMessage("Usage: ::wish add <item name>");
			return;
		}

		String itemName = joinArgs(args, 1).toLowerCase().trim();
		if (itemName.isEmpty())
		{
			sendChatMessage("Please specify an item name.");
			return;
		}

		addToWishlist(itemName);
		sendChatMessage("Added '" + itemName + "' to your wishlist.");
	}

	private void handleWishRemove(String[] args)
	{
		if (args.length < 2)
		{
			sendChatMessage("Usage: ::wish remove <item name>");
			return;
		}

		String itemName = joinArgs(args, 1).toLowerCase().trim();
		if (itemName.isEmpty())
		{
			sendChatMessage("Please specify an item name.");
			return;
		}

		boolean removed = removeFromWishlist(itemName);
		if (removed)
		{
			sendChatMessage("Removed '" + itemName + "' from your wishlist.");
		}
		else
		{
			sendChatMessage("'" + itemName + "' was not on your wishlist.");
		}
	}

	private void handleWishList()
	{
		if (partyWishlists.isEmpty())
		{
			sendChatMessage("No wishlists in party.");
			return;
		}

		boolean anyItems = false;
		for (Map.Entry<String, Set<String>> entry : partyWishlists.entrySet())
		{
			Set<String> items = entry.getValue();
			if (!items.isEmpty())
			{
				anyItems = true;
				String playerName = entry.getKey();
				String itemList = String.join(", ", items);
				sendChatMessage(playerName + ": " + itemList);
			}
		}

		if (!anyItems)
		{
			sendChatMessage("All wishlists are empty.");
		}
	}

	private void handleWishClear()
	{
		String localName = getLocalPlayerName();
		if (localName == null)
		{
			sendChatMessage("Cannot determine your player name.");
			return;
		}

		Set<String> myWishlist = partyWishlists.get(localName);
		if (myWishlist == null || myWishlist.isEmpty())
		{
			sendChatMessage("Your wishlist is already empty.");
			return;
		}

		// Remove each item and broadcast removal
		List<String> itemsCopy = new ArrayList<>(myWishlist);
		for (String item : itemsCopy)
		{
			myWishlist.remove(item);
			broadcastUpdate(item, localName, false);
		}

		refreshTrackedGroundItems();
		sendChatMessage("Cleared your wishlist (" + itemsCopy.size() + " items removed).");
	}

	// =========================================================================
	// Wishlist management
	// =========================================================================

	public void addToWishlist(String itemName)
	{
		String localName = getLocalPlayerName();
		if (localName == null)
		{
			log.warn("Cannot add to wishlist: local player name is null");
			return;
		}

		partyWishlists.computeIfAbsent(localName, k -> new LinkedHashSet<>()).add(itemName);
		broadcastUpdate(itemName, localName, true);
		refreshTrackedGroundItems();
	}

	public boolean removeFromWishlist(String itemName)
	{
		String localName = getLocalPlayerName();
		if (localName == null)
		{
			return false;
		}

		Set<String> myItems = partyWishlists.get(localName);
		if (myItems == null || !myItems.remove(itemName))
		{
			return false;
		}

		broadcastUpdate(itemName, localName, false);
		refreshTrackedGroundItems();
		return true;
	}

	/**
	 * Check if any party member has wished for this item ID.
	 */
	public boolean isWished(int itemId)
	{
		String itemName = resolveItemName(itemId);
		if (itemName == null)
		{
			return false;
		}

		for (Set<String> items : partyWishlists.values())
		{
			if (items.contains(itemName))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Get the list of player names who want this item.
	 */
	public List<String> getRequesters(int itemId)
	{
		String itemName = resolveItemName(itemId);
		if (itemName == null)
		{
			return Collections.emptyList();
		}

		List<String> requesters = new ArrayList<>();
		for (Map.Entry<String, Set<String>> entry : partyWishlists.entrySet())
		{
			if (entry.getValue().contains(itemName))
			{
				requesters.add(entry.getKey());
			}
		}
		return requesters;
	}

	/**
	 * Broadcast current full wishlist to party (used for sync when someone joins).
	 */
	public void broadcastWishlist()
	{
		String localName = getLocalPlayerName();
		if (localName == null)
		{
			return;
		}

		Set<String> myItems = partyWishlists.getOrDefault(localName, Collections.emptySet());
		if (myItems.isEmpty())
		{
			return;
		}

		String csv = String.join(",", myItems);
		WishlistSyncMessage syncMsg = new WishlistSyncMessage();
		syncMsg.setPlayerName(localName);
		syncMsg.setItemsCsv(csv);
		if (partyService.isInParty())
		{
			partyService.send(syncMsg);
			log.debug("Broadcasted full wishlist sync: {} items", myItems.size());
		}
	}

	// =========================================================================
	// Party message handlers
	// =========================================================================

	@Subscribe
	public void onWishlistUpdate(WishlistUpdate update)
	{
		String playerName = update.getPlayerName();
		String itemName = update.getItemName();
		boolean adding = update.isAdding();

		if (adding)
		{
			partyWishlists.computeIfAbsent(playerName, k -> new LinkedHashSet<>()).add(itemName);
			log.debug("Party update: {} added '{}'", playerName, itemName);
		}
		else
		{
			Set<String> items = partyWishlists.get(playerName);
			if (items != null)
			{
				items.remove(itemName);
				if (items.isEmpty())
				{
					partyWishlists.remove(playerName);
				}
			}
			log.debug("Party update: {} removed '{}'", playerName, itemName);
		}

		refreshTrackedGroundItems();
	}

	@Subscribe
	public void onWishlistSyncMessage(WishlistSyncMessage syncMessage)
	{
		String playerName = syncMessage.getPlayerName();
		String csv = syncMessage.getItemsCsv();

		Set<String> items = new LinkedHashSet<>();
		if (csv != null && !csv.isEmpty())
		{
			for (String item : csv.split(","))
			{
				String trimmed = item.trim().toLowerCase();
				if (!trimmed.isEmpty())
				{
					items.add(trimmed);
				}
			}
		}

		partyWishlists.put(playerName, items);
		log.debug("Received full sync from {}: {} items", playerName, items.size());
		refreshTrackedGroundItems();
	}

	@Subscribe
	public void onPartyChanged(PartyChanged event)
	{
		// Clear all wishlists when party changes (left, disbanded, new party)
		partyWishlists.clear();
		trackedGroundItems.clear();
		log.debug("Party changed, cleared all wishlists");
	}

	@Subscribe
	public void onUserJoin(UserJoin event)
	{
		// When someone new joins, broadcast our wishlist so they get synced
		broadcastWishlist();
	}

	@Subscribe
	public void onUserPart(UserPart event)
	{
		// When a user leaves, remove their wishlist
		// We need to find their display name from the member ID
		// The UserPart event has getMemberId(), but we need to map to display name
		// For simplicity, we clean up on next sync or when party changes
		log.debug("User parted from party");
	}

	// =========================================================================
	// Ground item tracking
	// =========================================================================

	@Subscribe
	public void onItemSpawned(ItemSpawned event)
	{
		TileItem tileItem = event.getItem();
		Tile tile = event.getTile();
		int itemId = tileItem.getId();

		String itemName = resolveItemName(itemId);
		if (itemName == null)
		{
			return;
		}

		if (!isWished(itemId))
		{
			return;
		}

		WorldPoint worldPoint = tile.getWorldLocation();
		WishlistGroundItem groundItem = new WishlistGroundItem(worldPoint, itemId, itemName);
		trackedGroundItems.add(groundItem);

		// Send notification if configured
		if (config.showNotifications())
		{
			List<String> requesters = getRequesters(itemId);
			String requesterNames = String.join(", ", requesters);
			String displayName = capitalizeWords(itemName);
			notifier.notify("Wished item dropped: " + displayName + " (requested by " + requesterNames + ")");
		}

		log.debug("Tracking wished ground item: {} at {}", itemName, worldPoint);
	}

	@Subscribe
	public void onItemDespawned(ItemDespawned event)
	{
		TileItem tileItem = event.getItem();
		Tile tile = event.getTile();
		int itemId = tileItem.getId();
		WorldPoint worldPoint = tile.getWorldLocation();

		Iterator<WishlistGroundItem> iter = trackedGroundItems.iterator();
		while (iter.hasNext())
		{
			WishlistGroundItem tracked = iter.next();
			if (tracked.getItemId() == itemId && tracked.getLocation().equals(worldPoint))
			{
				iter.remove();
				log.debug("Untracking ground item: {} at {}", tracked.getItemName(), worldPoint);
				break;
			}
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.HOPPING || event.getGameState() == GameState.LOGIN_SCREEN)
		{
			// Clear tracked ground items when hopping or logging out
			trackedGroundItems.clear();
		}
	}

	// =========================================================================
	// Helper methods
	// =========================================================================

	private void broadcastUpdate(String itemName, String playerName, boolean adding)
	{
		if (!partyService.isInParty())
		{
			return;
		}

		WishlistUpdate update = new WishlistUpdate();
		update.setItemName(itemName);
		update.setPlayerName(playerName);
		update.setAdding(adding);
		partyService.send(update);
	}

	private String getLocalPlayerName()
	{
		if (client.getLocalPlayer() == null)
		{
			return null;
		}
		return client.getLocalPlayer().getName();
	}

	/**
	 * Resolve an item ID to its lowercase name using the client item definitions.
	 */
	private String resolveItemName(int itemId)
	{
		String cached = itemIdToName.get(itemId);
		if (cached != null)
		{
			return cached;
		}

		ItemComposition composition = client.getItemDefinition(itemId);
		if (composition == null || composition.getName() == null || composition.getName().equals("null"))
		{
			return null;
		}

		String name = composition.getName().toLowerCase();
		itemIdToName.put(itemId, name);
		itemNameToIds.computeIfAbsent(name, k -> new HashSet<>()).add(itemId);
		return name;
	}

	/**
	 * Re-check all currently tracked ground items against the current wishlist state.
	 * Removes items that are no longer wished for.
	 */
	private void refreshTrackedGroundItems()
	{
		trackedGroundItems.removeIf(item -> !isWished(item.getItemId()));
	}

	private void sendChatMessage(String message)
	{
		chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.GAMEMESSAGE)
			.runeLiteFormattedMessage(
				new ChatMessageBuilder()
					.append(Color.CYAN, "[Wishlist] ")
					.append(message)
					.build()
			)
			.build());
	}

	private String joinArgs(String[] args, int startIndex)
	{
		StringBuilder sb = new StringBuilder();
		for (int i = startIndex; i < args.length; i++)
		{
			if (i > startIndex)
			{
				sb.append(" ");
			}
			sb.append(args[i]);
		}
		return sb.toString();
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
