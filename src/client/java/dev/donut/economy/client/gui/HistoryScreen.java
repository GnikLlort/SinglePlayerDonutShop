package dev.donut.economy.client.gui;

import dev.donut.economy.client.ClientNetwork;
import dev.donut.economy.client.ClientShopState;
import dev.donut.economy.data.Transaction;
import dev.donut.economy.data.TransactionType;
import dev.donut.economy.money.CurrencyFormat;
import dev.donut.economy.net.ShopPayloads;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * The transaction history, one page of eight entries at a time.
 *
 * <p>Newest first, with the time, what happened, how many, the total and the
 * balance afterwards. The balance afterwards is the figure recorded at the
 * time, not a recalculation, so old lines keep making sense after prices
 * change.
 */
public final class HistoryScreen extends ScreenBase {
	private static final int ROWS_PER_PAGE = 8;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM HH:mm")
		.withZone(ZoneId.systemDefault());

	private int page;

	public HistoryScreen() {
		super(Component.literal("Transaction History"));
	}

	@Override
	protected void init() {
		super.init();
		ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.HISTORY));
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
		area(this.leftPos + GuiTheme.PADDING + 50, footer, 46, 16, () -> openScreen(new AccountScreen()),
			"Account summary");
		area(this.leftPos + this.panelWidth - GuiTheme.PADDING - 40, footer, 40, 16, this::onClose, "Close");

		int pages = pageCount();
		if (pages > 1) {
			area(this.leftPos + this.panelWidth - 130, footer, 36, 16, () -> {
				if (this.page > 0) {
					this.page--;
					rebuild();
				}
			}, "Newer transactions");
			area(this.leftPos + this.panelWidth - 86, footer, 36, 16, () -> {
				if (this.page < pages - 1) {
					this.page++;
					rebuild();
				}
			}, "Older transactions");
		}
	}

	private int pageCount() {
		int size = ClientShopState.get().history().size();
		return Math.max(1, (size + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
	}

	@Override
	protected void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		ClientShopState state = ClientShopState.get();
		CurrencyFormat currency = state.currency();
		drawPanel(graphics, "Transaction History", currency.format(state.balance()));

		List<Transaction> history = state.history();
		if (history.isEmpty()) {
			text(graphics, "No transactions yet.", GuiTheme.gridX(this.leftPos),
				GuiTheme.gridY(this.topPos) + 8, GuiTheme.TEXT_DIM);
		}

		int start = this.page * ROWS_PER_PAGE;
		int y = GuiTheme.gridY(this.topPos) + 2;
		for (int index = 0; index < ROWS_PER_PAGE; index++) {
			int position = start + index;
			if (position >= history.size()) {
				break;
			}
			Transaction transaction = history.get(position);
			int rowY = y + index * 16;

			if (index % 2 == 0) {
				graphics.fill(this.leftPos + GuiTheme.PADDING, rowY - 2, this.leftPos + this.panelWidth
					- GuiTheme.PADDING, rowY + 14, 0x252E3543);
			}

			int iconX = this.leftPos + GuiTheme.PADDING + 2;
			int iconY = rowY - 1;
			ResourceLocation identifier = Identifier.tryParse(transaction.itemId());
			var resolved = identifier == null ? null : BuiltInRegistries.ITEM.getValue(identifier);
			if (resolved != null) {
				ItemStack stack = new ItemStack(resolved);
				graphics.fakeItem(stack, iconX, iconY);
			} else {
				graphics.fill(iconX, iconY, iconX + 16, iconY + 16, transaction.type().isSpend()
					? GuiTheme.ERROR : GuiTheme.SUCCESS);
			}

			String time = TIME.format(Instant.ofEpochMilli(transaction.time()));
			graphics.text(this.font, time, iconX + 22, rowY + 4, GuiTheme.TEXT_MUTED, true);

			String what = describe(transaction);
			graphics.text(this.font, trim(what, this.panelWidth - 170), iconX + 74, rowY + 4, GuiTheme.TEXT, true);

			String amount = (transaction.type().isSpend() ? "-" : "+") + currency.format(transaction.total());
			graphics.text(this.font, amount, this.leftPos + this.panelWidth - GuiTheme.PADDING - 58, rowY + 4,
				transaction.type().isSpend() ? GuiTheme.ERROR : GuiTheme.SUCCESS, true);
		}

		if (!history.isEmpty()) {
			drawFooter(graphics, "Page " + (this.page + 1) + "/" + pageCount() + "  |  "
				+ state.transactionCount() + " transaction(s) in total", GuiTheme.TEXT_DIM);
		}
		tooltip(graphics, mouseX, mouseY);
	}

	private static String describe(Transaction transaction) {
		String name = transaction.displayName().isEmpty() ? transaction.itemId() : transaction.displayName();
		if (transaction.type() == TransactionType.STARTING_BALANCE) {
			return "Starting balance";
		}
		if (!transaction.hasItem()) {
			return name;
		}
		return transaction.quantity() + " x " + name;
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
