# Donut Economy

A **single-player, donut-shaped economy mod** for Minecraft: a fixed-price shop
you open with `/shop`, a real balance in dollars, and prices you can edit
without touching code.

It is built for the way single-player worlds are actually played — no server
economy plugin, no chest shops, no admin commands to remember. Join a world,
get your starting money, and buy what you need; sell what you don't.

- Minecraft **26.3** · Fabric Loader **0.20.1+** · Fabric API **0.169.0+26.3** · Java **25**

## What it does

**Buying.** `/shop` opens a screen with the catalogue split into categories
(Blocks, Ores, Food, Farming, Nether, End, Combat, Misc). Pick an item, pick a
quantity (1, 8, 16, 32, 64 or a full stack), and buy. Big purchases ask for a
second click before the money moves.

**Selling.** `/sell` opens a grid of everything in your inventory the shop will
buy. Sell one, sell the stack, sell all of that item, or sell the item in your
hand. `/sell all` sells every sellable item you carry in one go.

**A real balance.** Every player starts with `$10,000.00`. Purchases are
deducted, sales credited, and every transaction is written to a history you can
read in the GUI or with `/shop history`. Balances are saved with the world, so
closing the game does not reset anything.

**Prices you can edit.** The catalogue lives in `config/donut-economy/prices.json`
with a human-readable preset. Change a price, run `/shop reload`, and it takes
effect immediately — no restart, no rebuild. Bad entries are reported instead of
applied, so a typo cannot silently break the shop.

**Nothing lost, nothing duplicated.** The server decides every price and every
quantity; the client only asks. Money moves after the items are secured on a
sale and the items arrive after the money moves on a purchase — and if delivery
falls short, the shortfall is refunded to the cent.

## Commands

| Command | What it does |
| --- | --- |
| `/shop` | Open the shop screen |
| `/shop categories` | List categories and how many items each holds |
| `/shop search <text>` | Search names, item ids and categories |
| `/shop history` | Your recent transactions |
| `/shop list` | The whole catalogue in chat |
| `/shop balance` · `/balance` · `/bal` | Your balance and totals |
| `/shop reload` | Reload prices from disk *(world owner)* |
| `/shop preset <name>` | Switch to a built-in price preset *(world owner)* |
| `/sell` | Open the sell screen |
| `/sell hand` | Sell the item in your hand |
| `/sell all` | Sell everything sellable you carry |
| `/sell confirm` | Confirm a sale above the threshold |
| `/balance` | Balance, total earned, total spent |
| `/economy info` | Balance and account details |
| `/economy give <player> <amount>` | Add money *(world owner)* |
| `/economy take <player> <amount>` | Remove money *(world owner)* |
| `/economy reset <player>` | Reset a balance to the starting amount *(world owner)* |

"World owner" means the player who can use game-master commands — in a
single-player world, you.

## Configuration

Files live in `config/donut-economy/`:

| File | Purpose |
| --- | --- |
| `settings.json` | Starting balance, currency symbol, decimals, confirmation thresholds, sounds, daily reward, save behaviour |
| `prices.json` | The catalogue: item id → category, buy price, sell price, enabled flags |
| `economy-global.json` | Balances, when `perWorldEconomy` is off |

Balances are otherwise stored per world, in `<world>/donut-economy/economy.json`,
so two worlds cannot share or corrupt each other's money.

A price entry looks like this:

```json
{
  "minecraft:diamond": {
    "buy": 9.00,
    "sell": 6.00,
    "category": "ores"
  },
  "minecraft:stone": {
    "buy": 0.50,
    "sell": 0.20,
    "category": "blocks"
  }
}
```

Set `"buy": 0` to stop an item being sold to players, `"sell": 0` to stop it
being bought from them. Items with custom data (renamed, enchanted, damaged) are
refused unless the entry sets `"allowCustomItems": true`.

## Building

```bash
./gradlew build        # jar in build/libs/
```

Requires JDK 25.

### Windows 11

Gradle and the compiler are not separate installs; you need one JDK and the
`gradlew.bat` that is already in the repository.

```powershell
winget install EclipseAdoptium.Temurin.25.JDK     # then open a NEW terminal
java --version                                    # must say 25
cd C:\dev
git clone https://github.com/GnikLlort/SinglePlayerDonutShop.git
cd SinglePlayerDonutShop
git checkout arena/7b34e19e-singleplayerdonutshop
.\gradlew.bat build
```

The jar lands in `build\libs\donut-economy-1.0.0.jar` (ignore the
`-sources` one). Drop it and the Fabric API jar into `.minecraft\mods` on a
Fabric **26.3** profile.

- If `java --version` says 8, 17 or 21, Gradle will refuse; fix `JAVA_HOME` or
  put the Temurin 25 `bin` directory first on `PATH`.
- Clone outside OneDrive and keep the path short — Loom's cache and long
  package names together can exceed Windows' path limit.
- `.\gradlew.bat runClient` launches a development client with the mod loaded,
  which is handy for checking the screens without copying jars around. `./gradlew test` runs the unit tests; they need nothing from
Minecraft. What they cover:

| Area | What is proved |
| --- | --- |
| Purchases | price times quantity is charged exactly; too expensive, full inventory, disabled and nonsense quantities are refused without moving anything; a short delivery is refunded to the cent |
| Sales | exactly what left the inventory is paid for; selling the same stack twice pays once; unsellable items are left alone |
| Concurrency | a second transaction on the same account cannot start while one is running |
| History | newest first, trimmed to the configured limit, and totals rebuild from the ledger |
| Persistence | a balance survives a save and a reload |
| Price file | bad entries are reported and skipped without emptying the shop; the documented `buy`/`sell` spellings load; prices round-trip |
| Shipped catalogue | every preset is usable, no item is declared twice, and nothing sells for as much as it costs |
| Startup | the catalogue can be built without a running game, and an unbuilt one is detectable rather than silently empty |

## Design notes

- **Screen-based UI.** The shop is a `Screen`, not a container menu. There are no
  server-side slots, so there is nothing a client can desynchronise and no slot
  a click could duplicate items through.
- **Server-authoritative.** Prices and quantities are looked up on the server;
  the client's snapshot is only for display.
- **Testable rules.** `ShopService` has no Minecraft types in it. Purchases,
  sales, refunds, the re-entrancy guard and history trimming are covered by JUnit
  tests using an `InventoryBridge` that counts item ids.

## Troubleshooting

**The mod does not appear in the mod list.** Search the log for `donut_economy`.
If it is missing entirely, the jar is not in the folder the launcher actually
reads. Add it through the launcher (`Profile settings -> Mods -> folder icon`)
rather than copying it into `%appdata%\.minecraft\mods`.

**On Lunar Client.** Lunar uses its own game directory per profile — on a
default install the profile root is
`C:\Users\<you>\.lunarclient\profiles\pack`, so mods belong in
`...\profiles\pack\mods`, not in `.minecraft\mods`, which Lunar ignores. Use
the profile's **Mods** tab (folder icon) to be sure, and check the jar shows as
**Enabled**.

**Lines to look for.** The mod logs these, in order:

```
Donut Economy 1.0.0+37afb3e loaded. The catalogue is built when a world starts.
Opened the economy at .../donut-economy/economy.json (per-world mode).
```

The version carries the commit it was built from — compare it with the commit you
downloaded the jar from. If it reads `+unknown` on a build you made yourself, the
jar was built outside a git checkout, which is harmless but unhelpful.

The first line appears at startup, the second when a world loads. If the first is
absent, the mod never ran. If the second is absent, the world never reached the
economy — check for an error line from `DonutEconomy` just above it.

**`/shop` says the screen is not available.** That message comes from the
common half running without the client half — it happens on a dedicated server,
where the shop is text-only by design (`/shop list`, `/shop search`, `/sell hand`
still work).

**Prices look wrong after editing `prices.json`.** Run `/shop reload`; it prints
how many problems it found, and the log names each bad entry. A file that fails
to parse is left untouched on disk.

## Licence

MIT.
