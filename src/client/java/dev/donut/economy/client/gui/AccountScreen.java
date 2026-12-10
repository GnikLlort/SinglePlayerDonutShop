package dev.donut.economy.client.gui;

import dev.donut.economy.client.ClientNetwork;
import dev.donut.economy.client.ClientShopState;
import dev.donut.economy.money.CurrencyFormat;
import dev.donut.economy.net.ShopPayloads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The account summary: balance, money in and out, and how many transactions
 * produced it.
 *
 * <p>Reachable from the shop footer, the sell screen and {@code /balance}; the
 * numbers are the same ones {@code /balance} prints, taken from the snapshot.
 */
public final class AccountScreen extends ScreenBase {
	public AccountScreen() {
		super(Component.literal("Account"));
	}

	@Override
	protected void init() {
		super.init();
		ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.REFRESH));
	}

	@Override
	protected void rebuild() {
		this.hitAreas.clear();
		this.panelWidth = GuiTheme.PANEL_WIDTH;
		this.panelHeight = GuiTheme.PANEL_HEIGHT;
		this.leftPos = (this.width - this.panelWidth) / 2;
		this.topPos = (this.height - this.panelHeight) / 2;

		int footer = GuiTheme.footerY(this.topPos) + 6;
		area(this.leftPos + GuiTheme.PADDING, footer, 46, 16, () -> openScreen(new ShopScreen()), "Back to the shop");
		area(this.leftPos + GuiTheme.PADDING + 50, footer, 46, 16, () -> openScreen(new SellScreen()), "Sell items");
		area(this.leftPos + GuiTheme.PADDING + 100, footer, 46, 16, () -> {
			ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.HISTORY));
			openScreen(new HistoryScreen());
		}, "Transaction history");
		area(this.leftPos + this.panelWidth - GuiTheme.PADDING - 40, footer, 40, 16, this::onClose, "Close");
	}

	@Override
	protected void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		ClientShopState state = ClientShopState.get();
		CurrencyFormat currency = state.currency();
		drawPanel(graphics, "Account", currency.format(state.balance()));

		int x = GuiTheme.gridX(this.leftPos);
		int y = GuiTheme.gridY(this.topPos) + 8;
		int step = 18;

		text(graphics, state.accountLabel().isEmpty() ? "Single-player economy" : state.accountLabel(), x, y,
			GuiTheme.TEXT_DIM);
		y += step + 6;

		text(graphics, "Balance", x, y, GuiTheme.TEXT_DIM);
		text(graphics, currency.format(state.balance()), x + 90, y, GuiTheme.MONEY);
		y += step;

		text(graphics, "Total earned", x, y, GuiTheme.TEXT_DIM);
		text(graphics, currency.format(state.totalEarned()), x + 90, y, GuiTheme.SUCCESS);
		y += step;

		text(graphics, "Total spent", x, y, GuiTheme.TEXT_DIM);
		text(graphics, currency.format(state.totalSpent()), x + 90, y, GuiTheme.ERROR);
		y += step;

		text(graphics, "Sales", x, y, GuiTheme.TEXT_DIM);
		text(graphics, String.valueOf(state.saleCount()), x + 90, y, GuiTheme.TEXT);
		y += step;

		text(graphics, "Purchases", x, y, GuiTheme.TEXT_DIM);
		text(graphics, String.valueOf(state.purchaseCount()), x + 90, y, GuiTheme.TEXT);
		y += step;

		text(graphics, "Transactions", x, y, GuiTheme.TEXT_DIM);
		text(graphics, String.valueOf(state.transactionCount()), x + 90, y, GuiTheme.TEXT);
		y += step;

		if (state.dailyRewardCents() > 0) {
			text(graphics, "Daily reward", x, y, GuiTheme.TEXT_DIM);
			text(graphics, currency.format(state.dailyRewardCents())
				+ (state.dailyRewardReady() ? " (ready)" : " (claimed)"), x + 90, y, GuiTheme.TEXT);
		}

		drawFooter(graphics, "Transactions are saved with this world.", GuiTheme.TEXT_MUTED);
		tooltip(graphics, mouseX, mouseY);
	}

	@Override
	public void onStateChanged() {
		rebuild();
	}

	private void openScreen(Screen screen) {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(screen);
		}
	}
}
