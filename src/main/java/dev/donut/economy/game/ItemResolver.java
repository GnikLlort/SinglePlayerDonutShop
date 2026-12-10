package dev.donut.economy.game;

import dev.donut.economy.catalog.Catalog;
import dev.donut.economy.catalog.ItemMeta;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Looks item ids up in the game's own item registry.
 *
 * <p>This is the seam between the catalogue (which only knows strings) and
 * Minecraft (which knows what a {@code minecraft:obsidian} actually is). It is
 * also the guard against item ids in {@code prices.json} that do not exist:
 * those are reported instead of producing a purchase of nothing.
 */
public final class ItemResolver implements Catalog.ItemMetadata {
	@Override
	public ItemMeta lookup(String itemId) {
		Identifier identifier = Identifier.tryParse(itemId);
		if (identifier == null) {
			return null;
		}
		Item item = BuiltInRegistries.ITEM.getValue(identifier);
		if (item == null) {
			return null;
		}
		// AIR is registered under minecraft:air and is not a shop item.
		if (item == BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("air"))) {
			return null;
		}

		// No ItemStack here: constructing one reads DataComponents.MAX_STACK_SIZE
		// through the item's registry holder, and that throws "Components not
		// bound yet" if the catalogue is built before item components are bound
		// (which is exactly what happens in the mod's main entrypoint). Asking
		// the item directly is safe at any point in startup.
		int maxStack = Math.max(1, item.getDefaultMaxStackSize());
		String name = item.getName(ItemStack.EMPTY).getString();
		return new ItemMeta(maxStack, name);
	}

	/** Whether this id names a real item that can be put in an inventory. */
	public static boolean exists(String itemId) {
		Identifier identifier = Identifier.tryParse(itemId);
		if (identifier == null) {
			return false;
		}
		return BuiltInRegistries.ITEM.getValue(identifier) != null;
	}

	/** Resolves an id to a fresh stack of {@code count}, or {@code ItemStack.EMPTY}. */
	public static ItemStack stack(String itemId, int count) {
		Identifier identifier = Identifier.tryParse(itemId);
		if (identifier == null) {
			return ItemStack.EMPTY;
		}
		Item item = BuiltInRegistries.ITEM.getValue(identifier);
		if (item == null) {
			return ItemStack.EMPTY;
		}
		return new ItemStack(item, count);
	}

	/** The registry id of a stack, or an empty string for a malformed stack. */
	public static String idOf(ItemStack stack) {
		Identifier identifier = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return identifier == null ? "" : identifier.toString();
	}
}
