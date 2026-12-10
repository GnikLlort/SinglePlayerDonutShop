package dev.donut.economy.client;

import dev.donut.economy.client.gui.ShopScreen;
import dev.donut.economy.net.ShopPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/**
 * Client entry point.
 *
 * <p>Registers a key binding for opening the shop. Packet receivers live in
 * {@link ClientNetwork}, which Fabric loads as a second client entry point.
 *
 * <p>The key binding is a convenience: the shop is a screen with no inventory
 * container behind it, so opening it from a key press is safe — there is no
 * slot state to lose and no menu to leave hanging on the server.
 */
public final class DonutEconomyClient implements ClientModInitializer {
	private static KeyMapping openShopKey;

	@Override
	public void onInitializeClient() {
		openShopKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.donut_economy.open_shop",
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_K,
			KeyMapping.Category.MISC
		));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openShopKey.consumeClick()) {
				if (client.player != null && client.screen == null) {
					client.gui.setScreen(new ShopScreen());
				}
			}
		});
	}

	/** Sends a request without a screen, used by the key binding path. */
	static void requestSnapshot() {
		ClientNetwork.send(ShopPayloads.request(ShopPayloads.Action.OPEN));
	}
}
