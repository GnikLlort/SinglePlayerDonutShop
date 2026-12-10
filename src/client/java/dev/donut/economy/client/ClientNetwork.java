package dev.donut.economy.client;

import dev.donut.economy.net.ShopPayloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/**
 * Receives the server's answers and routes them into {@link ClientShopState}.
 *
 * <p>Handlers run on the client thread, so they may touch screens directly.
 * The current shop screen is told to rebuild its clickable areas the moment
 * new prices or a new balance arrive; that is what stops a fast double-click
 * from being priced with a stale balance.
 */
public final class ClientNetwork implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(ShopPayloads.Snapshot.TYPE, (payload, context) ->
			handleSnapshot(payload));

		ClientPlayNetworking.registerGlobalReceiver(ShopPayloads.Result.TYPE, (payload, context) ->
			handleResult(payload));

		ClientPlayNetworking.registerGlobalReceiver(ShopPayloads.History.TYPE, (payload, context) ->
			handleHistory(payload));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientShopState.get().reset());
	}

	private static void handleSnapshot(ShopPayloads.Snapshot payload) {
		ClientShopState state = ClientShopState.get();
		state.apply(payload);
		refreshOpenScreen();
	}

	private static void handleResult(ShopPayloads.Result payload) {
		ClientShopState state = ClientShopState.get();
		state.apply(payload);
		refreshOpenScreen();
	}

	private static void handleHistory(ShopPayloads.History payload) {
		ClientShopState.get().apply(payload);
		refreshOpenScreen();
	}

	/** Tells the visible shop screen that its data moved. */
	static void refreshOpenScreen() {
		Minecraft client = Minecraft.getInstance();
		if (client.screen instanceof dev.donut.economy.client.gui.ScreenBase screen) {
			screen.onStateChanged();
		}
	}

	/** Sends a request to the server, if a connection exists. */
	public static void send(ShopPayloads.Request request) {
		if (ClientPlayNetworking.canSend(ShopPayloads.Request.TYPE)) {
			ClientShopState.get().setAwaitingReply(true);
			ClientPlayNetworking.send(request);
		}
	}
}
