package dev.donut.economy.client.gui;

import dev.donut.economy.catalog.CatalogItem;
import dev.donut.economy.client.ClientNetwork;
import dev.donut.economy.client.ClientShopState;
import dev.donut.economy.money.CurrencyFormat;
import dev.donut.economy.net.ShopPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * The "are you sure?" screen for a large transaction.
 *
 * <p>The server asks for this when a total crosses the configured threshold.
 * It is a real screen rather than a second click on the same button so that the
 * amount, the item and the resulting balance are all on screen while the player
 * decides — and so that letting go of the mouse cannot buy something by
 * accident.
 *
 * <p>Confirming sends the same request marked as confirmed; the server still
 * re-checks the balance, the room and the price, so a stale screen cannot buy
 * something the player cannot pay for.
 */
public final class ConfirmScreen extends ScreenBase {
	private final ShopPayloads.Action action;
	private final String itemId;
	private final int quantity;
	private final boolean includeOffhand;
	private final long total;
	private final long balanceAfter;
	private final String serverMessage;

	public ConfirmScreen(ShopPayloads.Action action, String itemId, int quantity, boolean includeOffhand, long total,
			long balanceAfter, String serverMessage) {
		super(Component.literal("Confirm"));
		this.action = action;
		this.itemId = itemId == null ? "" : itemId;
		this.quantity = quantity;
		this.includeOffhand = includeOffhand;
		this.total = total;
		this.balanceAfter = balanceAfter;
		this.serverMessage = serverMessage == null ? "" : serverMessage;
	}

	@Override
	protected void rebuild() {
		this.hitAreas.clear();
		this.panelWidth = GuiTheme.PANEL_WIDTH;
		this.panelHeight = GuiTheme.PANEL_HEIGHT;
		this.leftPos = (this.width - this.panelWidth) / 2;
		this.topPos = (this.height - this.panelHeight) / 2;

		int y = GuiTheme.footerY(this.topPos) + 6;
		int x = this.leftPos + GuiTheme.PADDING;
		area(x, y, 70, 16, this::confirm, "Go ahead with the transaction");
		area(x + 74, y, 60, 16, this::cancel, "Go back without doing anything");
	}

	private void confirm() {
		if (this.action == ShopPayloads.Action.SELL_ALL) {
			ClientNetwork.send(ShopPayloads.confirmed(ShopPayloads.Action.SELL_ALL, "", 0, false));
		} else {
			ClientNetwork.send(ShopPayloads.confirmed(this.action, this.itemId, this.quantity, this.includeOffhand));
		}
		back();
	}

	private void cancel() {
		back();
	}

	private void back() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(new ShopScreen());
		}
	}

	@Override
	protected void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		ClientShopState state = ClientShopState.get();
		CurrencyFormat currency = state.currency();
		CatalogItem item = state.find(this.itemId);
		String name = item != null ? item.displayName()
			: (this.itemId.isEmpty() ? (this.action == ShopPayloads.Action.SELL_ALL ? "everything you carry" : "this")
				: this.itemId);
		boolean buying = this.action == ShopPayloads.Action.BUY;

		drawPanel(graphics, buying ? "Confirm purchase" : "Confirm sale", currency.format(state.balance()));

		int x = GuiTheme.gridX(this.leftPos);
		int y = GuiTheme.gridY(this.topPos) + 4;

		Identifier identifier = Identifier.tryParse(this.itemId);
		var resolved = identifier == null ? null : BuiltInRegistries.ITEM.getValue(identifier);
		if (resolved != null) {
			ItemStack stack = new ItemStack(resolved);
			graphics.fakeItem(stack, x, y);
			graphics.itemDecorations(this.font, stack, x, y);
			y += 22;
		}

		String headline = buying ? "Buy " + this.quantity + " x " + name
			: (this.action == ShopPayloads.Action.SELL_ALL ? "Sell " + this.quantity + " item(s)"
				: "Sell " + this.quantity + " x " + name);
		text(graphics, headline, x, y, GuiTheme.TEXT);
		y += 12;
		text(graphics, "Total: " + currency.format(this.total), x, y,
			buying ? GuiTheme.BUY : GuiTheme.SELL);
		y += 12;
		if (this.balanceAfter > 0) {
			text(graphics, "Balance after: " + currency.format(this.balanceAfter), x, y, GuiTheme.TEXT_DIM);
			y += 12;
		}

		if (!this.serverMessage.isEmpty()) {
			text(graphics, trim(this.serverMessage, this.panelWidth - 24), x, y, GuiTheme.TEXT_MUTED);
		}

		int buttonY = GuiTheme.footerY(this.topPos) + 6;
		drawButton(graphics, this.leftPos + GuiTheme.PADDING, buttonY, 70, 16, "Confirm",
			inside(mouseX, mouseY, this.leftPos + GuiTheme.PADDING, buttonY, 70, 16), true);
		drawButton(graphics, this.leftPos + GuiTheme.PADDING + 74, buttonY, 60, 16, "Cancel",
			inside(mouseX, mouseY, this.leftPos + GuiTheme.PADDING + 74, buttonY, 60, 16), true);

		drawFooter(graphics, buying ? "This is a large purchase." : "This is a large sale.", GuiTheme.TEXT_DIM);
		tooltip(graphics, mouseX, mouseY);
	}
}
