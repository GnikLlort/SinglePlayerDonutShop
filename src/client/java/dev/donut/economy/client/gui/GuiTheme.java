package dev.donut.economy.client.gui;

/**
 * The shop's colours and measurements, in one place.
 *
 * <p>A server-shop look: a dark blue-grey panel, a gold accent for money, green
 * for buying, amber for selling and red for refusals. Nothing here is
 * animated; the point is that a price and a button are readable at a glance.
 */
public final class GuiTheme {
	private GuiTheme() {
	}

	// Panel
	public static final int PANEL_BORDER = 0xFF1B1F2A;
	public static final int PANEL_BODY = 0xFF252B38;
	public static final int PANEL_INNER = 0xFF2E3543;
	public static final int PANEL_HEADER = 0xFF1E2430;
	public static final int PANEL_FOOTER = 0xFF1E2430;

	// Slots and buttons
	public static final int SLOT_BACK = 0xFF171B23;
	public static final int SLOT_HOVER = 0x80F2C94C;
	public static final int BUTTON_BACK = 0xFF3A4356;
	public static final int BUTTON_HOVER = 0xFF4A5670;
	public static final int BUTTON_DISABLED = 0xFF2A303C;

	// Text
	public static final int TEXT = 0xFFEEF2F7;
	public static final int TEXT_DIM = 0xFF9AA4B2;
	public static final int TEXT_MUTED = 0xFF6B7A8F;
	public static final int MONEY = 0xFFF2C94C;
	public static final int BUY = 0xFF6FCF97;
	public static final int SELL = 0xFFF2A25C;
	public static final int ERROR = 0xFFEB5757;
	public static final int SUCCESS = 0xFF6FCF97;

	// Measurements
	public static final int SLOT = 18;
	public static final int ICON = 16;
	public static final int ROW_HEIGHT = 20;
	public static final int HEADER_HEIGHT = 26;
	public static final int FOOTER_HEIGHT = 28;
	public static final int PADDING = 8;
	public static final int COLUMNS = 9;
	public static final int ROWS = 5;

	/** Width of the whole panel. 9 slots plus padding on both sides. */
	public static final int PANEL_WIDTH = COLUMNS * SLOT + PADDING * 2;

	/** Height of the item area (five rows of slots). */
	public static final int GRID_HEIGHT = ROWS * SLOT;

	/** Height of the panel with a header and a footer. */
	public static final int PANEL_HEIGHT = HEADER_HEIGHT + GRID_HEIGHT + FOOTER_HEIGHT + PADDING * 2;

	public static int gridX(int leftPos) {
		return leftPos + PADDING;
	}

	public static int gridY(int topPos) {
		return topPos + HEADER_HEIGHT + PADDING;
	}

	public static int slotX(int leftPos, int column) {
		return gridX(leftPos) + column * SLOT;
	}

	public static int slotY(int topPos, int row) {
		return gridY(topPos) + row * SLOT;
	}

	public static int footerY(int topPos) {
		return topPos + PANEL_HEIGHT - FOOTER_HEIGHT - PADDING;
	}
}
