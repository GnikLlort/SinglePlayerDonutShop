package dev.donut.economy.client.gui;

import dev.donut.economy.catalog.CatalogItem;
import dev.donut.economy.client.ClientNetwork;
import dev.donut.economy.client.ClientShopState;
import dev.donut.economy.config.ShopCategory;
import dev.donut.economy.money.CurrencyFormat;
import dev.donut.economy.net.ShopPayloads;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * The shop itself: a category bar, an item grid, a money line and a footer.
 *
 * <p>The layout is the classic server-shop one, because it is the layout
 * players already know how to read: nine columns of items, one line of
 * categories at the top, and the balance wherever the player looks first —
 * top right. Each item's buy and sell price is printed in the tooltip and, for
 * the hovered item, under the grid.
 *
 * <p>States, in the order they are reached: categories → items → item detail
 * (quantity buttons) → confirmation for a large total. Escape always goes back
 * one step, and the footer always says what the current step will do.
 */
public final class ShopScreen extends ScreenBase {
	private enum View {
		CATEGORIES,
		ITEMS,
		DETAIL,
		SEARCH,
		CONFIRM,
	}

	private static final int[] QUANTITIES = {1, 8, 16, 32, 64};

	private View view = View.CATEGORIES;
	private ShopCategory category = ShopCategory.BLOCKS;
	private int page;
	private String searchQuery = "";
	private String itemId;
	private int quantity = 1;
	private String message = "";
	private int messageColour = GuiTheme.TEXT_DIM;
	private long messageAt;
	private long openedAt = System.currentTimeMillis();

	public ShopScreen() {
		super(Component.literal("Donut Shop"));
	}

	@Override
	protected void init() {
		super.init();
		this.openedAt = System.currentTimeMillis();
		ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.OPEN));
	}

	// ==================================================================
	// Layout
	// ==================================================================

	@Override
	protected void rebuild() {
		this.hitAreas.clear();
		this.panelWidth = GuiTheme.PANEL_WIDTH;
		this.panelHeight = GuiTheme.PANEL_HEIGHT;
		this.leftPos = (this.width - this.panelWidth) / 2;
		this.topPos = (this.height - this.panelHeight) / 2;

		buildNavigation();

		switch (this.view) {
			case CATEGORIES -> buildCategories();
			case ITEMS, SEARCH -> buildGrid();
			case DETAIL -> buildDetail();
			case CONFIRM -> buildConfirm();
		}
	}

	private void buildNavigation() {
		int footer = GuiTheme.footerY(this.topPos);
		int y = footer + 6;
		int x = this.leftPos + GuiTheme.PADDING;

		area(x, y, 46, 16, () -> {
			if (this.view == View.DETAIL || this.view == View.CONFIRM) {
				setView(View.ITEMS);
			} else if (this.view == View.ITEMS || this.view == View.SEARCH) {
				setView(View.CATEGORIES);
			} else {
				onClose();
			}
		}, "Back");

		area(x + 50, y, 46, 16, () -> setView(View.SEARCH), "Search items by name or id");
		area(x + 100, y, 46, 16, () -> {
			ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.HISTORY));
			openScreen(new HistoryScreen());
		}, "Transaction history");
		area(x + 150, y, 46, 16, () -> openScreen(new AccountScreen()), "Account and balance");
		area(this.leftPos + this.panelWidth - GuiTheme.PADDING - 16, y, 16, 16, this::onClose, "Close");
	}

	private void buildCategories() {
		ShopCategory[] categories = ShopCategory.values();
		for (int index = 0; index < categories.length; index++) {
			final ShopCategory target = categories[index];
			int column = index % 9;
			int row = index / 9;
			int x = GuiTheme.slotX(this.leftPos, column);
			int y = GuiTheme.gridY(this.topPos) + row * 26 + 4;
			area(x, y, GuiTheme.SLOT, GuiTheme.SLOT, () -> {
				this.category = target;
				this.page = 0;
				setView(View.ITEMS);
			}, target.displayName() + " — " + ClientShopState.get().category(target).size() + " items");
		}

		// "All items" and "Buy me" style shortcuts along the bottom of the page.
		int y = GuiTheme.gridY(this.topPos) + 4 * 26 + 8;
		area(this.leftPos + GuiTheme.PADDING, y, 74, 18, () -> {
			this.category = null;
			this.view = View.SEARCH;
			this.searchQuery = "";
			this.page = 0;
			openScreen(new SearchScreen());
		}, "Browse every item");
	}

	private void buildGrid() {
		List<CatalogItem> list = visibleItems();
		int start = this.page * (GuiTheme.COLUMNS * GuiTheme.ROWS);
		for (int index = 0; index < GuiTheme.COLUMNS * GuiTheme.ROWS; index++) {
			int position = start + index;
			if (position >= list.size()) {
				break;
			}
			CatalogItem item = list.get(position);
			int column = index % GuiTheme.COLUMNS;
			int row = index / GuiTheme.COLUMNS;
			int x = GuiTheme.slotX(this.leftPos, column);
			int y = GuiTheme.slotY(this.topPos, row);
			area(x, y, GuiTheme.SLOT, GuiTheme.SLOT, () -> {
				this.itemId = item.id();
				this.quantity = 1;
				setView(View.DETAIL);
			}, tooltipFor(item));
		}

		int pages = pageCount();
		if (pages > 1) {
			int y = GuiTheme.footerY(this.topPos) + 6;
			area(this.leftPos + this.panelWidth - 130, y, 36, 16, () -> {
				if (this.page > 0) {
					this.page--;
					rebuild();
				}
			}, "Previous page");
			area(this.leftPos + this.panelWidth - 40, y, 32, 16, () -> {
				if (this.page < pageCount() - 1) {
					this.page++;
					rebuild();
				}
			}, "Next page");
		}
	}

	private void buildDetail() {
		CatalogItem item = ClientShopState.get().find(this.itemId);
		if (item == null) {
			return;
		}
		int y = GuiTheme.gridY(this.topPos) + 3 * GuiTheme.SLOT + 12;
		for (int index = 0; index < QUANTITIES.length; index++) {
			final int amount = QUANTITIES[index];
			int x = GuiTheme.gridX(this.leftPos) + index * 26;
			area(x, y, 24, 18, () -> {
				this.quantity = Math.min(amount, item.stackSize());
				rebuild();
			}, "Set quantity to " + amount);
		}

		int confirmY = y + 22;
		area(GuiTheme.gridX(this.leftPos), confirmY, 76, 18, () -> confirmPurchase(item, this.quantity),
			"Buy " + this.quantity + " x " + item.displayName());
		area(GuiTheme.gridX(this.leftPos) + 80, confirmY, 60, 18, () -> {
			int stack = item.stackSize();
			this.quantity = stack;
			rebuild();
		}, "One stack (" + item.stackSize() + ")");
		area(GuiTheme.gridX(this.leftPos) + 144, confirmY, 60, 18,
			() -> ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.BUY_MAX, item.id(), 1)),
			"Buy as many as you can afford and carry");
	}

	private void buildConfirm() {
		int y = GuiTheme.gridY(this.topPos) + 2 * GuiTheme.SLOT;
		area(GuiTheme.gridX(this.leftPos), y, 78, 18, () -> {
			ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.BUY, this.itemId, this.quantity));
			setView(View.DETAIL);
		}, "Confirm the purchase");
		area(GuiTheme.gridX(this.leftPos) + 82, y, 60, 18, () -> setView(View.DETAIL), "Cancel");
	}

	// ==================================================================
	// Drawing
	// ==================================================================

	@Override
	protected void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		ClientShopState state = ClientShopState.get();

		switch (this.view) {
			case CATEGORIES -> {
				drawPanel(graphics, "Donut Shop", state.currency().format(state.balance()));
				drawCategories(graphics, mouseX, mouseY);
				drawFooter(graphics, "Pick a category. Balance: " + state.currency().format(state.balance()),
					GuiTheme.TEXT_DIM);
			}
			case ITEMS, SEARCH -> {
				String title = this.view == View.SEARCH ? "Search: " + this.searchQuery
					: this.category.displayName();
				drawPanel(graphics, title, state.currency().format(state.balance()));
				drawGrid(graphics, mouseX, mouseY);
				drawFooter(graphics, footerText(), GuiTheme.TEXT_DIM);
			}
			case DETAIL -> {
				CatalogItem item = state.find(this.itemId);
				drawPanel(graphics, item == null ? "Item" : item.displayName(),
					state.currency().format(state.balance()));
				drawDetail(graphics, mouseX, mouseY, item);
			}
			case CONFIRM -> {
				CatalogItem item = state.find(this.itemId);
				drawPanel(graphics, "Confirm purchase", state.currency().format(state.balance()));
				drawConfirm(graphics, mouseX, mouseY, item);
			}
		}

		tooltip(graphics, mouseX, mouseY);
	}

	private void drawCategories(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		ShopCategory[] categories = ShopCategory.values();
		for (int index = 0; index < categories.length; index++) {
			ShopCategory target = categories[index];
			int column = index % 9;
			int row = index / 9;
			int x = GuiTheme.slotX(this.leftPos, column);
			int y = GuiTheme.gridY(this.topPos) + row * 26 + 4;
			boolean hovered = inside(mouseX, mouseY, x, y, GuiTheme.SLOT, GuiTheme.SLOT);
			drawSlotBackground(graphics, x, y, hovered);
			drawItem(graphics, new ItemStack(resolve(target.iconItem())), x + 1, y + 1);
			int count = ClientShopState.get().category(target).size();
			String label = target.displayName() + "  (" + count + ")";
			text(graphics, trim(label, this.panelWidth - 24), GuiTheme.gridX(this.leftPos),
				y + 20, hovered ? GuiTheme.TEXT : GuiTheme.TEXT_DIM);
		}

		int y = GuiTheme.gridY(this.topPos) + 4 * 26 + 8;
		boolean hovered = inside(mouseX, mouseY, this.leftPos + GuiTheme.PADDING, y, 74, 18);
		drawButton(graphics, this.leftPos + GuiTheme.PADDING, y, 74, 18, "All items", hovered, true);
	}

	private void drawGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		List<CatalogItem> list = visibleItems();
		CurrencyFormat currency = ClientShopState.get().currency();
		int perPage = GuiTheme.COLUMNS * GuiTheme.ROWS;
		int start = this.page * perPage;

		for (int index = 0; index < perPage; index++) {
			int position = start + index;
			int column = index % GuiTheme.COLUMNS;
			int row = index / GuiTheme.COLUMNS;
			int x = GuiTheme.slotX(this.leftPos, column);
			int y = GuiTheme.slotY(this.topPos, row);

			if (position >= list.size()) {
				drawSlotBackground(graphics, x, y, false);
				continue;
			}

			CatalogItem item = list.get(position);
			boolean hovered = inside(mouseX, mouseY, x, y, GuiTheme.SLOT, GuiTheme.SLOT);
			drawSlotBackground(graphics, x, y, hovered);
			drawItem(graphics, new ItemStack(resolve(item.id())), x + 1, y + 1);

			// A green tick for buyable and an amber dot for sellable, so the
			// grid is readable without hovering every icon.
			if (item.purchasable()) {
				graphics.fill(x + GuiTheme.SLOT - 4, y + 2, x + GuiTheme.SLOT - 2, y + 4, GuiTheme.BUY);
			}
			if (item.sellable()) {
				graphics.fill(x + GuiTheme.SLOT - 4, y + 5, x + GuiTheme.SLOT - 2, y + 7, GuiTheme.SELL);
			}

			if (hovered) {
				// The price of whatever the pointer is over, right above the footer.
				drawFooter(graphics, (item.purchasable() ? "Buy " + currency.format(item.buyPrice()) : "Not buyable")
					+ "   " + (item.sellable() ? "Sell " + currency.format(item.sellPrice()) : "Not sellable"),
					GuiTheme.MONEY);
			}
		}

		int pages = pageCount();
		if (pages > 1) {
			int y = GuiTheme.footerY(this.topPos) + 9;
			String label = "Page " + (this.page + 1) + "/" + pages;
			graphics.text(this.font, label, this.leftPos + this.panelWidth - 90, y, GuiTheme.TEXT_DIM, true);
			drawButton(graphics, this.leftPos + this.panelWidth - 130, GuiTheme.footerY(this.topPos) + 6, 36, 16,
				"<", inside(mouseX, mouseY, this.leftPos + this.panelWidth - 130,
					GuiTheme.footerY(this.topPos) + 6, 36, 16), this.page > 0);
			drawButton(graphics, this.leftPos + this.panelWidth - 40, GuiTheme.footerY(this.topPos) + 6, 32, 16,
				">", inside(mouseX, mouseY, this.leftPos + this.panelWidth - 40,
					GuiTheme.footerY(this.topPos) + 6, 32, 16), this.page < pages - 1);
		}
	}

	private void drawDetail(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CatalogItem item) {
		if (item == null) {
			drawFooter(graphics, "This item is no longer in the catalogue.", GuiTheme.ERROR);
			return;
		}
		CurrencyFormat currency = ClientShopState.get().currency();
		int x = GuiTheme.gridX(this.leftPos);
		int y = GuiTheme.gridY(this.topPos);

		drawSlotBackground(graphics, x, y, false);
		drawItem(graphics, new ItemStack(resolve(item.id())), x + 1, y + 1);
		text(graphics, trim(item.displayName(), this.panelWidth - 40), x + 24, y + 1, GuiTheme.TEXT);
		text(graphics, item.id(), x + 24, y + 11, GuiTheme.TEXT_MUTED);
		text(graphics, "Buy: " + (item.purchasable() ? currency.format(item.buyPrice()) : "disabled"),
			x, y + 22, item.purchasable() ? GuiTheme.BUY : GuiTheme.TEXT_MUTED);
		text(graphics, "Sell: " + (item.sellable() ? currency.format(item.sellPrice()) : "disabled"),
			x, y + 32, item.sellable() ? GuiTheme.SELL : GuiTheme.TEXT_MUTED);
		text(graphics, "Stack: " + item.stackSize() + "   Balance: " + currency.format(ClientShopState.get().balance()),
			x, y + 42, GuiTheme.TEXT_DIM);

		long total = 0;
		try {
			total = Math.multiplyExact(item.buyPrice(), (long) this.quantity);
		} catch (ArithmeticException ignored) {
			total = Long.MAX_VALUE;
		}
		text(graphics, "Quantity: " + this.quantity + "   Total: " + currency.format(total), x, y + 54,
			GuiTheme.MONEY);

		int buttonY = y + 3 * GuiTheme.SLOT + 12;
		for (int index = 0; index < QUANTITIES.length; index++) {
			int buttonX = x + index * 26;
			boolean selected = this.quantity == Math.min(QUANTITIES[index], item.stackSize());
			boolean hovered = inside(mouseX, mouseY, buttonX, buttonY, 24, 18);
			drawButton(graphics, buttonX, buttonY, 24, 18, String.valueOf(QUANTITIES[index]), hovered, true);
			if (selected) {
				graphics.fill(buttonX, buttonY + 16, buttonX + 24, buttonY + 18, GuiTheme.MONEY);
			}
		}

		int confirmY = buttonY + 22;
		boolean buyHovered = inside(mouseX, mouseY, x, confirmY, 76, 18);
		drawButton(graphics, x, confirmY, 76, 18, "Buy x" + this.quantity, buyHovered, item.purchasable());
		boolean stackHovered = inside(mouseX, mouseY, x + 80, confirmY, 60, 18);
		drawButton(graphics, x + 80, confirmY, 60, 18, "Stack", stackHovered, item.purchasable());
		boolean maxHovered = inside(mouseX, mouseY, x + 144, confirmY, 60, 18);
		drawButton(graphics, x + 144, confirmY, 60, 18, "Buy max", maxHovered, item.purchasable());

		drawFooter(graphics, currentMessage("Buying " + this.quantity + " costs " + currency.format(total)),
			messageColour(System.currentTimeMillis(), GuiTheme.TEXT_DIM));
	}

	private void drawConfirm(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CatalogItem item) {
		CurrencyFormat currency = ClientShopState.get().currency();
		int x = GuiTheme.gridX(this.leftPos);
		int y = GuiTheme.gridY(this.topPos);

		if (item != null) {
			drawSlotBackground(graphics, x, y, false);
			drawItem(graphics, new ItemStack(resolve(item.id())), x + 1, y + 1);
			text(graphics, item.displayName(), x + 24, y + 1, GuiTheme.TEXT);
			long total = 0;
			try {
				total = Math.multiplyExact(item.buyPrice(), (long) this.quantity);
			} catch (ArithmeticException ignored) {
				total = Long.MAX_VALUE;
			}
			text(graphics, "Confirm: buy " + this.quantity + " for " + currency.format(total), x, y + 24,
				GuiTheme.MONEY);
		}

		int buttonY = y + 2 * GuiTheme.SLOT;
		boolean confirmHovered = inside(mouseX, mouseY, x, buttonY, 78, 18);
		drawButton(graphics, x, buttonY, 78, 18, "Confirm", confirmHovered, true);
		boolean cancelHovered = inside(mouseX, mouseY, x + 82, buttonY, 60, 18);
		drawButton(graphics, x + 82, buttonY, 60, 18, "Cancel", cancelHovered, true);
		drawFooter(graphics, "This is a large purchase. Click Confirm to proceed.", GuiTheme.TEXT_DIM);
	}

	// ==================================================================
	// Behaviour
	// ==================================================================

	/** Sets the view and rebuilds, keeping the message on screen. */
	private void setView(View next) {
		this.view = next;
		if (next == View.SEARCH) {
			openScreen(new SearchScreen());
			return;
		}
		rebuild();
	}

	private void confirmPurchase(CatalogItem item, int amount) {
		if (!item.purchasable()) {
			say("This item is not for sale.", GuiTheme.ERROR);
			return;
		}
		// The confirmation threshold is the server's to apply: it answers with
		// CONFIRM and this screen, in turn, opens ConfirmScreen. Two places
		// deciding would eventually disagree.
		ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.BUY, item.id(), amount));
	}

	/** Price times quantity, saturating instead of overflowing. */
	private static long totalFor(CatalogItem item, int quantity) {
		try {
			return Math.multiplyExact(item.buyPrice(), (long) quantity);
		} catch (ArithmeticException overflow) {
			return Long.MAX_VALUE;
		}
	}

	private void openScreen(Screen screen) {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(screen);
		}
	}

	private List<CatalogItem> visibleItems() {
		ClientShopState state = ClientShopState.get();
		if (this.view == View.SEARCH) {
			return state.items().stream()
				.filter(item -> matches(item, this.searchQuery))
				.toList();
		}
		return this.category == null ? state.items() : state.category(this.category);
	}

	static boolean matches(CatalogItem item, String query) {
		if (query == null || query.isBlank()) {
			return true;
		}
		String needle = query.trim().toLowerCase();
		return item.displayName().toLowerCase().contains(needle)
			|| item.id().toLowerCase().contains(needle)
			|| item.category().displayName().toLowerCase().contains(needle);
	}

	private int pageCount() {
		int size = visibleItems().size();
		int perPage = GuiTheme.COLUMNS * GuiTheme.ROWS;
		return Math.max(1, (size + perPage - 1) / perPage);
	}

	private String footerText() {
		int size = visibleItems().size();
		int pages = pageCount();
		String base = size + " item(s)" + (pages > 1 ? ", page " + (this.page + 1) + "/" + pages : "");
		return currentMessage(base);
	}

	private String currentMessage(String fallback) {
		if (this.message.isEmpty() || System.currentTimeMillis() - this.messageAt > 6000) {
			return fallback;
		}
		return this.message;
	}

	private int messageColour(long now, int fallback) {
		if (this.message.isEmpty() || now - this.messageAt > 6000) {
			return fallback;
		}
		return this.messageColour;
	}

	private void say(String text, int colour) {
		this.message = text;
		this.messageColour = colour;
		this.messageAt = System.currentTimeMillis();
	}

	private String tooltipFor(CatalogItem item) {
		CurrencyFormat currency = ClientShopState.get().currency();
		return item.displayName()
			+ (item.purchasable() ? "  |  Buy " + currency.format(item.buyPrice()) : "  |  not buyable")
			+ (item.sellable() ? "  |  Sell " + currency.format(item.sellPrice()) : "  |  not sellable");
	}

	private void drawItem(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
		if (stack.isEmpty()) {
			return;
		}
		graphics.fakeItem(stack, x, y);
		graphics.itemDecorations(this.font, stack, x, y);
	}

	private static net.minecraft.world.item.Item resolve(String itemId) {
		Identifier identifier = Identifier.tryParse(itemId);
		if (identifier == null) {
			return net.minecraft.world.item.Items.AIR;
		}
		var item = BuiltInRegistries.ITEM.getValue(identifier);
		return item == null ? net.minecraft.world.item.Items.AIR : item;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		// Give the server a moment, then show what it said last.
		ClientShopState state = ClientShopState.get();
		if (state.lastResultAt() > this.openedAt && !this.message.isEmpty()
			&& System.currentTimeMillis() - this.messageAt > 6000) {
			this.message = "";
		}
		super.extractRenderState(graphics, mouseX, mouseY, delta);
	}

	@Override
	protected boolean onKey(KeyEvent event) {
		if (event.input() == com.mojang.blaze3d.platform.InputConstants.KEY_BACKSPACE && this.view != View.CATEGORIES) {
			this.view = View.CATEGORIES;
			rebuild();
			return true;
		}
		return false;
	}

	@Override
	public void onStateChanged() {
		ClientShopState state = ClientShopState.get();
		if (!state.lastResultMessage().isEmpty() && System.currentTimeMillis() - state.lastResultAt() < 5000) {
			say(state.lastResultMessage(), state.lastResultKind().startsWith("CONFIRM") ? GuiTheme.MONEY
				: ("FAIL".equals(state.lastResultKind()) ? GuiTheme.ERROR : GuiTheme.SUCCESS));
		}

		// The server decides when a total is large enough to need a second
		// click; show exactly what it asked about.
		if (state.lastResultKind().startsWith("CONFIRM") && state.lastResultQuantity() > 0) {
			ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.REFRESH));
			openScreen(new ConfirmScreen(state.lastResultAction(), state.lastResultItemId(),
				state.lastResultQuantity(), false, state.lastResultTotal(), state.lastResultBalanceAfter(),
				state.lastResultMessage()));
			return;
		}
		rebuild();
	}

	/** A list of names for the search screen, sorted the way the grid shows them. */
	static List<String> categoryNames() {
		List<String> names = new ArrayList<>();
		for (ShopCategory category : ShopCategory.values()) {
			names.add(category.displayName());
		}
		return names;
	}
}
