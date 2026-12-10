package dev.donut.economy.game;

import dev.donut.economy.config.ShopSettings;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * Plays the shop's sounds, with every switch from {@code settings.json} applied.
 *
 * <p>Each sound is sent to one player rather than to the level, so a shared
 * world does not fill with other people's purchases.
 *
 * <p>The packet is built by hand rather than going through
 * {@code Player.playNotifySound}, whose visibility in this mapping is not
 * guaranteed: the packet is exactly what the vanilla method sends.
 */
public final class SoundPlayer {
	private final ShopSettings settings;

	public SoundPlayer(ShopSettings settings) {
		this.settings = settings;
	}

	private float volume() {
		return (float) Math.max(0.0, Math.min(1.0, this.settings.soundVolume));
	}

	private void send(ServerPlayer player, Holder<SoundEvent> sound, float volume, float pitch) {
		if (player.connection == null || sound == null) {
			return;
		}
		player.connection.send(new ClientboundSoundPacket(sound, SoundSource.UI, player.getX(), player.getY(),
			player.getZ(), volume, pitch, player.getRandom().nextLong()));
	}

	/** SoundEvents constants that are plain values are wrapped in a holder here. */
	private static Holder<SoundEvent> of(SoundEvent event) {
		ResourceLocation id = BuiltInRegistries.SOUND_EVENT.getKey(event);
		return id == null ? null : Holder.Reference.createStandAlone(BuiltInRegistries.SOUND_EVENT,
			net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.SOUND_EVENT, id));
	}

	public void purchase(ServerPlayer player) {
		if (this.settings.soundPurchases) {
			send(player, of(SoundEvents.PLAYER_LEVELUP), this.volume() * 0.5F, 1.4F);
		}
	}

	public void sale(ServerPlayer player) {
		if (this.settings.soundSales) {
			send(player, of(SoundEvents.EXPERIENCE_ORB_PICKUP), this.volume() * 0.7F, 1.1F);
		}
	}

	public void failure(ServerPlayer player) {
		if (this.settings.soundFailures) {
			send(player, of(SoundEvents.VILLAGER_NO), this.volume() * 0.5F, 1.0F);
		}
	}

	public void navigation(ServerPlayer player) {
		if (this.settings.soundNavigation) {
			send(player, SoundEvents.UI_BUTTON_CLICK, this.volume() * 0.35F, 1.2F);
		}
	}

	public void confirm(ServerPlayer player) {
		if (this.settings.soundPurchases) {
			send(player, SoundEvents.NOTE_BLOCK_BELL, this.volume() * 0.4F, 1.6F);
		}
	}
}
