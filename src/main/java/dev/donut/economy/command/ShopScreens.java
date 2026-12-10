package dev.donut.economy.command;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Opens shop screens from server-side code.
 *
 * <p>A Minecraft screen only exists on the client, and the class that draws it
 * is client-only. Rather than link the common sources against client classes
 * (which would break a dedicated server), this class looks the client opener up
 * by name the first time it is needed. In a single-player game the class is
 * always there; if it is not — a dedicated server, or a client without the
 * client half of the mod — opening a screen reports a message instead of
 * throwing.
 */
public final class ShopScreens {
	private static final Logger LOGGER = LoggerFactory.getLogger(ShopScreens.class);
	private static final String CLIENT_OPENER = "dev.donut.economy.client.gui.ClientScreens";

	private static boolean unavailable;

	private ShopScreens() {
	}

	/** Which screen to open. */
	public enum Page {
		MAIN,
		SELL,
		HISTORY,
		ACCOUNT,
		SEARCH,
	}

	public static boolean isClientPresent() {
		return FabricLoader.getInstance().isModLoaded("donut_economy")
			&& classExists(CLIENT_OPENER);
	}

	private static boolean classExists(String name) {
		try {
			Class.forName(name, false, ShopScreens.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException | LinkageError absent) {
			return false;
		}
	}

	public static void open(ServerPlayer player, Page page) {
		open(player, page, "");
	}

	/** Opens the search screen with a query already typed in. */
	public static void openSearch(ServerPlayer player, String query) {
		open(player, Page.SEARCH, query);
	}

	private static void open(ServerPlayer player, Page page, String argument) {
		if (unavailable) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
				"The shop screen is not available in this environment."));
			return;
		}
		try {
			Class<?> opener = Class.forName(CLIENT_OPENER, true, ShopScreens.class.getClassLoader());
			var method = opener.getMethod("open", ServerPlayer.class, Page.class, String.class);
			method.invoke(null, player, page, argument);
		} catch (ClassNotFoundException | NoSuchMethodException absent) {
			unavailable = true;
			LOGGER.info("The shop screens are not present (common-only installation); commands still work.");
			player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
				"The shop screen is not available here; use /shop list, /shop search and /sell hand."));
		} catch (ReflectiveOperationException | LinkageError error) {
			LOGGER.error("Could not open the {} screen.", page, error);
			player.sendSystemMessage(net.minecraft.network.chat.Component.literal(
				"The shop screen could not be opened. See the log for details."));
		}
	}
}
