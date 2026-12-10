package dev.donut.economy.game;

import dev.donut.economy.economy.InventoryBridge;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The real inventory, seen through {@link InventoryBridge}.
 *
 * <p>Three safety rules live here, because this is the only code that touches
 * a player's items:
 *
 * <ul>
 *   <li><b>Armour is never sold.</b> The inventory iterator covers the six
 *       equipment slots as well as the 36 carried ones; the equipment slots
 *       are simply never visited for removal.</li>
 *   <li><b>The offhand is never sold</b> unless the caller asked for it by
 *       name ({@code /sell hand} with the item in the offhand).</li>
 *   <li><b>Modified items are protected.</b> A stack with a custom name, an
 *       enchantment, stored enchantments, or any custom data component is
 *       only sold when the catalogue entry says modified items may be sold.
 *       This is the difference between "sell my diamonds" and "sell the sword
 *       I spent an hour enchanting".</li>
 * </ul>
 *
 * <p>Stack sizes are respected: a 64-stack item and a 1-stack item are both
 * handled by looping over the actual stacks instead of assuming 64.
 */
public final class PlayerInventoryBridge implements InventoryBridge {
	/** Inventory slots 0-35 are the carried inventory, in vanilla order. */
	private static final int CARRIED_SLOTS = 36;

	private final Player player;

	public PlayerInventoryBridge(Player player) {
		this.player = player;
	}

	@Override
	public int spaceFor(String itemId) {
		Identifier identifier = Identifier.tryParse(itemId);
		if (identifier == null) {
			return 0;
		}
		var item = BuiltInRegistries.ITEM.getValue(identifier);
		if (item == null) {
			return 0;
		}

		Inventory inventory = this.player.getInventory();
		int maxStack = Math.max(1, new ItemStack(item).getMaxStackSize());
		int space = 0;
		int parked = MoveCursor.parkedSlot(this.player);

		for (int slot = 0; slot < CARRIED_SLOTS; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.isEmpty() || slot == parked) {
				space += maxStack;
			} else if (stack.is(item)) {
				space += Math.max(0, maxStack - stack.getCount());
			}
			if (space < 0) {
				// Overflow paranoia: a full inventory cannot report negative space.
				return 0;
			}
		}
		return Math.min(space, CARRIED_SLOTS * maxStack);
	}

	@Override
	public int add(String itemId, int quantity) {
		if (quantity <= 0) {
			return 0;
		}
		Identifier identifier = Identifier.tryParse(itemId);
		if (identifier == null) {
			return 0;
		}
		var item = BuiltInRegistries.ITEM.getValue(identifier);
		if (item == null) {
			return 0;
		}

		int maxStack = Math.max(1, new ItemStack(item).getMaxStackSize());
		int remaining = quantity;

		// First fill partial stacks, which keeps the inventory tidy, then use
		// empty slots. This mirrors what a player expects from "buy".
		Inventory inventory = this.player.getInventory();
		int parked = MoveCursor.parkedSlot(this.player);
		for (int slot = 0; slot < CARRIED_SLOTS && remaining > 0; slot++) {
			if (slot == parked) {
				continue;
			}
			ItemStack stack = inventory.getItem(slot);
			if (!stack.isEmpty() && stack.is(item) && stack.getCount() < maxStack) {
				int add = Math.min(remaining, maxStack - stack.getCount());
				stack.setCount(stack.getCount() + add);
				inventory.setItem(slot, stack);
				remaining -= add;
			}
		}
		for (int slot = 0; slot < CARRIED_SLOTS && remaining > 0; slot++) {
			if (slot != parked && inventory.getItem(slot).isEmpty()) {
				int add = Math.min(remaining, maxStack);
				inventory.setItem(slot, new ItemStack(item, add));
				remaining -= add;
			}
		}

		inventory.setChanged();
		return quantity - remaining;
	}

	@Override
	public int removeEligible(String itemId, int quantity, boolean allowCustom) {
		if (quantity <= 0) {
			return 0;
		}
		Identifier identifier = Identifier.tryParse(itemId);
		if (identifier == null) {
			return 0;
		}
		var item = BuiltInRegistries.ITEM.getValue(identifier);
		if (item == null) {
			return 0;
		}

		Inventory inventory = this.player.getInventory();
		int remaining = quantity;

		// Only the 36 carried slots: never armour (36-39), never the offhand (40).
		int parked = MoveCursor.parkedSlot(this.player);
		for (int slot = 0; slot < CARRIED_SLOTS && remaining > 0; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (slot == parked || stack.isEmpty() || !stack.is(item)) {
				continue;
			}
			if (!allowCustom && isProtected(stack)) {
				continue;
			}
			int take = Math.min(remaining, stack.getCount());
			if (take <= 0) {
				continue;
			}
			if (take == stack.getCount()) {
				inventory.setItem(slot, ItemStack.EMPTY);
			} else {
				stack.setCount(stack.getCount() - take);
				inventory.setItem(slot, stack);
			}
			remaining -= take;
		}

		if (remaining != quantity) {
			inventory.setChanged();
		}
		return quantity - remaining;
	}

	@Override
	public int countEligible(String itemId, boolean allowCustom, boolean includeOffhand) {
		Identifier identifier = Identifier.tryParse(itemId);
		if (identifier == null) {
			return 0;
		}
		var item = BuiltInRegistries.ITEM.getValue(identifier);
		if (item == null) {
			return 0;
		}

		Inventory inventory = this.player.getInventory();
		long total = 0;
		int parked = MoveCursor.parkedSlot(this.player);
		for (int slot = 0; slot < CARRIED_SLOTS; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (slot != parked && !stack.isEmpty() && stack.is(item) && (allowCustom || !isProtected(stack))) {
				total += stack.getCount();
			}
		}
		if (includeOffhand) {
			ItemStack offhand = this.player.getItemBySlot(EquipmentSlot.OFFHAND);
			if (!offhand.isEmpty() && offhand.is(item) && (allowCustom || !isProtected(offhand))) {
				total += offhand.getCount();
			}
		}
		return (int) Math.min(total, Integer.MAX_VALUE);
	}

	/** Removes items held in the main hand specifically. */
	public int removeFromMainHand(int quantity, boolean allowCustom) {
		Inventory inventory = this.player.getInventory();
		int slot = selectedSlot(inventory);
		// While an item is "on the cursor" the selected slot reads as empty, and
		// the real stack is the one being held. Handle both, so /sell hand works
		// whether or not the player has recently clicked something.
		ItemStack held = MoveCursor.parked(this.player);
		boolean parked = true;
		if (held.isEmpty()) {
			held = inventory.getItem(slot);
			parked = false;
		}
		if (held.isEmpty()) {
			return 0;
		}
		if (!allowCustom && isProtected(held)) {
			return 0;
		}
		int take = Math.min(quantity, held.getCount());
		if (take <= 0) {
			return 0;
		}
		held.shrink(take);
		if (!parked) {
			inventory.setChanged();
		}
		return take;
	}

	/** The inventory slot the player has selected in the hotbar. */
	private static int selectedSlot(Inventory inventory) {
		int selected = inventory.getSelectedSlot();
		return selected >= 0 && selected < 9 ? selected : 0;
	}

	/** Every sellable item the player is carrying, for the "sell all" preview. */
	public List<String> sellableItemIds() {
		List<String> ids = new ArrayList<>();
		Inventory inventory = this.player.getInventory();
		int parked = MoveCursor.parkedSlot(this.player);
		for (int slot = 0; slot < CARRIED_SLOTS; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (slot == parked || stack.isEmpty()) {
				continue;
			}
			String id = ItemResolver.idOf(stack);
			if (!id.isEmpty() && !ids.contains(id)) {
				ids.add(id);
			}
		}
		return ids;
	}

	/**
	 * Whether a stack carries something the player added: a name, an
	 * enchantment, stored contents, or any other data component beyond what the
	 * item was created with.
	 */
	public static boolean isProtected(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.has(DataComponents.CUSTOM_NAME)) {
			return true;
		}
		if (stack.isEnchanted()) {
			return true;
		}
		if (stack.has(DataComponents.STORED_ENCHANTMENTS)) {
			return true;
		}
		if (stack.has(DataComponents.CUSTOM_DATA)) {
			return true;
		}
		// Damaged gear keeps its wear; selling it would quietly throw that away.
		if (stack.isDamaged()) {
			return true;
		}
		return false;
	}

	public Player player() {
		return this.player;
	}
}
