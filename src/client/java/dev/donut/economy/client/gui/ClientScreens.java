package dev.donut.economy.client.gui;

import dev.donut.economy.command.ShopScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;

/**
 * The client end of {@link ShopScreens}.
 *
 * <p>The common sources find this class by name and call {@link #open}, which
 * keeps Minecraft's client-only screen classes out of the server classpath: a
 * dedicated server never loads this file, and the shop commands still answer
 * with text if it is missing.
 */
public final class ClientScreens {
	private ClientScreens() {
	}

	/**
	 * Opens a shop screen.
	 *
	 * <p>The {@code ServerPlayer} argument is the player the server asked for
	 * this screen; it is only used to prove the request came from the server
	 * side. The screen reads its data from {@link dev.donut.economy.client.ClientShopState},
	 * which is filled by the snapshot the server sends when the screen opens.
	 */
	public static void open(ServerPlayer player, ShopScreens.Page page) {
		open(player, page, "");
	}

	/**
	 * Opens a shop screen, passing an argument such as a search query.
	 *
	 * <p>In single-player this is called from the integrated server's thread, and
	 * screens may only be touched on the client thread, so the switch is handed
	 * to the client to run on its next tick.
	 */
	public static void open(ServerPlayer player, ShopScreens.Page page, String argument) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || player == null) {
			return;
		}
		if (!client.player.getUUID().equals(player.getUUID())) {
			// A screen for somebody else is not ours to open.
			return;
		}

		client.execute(() -> show(page, argument));
	}

	private static void show(ShopScreens.Page page, String argument) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}
		switch (page) {
			case MAIN -> client.gui.setScreen(new ShopScreen());
			case SELL -> client.gui.setScreen(new SellScreen());
			case HISTORY -> client.gui.setScreen(new HistoryScreen());
			case ACCOUNT -> client.gui.setScreen(new AccountScreen());
			case SEARCH -> client.gui.setScreen(new SearchScreen(argument));
		}
	}
}
