package com.example.hoplite;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.World;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.UUID;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.sql.SQLException;

public class HopliteCommand implements CommandExecutor {
    private final HoplitePlugin plugin;

    public HopliteCommand(HoplitePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase();
        if (cmd.equals("hoplitereload")) {
            if (!sender.hasPermission("hoplite.reload")) {
                sender.sendMessage("§cYou do not have permission to reload HoplitePlugin.");
                return true;
            }
            plugin.reloadAllConfigs();
            sender.sendMessage("§aHoplite configuration reloaded.");
            return true;
        }
        if (cmd.equals("hoplitenextseason")) {
            if (!sender.hasPermission("hoplite.season")) {
                sender.sendMessage("§cYou do not have permission to start a new season.");
                return true;
            }
            if (plugin.getLobbies().stream().anyMatch(Lobby::isActiveGame)) {
                sender.sendMessage("§cEnd all active matches before starting a new season.");
                return true;
            }
            if (plugin.startNextSeason()) {
                Bukkit.broadcastMessage("§6§lA new Hoplite season has started! ELO, coins, kits, cosmetics, and Battle Pass progress have reset.");
            } else {
                sender.sendMessage("§cThe season reset was incomplete. Check the server log for details.");
            }
            return true;
        }
        if (cmd.equals("broadcast")) {
            handleBroadcast(sender, args);
            return true;
        }
        if (!(sender instanceof Player)) {
            sender.sendMessage("§cOnly players can use this command.");
            return true;
        }
        Player p = (Player) sender;
        switch (cmd) {
            case "queue":
            case "q":
                handleQueue(p, args);
                return true;
            case "leaveq":
                handleLeaveQ(p);
                return true;
            case "hoplitesetspawn":
                plugin.setPlayerSpawn(p.getLocation());
                p.sendMessage("§aHoplite spawn set to your current location.");
                return true;
            case "lobbycenter":
                if (args.length != 1) {
                    p.sendMessage("§eUsage: /lobbycenter <lobby-id>");
                    return true;
                }
                try {
                    int lobbyId = Integer.parseInt(args[0]);
                    if (plugin.setLobbyCenter(lobbyId, p.getLocation())) {
                        p.sendMessage("§aCenter saved for queue lobby " + lobbyId + ".");
                    } else {
                        p.sendMessage("§cNo queue lobby has id " + lobbyId + ".");
                    }
                } catch (NumberFormatException exception) {
                    p.sendMessage("§cLobby id must be a number.");
                }
                return true;
            case "teamchat":
                handleTeamChat(p, args);
                return true;
            case "party":
                handleParty(p, args);
                return true;
            case "elo":
                int rating = plugin.getElo(p.getUniqueId());
                p.sendMessage("§eYour ELO: §a" + rating + " §7("
                        + plugin.getEloRank(p.getUniqueId(), rating) + "§7)");
                return true;
            case "eloleader":
                plugin.sendLeaderboard(sender);
                return true;
            case "cbal":
                long coins = plugin.getCoins(p.getUniqueId());
                p.sendMessage("§eYour coins: §6" + coins);
                return true;
            case "cleader":
                plugin.sendCoinLeaderboard(sender);
                return true;
            case "quests":
                handleQuests(p, args);
                return true;
            case "cosmetics":
                openCosmeticsMenu(p);
                return true;
            case "battleroyale":
            case "br":
            case "battlepass":
            case "bp":
                openBattlePassMenu(p);
                return true;
            case "emote":
                handleEmote(p, args);
                return true;
            case "coingive":
                handleCoinGive(p, args);
                return true;
            case "k":
                if (args.length == 0) {
                    openKitMenu(p);
                } else {
                    handleKitManagement(p, args);
                }
                return true;
        }
        return false;
    }

    private void handleQuests(Player player, String[] args) {
        if (args.length > 1) {
            player.sendMessage("§eUsage: /quests [all|completed|incomplete]");
            return;
        }

        String filter = args.length == 0 ? "all" : args[0].toLowerCase(java.util.Locale.ROOT);
        if (filter.equals("done")) filter = "completed";
        if (filter.equals("todo")) filter = "incomplete";
        if (!filter.equals("all") && !filter.equals("completed") && !filter.equals("incomplete")) {
            player.sendMessage("§eUsage: /quests [all|completed|incomplete]");
            return;
        }

        player.sendMessage("§6§lQuests §7(" + filter + ")");
        int shown = 0;
        try {
            for (QuestManager.Quest quest : QuestManager.getQuests()) {
                QuestManager.Progress progress = plugin.getQuestProgress(player.getUniqueId(), quest);
                if (filter.equals("completed") && !progress.isCompleted()) continue;
                if (filter.equals("incomplete") && progress.isCompleted()) continue;
                String status = progress.isCompleted() ? "§a✓ Completed" : "§e○ Incomplete";
                String type = quest.isDaily() ? "§b[Daily]" : "§d[Permanent]";
                player.sendMessage(type + " " + status + " §f" + quest.getDescription()
                        + " §7(" + progress.getProgress() + "/" + quest.getGoal() + ")"
                        + " §6Reward: " + quest.getReward() + " coins");
                shown++;
            }
        } catch (SQLException exception) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Could not load quest progress.", exception);
            player.sendMessage("§cQuest progress could not be loaded. Please try again later.");
            return;
        }
        if (shown == 0) player.sendMessage("§7No quests match that filter.");
        player.sendMessage("§7Use /quests [all|completed|incomplete] to filter.");
    }

    private void handleEmote(Player player, String[] args) {
        if (args.length != 1) {
            player.sendMessage("§eUsage: /emote <owned-emote>");
            player.sendMessage("§7Owned emotes can be viewed in /cosmetics.");
            return;
        }

        if (args[0].equalsIgnoreCase("key")) {
            player.sendMessage("§cCustom keybinds require a client mod. Use /emote <owned-emote> instead.");
            return;
        }

        CosmeticCatalog.Cosmetic emote = CosmeticCatalog.getEmote(args[0]);
        if (emote == null) {
            player.sendMessage("§cUnknown emote. View available emotes in /cosmetics.");
            return;
        }
        if (!plugin.getOwnedCosmetics(player.getUniqueId()).contains(emote.id)) {
            player.sendMessage("§cYou don't own " + emote.name + ". Buy it in /cosmetics.");
            return;
        }

        plugin.playCosmeticEmote(player, emote);
        player.sendMessage("§dYou performed " + emote.name + ".");
    }

    private void handleBroadcast(CommandSender sender, String[] args) {
        if (!sender.hasPermission("hoplite.broadcast")) {
            sender.sendMessage("§cYou do not have permission to broadcast.");
            return;
        }
        if (args.length != 2) {
            sender.sendMessage("§eUsage: /broadcast <link> <youtube|twitch>");
            return;
        }

        String platform = args[1].equalsIgnoreCase("youtube") ? "YouTube"
                : args[1].equalsIgnoreCase("twitch") ? "Twitch" : null;
        if (platform == null || !isPlatformLink(args[0], platform)) {
            sender.sendMessage("§cProvide a valid YouTube or Twitch link and matching platform.");
            return;
        }

        String message = configuredMessage("broadcast", "&6[Live] &e%player% IS LIVE ON %platform%: &b%link%",
                "%player%", sender.getName(), "%platform%", platform, "%link%", args[0]);
        Bukkit.broadcastMessage(message);
    }

    private boolean isPlatformLink(String link, String platform) {
        try {
            URI uri = new URI(link);
            if (!"http".equalsIgnoreCase(uri.getScheme())
                    && !"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null) return false;
            host = host.toLowerCase();
            if (platform.equals("YouTube")) {
                return host.equals("youtu.be") || host.equals("youtube.com")
                        || host.endsWith(".youtube.com");
            }
            return host.equals("twitch.tv") || host.endsWith(".twitch.tv");
        } catch (URISyntaxException ignored) {
            return false;
        }
    }

    private void handleParty(Player player, String[] args) {
        if (args.length == 0) {
            player.sendMessage("§eUsage: /party <create|invite|join|leave|disband|game|broadcast>");
            return;
        }

        UUID playerId = player.getUniqueId();
        switch (args[0].toLowerCase()) {
            case "create":
                if (!plugin.createParty(playerId)) {
                    player.sendMessage("§cYou are already in a party.");
                } else {
                    player.sendMessage("§aParty created. Use /party invite <player> to invite members.");
                }
                return;
            case "invite":
                if (args.length != 2 || !plugin.isPartyOwner(playerId)) {
                    player.sendMessage("§eOnly the party owner can use /party invite <player>.");
                    return;
                }
                Player invitee = Bukkit.getPlayer(args[1]);
                if (invitee == null) {
                    player.sendMessage("§cThat player is not online.");
                } else if (!plugin.invitePartyMember(playerId, invitee.getUniqueId())) {
                    player.sendMessage("§cThat player is already in a party, or the party is unavailable.");
                } else {
                    player.sendMessage("§aInvited " + invitee.getName() + " to your party.");
                    invitee.sendMessage("§e" + player.getName() + " invited you to a party. Use /party join "
                            + player.getName() + " to join.");
                }
                return;
            case "join":
                if (args.length != 2) {
                    player.sendMessage("§eUsage: /party join <owner>");
                    return;
                }
                Player owner = Bukkit.getPlayer(args[1]);
                if (owner == null || !plugin.joinParty(playerId, owner.getUniqueId())) {
                    player.sendMessage("§cYou do not have a pending invite from that online player.");
                } else {
                    player.sendMessage("§aYou joined " + owner.getName() + "'s party.");
                    owner.sendMessage("§a" + player.getName() + " joined your party.");
                }
                return;
            case "leave":
                UUID partyOwner = plugin.getPartyOwner(playerId);
                if (partyOwner == null) {
                    player.sendMessage("§cYou are not in a party.");
                } else if (partyOwner.equals(playerId)) {
                    player.sendMessage("§cYou own this party. Use /party disband instead.");
                } else {
                    plugin.leaveParty(playerId);
                    player.sendMessage("§eYou left the party.");
                    Player ownerPlayer = Bukkit.getPlayer(partyOwner);
                    if (ownerPlayer != null) ownerPlayer.sendMessage("§e" + player.getName() + " left your party.");
                }
                return;
            case "disband":
                if (!plugin.isPartyOwner(playerId)) {
                    player.sendMessage("§cOnly the party owner can disband the party.");
                    return;
                }
                List<UUID> disbanded = plugin.disbandParty(playerId);
                for (UUID member : disbanded) {
                    Player onlineMember = Bukkit.getPlayer(member);
                    if (onlineMember != null) onlineMember.sendMessage("§eThe party was disbanded.");
                }
                return;
            case "game":
                startPartyGame(player);
                return;
            case "broadcast":
                broadcastParty(player);
                return;
            default:
                player.sendMessage("§eUsage: /party <create|invite|join|leave|disband|game|broadcast>");
        }
    }

    private void startPartyGame(Player owner) {
        UUID ownerId = owner.getUniqueId();
        if (!plugin.isPartyOwner(ownerId)) {
            owner.sendMessage("§cOnly the party owner can start a party game.");
            return;
        }

        List<UUID> memberIds = plugin.getPartyMembers(ownerId);
        if (memberIds.size() < 2) {
            owner.sendMessage("§cInvite at least one player before starting a party game.");
            return;
        }

        List<Player> members = new ArrayList<>();
        for (UUID memberId : memberIds) {
            Player member = Bukkit.getPlayer(memberId);
            if (member == null || !member.isOnline()) {
                owner.sendMessage("§cAll party members must be online to start a game.");
                return;
            }
            boolean alreadyQueued = plugin.getWaitingQueue().contains(memberId)
                    || plugin.getWaitingQueueDuos().contains(memberId);
            boolean alreadyInLobby = plugin.getLobbies().stream().anyMatch(lobby ->
                    lobby.hasPlayer(memberId) || lobby.isParticipant(memberId));
            if (alreadyQueued || alreadyInLobby) {
                owner.sendMessage("§cAll party members must leave queues and matches first.");
                return;
            }
            members.add(member);
        }

        Lobby lobby = plugin.getLobbies().stream()
                .filter(candidate -> candidate.isAvailableForParty()
                        && candidate.getMaxPlayers() >= members.size())
                .findFirst().orElse(null);
        if (lobby == null || !lobby.startPartyMatch(members)) {
            owner.sendMessage("§cNo empty lobby can fit your party right now.");
        }
    }

    private void broadcastParty(Player player) {
        if (!player.hasPermission("hoplite.party.broadcast")) {
            player.sendMessage("§cYou do not have permission to broadcast your party.");
            return;
        }
        UUID ownerId = plugin.getPartyOwner(player.getUniqueId());
        if (ownerId == null) {
            player.sendMessage("§cYou are not in a party.");
            return;
        }

        List<String> names = new ArrayList<>();
        for (UUID member : plugin.getPartyMembers(player.getUniqueId())) {
            String name = Bukkit.getOfflinePlayer(member).getName();
            names.add(name == null ? member.toString() : name);
        }
        String ownerName = Bukkit.getOfflinePlayer(ownerId).getName();
        String message = configuredMessage("party-broadcast",
                "&d[Party] &e%owner%'s party members: &f%members%",
                "%owner%", ownerName == null ? ownerId.toString() : ownerName,
                "%members%", String.join(", ", names));
        Bukkit.broadcastMessage(message);
    }

    private String configuredMessage(String key, String fallback, String... replacements) {
        String message = ChatColor.translateAlternateColorCodes('&',
                plugin.getConfig().getString("messages." + key, fallback));
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            message = message.replace(replacements[i], replacements[i + 1]);
        }
        return message;
    }

    private void handleQueue(Player p, String[] args) {
        boolean wantDuos = args != null && args.length > 0 && args[0].equalsIgnoreCase("duos");
        if (wantDuos) {
            handleQueueDuos(p);
            return;
        }
        handleQueueSingles(p);
    }

    private void handleQueueSingles(Player p) {
        UUID id = p.getUniqueId();
        // already in a lobby?
        for (Lobby l : plugin.getLobbies()) {
            if (l.hasPlayer(id) || l.isParticipant(id)) {
                p.sendMessage("§cYou are already in a lobby.");
                return;
            }
        }
        if (plugin.getWaitingQueue().contains(id)) {
            p.sendMessage("§cYou are already in the waiting queue.");
            return;
        }

        // Join the fullest available singles lobby.
        Lobby fullestLobby = plugin.getLobbies().stream()
                .filter(Lobby::isAvailableForSingles)
                .max(Comparator.comparingInt(Lobby::getPlayerCount))
                .orElse(null);
        if (fullestLobby != null) {
            if (fullestLobby.addPlayer(p)) {
                World lobbyWorld = Bukkit.getWorld(fullestLobby.getLobbyWorld());
                if (lobbyWorld == null) {
                    lobbyWorld = new org.bukkit.WorldCreator(fullestLobby.getLobbyWorld()).createWorld();
                }
                if (lobbyWorld != null) {
                    p.teleport(lobbyWorld.getSpawnLocation());
                }
                p.sendMessage("§aYou have joined lobby " + fullestLobby.getId() + ".");
                return;
            }
        }
        // all busy/full
        if (!plugin.getWaitingQueue().contains(id)) plugin.getWaitingQueue().add(id);
        p.sendMessage("§eAll lobbies are full or active. You joined the global queue.");
    }

    private void handleQueueDuos(Player p) {
        UUID id = p.getUniqueId();
        for (Lobby l : plugin.getLobbies()) {
            if (l.hasPlayer(id) || l.isParticipant(id)) {
                p.sendMessage("§cYou are already in a lobby.");
                return;
            }
        }
        if (plugin.getWaitingQueueDuos().contains(id)) {
            p.sendMessage("§cYou are already in the duos waiting queue.");
            return;
        }

        // Join the fullest available duos lobby.
        Lobby fullestLobby = plugin.getLobbies().stream()
                .filter(Lobby::isAvailableForDuos)
                .max(Comparator.comparingInt(Lobby::getPlayerCount))
                .orElse(null);
        if (fullestLobby != null) {
            if (fullestLobby.addPlayer(p)) {
                World lobbyWorld = Bukkit.getWorld(fullestLobby.getLobbyWorld());
                if (lobbyWorld == null) {
                    lobbyWorld = new org.bukkit.WorldCreator(fullestLobby.getLobbyWorld()).createWorld();
                }
                if (lobbyWorld != null) {
                    p.teleport(lobbyWorld.getSpawnLocation());
                }
                p.sendMessage("§aYou have joined duo lobby " + fullestLobby.getId() + ".");
                return;
            }
        }

        if (!plugin.getWaitingQueueDuos().contains(id)) plugin.getWaitingQueueDuos().add(id);
        p.sendMessage("§eAll duo lobbies are full or active. You joined the duo global queue.");
    }

    private void handleCoinGive(Player p, String[] args) {
        if (args.length < 2) {
            p.sendMessage("§eUsage: /coingive <player> <amount>");
            return;
        }
        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            p.sendMessage("§cPlayer not found.");
            return;
        }
        try {
            long amount = Long.parseLong(args[1]);
            if (amount <= 0) {
                p.sendMessage("§cAmount must be positive.");
                return;
            }
            if (!plugin.removeCoins(p.getUniqueId(), amount)) {
                p.sendMessage("§cYou don't have enough coins.");
                return;
            }
            plugin.addCoins(target.getUniqueId(), amount);
            p.sendMessage("§aGave " + amount + " coins to " + target.getName() + ".");
            target.sendMessage("§aReceived " + amount + " coins from " + p.getName() + ".");
        } catch (NumberFormatException e) {
            p.sendMessage("§cInvalid amount.");
        }
    }

    private void handleTeamChat(Player p, String[] args) {
        if (args.length != 1 || !args[0].equalsIgnoreCase("ingame")) {
            p.sendMessage("§eUsage: /teamchat ingame");
            return;
        }

        UUID playerId = p.getUniqueId();
        boolean inDuoGame = plugin.getLobbies().stream().anyMatch(lobby ->
                lobby.isActiveGame()
                        && "duos".equalsIgnoreCase(lobby.getMode())
                        && lobby.isParticipant(playerId));
        if (!inDuoGame) {
            p.sendMessage("§cTeam chat is only available during a duos match.");
            return;
        }

        boolean enabled = plugin.toggleTeamChat(playerId);
        p.sendMessage(enabled
                ? "§aTeam chat enabled. Use /teamchat ingame again to disable it."
                : "§eTeam chat disabled.");
    }

    private void openKitMenu(Player p) {
        plugin.refreshKitDefinitionsFromDatabase();
        // Check if player is in an active game
        for (Lobby l : plugin.getLobbies()) {
            if (l.hasPlayer(p.getUniqueId()) && l.isActiveGame()) {
                p.sendMessage("§cYou cannot use commands during a game.");
                return;
            }
        }
        
        Inventory inv = Bukkit.createInventory(null, 45, "§e§lKits Menu");
        for (int i = 0; i < KitData.KITS.size(); i++) {
            KitData.Kit kit = KitData.KITS.get(i);
            ItemStack is = new ItemStack(kit.icon);
            ItemMeta meta = is.getItemMeta();
            meta.setDisplayName("§6" + kit.name);
            java.util.List<String> lore = new java.util.ArrayList<>();
            if (plugin.ownsKit(p.getUniqueId(), kit.name)) {
                lore.add("§aOwned - left-click to load");
            } else {
                lore.add("§eCost: §6" + kit.price + " coins");
                lore.add("§7Left-click to buy permanently");
            }
            lore.add("§7Right-click to preview");
            meta.setLore(lore);
            is.setItemMeta(meta);
            inv.setItem(i, is);
        }
        p.openInventory(inv);
    }

    private void openCosmeticsMenu(Player player) {
        UUID playerId = player.getUniqueId();
        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.isActiveGame() && (lobby.hasPlayer(playerId) || lobby.isParticipant(playerId))) {
                player.sendMessage("§cYou cannot use cosmetics during a game.");
                return;
            }
        }

        Inventory inventory = Bukkit.createInventory(null, 54, "§d§lCosmetics");
        ItemStack balance = new ItemStack(Material.NETHER_STAR);
        ItemMeta balanceMeta = balance.getItemMeta();
        int elo = plugin.getElo(playerId);
        balanceMeta.setDisplayName("§eYour profile");
        balanceMeta.setLore(java.util.Arrays.asList(
                "§7Coins: §6" + plugin.getCoins(playerId),
                "§7ELO: §a" + elo,
                "§7Rank: §f" + plugin.getEloRank(playerId, elo)));
        balance.setItemMeta(balanceMeta);
        inventory.setItem(4, balance);

        java.util.Set<String> owned = plugin.getOwnedCosmetics(playerId);
        int slot = 10;
        for (CosmeticCatalog.Cosmetic cosmetic : CosmeticCatalog.getCosmetics()) {
            ItemStack item = new ItemStack(owned.contains(cosmetic.id) ? Material.LIME_DYE : cosmetic.icon);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName("§d" + cosmetic.name);
            java.util.List<String> lore = new java.util.ArrayList<>();
            switch (cosmetic.category) {
                case KILL_EFFECT:
                    lore.add("§7Kill particle effect");
                    break;
                case MACE_SMASH_EFFECT:
                    lore.add("§7Special effect for Mace kills");
                    break;
                case EMOTE:
                    lore.add("§7Click to perform this emote");
                    break;
                case VICTORY_TITLE:
                    lore.add("§7Victory title style");
                    break;
            }
            if (owned.contains(cosmetic.id)) {
                if (cosmetic.category == CosmeticCatalog.Category.EMOTE) {
                    lore.add("§aOwned - click or use /emote " + cosmetic.emote.name().toLowerCase());
                } else {
                    lore.add(cosmetic.id.equals(plugin.getEquippedCosmetic(playerId, cosmetic.category))
                            ? "§aEquipped" : "§eOwned - click to equip");
                }
            } else {
                lore.add("§eCost: §6" + cosmetic.price + " coins");
                lore.add("§7Click to purchase");
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
            inventory.setItem(slot++, item);
        }
        player.openInventory(inventory);
    }

    private void openBattlePassMenu(Player player) {
        int points = plugin.getBattlePassPoints(player.getUniqueId());
        int level = BattlePass.getLevel(points);
        Inventory inventory = Bukkit.createInventory(null, 54, "§6§lBattle Pass");

        for (int rewardLevel = 1; rewardLevel <= BattlePass.MAX_LEVEL; rewardLevel++) {
            BattlePass.Reward reward = BattlePass.getReward(rewardLevel);
            Material icon = reward == null ? Material.GRAY_STAINED_GLASS_PANE : reward.getIcon();
            ItemStack item = new ItemStack(icon);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName((rewardLevel <= level ? "§e" : "§7") + "Level " + rewardLevel);
            java.util.List<String> lore = new java.util.ArrayList<>();
            if (reward == null) {
                lore.add("§8No reward at this level");
            } else {
                lore.add("§7Reward: §f" + reward.getDescription());
                if (rewardLevel > level) {
                    lore.add("§cLocked - reach level " + rewardLevel);
                } else if (plugin.hasClaimedBattlePassReward(player.getUniqueId(), rewardLevel)) {
                    lore.add("§aClaimed");
                } else {
                    lore.add("§eClick to claim");
                }
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
            inventory.setItem(rewardLevel - 1, item);
        }

        ItemStack progress = new ItemStack(Material.EXPERIENCE_BOTTLE);
        ItemMeta progressMeta = progress.getItemMeta();
        progressMeta.setDisplayName("§aYour Battle Pass");
        java.util.List<String> progressLore = new java.util.ArrayList<>();
        progressLore.add("§7Level: §e" + level + "/" + BattlePass.MAX_LEVEL);
        progressLore.add("§7Total points: §b" + points + "/" + BattlePass.maximumPoints());
        if (level < BattlePass.MAX_LEVEL) {
            progressLore.add("§7Progress to next level: §b" + BattlePass.pointsIntoLevel(points)
                    + "/" + BattlePass.pointsNeededForNextLevel(points));
        } else {
            progressLore.add("§6Maximum level reached!");
        }
        progressLore.add("§7Earn §b" + BattlePass.POINTS_PER_KILL + " points per kill");
        progressLore.add("§7Earn §b" + BattlePass.POINTS_PER_WIN + " points per match win");
        progressMeta.setLore(progressLore);
        progress.setItemMeta(progressMeta);
        inventory.setItem(50, progress);

        ItemStack help = new ItemStack(Material.BOOK);
        ItemMeta helpMeta = help.getItemMeta();
        helpMeta.setDisplayName("§6Battle Pass Rewards");
        helpMeta.setLore(java.util.Arrays.asList(
                "§7Click an unlocked reward to claim it.",
                "§7Only milestone levels have rewards.",
                "§7Levels without rewards are shown in gray."));
        help.setItemMeta(helpMeta);
        inventory.setItem(51, help);
        player.openInventory(inventory);
    }

    private void handleKitManagement(Player player, String[] args) {
        if (!player.hasPermission("hoplite.kit.admin")) {
            player.sendMessage("§cYou do not have permission to manage kits.");
            return;
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("create")) {
            String name = args[1].trim();
            if (!name.matches("[A-Za-z0-9_-]+")) {
                player.sendMessage("§eKit names may contain letters, numbers, underscores, and hyphens.");
                return;
            }
            try {
                int price = Integer.parseInt(args[2]);
                List<ItemStack> kitItems = new ArrayList<>();
                for (ItemStack item : player.getInventory().getStorageContents()) {
                    if (item != null && item.getType() != Material.AIR) kitItems.add(item.clone());
                }
                ItemStack heldItem = player.getInventory().getItemInMainHand();
                Material icon = heldItem.getType() == Material.AIR ? Material.CHEST : heldItem.getType();
                if (kitItems.isEmpty()) {
                    player.sendMessage("§cPut the kit items in your inventory before creating it.");
                } else if (plugin.createCustomKit(name, price, kitItems.toArray(new ItemStack[0]), icon)) {
                    player.sendMessage("§aCreated kit " + name + " for " + price + " coins.");
                } else {
                    player.sendMessage("§cCould not create kit. Check the price or whether the name already exists.");
                }
            } catch (NumberFormatException exception) {
                player.sendMessage("§cKit price must be a whole number.");
            }
            return;
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("edit")) {
            try {
                int price = Integer.parseInt(args[2]);
                if (plugin.setKitPrice(args[1], price)) {
                    player.sendMessage("§aUpdated " + args[1] + " to " + price + " coins.");
                } else {
                    player.sendMessage("§cKit not found or price is invalid.");
                }
            } catch (NumberFormatException exception) {
                player.sendMessage("§cKit price must be a whole number.");
            }
            return;
        }

        player.sendMessage("§eUsage: /k create <name> <coins> or /k edit <name> <new-price>");
    }

    private void handleLeaveQ(Player p) {
        UUID id = p.getUniqueId();
        boolean found = false;
        
        // Clear all tracked memberships, including stale duplicate queue entries.
        for (Lobby l : plugin.getLobbies()) {
            if (l.hasPlayer(id) || l.isParticipant(id)) {
                l.removePlayer(p);
                p.sendMessage("§cYou left the queue.");
                found = true;
            }
        }
        
        // Check both waiting queues in all cases
        if (plugin.getWaitingQueue().remove(id)) {
            p.sendMessage("§cYou left the global waiting queue.");
            found = true;
        }
        if (plugin.getWaitingQueueDuos().remove(id)) {
            p.sendMessage("§cYou left the duos waiting queue.");
            found = true;
        }
        
        if (!found) {
            p.sendMessage("§cYou are not in any queue.");
        } else {
            plugin.teleportToPlayerSpawn(p);
        }
    }

}

