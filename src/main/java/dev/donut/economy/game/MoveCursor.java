package dev.donut.economy.game;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Where an item goes while it is being sold.
 *
 * <p>In 26.3 the item a player has clicked but not yet dropped is stored in the
 * "carried" stack of the open container menu, and the slot it came from reads as
 * empty while that is the case. An inventory that trusted the slots would
 * therefore miss exactly the item the player is holding over a slot, and a
 * purchase made at that moment could be delivered into the slot that is really
 * still occupied.
 *
 * <p>This helper parks the carried stack for the duration of one sell-all
 * request: it is put back into its own slot, the sale runs against a normal
 * inventory, and afterwards the open menu is left with the same carried stack
 * it started with — by then empty, because the very stack that was being held
 * is the one that was sold. Nothing is destroyed if the sale fails: the stack is
 * put back into the slot and the carried stack is cleared, which is the same
 * end state the player would reach by clicking to drop it.
 *
 * <p>Everything here runs on the server thread, which is the same thread that
 * moves the carried stack, so the save/restore cannot race a click.
 */
public final class MoveCursor {
	/** How long a park is trusted; anything older is treated as finished. */
	private static final long PARK_TIMEOUT_MILLIS = 5_000L;

	private static final Map<Player, Park> PARKS = new IdentityHashMap<>();

	private MoveCursor() {
	}

	/** The stack that was taken out of a slot and is being held. */
	public static ItemStack parked(Player player) {
		Park park = PARKS.get(player);
		if (park == null || System.currentTimeMillis() - park.at > PARK_TIMEOUT_MILLIS) {
			return ItemStack.EMPTY;
		}
		return park.stack;
	}

	/** The hotbar slot that stack came from, or -1. */
	public static int parkedSlot(Player player) {
		Park park = PARKS.get(player);
		if (park == null || System.currentTimeMillis() - park.at > PARK_TIMEOUT_MILLIS) {
			return -1;
		}
		return park.slot;
	}

	/**
	 * Takes any held stack and puts it back into its slot, so the inventory the
	 * sale sees is the inventory the player really has.
	 *
	 * <p>Safe to call at any time: does nothing when nothing is held.
	 */
	public static void begin(Player player) {
		ItemStack carried = player.containerMenu.getCarried();
		if (carried.isEmpty()) {
			return;
		}

		int slot = player.getInventory().getSelectedSlot();
		if (slot < 0 || slot > 8) {
			slot = 0;
		}
		ItemStack inSlot = player.getInventory().getItem(slot);
		if (!inSlot.isEmpty()) {
			// Two stacks in the same place: the slot is occupied, so the held
			// stack cannot go back where it came from. Leave it alone rather
			// than risk overwriting either stack.
			return;
		}

		PARKS.put(player, new Park(carried, slot, System.currentTimeMillis()));
		player.getInventory().setItem(slot, carried);
		player.containerMenu.setCarried(ItemStack.EMPTY);
		player.getInventory().setChanged();
		player.containerMenu.broadcastChanges();
	}

	/**
	 * Puts back whatever was parked, if it is still there. Called after the sale;
	 * if the items were sold the slot is empty again and nothing is returned.
	 */
	public static void end(Player player) {
		Park park = PARKS.remove(player);
		if (park == null) {
			return;
		}
		ItemStack inSlot = player.getInventory().getItem(park.slot);
		if (!inSlot.isEmpty()) {
			player.containerMenu.setCarried(inSlot);
			player.getInventory().setItem(park.slot, ItemStack.EMPTY);
		}
		player.getInventory().setChanged();
		player.containerMenu.broadcastChanges();
	}

	private record Park(ItemStack stack, int slot, long at) {
	}
}
