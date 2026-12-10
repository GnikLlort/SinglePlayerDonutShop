package dev.donut.economy.client.gui;

import dev.donut.economy.catalog.CatalogItem;
import dev.donut.economy.client.ClientNetwork;
import dev.donut.economy.client.ClientShopState;
import dev.donut.economy.money.CurrencyFormat;
import dev.donut.economy.net.ShopPayloads;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * The selling screen.
 *
 * <p>It lists what the player is actually carrying that the shop will buy,
 * with the quantity in the inventory and the price per item. Selecting an item
 * offers sell-one, sell-stack and sell-all; the footer always shows what the
 * current choice would pay. The three actions are the same server actions the
 * commands use, so the protection rules (no armour, no offhand, no enchanted
 * items) are applied identically.
 *
 * <p>Inventory counts come from the client's own copy of the inventory, which
 * is only used to <em>display</em> a number. The server recounts before it
 * pays, so a client that lies about its inventory gains nothing.
 */
public final class SellScreen extends ScreenBase {
	private String selectedId;
	private int page;
	private String message = "";
	private int messageColour = GuiTheme.TEXT_DIM;
	private long messageAt;

	public SellScreen() {
		super(Component.literal("Sell to the Shop"));
	}

	@Override
	protected void init() {
		super.init();
		ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.OPEN));
	}

	/** The sellable stacks currently carried, in inventory order. */
	private List<Held> held() {
		ClientShopState state = ClientShopState.get();
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return List.of();
		}
		Inventory inventory = client.player.getInventory();
		List<Held> held = new java.util.ArrayList<>();
		for (int slot = 0; slot < 36; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.isEmpty()) {
				continue;
			}
			String id = idOf(stack);
			CatalogItem item = state.find(id);
			if (item == null || !item.sellable()) {
				continue;
			}
			held.add(new Held(id, stack.copy(), item));
		}
		return held;
	}

	private record Held(String id, ItemStack stack, CatalogItem item) {
	}

	@Override
	protected void rebuild() {
		this.hitAreas.clear();
		this.panelWidth = GuiTheme.PANEL_WIDTH;
		this.panelHeight = GuiTheme.PANEL_HEIGHT;
		this.leftPos = (this.width - this.panelWidth) / 2;
		this.topPos = (this.height - this.panelHeight) / 2;

		int footer = GuiTheme.footerY(this.topPos) + 6;
		area(this.leftPos + GuiTheme.PADDING, footer, 46, 16, this::onClose, "Close");
		area(this.leftPos + GuiTheme.PADDING + 50, footer, 46, 16, () -> {
			ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.HISTORY));
			openScreen(new HistoryScreen());
		}, "Transaction history");
		area(this.leftPos + GuiTheme.PADDING + 100, footer, 46, 16, () -> openScreen(new AccountScreen()),
			"Account and balance");
		area(this.leftPos + this.panelWidth - GuiTheme.PADDING - 70, footer, 70, 16,
			() -> ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.SELL_ALL)),
			"Sell every eligible item in your inventory");

		List<Held> held = held();
		int perPage = GuiTheme.COLUMNS * GuiTheme.ROWS;
		int start = this.page * perPage;
		for (int index = 0; index < perPage; index++) {
			int position = start + index;
			if (position >= held.size()) {
				break;
			}
			Held entry = held.get(position);
			int column = index % GuiTheme.COLUMNS;
			int row = index / GuiTheme.COLUMNS;
			int x = GuiTheme.slotX(this.leftPos, column);
			int y = GuiTheme.slotY(this.topPos, row);
			area(x, y, GuiTheme.SLOT, GuiTheme.SLOT, () -> {
				this.selectedId = entry.id;
				rebuild();
			}, entry.item.displayName() + " x" + entry.stack.getCount() + " — "
				+ ClientShopState.get().currency().format(entry.item.sellPrice()) + " each");
		}

		if (this.selectedId != null) {
			int y = GuiTheme.gridY(this.topPos) + 3 * GuiTheme.SLOT + 14;
			int x = GuiTheme.gridX(this.leftPos);
			area(x, y, 56, 18, () -> sellSelected(1), "Sell one of the selected item");
			area(x + 60, y, 66, 18, () -> sellSelected(selectedStack()), "Sell one stack");
			area(x + 130, y, 70, 18, () -> sellSelected(selectedAvailable()), "Sell every one you carry");
			area(x, y + 22, 80, 18, () -> ClientNetwork.send(
				ShopPayloads.request(ShopPayloads.Action.SELL_HAND, "", 0)), "Sell whatever is in your main hand");
		}

		int pages = pageCount();
		if (pages > 1) {
			area(this.leftPos + this.panelWidth - 130, footer, 36, 16, () -> {
				if (this.page > 0) {
					this.page--;
					rebuild();
				}
			}, "Previous page");
			area(this.leftPos + this.panelWidth - 40, footer, 32, 16, () -> {
				if (this.page < pageCount() - 1) {
					this.page++;
					rebuild();
				}
			}, "Next page");
		}
	}

	private int selectedStack() {
		CatalogItem item = ClientShopState.get().find(this.selectedId);
		return item == null ? 1 : item.stackSize();
	}

	private int selectedAvailable() {
		int total = 0;
		for (Held entry : held()) {
			if (entry.id.equals(this.selectedId)) {
				total += entry.stack.getCount();
			}
		}
		return Math.max(1, total);
	}

	private void sellSelected(int amount) {
		if (this.selectedId != null) {
			ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.SELL, this.selectedId, amount));
		}
	}

	private int pageCount() {
		return Math.max(1, (held().size() + GuiTheme.COLUMNS * GuiTheme.ROWS - 1)
			/ (GuiTheme.COLUMNS * GuiTheme.ROWS));
	}

	@Override
	protected void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		ClientShopState state = ClientShopState.get();
		drawPanel(graphics, "Sell to the Shop", state.currency().format(state.balance()));
		List<Held> held = held();
		CurrencyFormat currency = state.currency();
		int perPage = GuiTheme.COLUMNS * GuiTheme.ROWS;
		int start = this.page * perPage;

		if (held.isEmpty()) {
			text(graphics, "No eligible items found.", GuiTheme.gridX(this.leftPos),
				GuiTheme.gridY(this.topPos) + 8, GuiTheme.TEXT_DIM);
		}

		for (int index = 0; index < perPage; index++) {
			int position = start + index;
			int column = index % GuiTheme.COLUMNS;
			int row = index / GuiTheme.COLUMNS;
			int x = GuiTheme.slotX(this.leftPos, column);
			int y = GuiTheme.slotY(this.topPos, row);
			drawSlotBackground(graphics, x, y, false);
			if (position >= held.size()) {
				continue;
			}
			Held entry = held.get(position);
			boolean hovered = inside(mouseX, mouseY, x, y, GuiTheme.SLOT, GuiTheme.SLOT);
			if (hovered || entry.id.equals(this.selectedId)) {
				graphics.fill(x, y, x + GuiTheme.SLOT, y + GuiTheme.SLOT, GuiTheme.SLOT_HOVER);
			}
			graphics.fakeItem(entry.stack, x + 1, y + 1);
			graphics.itemDecorations(this.font, entry.stack, x + 1, y + 1);

			if (hovered) {
				drawFooter(graphics, entry.item.displayName() + " x" + entry.stack.getCount() + "  |  "
					+ currency.format(entry.item.sellPrice()) + " each  |  total "
					+ currency.format(safeMultiply(entry.item.sellPrice(), entry.stack.getCount())),
					GuiTheme.MONEY);
			}
		}

		if (this.selectedId != null) {
			CatalogItem item = state.find(this.selectedId);
			int y = GuiTheme.gridY(this.topPos) + 3 * GuiTheme.SLOT + 4;
			int x = GuiTheme.gridX(this.leftPos);
			if (item != null) {
				text(graphics, trim(item.displayName() + " — " + currency.format(item.sellPrice()) + " each",
					this.panelWidth - 24), x, y, GuiTheme.TEXT);
			}
			int buttonY = y + 10;
			boolean oneHovered = inside(mouseX, mouseY, x, buttonY, 56, 18);
			drawButton(graphics, x, buttonY, 56, 18, "Sell 1", oneHovered, true);
			boolean stackHovered = inside(mouseX, mouseY, x + 60, buttonY, 66, 18);
			drawButton(graphics, x + 60, buttonY, 66, 18, "Sell stack", stackHovered, true);
			boolean allHovered = inside(mouseX, mouseY, x + 130, buttonY, 70, 18);
			drawButton(graphics, x + 130, buttonY, 70, 18, "Sell all of it", allHovered, true);
			boolean handHovered = inside(mouseX, mouseY, x, buttonY + 22, 80, 18);
			drawButton(graphics, x, buttonY + 22, 80, 18, "Sell held item", handHovered, true);
		}

		String fallback = held.size() + " sellable stack(s). Select an item to sell it.";
		drawFooter(graphics, currentMessage(fallback), this.messageColour);
		tooltip(graphics, mouseX, mouseY);
	}

	private static long safeMultiply(long price, int quantity) {
		try {
			return Math.multiplyExact(price, (long) quantity);
		} catch (ArithmeticException overflow) {
			return Long.MAX_VALUE;
		}
	}

	private String currentMessage(String fallback) {
		if (this.message.isEmpty() || System.currentTimeMillis() - this.messageAt > 6000) {
			return fallback;
		}
		return this.message;
	}

	private static String idOf(ItemStack stack) {
		Identifier identifier = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return identifier == null ? "" : identifier.toString();
	}

	private void openScreen(Screen screen) {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(screen);
		}
	}

	@Override
	public void onStateChanged() {
		ClientShopState state = ClientShopState.get();
		if (state.lastResultKind().startsWith("CONFIRM") && state.lastResultQuantity() > 0) {
			openScreen(new ConfirmScreen(state.lastResultAction(), state.lastResultItemId(),
				state.lastResultQuantity(), false, state.lastResultTotal(), state.lastResultBalanceAfter(),
				state.lastResultMessage()));
			return;
		}
		if (!state.lastResultMessage().isEmpty() && System.currentTimeMillis() - state.lastResultAt() < 5000) {
			this.message = state.lastResultMessage();
			this.messageColour = "FAIL".equals(state.lastResultKind()) ? GuiTheme.ERROR
				: state.lastResultKind().startsWith("CONFIRM") ? GuiTheme.MONEY : GuiTheme.SUCCESS;
			this.messageAt = System.currentTimeMillis();
		}
		rebuild();
	}
}
