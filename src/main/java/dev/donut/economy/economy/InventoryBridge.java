package dev.donut.economy.economy;

/**
 * Everything the economy needs from the player's inventory, without the
 * economy knowing what a Minecraft player is.
 *
 * <p>This is what makes the purchase and sale rules testable off-line: the
 * unit tests drive the real {@link ShopService} with a list of strings, and the
 * game provides an implementation backed by {@code Inventory}. Keeping the
 * interface this narrow also keeps the rule "nothing is deleted before money
 * moves" in one place instead of scattered through game code.
 */
public interface InventoryBridge {
	/**
	 * How many more of {@code itemId} would fit in the inventory.
	 *
	 * <p>Empty slots count for a full stack, partial stacks of the same item
	 * count for what is left of them. Items that cannot stack count as one per
	 * slot.
	 */
	int spaceFor(String itemId);

	/**
	 * Removes up to {@code quantity} items of {@code itemId} and returns how
	 * many were actually removed.
	 *
	 * <p>Must only remove items that are safe to sell: never from the armour
	 * slots, never from the offhand, and never an item whose data components
	 * have been changed unless the caller said it may.
	 */
	int removeEligible(String itemId, int quantity, boolean allowCustom);

	/**
	 * Adds {@code quantity} items, and returns how many were added.
	 *
	 * <p>Adds nothing unless all of them fit; the caller has already checked
	 * {@link #spaceFor(String)}. A partial add is still reported honestly so
	 * the caller can undo the money.
	 */
	int add(String itemId, int quantity);

	/**
	 * How many eligible items of {@code itemId} the player is carrying.
	 * Used to answer "sell stack" and to show the sell screen.
	 */
	int countEligible(String itemId, boolean allowCustom, boolean includeOffhand);
}
