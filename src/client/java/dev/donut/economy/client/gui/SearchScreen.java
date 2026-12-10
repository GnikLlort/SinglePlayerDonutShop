package dev.donut.economy.client.gui;

import dev.donut.economy.catalog.CatalogItem;
import dev.donut.economy.client.ClientNetwork;
import dev.donut.economy.client.ClientShopState;
import dev.donut.economy.money.CurrencyFormat;
import dev.donut.economy.net.ShopPayloads;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Search across the catalogue: names, item ids and categories, partial matches.
 *
 * <p>The field is a normal {@link EditBox}, so typing, deleting and pasting all
 * behave as they do anywhere else in the game. Results are filtered from the
 * snapshot the server sent, which means a search can never reveal an item the
 * shop does not sell.
 */
public final class SearchScreen extends ScreenBase {
	private EditBox field;
	private int page;
	private String query = "";

	private final String initialQuery;

	public SearchScreen() {
		this("");
	}

	/** Opens with the query filled in, used by {@code /shop search <text>}. */
	public SearchScreen(String initialQuery) {
		super(Component.literal("Search the Shop"));
		this.initialQuery = initialQuery == null ? "" : initialQuery;
		this.query = this.initialQuery;
	}

	@Override
	protected void init() {
		super.init();
		this.field = new EditBox(this.font, this.leftPos + GuiTheme.PADDING,
			this.topPos + GuiTheme.HEADER_HEIGHT + 2, this.panelWidth - GuiTheme.PADDING * 2 - 54, 16,
			Component.literal("Search"));
		this.field.setMaxLength(48);
		this.field.setValue(this.query);
		this.field.setResponder(value -> {
			this.query = value;
			this.page = 0;
			rebuild();
		});
		this.addRenderableWidget(this.field);
		this.setInitialFocus(this.field);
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
		area(this.leftPos + GuiTheme.PADDING + 50, footer, 46, 16, this::onClose, "Close");

		List<CatalogItem> results = results();
		int perPage = GuiTheme.COLUMNS * GuiTheme.ROWS;
		int start = this.page * perPage;
		for (int index = 0; index < perPage; index++) {
			int position = start + index;
			if (position >= results.size()) {
				break;
			}
			CatalogItem item = results.get(position);
			int column = index % GuiTheme.COLUMNS;
			int row = index / GuiTheme.COLUMNS;
			int x = GuiTheme.slotX(this.leftPos, column);
			int y = GuiTheme.slotY(this.topPos, row);
			area(x, y, GuiTheme.SLOT, GuiTheme.SLOT, () -> buy(item), "Click to buy 1 x " + item.displayName());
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

	private void buy(CatalogItem item) {
		if (item.purchasable()) {
			ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.BUY, item.id(), 1));
		}
	}

	private List<CatalogItem> results() {
		List<CatalogItem> all = ClientShopState.get().items();
		if (this.query.isBlank()) {
			return all;
		}
		return all.stream().filter(item -> ShopScreen.matches(item, this.query)).toList();
	}

	private int pageCount() {
		return Math.max(1, (results().size() + GuiTheme.COLUMNS * GuiTheme.ROWS - 1)
			/ (GuiTheme.COLUMNS * GuiTheme.ROWS));
	}

	@Override
	protected void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		ClientShopState state = ClientShopState.get();
		CurrencyFormat currency = state.currency();
		drawPanel(graphics, "Search the Shop", currency.format(state.balance()));

		List<CatalogItem> results = results();
		int start = this.page * GuiTheme.COLUMNS * GuiTheme.ROWS;
		for (int index = 0; index < GuiTheme.COLUMNS * GuiTheme.ROWS; index++) {
			int position = start + index;
			int column = index % GuiTheme.COLUMNS;
			int row = index / GuiTheme.COLUMNS;
			int x = GuiTheme.slotX(this.leftPos, column);
			int y = GuiTheme.slotY(this.topPos, row);
			boolean hovered = inside(mouseX, mouseY, x, y, GuiTheme.SLOT, GuiTheme.SLOT);
			drawSlotBackground(graphics, x, y, hovered);
			if (position >= results.size()) {
				continue;
			}
			CatalogItem item = results.get(position);
			Identifier identifier = Identifier.tryParse(item.id());
			var resolved = identifier == null ? null : BuiltInRegistries.ITEM.getValue(identifier);
			if (resolved != null) {
				ItemStack stack = new ItemStack(resolved);
				graphics.fakeItem(stack, x + 1, y + 1);
			}
			if (hovered) {
				drawFooter(graphics, item.displayName() + "  |  buy "
					+ (item.purchasable() ? currency.format(item.buyPrice()) : "n/a") + "  |  sell "
					+ (item.sellable() ? currency.format(item.sellPrice()) : "n/a"), GuiTheme.MONEY);
			}
		}

		if (this.field != null) {
			this.field.extractRenderState(graphics, mouseX, mouseY, delta);
		}

		String fallback = results.size() + " result(s)";
		drawFooter(graphics, fallback, GuiTheme.TEXT_DIM);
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
