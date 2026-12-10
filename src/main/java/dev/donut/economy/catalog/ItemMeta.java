package dev.donut.economy.catalog;

/**
 * What the game knows about an item that the shop needs to display it.
 *
 * @param stackSize  the largest stack the item allows
 * @param displayName the item's name in the player's language
 */
public record ItemMeta(int stackSize, String displayName) {
	public ItemMeta {
		if (stackSize < 1) {
			stackSize = 1;
		}
		if (displayName == null || displayName.isBlank()) {
			displayName = "Unknown item";
		}
	}
}
