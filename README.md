# xAuctions

Scalable auction house plugin for Paper, Folia, Purpur, Spigot, and Bukkit servers.

## Features

- Buy-it-now auction marketplace with searchable GUI
- Multi-currency economy hooks (Vault, PlayerPoints, DonutCore)
- JSON and SQL storage backends with HikariCP pooling
- Folia-compatible scheduling via `PlatformAdapter`
- Listing limits, fees, taxes, blacklists, and anti-dupe protections
- PlaceholderAPI and Discord webhook integrations
- Public developer API (`AuctionService`, events, models)

## Requirements

- Paper and Folia 1.20 to 26.3, Java 17+ (one jar for all of them)
- Purpur, Spigot and Bukkit also load it; Paper/Folia recommended

See [`release/supported-minecraft.json`](release/supported-minecraft.json) for the full publish matrix.

## Installation

1. Download the latest release from [CurseForge](https://www.curseforge.com/minecraft/bukkit-plugins/xauctions).
2. Place the jar in your server `plugins/` folder.
3. Restart the server and configure `plugins/xAuctions/config.yml`.

## Building

```bash
mvn clean package
```

Output: `target/xAuctions-1.3.0.jar`. The build needs JDK 17 to 21 and emits Java 17 bytecode, compiled against
the Paper 1.20.1 API.

## Tests and CI

```bash
mvn test                                   # JUnit 5 unit tests
python3 scripts/check_plugin_yml.py        # after mvn package: plugin.yml, bStats ID, Java 17 bytecode
scripts/smoke_boot.sh paper 1.20.1 target/xAuctions-1.3.0.jar   # boot a real server with the plugin (needs Java 17)
```

CI (`.github/workflows/ci.yml`) runs on every push to `main` and by hand: unit tests, the plugin.yml check, and smoke
boots on Paper 1.20.1, Paper 26.3 and the newest Folia.

Metrics: bStats plugin ID 34108.

## Usage

- `/ah` — open the auction house
- `/ah sell <price>` — list the item in hand
- `/sell <price>` — optional top-level sell command (disabled by default)

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md).

## Security

See [SECURITY.md](.github/SECURITY.md).

## License

Licensed under the [Apache License 2.0](LICENSE).

### Reviewing interrupted purchases

An unsold listing with a buyer UUID is reserved. It stays hidden from buyers and the seller's collection bin until the purchase finishes. A declined withdrawal releases the reservation. An interrupted or uncertain payment requires staff review, even after restart.

1. Stop all servers writing to the store and take a backup. Check unsold rows with a non-null `buyer_uuid` in `xauctions_data`, or records with `sold: false` and a `buyerUuid` in `data/auctions.json`.
2. Match the listing ID, buyer, price and currency against the economy log and confirm whether the buyer received the item. Never infer a failed debit from a timeout.
3. If no payment and no delivery occurred, clear the buyer UUID. If payment succeeded, verify or complete delivery once before marking the listing sold with the original buyer UUID. Leave uncertain cases reserved. Record the evidence and check the seller's collection bin after restart.

Upgrade all servers together. Older builds do not recognize reservations. JSON storage is for one server only. Third-party storage adapters must implement `reserveBuy` and `finishBuy`.
