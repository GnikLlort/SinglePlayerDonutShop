package dev.donut.economy.net;

import dev.donut.economy.catalog.CatalogItem;
import dev.donut.economy.config.ShopCategory;
import dev.donut.economy.data.Transaction;
import dev.donut.economy.data.TransactionType;
import dev.donut.economy.money.CurrencyFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.Identifier;

/**
 * Everything that crosses the wire between the shop screen and the server.
 *
 * <p>Both directions of the design matter here:
 *
 * <ul>
 *   <li>The <b>client never decides anything</b>. Its clicks are requests
 *       ({@link Action}) naming an item, a quantity and an action; the server
 *       looks up the price, checks the balance, moves the items and answers
 *       with a fresh snapshot.</li>
 *   <li>The <b>server sends the whole catalogue</b> it wants displayed,
 *       already filtered and already priced, when the shop opens. The screen
 *       does not read {@code prices.json} and can neither invent an item nor
 *       change a price.</li>
 * </ul>
 *
 * <p>Codecs are written by hand against {@link RegistryFriendlyByteBuf}
 * because the fields are plain and a hand-written codec is easier to verify
 * than a compound one, and because it keeps a malformed packet from being
 * able to claim more than it carries (every string is length-limited, every
 * list is count-limited).
 */
public final class ShopPayloads {
	private static final int MAX_STRING = 256;
	private static final int MAX_ITEMS = 1024;
	private static final int MAX_HISTORY = 128;

	private ShopPayloads() {
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("donut_economy", path);
	}

	// =====================================================================
	// Server -> client
	// =====================================================================

	/** The full shop state, sent when the screen opens and after every action. */
	public record Snapshot(List<CatalogItem> items, long balance, long totalEarned, long totalSpent, long saleCount,
			long purchaseCount, long transactionCount, String currencySymbol, int decimals, long confirmAboveCents,
			long dailyRewardCents, boolean dailyRewardReady, String accountLabel) implements CustomPacketPayload {
		public static final Type<Snapshot> TYPE = new Type<>(id("snapshot"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.of(
			(buffer, payload) -> {
				buffer.writeVarInt(payload.items.size());
				for (CatalogItem item : payload.items) {
					buffer.writeUtf(item.id(), MAX_STRING);
					buffer.writeVarInt(item.stackSize());
					buffer.writeUtf(item.category().key(), 32);
					buffer.writeVarInt((int) Math.min(item.buyPrice(), Integer.MAX_VALUE - 1));
					buffer.writeVarInt((int) Math.min(item.sellPrice(), Integer.MAX_VALUE - 1));
					buffer.writeBoolean(item.buyEnabled());
					buffer.writeBoolean(item.sellEnabled());
					buffer.writeBoolean(item.allowCustom());
					buffer.writeUtf(item.displayName(), MAX_STRING);
				}
				buffer.writeLong(payload.balance);
				buffer.writeLong(payload.totalEarned);
				buffer.writeLong(payload.totalSpent);
				buffer.writeLong(payload.saleCount);
				buffer.writeLong(payload.purchaseCount);
				buffer.writeLong(payload.transactionCount);
				buffer.writeUtf(payload.currencySymbol, 8);
				buffer.writeVarInt(payload.decimals);
				buffer.writeLong(payload.confirmAboveCents);
				buffer.writeLong(payload.dailyRewardCents);
				buffer.writeBoolean(payload.dailyRewardReady);
				buffer.writeUtf(payload.accountLabel, 64);
			},
			buffer -> {
				int count = Math.min(buffer.readVarInt(), MAX_ITEMS);
				List<CatalogItem> items = new ArrayList<>(count);
				for (int i = 0; i < count; i++) {
					String itemId = buffer.readUtf(MAX_STRING);
					int stackSize = buffer.readVarInt();
					String categoryKey = buffer.readUtf(32);
					long buy = buffer.readVarInt();
					long sell = buffer.readVarInt();
					boolean buyEnabled = buffer.readBoolean();
					boolean sellEnabled = buffer.readBoolean();
					boolean allowCustom = buffer.readBoolean();
					String name = buffer.readUtf(MAX_STRING);
					ShopCategory category = ShopCategory.byKey(categoryKey);
					if (category == null) {
						category = ShopCategory.MISC;
					}
					items.add(new CatalogItem(itemId, stackSize, category, buy, sell, buyEnabled, sellEnabled,
						allowCustom, name));
				}
				return new Snapshot(List.copyOf(items), buffer.readLong(), buffer.readLong(), buffer.readLong(),
					buffer.readLong(), buffer.readLong(), buffer.readLong(), buffer.readUtf(8),
					buffer.readVarInt(), buffer.readLong(), buffer.readLong(), buffer.readBoolean(),
					buffer.readUtf(64));
			});

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}

		public CurrencyFormat currency() {
			return new CurrencyFormat(this.currencySymbol, this.decimals);
		}
	}

	/** The answer to one action: what happened, or why not. */
	public record Result(String kind, String itemId, String message, int quantity, long total, long balanceAfter)
			implements CustomPacketPayload {
		public static final Type<Result> TYPE = new Type<>(id("result"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Result> CODEC = StreamCodec.of(
			(buffer, payload) -> {
				buffer.writeUtf(payload.kind, 32);
				buffer.writeUtf(payload.itemId, MAX_STRING);
				buffer.writeUtf(payload.message, 512);
				buffer.writeVarInt(payload.quantity);
				buffer.writeLong(payload.total);
				buffer.writeLong(payload.balanceAfter);
			},
			buffer -> new Result(buffer.readUtf(32), buffer.readUtf(MAX_STRING), buffer.readUtf(512),
				buffer.readVarInt(), buffer.readLong(), buffer.readLong()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** The account's recent history, newest first. */
	public record History(List<Transaction> transactions, String accountLabel) implements CustomPacketPayload {
		public static final Type<History> TYPE = new Type<>(id("history"));
		public static final StreamCodec<RegistryFriendlyByteBuf, History> CODEC = StreamCodec.of(
			(buffer, payload) -> {
				int count = Math.min(payload.transactions.size(), MAX_HISTORY);
				buffer.writeVarInt(count);
				for (int i = 0; i < count; i++) {
					Transaction transaction = payload.transactions.get(i);
					buffer.writeLong(transaction.time());
					buffer.writeUtf(transaction.type().name(), 32);
					buffer.writeUtf(transaction.itemId(), MAX_STRING);
					buffer.writeUtf(transaction.displayName(), MAX_STRING);
					buffer.writeVarInt(transaction.quantity());
					buffer.writeLong(transaction.unitPrice());
					buffer.writeLong(transaction.total());
					buffer.writeLong(transaction.balanceAfter());
				}
				buffer.writeUtf(payload.accountLabel, 64);
			},
			buffer -> {
				int count = Math.min(buffer.readVarInt(), MAX_HISTORY);
				List<Transaction> transactions = new ArrayList<>(count);
				for (int i = 0; i < count; i++) {
					long time = buffer.readLong();
					TransactionType type;
					try {
						type = TransactionType.valueOf(buffer.readUtf(32));
					} catch (IllegalArgumentException unknown) {
						type = TransactionType.CREDIT;
					}
					String itemId = buffer.readUtf(MAX_STRING);
					String name = buffer.readUtf(MAX_STRING);
					int quantity = buffer.readVarInt();
					long unit = buffer.readLong();
					long total = buffer.readLong();
					long after = buffer.readLong();
					transactions.add(new Transaction(time, type, itemId, name, quantity, unit, total, after));
				}
				return new History(List.copyOf(transactions), buffer.readUtf(64));
			});

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	// =====================================================================
	// Client -> server
	// =====================================================================

	/**
	 * One click in the shop.
	 *
	 * <p>The action is a short string so an unrecognised action from a modified
	 * client is simply ignored rather than being able to reach server code.
	 *
	 * @param action   one of {@link Action}
	 * @param itemId   the item the click was about
	 * @param quantity how many, already multiplied out by the client's buttons
	 */
	public record Request(Action action, String itemId, int quantity, boolean includeOffhand, boolean confirmed)
			implements CustomPacketPayload {
		public static final Type<Request> TYPE = new Type<>(id("request"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
			(buffer, payload) -> {
				buffer.writeUtf(payload.action.name(), 32);
				buffer.writeUtf(payload.itemId == null ? "" : payload.itemId, MAX_STRING);
				buffer.writeVarInt(payload.quantity);
				buffer.writeBoolean(payload.includeOffhand);
				buffer.writeBoolean(payload.confirmed);
			},
			buffer -> {
				Action action;
				try {
					action = Action.valueOf(buffer.readUtf(32));
				} catch (IllegalArgumentException unknown) {
					action = Action.REFRESH;
				}
				String itemId = buffer.readUtf(MAX_STRING);
				int quantity = buffer.readVarInt();
				boolean offhand = buffer.readBoolean();
				boolean confirmed = buffer.readBoolean();
				return new Request(action, itemId, quantity, offhand, confirmed);
			});

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** What the shop screen can ask the server to do. */
	public enum Action {
		/** Open the main shop: the server answers with a {@link Snapshot}. */
		OPEN,
		/** Buy (the client has already multiplied price by quantity for display only). */
		BUY,
		/** Buy only as much as both the balance and the inventory allow. */
		BUY_MAX,
		/** Sell from the carried inventory. */
		SELL,
		/** Sell from the main hand. */
		SELL_HAND,
		/** Sell everything sellable. */
		SELL_ALL,
		/** Ask for the transaction history. */
		HISTORY,
		/** Ask for an up-to-date snapshot. */
		REFRESH,
	}

	/** Convenience for the client: a request with no quantity. */
	public static Request request(Action action) {
		return new Request(action, "", 0, false, false);
	}

	public static Request request(Action action, String itemId, int quantity) {
		return new Request(action, itemId, quantity, false, false);
	}

	/**
	 * The same request, marked as the player's second, confirming click.
	 *
	 * <p>The server does not trust this flag for anything except "the player has
	 * already been asked and said yes": every price, quantity and balance is
	 * still checked from scratch.
	 */
	public static Request confirmed(Action action, String itemId, int quantity, boolean includeOffhand) {
		return new Request(action, itemId, quantity, includeOffhand, true);
	}

	/** A request that may touch the offhand, used by {@code /sell all}. */
	public static Request requestWithOffhand(Action action, String itemId, int quantity) {
		return new Request(action, itemId, quantity, true, false);
	}
}
