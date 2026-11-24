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

1. Download the latest release from [Modrinth](https://modrinth.com/plugin/xauctions-advanced-auctions-house) or [CurseForge](https://www.curseforge.com/minecraft/bukkit-plugins/xauctions).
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
