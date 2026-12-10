package dev.donut.economy.game;

import dev.donut.economy.catalog.Catalog;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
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
	public Catalog.Meta lookup(String itemId) {
		ResourceLocation identifier = ResourceLocation.tryParse(itemId);
		if (identifier == null) {
			return null;
		}
		Item item = BuiltInRegistries.ITEM.getValue(identifier);
		if (item == null) {
			return null;
		}
		// AIR is registered under minecraft:air and is not a shop item.
		if (item == BuiltInRegistries.ITEM.getValue(ResourceLocation.withDefaultNamespace("air"))) {
			return null;
		}

		ItemStack stack = new ItemStack(item);
		int maxStack = Math.max(1, stack.getMaxStackSize());
		return new Catalog.Meta(maxStack, stack.getHoverName().getString());
	}

	/** Whether this id names a real item that can be put in an inventory. */
	public static boolean exists(String itemId) {
		ResourceLocation identifier = ResourceLocation.tryParse(itemId);
		if (identifier == null) {
			return false;
		}
		return BuiltInRegistries.ITEM.getValue(identifier) != null;
	}

	/** Resolves an id to a fresh stack of {@code count}, or {@code ItemStack.EMPTY}. */
	public static ItemStack stack(String itemId, int count) {
		ResourceLocation identifier = ResourceLocation.tryParse(itemId);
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
		ResourceLocation identifier = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return identifier == null ? "" : identifier.toString();
	}
}
