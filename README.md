# Hoplite Plugin

Hoplite is a Paper/Spigot minigame plugin for queued survival matches, duo matches, and private party games. It creates a temporary game world for each match using Multiverse and TerraformGenerator, tracks player ELO and coins, and provides PlaceholderAPI leaderboard placeholders.

## Requirements

- A Paper or Spigot server compatible with Minecraft 1.21 and Java 21 or newer.
- Multiverse-Core, used to create and remove game worlds.
- TerraformGenerator, used as the game-world generator.
- PlaceholderAPI is optional. For local builds, place its jar at `lib/PlaceholderAPI.jar`.

Each configured `lobbyWorld` must already exist and be loaded when the plugin starts. The configured `gameWorld` is created for a match and removed after the match ends. Make sure your Multiverse and TerraformGenerator versions support the server version you run.

## Build and Install

Build the plugin with Maven:

```bash
mvn clean package
```

Copy `target/hoplite-plugin-1.21.0-SNAPSHOT.jar` into the server's `plugins/` directory, then start or restart the server. On first startup, the plugin creates its data folder and copies the default `config.yml` there. Edit `plugins/HoplitePlugin/config.yml` and restart the server to apply lobby changes.

By default, player data is stored in `plugins/HoplitePlugin/elo.yml`, `coins.yml`, `kits.yml`, `cosmetics.yml`, and `battlepass.yml`. To share player data across servers, configure the same MySQL/MariaDB database on each server as described below.

## Shared MySQL/MariaDB Data

Create the database on your MySQL or MariaDB server, then set the same `database` values in every server's `config.yml` and enable it:

```yaml
database:
  enabled: true
  host: db.example.net
  port: 3306
  name: hoplite
  username: hoplite
  password: replace-this
  table-prefix: hoplite_
```

The plugin creates its tables automatically. Coins, ELO, kit ownership, cosmetics, and Battle Pass progress and claims are read from and written to the shared database. Existing YAML data is imported for records not already present in the database. Keep database credentials private and use the same table prefix on all servers.

When the database is disabled, the plugin continues to use its local YAML files. If the database cannot be reached during startup, the plugin logs an error and falls back to local YAML data for that server.

## Lobby Configuration

The `lobbies` list in `config.yml` defines waiting areas and the temporary world used for each match:

```yaml
lobbies:
  - lobbyWorld: qwait1
    gameWorld: game1
    maxPlayers: 10
    minPlayers: 5
  - lobbyWorld: qwait2
    gameWorld: game2
    maxPlayers: 20
    minPlayers: 10
    mode: duos
```

- `lobbyWorld`: Existing world where players wait for the match.
- `gameWorld`: World name created for the match and removed after cleanup.
- `maxPlayers`: Maximum players in that lobby.
- `minPlayers`: Number of players required to start its regular countdown.
- `mode`: Set to `duos` to make the lobby available to `/queue duos`. Omit it for singles.

The default configuration contains ten lobbies, including two duo lobbies. Add or remove list entries as needed; ensure each waiting world exists and each game-world name is unique. Regular lobbies start a 60-second countdown at their minimum player count, with a warning at 30 seconds and a large, audible 10-to-0 countdown before the match starts. A full lobby starts its 10-to-0 countdown immediately. Players who cannot enter a lobby are added to the relevant global waiting queue; use `/leaveq` to leave it.

The plugin also saves a shared return spawn when an administrator uses `/hoplitesetspawn`. Players who use `/leaveq` or disconnect while in a match, lobby, or waiting queue return to that location. `/leaveq` is available even during a match. Match winners see a large green `YOU WON` title and stay in the game world for five seconds before returning. If no spawn has been set, match participants return to their lobby world's spawn.

Lobby centers are saved separately under `lobby-centers` in `config.yml`, so running `/lobbycenter <id>` does not alter the `lobbies` list or its player limits. `maxPlayers` and `minPlayers` remain independently editable on each lobby entry.

## Commands

| Command | Description |
| --- | --- |
| `/queue` or `/q` | Join an available singles lobby or the singles waiting queue. |
| `/queue duos` or `/q duos` | Join an available duo lobby or the duo waiting queue. |
| `/leaveq` | Leave a lobby or global waiting queue. |
| `/hoplitesetspawn` | Set the shared return spawn to your current position and facing. |
| `/lobbycenter <id>` | Save the current location as a queue lobby center. Requires `hoplite.lobbycenter`. |
| `/party create` | Create a party. |
| `/party invite <player>` | Invite an online player. Only the party owner can invite. |
| `/party join <owner>` | Accept an outstanding invite from an online party owner. |
| `/party leave` | Leave a party as a non-owner. |
| `/party disband` | Disband your party as its owner. |
| `/party game` | Have the party owner start a private game for the online party members. |
| `/party broadcast` | Broadcast the party announcement; requires permission. |
| `/broadcast <link> <youtube\|twitch>` | Broadcast that you are live; requires permission. |
| `/teamchat ingame` | Toggle team-only chat during a duo match. Run it again to return to global chat. |
| `/elo` | Show your ELO rating and current rank. |
| `/eloleader` | Show the top 10 ELO leaderboard with ranks. |
| `/cbal` | Show your coin balance. |
| `/cleader` | Show the top 10 coin leaderboard. |
| `/coingive <player> <amount>` | Give coins to an online player. |
| `/quests [all\|completed\|incomplete]` | View quests, progress, and coin rewards; filter by completion status. |
| `/cosmetics` | Open the coin shop to purchase and equip kill particles, Mace kill effects, and victory titles, or buy and perform emotes. |
| `/emote <name>` | Perform an emote you own. Available emotes include Wave, Cheer, Heart Toss, Dance, Shrug, Clap, Laugh, Sparkle, Cry, Magic, Angry, Spin, Facepalm, Portal, and Fanfare. |
| `/battleroyale`, `/br`, `/battlepass`, or `/bp` | Open the 50-level Battle Pass and click unlocked milestone rewards to claim them. |
| `/hoplitenextseason` | Start a new season and reset ELO, coins, kit ownership, cosmetics, and Battle Pass progress. Requires `hoplite.season`; cannot run during an active match. |
| `/k` | Open the kits menu. Left-click to buy/load a kit; right-click to preview it. |
| `/k create <name> <coins>` | Create a permanent kit from your current inventory. Requires `hoplite.kit.admin`. |
| `/k edit <name> <new-price>` | Change a kit's price. Requires `hoplite.kit.admin`. |

Party invites and memberships are held in memory and are cleared when the server restarts. Party games require at least two online members, and all members must leave existing queues or matches before the owner can start one. The game reserves an empty lobby for the party, starts after 10 seconds, and does not allow other players to join. Party games do not award coins or ELO.

## Match Behavior

When a game world is ready, each player or duo team rides a visible hot-air balloon carrier for a 100-block route. Players can sneak to depart early and receive Slow Falling until they land or enter water.

In regular matches, duo teammates are announced before the game starts and shown with green nametags during the match. Friendly fire between teammates is disabled. Match worlds are set to Hard difficulty when generated. Active matches have a five-minute grace period and a world border that begins at 1,000 blocks and shrinks over time. Matches spawn 150 scattered loot chests on dry land, including exactly one Godly chest and more Enchanting chests with moderate-level enchanted books. Every eight minutes, those chests refill in place with rerolled rarities; players see a `CHEST RESTOCK` title and particles mark the chests. The Godly chest contains one or two top-tier items. A Mace is placed in its own chest at a random dry-land location inside the border and is not included in restocks; after a random 5–7 minutes, active players see its coordinates in chat and on screen. When a player picks up the Mace, everyone in that match sees a gold `PLAYER GOT THE MACE!` message. After 10 minutes, players receive a compass that tracks the nearest opponent.

Chat is isolated by activity: players in an active match only see that match's chat, players in a waiting lobby only see that lobby's chat, and singles/duos global queue chat is separated. Players outside all queues, lobbies, and matches see global chat only from others outside those activities.

Command access is controlled by the `allowed-commands` lists in `config.yml`. `game`, `queue`, and `lobby` each have a separate allowlist for non-operators; operators can run any command. The defaults allow `teamchat`, `quests`, `emote`, and all Battle Pass commands in matches; `leaveq`, `quests`, `cosmetics`, `emote`, and all Battle Pass commands in the global queue; and `leaveq`, `party`, `quests`, `cosmetics`, `emote`, and all Battle Pass commands in waiting lobbies. Add command names without `/`. Existing server configs must be updated manually to allow new commands for non-operators.

Normal-match kills award 5 coins and 25 Battle Pass points; each match win awards 100 Battle Pass points. Private party matches do not award these points. The Battle Pass starts at level 1, has 50 levels, and requires 250 points per level through level 15, 300 per level through level 35, and 350 per level thereafter. Players receive a rank-up message when crossing an ELO rank division and a level-up message when advancing Battle Pass levels. Reward milestones are levels 5, 10, 15, 20, 25, 30, 35, 40, 45, and 50; click their icons in `/battlepass` to claim. Duplicate kit or cosmetic rewards convert to 250 coins. The operator-only `/hoplitenextseason` command manually resets ELO to 1,813, coins, kit ownership, cosmetics, and Battle Pass progress; it preserves quest progress and can only run when no match is active.

Daily quests reset at midnight UTC: win 3 matches (100), get 5 kills (25), get 10 kills (50), play 3 matches (20), and pick up the event Mace once (40). Permanent quests never reset: win 1 match (50), get 25 kills (100), play 10 matches (75), pick up the event Mace 3 times (100), and win a duos match (50). Each completion awards coins. Quest progress is stored with shared player data when MySQL/MariaDB is enabled, or in `plugins/HoplitePlugin/quests.yml` otherwise. Private party matches do not count toward quests.

## Permissions

| Permission | Purpose | Default |
| --- | --- | --- |
| `hoplite.broadcast` | Use `/broadcast`. | Operators |
| `hoplite.party.broadcast` | Use `/party broadcast`. | Operators |
| `hoplite.lobbycenter` | Use `/lobbycenter <id>`. | Operators |
| `hoplite.kit.admin` | Use `/k create` and `/k edit`. | Operators |

Grant these nodes through your permissions plugin, for example LuckPerms. The party broadcast permission can be granted independently from the live broadcast permission.

## Broadcast Message Configuration

Edit the `messages` section in `plugins/HoplitePlugin/config.yml`. Ampersand color codes are supported.

```yaml
messages:
  broadcast: "&6[Live] &e%player% IS LIVE ON %platform%: &b%link%"
  party-broadcast: "&d[Party] &e%owner%'s party members: &f%members%"
```

Supported template placeholders:

- `broadcast`: `%player%`, `%platform%`, `%link%`
- `party-broadcast`: `%owner%`, `%members%`

`/broadcast` accepts HTTP or HTTPS links hosted on YouTube (`youtube.com` or `youtu.be`) or Twitch (`twitch.tv`), and the platform argument must match the link host.

## PlaceholderAPI

When PlaceholderAPI is installed, Hoplite registers the following placeholders:

| Placeholder | Result |
| --- | --- |
| `%hoplite_elo%` | The viewing player's ELO followed by their colored rank, for example `1813 (Iron I)`. |
| `%hoplite_rank%` | The viewing player's ELO rank; Champion is reserved for the unique ELO leader. |
| `%hoplite_coins%` | The viewing player's coin balance. |
| `%hoplite_inqueue%` | `true` if the player is in either global waiting queue. |
| `%hoplite_queue_status%` | `singles`, `duos`, or `none`. |
| `%hoplite_ingame%` | `true` if the player is in an active match. |
| `%eloleader_1%` through `%eloleader_10%` | Ranked ELO entry as `player - rating (rank)`. |
| `%cleader_1%` through `%cleader_10%` | Ranked coin entry as `player - amount coins`. |

Leaderboard placeholders return an empty value when that rank has no entry. PlaceholderAPI is optional at runtime; without it, the plugin's commands and games continue to work, but these placeholders are unavailable.

ELO starts at 500, and the 24 divisions from Wood I through Netherite III span 500-4,000; a new player's 1,813 starting ELO is Iron I. Ratings can grow above 4,000. The leaderboard leader receives the exclusive Champion rank only when their rating is over 4,000; other players above 4,000 remain Netherite III. Existing ratings are rescaled once from the previous 1,000-23,000 range. Match winners gain 25 ELO. Non-winners lose 35 ELO with no kills, reduced by 5 ELO per kill to a minimum loss of 5 ELO at six or more kills.
