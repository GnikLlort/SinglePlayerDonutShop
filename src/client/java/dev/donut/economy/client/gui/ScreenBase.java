package dev.donut.economy.client.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;

/**
 * A screen that draws a shop panel and a row of hit areas.
 *
 * <p>The shop is drawn on plain {@link Screen} rather than
 * {@link net.minecraft.client.gui.screens.inventory.AbstractContainerScreen}.
 * That is a deliberate security choice: a container screen is a window onto
 * the server's slots, and every click on it is a container click that a bug
 * could turn into an item transfer. A plain screen has no slots, no carried
 * stack and nothing to duplicate. Every interaction becomes a
 * {@code /shop}-style request that the server validates.
 *
 * <p>That means hover, clicks and keyboard handling are all explicit here,
 * which is also what makes it easy to know that nothing is being pulled into
 * the player's inventory.
 */
public abstract class ScreenBase extends Screen {
	/** A rectangle on screen that reacts to a click. */
	public record HitArea(int x, int y, int width, int height, Runnable action, String tooltip) {
		public boolean contains(double mouseX, double mouseY) {
			return mouseX >= this.x && mouseX < this.x + this.width && mouseY >= this.y
				&& mouseY < this.y + this.height;
		}
	}

	protected int leftPos;
	protected int topPos;
	protected int panelWidth = GuiTheme.PANEL_WIDTH;
	protected int panelHeight = GuiTheme.PANEL_HEIGHT;
	protected final List<HitArea> hitAreas = new ArrayList<>();

	/** The shop screen currently on display, so packets can find it. */
	private static ScreenBase current;

	protected ScreenBase(Component title) {
		super(title);
		current = this;
	}

	/** The visible shop screen, or {@code null} when none is open. */
	public static ScreenBase current() {
		return current;
	}

	@Override
	public void removed() {
		if (current == this) {
			current = null;
		}
		super.removed();
	}

	/** Rebuilds the hit areas whenever the window or the data changes. */
	protected abstract void rebuild();

	/** Called when the screen is resized. */
	@Override
	protected void init() {
		this.leftPos = (this.width - this.panelWidth) / 2;
		this.topPos = (this.height - this.panelHeight) / 2;
		rebuild();
	}

	/** Whether a point is inside a rectangle. */
	protected static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	/** Adds a hit area and returns it. */
	protected HitArea area(int x, int y, int width, int height, Runnable action, String tooltip) {
		HitArea area = new HitArea(x, y, width, height, action, tooltip);
		this.hitAreas.add(area);
		return area;
	}

	// ------------------------------------------------------------------
	// Drawing helpers
	// ------------------------------------------------------------------

	protected void drawPanel(GuiGraphicsExtractor graphics, String title, String subtitle) {
		graphics.fill(this.leftPos - 1, this.topPos - 1, this.leftPos + this.panelWidth + 1,
			this.topPos + this.panelHeight + 1, GuiTheme.PANEL_BORDER);
		graphics.fill(this.leftPos, this.topPos, this.leftPos + this.panelWidth, this.topPos + this.panelHeight,
			GuiTheme.PANEL_BODY);
		graphics.fill(this.leftPos, this.topPos, this.leftPos + this.panelWidth, this.topPos + GuiTheme.HEADER_HEIGHT,
			GuiTheme.PANEL_HEADER);
		graphics.fill(this.leftPos + GuiTheme.PADDING, this.topPos + GuiTheme.HEADER_HEIGHT - 1,
			this.leftPos + this.panelWidth - GuiTheme.PADDING, this.topPos + GuiTheme.HEADER_HEIGHT, 0xFF3A4356);
		graphics.fill(this.leftPos, this.topPos + this.panelHeight - GuiTheme.FOOTER_HEIGHT,
			this.leftPos + this.panelWidth, this.topPos + this.panelHeight, GuiTheme.PANEL_FOOTER);
		graphics.fill(this.leftPos + GuiTheme.PADDING, this.topPos + this.panelHeight - GuiTheme.FOOTER_HEIGHT,
			this.leftPos + this.panelWidth - GuiTheme.PADDING,
			this.topPos + this.panelHeight - GuiTheme.FOOTER_HEIGHT + 1, 0xFF3A4356);

		text(graphics, title, this.leftPos + GuiTheme.PADDING, this.topPos + 6, GuiTheme.TEXT);
		if (subtitle != null && !subtitle.isEmpty()) {
			int width = this.font.width(subtitle);
			text(graphics, subtitle, this.leftPos + this.panelWidth - GuiTheme.PADDING - width, this.topPos + 6,
				GuiTheme.MONEY);
		}
	}

	protected void drawFooter(GuiGraphicsExtractor graphics, String text, int colour) {
		if (text == null || text.isEmpty()) {
			return;
		}
		String trimmed = this.font.width(text) > this.panelWidth - GuiTheme.PADDING * 2
			? trim(text, this.panelWidth - GuiTheme.PADDING * 2)
			: text;
		text(graphics, trimmed, this.leftPos + GuiTheme.PADDING, this.topPos + this.panelHeight
			- GuiTheme.FOOTER_HEIGHT + 10, colour);
	}

	/** Draws text with a shadow, which keeps it legible on the panel colours. */
	protected void text(GuiGraphicsExtractor graphics, String value, int x, int y, int colour) {
		graphics.text(this.font, value, x, y, colour, true);
	}

	protected String trim(String value, int width) {
		if (this.font.width(value) <= width) {
			return value;
		}
		StringBuilder out = new StringBuilder();
		for (char character : value.toCharArray()) {
			if (this.font.width(out.toString() + character + "…") > width) {
				break;
			}
			out.append(character);
		}
		return out.append('…').toString();
	}

	protected void drawSlotBackground(GuiGraphicsExtractor graphics, int x, int y, boolean hovered) {
		graphics.fill(x, y, x + GuiTheme.SLOT, y + GuiTheme.SLOT, GuiTheme.SLOT_BACK);
		graphics.fill(x, y, x + GuiTheme.SLOT, y + 1, 0xFF3C4657);
		graphics.fill(x, y, x + 1, y + GuiTheme.SLOT, 0xFF3C4657);
		graphics.fill(x, y + GuiTheme.SLOT - 1, x + GuiTheme.SLOT, y + GuiTheme.SLOT, 0xFF12151B);
		graphics.fill(x + GuiTheme.SLOT - 1, y, x + GuiTheme.SLOT, y + GuiTheme.SLOT, 0xFF12151B);
		if (hovered) {
			graphics.fill(x, y, x + GuiTheme.SLOT, y + GuiTheme.SLOT, GuiTheme.SLOT_HOVER);
		}
	}

	/** A small button: filled box, border, centred label. */
	protected void drawButton(GuiGraphicsExtractor graphics, int x, int y, int width, int height, String label,
			boolean hovered, boolean enabled) {
		int body = !enabled ? GuiTheme.BUTTON_DISABLED : (hovered ? GuiTheme.BUTTON_HOVER : GuiTheme.BUTTON_BACK);
		graphics.fill(x, y, x + width, y + height, 0xFF12151B);
		graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, body);
		if (hovered && enabled) {
			graphics.fill(x + 1, y + 1, x + width - 1, y + 2, 0xFF7C8AA5);
		}
		int colour = enabled ? GuiTheme.TEXT : GuiTheme.TEXT_MUTED;
		graphics.text(this.font, label, x + (width - this.font.width(label)) / 2,
			y + (height - this.font.lineHeight) / 2 + 1, colour, true);
	}

	/** Tooltip drawn above everything else, at the pointer. */
	protected void tooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		for (HitArea area : this.hitAreas) {
			if (area.tooltip() != null && !area.tooltip().isEmpty() && area.contains(mouseX, mouseY)) {
				graphics.setTooltipForNextFrame(this.font, Component.literal(area.tooltip()), mouseX, mouseY);
				return;
			}
		}
	}

	// ------------------------------------------------------------------
	// Input
	// ------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
			for (int i = this.hitAreas.size() - 1; i >= 0; i--) {
				HitArea area = this.hitAreas.get(i);
				if (area.contains(event.x(), event.y())) {
					area.action().run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (scrollY != 0 && onScroll(scrollY > 0)) {
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	/** Hook for paging; returns whether the scroll was used. */
	protected boolean onScroll(boolean up) {
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isEscape() || event.input() == InputConstants.KEY_E) {
			onClose();
			return true;
		}
		if (onKey(event)) {
			return true;
		}
		return super.keyPressed(event);
	}

	/** Hook for screen-specific keys; returns whether the key was used. */
	protected boolean onKey(KeyEvent event) {
		return false;
	}

	/**
	 * Called by the client when the server sends a fresh snapshot: the screen
	 * rebuilds its hit areas so the new prices and balance are what the next
	 * click acts on.
	 */
	public void onStateChanged() {
		rebuild();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** A texture-less screen: the listener keeps the world visible behind it. */
	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		extractTransparentBackground(graphics);
	}

	/** Shortcut used by several screens. */
	protected static Identifier icon(String path) {
		return Identifier.withDefaultNamespace("textures/gui/sprites/" + path);
	}

	/** Draws the screen content; called from the render pass. */
	protected abstract void extract(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta);

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		extract(graphics, mouseX, mouseY, delta);
	}
}
