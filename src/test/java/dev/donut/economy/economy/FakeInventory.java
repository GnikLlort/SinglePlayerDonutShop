package dev.donut.economy.economy;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * An inventory made of numbers, for testing the shop rules without Minecraft.
 *
 * <p>It keeps a per-item count and a separate "room" figure, so a test can
 * describe a full inventory independently of what it holds. {@code add} fills
 * as much of the room as it can and reports what it managed, exactly as the
 * real bridge does.
 */
public final class FakeInventory implements InventoryBridge {
	private final Map<String, Integer> counts = new HashMap<>();
	private final Map<String, Integer> room = new HashMap<>();
	private final Map<String, Integer> stackSize = new HashMap<>();
	private int defaultStackSize = 64;
	private int defaultRoom = 36 * 64;

	/** Every add is remembered, so a test can check items were given back. */
	private final Deque<String> log = new ArrayDeque<>();

	@Override
	public int spaceFor(String itemId) {
		return this.room.getOrDefault(itemId, this.defaultRoom);
	}

	@Override
	public int removeEligible(String itemId, int quantity, boolean allowCustom) {
		int held = count(itemId);
		int removed = Math.min(held, quantity);
		if (removed <= 0) {
			return 0;
		}
		this.counts.put(itemId, held - removed);
		this.log.add("remove " + removed + " " + itemId);
		return removed;
	}

	@Override
	public int add(String itemId, int quantity) {
		int space = spaceFor(itemId);
		int added = Math.min(space, quantity);
		if (added <= 0) {
			return 0;
		}
		this.counts.merge(itemId, added, Integer::sum);
		this.room.put(itemId, space - added);
		this.log.add("add " + added + " " + itemId);
		return added;
	}

	@Override
	public int countEligible(String itemId, boolean allowCustom, boolean includeOffhand) {
		return count(itemId);
	}

	private int count(String itemId) {
		return this.counts.getOrDefault(itemId, 0);
	}

	// --- test helpers -----------------------------------------------------

	public FakeInventory with(String itemId, int quantity) {
		this.counts.put(itemId, quantity);
		return this;
	}

	/** Sets how much more of an item will fit; zero means the inventory is full. */
	public FakeInventory room(String itemId, int space) {
		this.room.put(itemId, space);
		return this;
	}

	public FakeInventory stackSize(int size) {
		this.defaultStackSize = size;
		return this;
	}

	public int held(String itemId) {
		return count(itemId);
	}

	public java.util.List<String> log() {
		return java.util.List.copyOf(this.log);
	}

	public int defaultStackSize() {
		return this.defaultStackSize;
	}
}
