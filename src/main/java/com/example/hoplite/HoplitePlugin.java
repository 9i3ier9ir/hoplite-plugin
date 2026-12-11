package com.example.hoplite;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Collections;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.io.File;
import java.sql.SQLException;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.IOException;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;

public class HoplitePlugin extends JavaPlugin {
    private final Map<Integer, Lobby> lobbies = new HashMap<>();
    private final Queue<UUID> waitingQueue = new ConcurrentLinkedQueue<>();
    private final Queue<UUID> waitingQueueDuos = new ConcurrentLinkedQueue<>();
    private final Map<UUID,Integer> elo = new HashMap<>();
    private final Map<UUID,Long> coins = new HashMap<>();
    private final Set<UUID> teamChatEnabled = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Set<UUID>> parties = new HashMap<>();
    private final Map<UUID, UUID> partyOwnerByMember = new HashMap<>();
    private final Map<UUID, UUID> partyInvitations = new HashMap<>();
    private final Map<UUID, Set<String>> ownedKits = new HashMap<>();
    private final Map<UUID, Set<String>> ownedCosmetics = new HashMap<>();
    private final Map<UUID, Map<String, String>> equippedCosmetics = new HashMap<>();
    private final Map<UUID, Integer> battlePassPoints = new HashMap<>();
    private final Map<UUID, Set<Integer>> claimedBattlePassLevels = new HashMap<>();
    private final Map<UUID, String> pendingKits = new HashMap<>();
    private File eloFile;
    private File coinsFile;
    private File kitsFile;
    private File questsFile;
    private File cosmeticsFile;
    private File battlePassFile;
    private YamlConfiguration eloYaml;
    private YamlConfiguration coinsYaml;
    private YamlConfiguration kitsYaml;
    private YamlConfiguration questsYaml;
    private YamlConfiguration cosmeticsYaml;
    private YamlConfiguration battlePassYaml;
    private PlayerDataDatabase playerDatabase;

    @Override
    public void onEnable() {
        getLogger().info("HoplitePlugin enabling...");

        saveDefaultConfig();
        setupDataFiles();
        loadElo();
        loadCoins();
        loadKits();
        loadCosmetics();
        loadBattlePassData();
        configurePlayerDatabase();

        loadLobbiesFromConfig();

        // register event listeners
        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);

        // Register PlaceholderAPI expansion if available
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            try {
                new PlaceholderHook(this).register();
                new PlaceholderHook(this, "cleader").register();
                new PlaceholderHook(this, "eloleader").register();
                getLogger().info("Registered PlaceholderAPI expansions.");
            } catch (NoClassDefFoundError e) {
                getLogger().warning("PlaceholderAPI present but expansion failed to register (build without PAPI?).");
            }
        }

        // register commands
        HopliteCommand executor = new HopliteCommand(this);
        getCommand("lobbycenter").setExecutor(executor);
        getCommand("queue").setExecutor(executor);
        getCommand("q").setExecutor(executor);
        getCommand("elo").setExecutor(executor);
        getCommand("eloleader").setExecutor(executor);
        getCommand("cbal").setExecutor(executor);
        getCommand("cleader").setExecutor(executor);
        getCommand("coingive").setExecutor(executor);
        getCommand("k").setExecutor(executor);
        getCommand("leaveq").setExecutor(executor);
        getCommand("teamchat").setExecutor(executor);
        getCommand("hoplitesetspawn").setExecutor(executor);
        getCommand("broadcast").setExecutor(executor);
        getCommand("party").setExecutor(executor);
        getCommand("hoplitereload").setExecutor(executor);
        getCommand("quests").setExecutor(executor);
        getCommand("cosmetics").setExecutor(executor);
        getCommand("emote").setExecutor(executor);
        getCommand("battleroyale").setExecutor(executor);
        getCommand("hoplitenextseason").setExecutor(executor);

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) {
            getLogger().info("PlaceholderAPI not found; skipping PlaceholderAPI expansion.");
        }

        // custom recipes
        addCustomRecipes();

        getLogger().info("HoplitePlugin enabled.");
    }

    @Override
    public void onDisable() {
        getLogger().info("HoplitePlugin disabling...");
        lobbies.values().forEach(Lobby::forceReset);
        closePlayerDatabase();
    }

    public void reloadAllConfigs() {
        closePlayerDatabase();
        for (Lobby lobby : new ArrayList<>(lobbies.values())) {
            lobby.forceReset();
        }
        lobbies.clear();
        waitingQueue.clear();
        waitingQueueDuos.clear();

        reloadConfig();
        setupDataFiles();
        elo.clear();
        coins.clear();
        ownedCosmetics.clear();
        equippedCosmetics.clear();
        battlePassPoints.clear();
        claimedBattlePassLevels.clear();
        loadElo();
        loadCoins();
        loadKits();
        loadCosmetics();
        loadBattlePassData();
        configurePlayerDatabase();

        loadLobbiesFromConfig();
        getLogger().info("Hoplite configuration reloaded.");
    }

    private void configurePlayerDatabase() {
        if (!getConfig().getBoolean("database.enabled", false)) return;
        try {
            playerDatabase = new PlayerDataDatabase(
                    getConfig().getString("database.host", "localhost"),
                    getConfig().getInt("database.port", 3306),
                    getConfig().getString("database.name", "hoplite"),
                    getConfig().getString("database.username", "hoplite"),
                    getConfig().getString("database.password", ""),
                    getConfig().getString("database.table-prefix", "hoplite_"));
            playerDatabase.migrateLegacyEloRange();
            playerDatabase.importLegacyData(new HashMap<>(coins), new HashMap<>(elo),
                    copyOwnedKits(), copyOwnedCosmetics(), copyEquippedCosmetics());
            playerDatabase.importLegacyBattlePassData(
                    new HashMap<>(battlePassPoints), copyClaimedBattlePassLevels());
            Map<String, String> serializedKits = new HashMap<>();
            Set<String> customNames = new HashSet<>();
            for (KitData.Kit kit : KitData.KITS) {
                serializedKits.put(kit.name, serializeKitItems(kit));
            }
            for (KitData.Kit kit : KitData.getCustomKits()) customNames.add(kit.name);
            playerDatabase.importLegacyKitDefinitions(KitData.KITS, customNames, serializedKits);
            refreshKitDefinitionsFromDatabase();
            getLogger().info("Connected to the shared MySQL/MariaDB player database.");
        } catch (Exception exception) {
            closePlayerDatabase();
            getLogger().log(java.util.logging.Level.SEVERE,
                    "Could not connect to the configured player database; using local YAML data.", exception);
        }
    }

    private Map<UUID, Set<String>> copyOwnedKits() {
        Map<UUID, Set<String>> copy = new HashMap<>();
        for (Map.Entry<UUID, Set<String>> entry : ownedKits.entrySet()) {
            copy.put(entry.getKey(), new HashSet<>(entry.getValue()));
        }
        return copy;
    }

    private Map<UUID, Set<String>> copyOwnedCosmetics() {
        Map<UUID, Set<String>> copy = new HashMap<>();
        for (Map.Entry<UUID, Set<String>> entry : ownedCosmetics.entrySet()) {
            copy.put(entry.getKey(), new HashSet<>(entry.getValue()));
        }
        return copy;
    }

    private Map<UUID, Map<String, String>> copyEquippedCosmetics() {
        Map<UUID, Map<String, String>> copy = new HashMap<>();
        for (Map.Entry<UUID, Map<String, String>> entry : equippedCosmetics.entrySet()) {
            copy.put(entry.getKey(), new HashMap<>(entry.getValue()));
        }
        return copy;
    }

    private Map<UUID, Set<Integer>> copyClaimedBattlePassLevels() {
        Map<UUID, Set<Integer>> copy = new HashMap<>();
        for (Map.Entry<UUID, Set<Integer>> entry : claimedBattlePassLevels.entrySet()) {
            copy.put(entry.getKey(), new HashSet<>(entry.getValue()));
        }
        return copy;
    }

    private void closePlayerDatabase() {
        if (playerDatabase == null) return;
        playerDatabase.close();
        playerDatabase = null;
    }

    public void refreshKitDefinitionsFromDatabase() {
        if (playerDatabase == null) return;
        try {
            List<PlayerDataDatabase.KitDefinition> definitions = playerDatabase.getKitDefinitions();
            KitData.clearCustomKits();
            for (PlayerDataDatabase.KitDefinition definition : definitions) {
                KitData.Kit existing = KitData.getKit(definition.name);
                if (!definition.custom) {
                    if (existing != null) existing.price = definition.price;
                    continue;
                }
                Material icon = Material.matchMaterial(definition.icon);
                ItemStack[] items = deserializeKitItems(definition.itemsYaml);
                if (icon != null && items.length > 0) {
                    KitData.addCustomKit(new KitData.Kit(definition.name, definition.price, icon, items));
                }
            }
        } catch (SQLException exception) {
            logDatabaseOperationFailure("refresh kit definitions", exception);
        }
    }

    private String serializeKitItems(KitData.Kit kit) {
        YamlConfiguration serialized = new YamlConfiguration();
        serialized.set("items", java.util.Arrays.asList(kit.items));
        return serialized.saveToString();
    }

    private ItemStack[] deserializeKitItems(String serializedItems) {
        YamlConfiguration serialized = new YamlConfiguration();
        try {
            serialized.loadFromString(serializedItems);
        } catch (org.bukkit.configuration.InvalidConfigurationException exception) {
            getLogger().warning("Could not load stored items for kit definition: " + exception.getMessage());
            return new ItemStack[0];
        }
        List<ItemStack> items = new ArrayList<>();
        for (Object value : serialized.getList("items", new ArrayList<>())) {
            if (value instanceof ItemStack) items.add(((ItemStack) value).clone());
        }
        return items.toArray(new ItemStack[0]);
    }

    private void saveKitDefinitionToDatabase(KitData.Kit kit) {
        if (playerDatabase == null) return;
        try {
            playerDatabase.saveKitDefinition(kit, KitData.isCustomKit(kit), serializeKitItems(kit));
        } catch (SQLException exception) {
            logDatabaseOperationFailure("save kit definition", exception);
        }
    }

    private void loadLobbiesFromConfig() {
        lobbies.clear();
        Set<Integer> usedIds = new HashSet<>();
        List<Map<?, ?>> configuredLobbies = getConfig().getMapList("lobbies");
        for (int index = 0; index < configuredLobbies.size(); index++) {
            Map<?, ?> entry = configuredLobbies.get(index);
            String lobbyWorld = (String) entry.get("lobbyWorld");
            String gameWorld = (String) entry.get("gameWorld");
            int id = entry.get("id") instanceof Number
                    ? ((Number) entry.get("id")).intValue() : index + 1;
            int max = entry.containsKey("maxPlayers")
                    ? ((Number) entry.get("maxPlayers")).intValue() : 10;
            int min = entry.containsKey("minPlayers")
                    ? ((Number) entry.get("minPlayers")).intValue() : 5;
            String mode = entry.containsKey("mode") ? (String) entry.get("mode") : "singles";

            if (id < 1 || !usedIds.add(id)) {
                getLogger().severe("Invalid or duplicate lobby id " + id + " in config.yml.");
                continue;
            }
            World world = Bukkit.getWorld(lobbyWorld);
            if (world == null) world = new WorldCreator(lobbyWorld).createWorld();
            if (world == null) {
                getLogger().severe("Configured lobby world missing: " + lobbyWorld + " — check your config.");
                continue;
            }
            lobbies.put(id, new Lobby(this, id, lobbyWorld, gameWorld, max, min, mode));
        }
    }

    public Location getLobbyCenter(int lobbyId) {
        String centerPath = "lobby-centers." + lobbyId;
        String centerWorldName = getConfig().getString(centerPath + ".world");
        if (centerWorldName != null) {
            World centerWorld = Bukkit.getWorld(centerWorldName);
            if (centerWorld != null) {
                return new Location(centerWorld,
                        getConfig().getDouble(centerPath + ".x"),
                        getConfig().getDouble(centerPath + ".y"),
                        getConfig().getDouble(centerPath + ".z"),
                        (float) getConfig().getDouble(centerPath + ".yaw"),
                        (float) getConfig().getDouble(centerPath + ".pitch"));
            }
        }

        List<Map<?, ?>> configuredLobbies = getConfig().getMapList("lobbies");
        for (int index = 0; index < configuredLobbies.size(); index++) {
            Map<?, ?> entry = configuredLobbies.get(index);
            int id = entry.get("id") instanceof Number
                    ? ((Number) entry.get("id")).intValue() : index + 1;
            if (id != lobbyId) continue;

            Object legacyCenter = entry.get("center");
            if (!(legacyCenter instanceof Map<?, ?>)) return null;
            Map<?, ?> center = (Map<?, ?>) legacyCenter;
            Object worldValue = center.get("world");
            World world = worldValue instanceof String ? Bukkit.getWorld((String) worldValue) : null;
            if (world == null) return null;
            return new Location(world,
                    numberValue(center.get("x")),
                    numberValue(center.get("y")),
                    numberValue(center.get("z")),
                    (float) numberValue(center.get("yaw")),
                    (float) numberValue(center.get("pitch")));
        }
        return null;
    }

    public boolean setLobbyCenter(int lobbyId, Location center) {
        if (getLobbyById(lobbyId) == null || center.getWorld() == null) return false;
        String path = "lobby-centers." + lobbyId;
        getConfig().set(path + ".world", center.getWorld().getName());
        getConfig().set(path + ".x", center.getX());
        getConfig().set(path + ".y", center.getY());
        getConfig().set(path + ".z", center.getZ());
        getConfig().set(path + ".yaw", center.getYaw());
        getConfig().set(path + ".pitch", center.getPitch());
        saveConfig();
        return true;
    }

    private double numberValue(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : 0.0;
    }

    public boolean isCommandAllowed(String state, String command) {
        String normalizedState = state.toLowerCase(java.util.Locale.ROOT);
        String normalizedCommand = command.toLowerCase(java.util.Locale.ROOT);
        List<String> allowed = getConfig().getStringList("allowed-commands." + normalizedState);
        if (allowed.isEmpty() && normalizedState.equals("game")) {
            allowed = getConfig().getStringList("allowed-commands.ingame");
        }
        if (allowed.isEmpty()) {
            allowed = getConfig().getStringList("allowed_commands." + normalizedState);
        }
        if (allowed.isEmpty()) {
            allowed = getConfig().getStringList("commands." + normalizedState);
        }
        for (String entry : allowed) {
            String allowedCommand = entry == null ? "" : entry.trim().toLowerCase(java.util.Locale.ROOT);
            if (allowedCommand.startsWith("/")) allowedCommand = allowedCommand.substring(1);
            if (allowedCommand.equals(normalizedCommand)) return true;
        }
        return false;
    }

    public Lobby getLobbyByWorld(String worldName) {
        return lobbies.values().stream().filter(l -> l.getLobbyWorld().equals(worldName)).findFirst().orElse(null);
    }

    public Lobby getLobbyById(int id) {
        return lobbies.get(id);
    }

    public Queue<UUID> getWaitingQueueDuos() {
        return waitingQueueDuos;
    }

    public Queue<UUID> getWaitingQueue() {
        return waitingQueue;
    }

    public java.util.Collection<Lobby> getLobbies() {
        return lobbies.values();
    }

    public void setPlayerSpawn(Location location) {
        getConfig().set("spawn.world", location.getWorld().getName());
        getConfig().set("spawn.x", location.getX());
        getConfig().set("spawn.y", location.getY());
        getConfig().set("spawn.z", location.getZ());
        getConfig().set("spawn.yaw", location.getYaw());
        getConfig().set("spawn.pitch", location.getPitch());
        saveConfig();
    }

    public Location getPlayerSpawn() {
        String worldName = getConfig().getString("spawn.world");
        if (worldName == null) return null;
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            File worldFolder = new File(Bukkit.getWorldContainer(), worldName);
            if (!worldFolder.isDirectory()) return null;
            world = new WorldCreator(worldName).createWorld();
        }
        if (world == null) return null;
        return new Location(world,
                getConfig().getDouble("spawn.x"),
                getConfig().getDouble("spawn.y"),
                getConfig().getDouble("spawn.z"),
                (float) getConfig().getDouble("spawn.yaw"),
                (float) getConfig().getDouble("spawn.pitch"));
    }

    public boolean teleportToPlayerSpawn(Player player) {
        Location spawn = getPlayerSpawn();
        if (spawn == null) return false;
        player.teleport(spawn);
        return true;
    }

    public boolean toggleTeamChat(UUID player) {
        if (teamChatEnabled.remove(player)) return false;
        teamChatEnabled.add(player);
        return true;
    }

    public boolean isTeamChatEnabled(UUID player) {
        return teamChatEnabled.contains(player);
    }

    public void disableTeamChat(UUID player) {
        teamChatEnabled.remove(player);
    }

    public synchronized boolean createParty(UUID owner) {
        if (partyOwnerByMember.containsKey(owner)) return false;
        Set<UUID> members = new LinkedHashSet<>();
        members.add(owner);
        parties.put(owner, members);
        partyOwnerByMember.put(owner, owner);
        return true;
    }

    public synchronized UUID getPartyOwner(UUID player) {
        return partyOwnerByMember.get(player);
    }

    public synchronized List<UUID> getPartyMembers(UUID player) {
        UUID owner = partyOwnerByMember.get(player);
        Set<UUID> members = owner == null ? null : parties.get(owner);
        return members == null ? new ArrayList<>() : new ArrayList<>(members);
    }

    public synchronized boolean isPartyOwner(UUID player) {
        return parties.containsKey(player);
    }

    public synchronized boolean invitePartyMember(UUID owner, UUID invitee) {
        if (!parties.containsKey(owner) || partyOwnerByMember.containsKey(invitee)) return false;
        partyInvitations.put(invitee, owner);
        return true;
    }

    public synchronized boolean joinParty(UUID player, UUID owner) {
        if (partyOwnerByMember.containsKey(player)
                || !parties.containsKey(owner)
                || !owner.equals(partyInvitations.get(player))) return false;
        parties.get(owner).add(player);
        partyOwnerByMember.put(player, owner);
        partyInvitations.remove(player);
        return true;
    }

    public synchronized boolean leaveParty(UUID player) {
        UUID owner = partyOwnerByMember.get(player);
        if (owner == null || owner.equals(player)) return false;
        Set<UUID> members = parties.get(owner);
        if (members != null) members.remove(player);
        partyOwnerByMember.remove(player);
        return true;
    }

    public synchronized List<UUID> disbandParty(UUID owner) {
        Set<UUID> members = parties.remove(owner);
        if (members == null) return new ArrayList<>();
        List<UUID> disbandedMembers = new ArrayList<>(members);
        for (UUID member : disbandedMembers) partyOwnerByMember.remove(member);
        partyInvitations.entrySet().removeIf(invitation -> owner.equals(invitation.getValue()));
        return disbandedMembers;
    }

    // ELO management
    private void loadElo() {
        if (eloYaml != null && eloYaml.contains("elo")) {
            for (String key : eloYaml.getConfigurationSection("elo").getKeys(false)) {
                try {
                    UUID id = UUID.fromString(key);
                    int val = EloRank.clamp(eloYaml.getInt("elo." + key, EloRank.DEFAULT_RATING));
                    elo.put(id, val);
                } catch (IllegalArgumentException ignore) {
                }
            }
        }
    }

    public int getElo(UUID player) {
        if (playerDatabase != null) {
            try {
                int rating = playerDatabase.getStats(player).elo;
                elo.put(player, rating);
                return rating;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("read ELO", exception);
            }
        }
        return elo.computeIfAbsent(player, u -> {
            int val = EloRank.DEFAULT_RATING;
            if (eloYaml != null) val = eloYaml.getInt("elo." + u.toString(), EloRank.DEFAULT_RATING);
            else val = getConfig().getInt("elo." + u.toString(), EloRank.DEFAULT_RATING);
            return EloRank.clamp(val);
        });
    }

    public String getEloRank(UUID player) {
        return getEloRank(player, getElo(player));
    }

    public String getEloRank(UUID player, int rating) {
        boolean champion;
        if (playerDatabase != null) {
            try {
                List<PlayerDataDatabase.PlayerStats> leader = playerDatabase.getLeaderboard("elo", 1);
                champion = !leader.isEmpty() && leader.get(0).playerId.equals(player);
            } catch (SQLException exception) {
                logDatabaseOperationFailure("load ELO champion", exception);
                champion = isChampionInMemory(player);
            }
        } else {
            champion = isChampionInMemory(player);
        }
        return EloRank.display(rating, champion);
    }

    private boolean isChampionInMemory(UUID player) {
        return elo.entrySet().stream()
                .sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed()
                        .thenComparing(entry -> entry.getKey().toString()))
                .map(Map.Entry::getKey)
                .findFirst()
                .map(player::equals)
                .orElse(false);
    }

    public void changeElo(UUID player, int delta) {
        int current = getElo(player);
        String previousRank = delta > 0 ? getEloRank(player, current) : null;
        if (playerDatabase != null) {
            try {
                elo.put(player, playerDatabase.changeElo(player, delta));
            } catch (SQLException exception) {
                logDatabaseOperationFailure("update ELO", exception);
                return;
            }
        } else {
            int updated = (int) Math.max(EloRank.MIN_RATING,
                    Math.min(Integer.MAX_VALUE, (long) current + delta));
            elo.put(player, updated);
            if (eloYaml != null) {
                eloYaml.set("elo." + player.toString(), updated);
                try { eloYaml.save(eloFile); } catch (IOException ignored) {}
            }
        }

        if (delta > 0) {
            String updatedRank = getEloRank(player);
            Player onlinePlayer = Bukkit.getPlayer(player);
            if (onlinePlayer != null && !previousRank.equals(updatedRank)) {
                onlinePlayer.sendMessage("§6§lYOU'VE RANKED UP FROM " + previousRank
                        + " §6§lTO " + updatedRank + "§6§l!");
            }
        }
    }

    public void adjustEloAfterMatch(Set<UUID> participants, Set<UUID> winners,
                                    Map<UUID, Integer> killCounts) {
        for (UUID p : participants) {
            if (winners.contains(p)) {
                changeElo(p, 25);
            } else {
                int kills = Math.max(0, Math.min(6, killCounts.getOrDefault(p, 0)));
                changeElo(p, -(35 - kills * 5));
            }
        }
    }

    public void sendLeaderboard(org.bukkit.command.CommandSender sender) {
        if (playerDatabase != null) {
            try {
                sender.sendMessage("§6§l---- ELO Leaderboard ----");
                int rank = 1;
                for (PlayerDataDatabase.PlayerStats stats : playerDatabase.getLeaderboard("elo", 10)) {
                    String name = Bukkit.getOfflinePlayer(stats.playerId).getName();
                    sender.sendMessage("§e" + rank + ". §f"
                            + (name == null ? "Unknown" : name) + " §7- §a" + stats.elo
                            + " §8(" + EloRank.display(stats.elo, rank == 1) + "§8)");
                    rank++;
                }
                return;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("load ELO leaderboard", exception);
            }
        }
        List<Map.Entry<UUID,Integer>> list = new ArrayList<>(elo.entrySet());
        list.sort(Map.Entry.<UUID, Integer>comparingByValue().reversed()
                .thenComparing(entry -> entry.getKey().toString()));
        sender.sendMessage("§6§l---- ELO Leaderboard ----");
        int rank=1;
        for (Map.Entry<UUID,Integer> e : list) {
            if (rank>10) break;
            String name = Bukkit.getOfflinePlayer(e.getKey()).getName();
            sender.sendMessage("§e" + rank + ". §f" + name + " §7- §a" + e.getValue()
                    + " §8(" + EloRank.display(e.getValue(), rank == 1) + "§8)");
            rank++;
        }
    }

    public String getEloLeaderboardEntry(int rank) {
        if (rank < 1 || rank > 10) return "";
        if (playerDatabase != null) {
            try {
                List<PlayerDataDatabase.PlayerStats> entries = playerDatabase.getLeaderboard("elo", 10);
                if (rank > entries.size()) return "";
                PlayerDataDatabase.PlayerStats stats = entries.get(rank - 1);
                String name = Bukkit.getOfflinePlayer(stats.playerId).getName();
                return (name == null ? "Unknown" : name) + " - " + stats.elo + " ("
                        + EloRank.display(stats.elo, rank == 1) + ")";
            } catch (SQLException exception) {
                logDatabaseOperationFailure("load ELO leaderboard entry", exception);
            }
        }
        List<Map.Entry<UUID,Integer>> list = new ArrayList<>(elo.entrySet());
        list.sort(Map.Entry.<UUID, Integer>comparingByValue().reversed()
                .thenComparing(entry -> entry.getKey().toString()));
        if (rank > list.size()) return "";
        Map.Entry<UUID,Integer> entry = list.get(rank - 1);
        String name = Bukkit.getOfflinePlayer(entry.getKey()).getName();
        return (name == null ? "Unknown" : name) + " - " + entry.getValue() + " ("
                + EloRank.display(entry.getValue(), rank == 1) + ")";
    }

    public enum CosmeticPurchaseResult {
        PURCHASED, OWNED, NOT_ENOUGH_COINS, FAILED
    }

    public Set<String> getOwnedCosmetics(UUID player) {
        if (playerDatabase != null) {
            try {
                return playerDatabase.getOwnedCosmetics(player);
            } catch (SQLException exception) {
                logDatabaseOperationFailure("load cosmetics", exception);
                return Collections.emptySet();
            }
        }
        return new HashSet<>(ownedCosmetics.getOrDefault(player, Collections.emptySet()));
    }

    public String getEquippedCosmetic(UUID player, CosmeticCatalog.Category category) {
        if (playerDatabase != null) {
            try {
                return playerDatabase.getEquippedCosmetic(player, category.name());
            } catch (SQLException exception) {
                logDatabaseOperationFailure("load equipped cosmetic", exception);
                return null;
            }
        }
        return equippedCosmetics.getOrDefault(player, Collections.emptyMap()).get(category.name());
    }

    public synchronized CosmeticPurchaseResult purchaseCosmetic(
            UUID player, CosmeticCatalog.Cosmetic cosmetic) {
        if (getOwnedCosmetics(player).contains(cosmetic.id)) return CosmeticPurchaseResult.OWNED;
        if (getCoins(player) < cosmetic.price) return CosmeticPurchaseResult.NOT_ENOUGH_COINS;

        if (playerDatabase != null) {
            try {
                boolean purchased = playerDatabase.purchaseCosmetic(player, cosmetic.id,
                        cosmetic.category.name(), cosmetic.price);
                if (!purchased) {
                    if (playerDatabase.getOwnedCosmetics(player).contains(cosmetic.id)) {
                        return CosmeticPurchaseResult.OWNED;
                    }
                    return CosmeticPurchaseResult.NOT_ENOUGH_COINS;
                }
                coins.put(player, playerDatabase.getStats(player).coins);
                ownedCosmetics.computeIfAbsent(player, ignored -> new HashSet<>()).add(cosmetic.id);
                return CosmeticPurchaseResult.PURCHASED;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("purchase cosmetic", exception);
                return CosmeticPurchaseResult.FAILED;
            }
        }

        long previousBalance = getCoins(player);
        coins.put(player, previousBalance - cosmetic.price);
        if (!saveLocalCoinBalance(player, previousBalance - cosmetic.price)) {
            coins.put(player, previousBalance);
            saveLocalCoinBalance(player, previousBalance);
            return CosmeticPurchaseResult.FAILED;
        }
        ownedCosmetics.computeIfAbsent(player, ignored -> new HashSet<>()).add(cosmetic.id);
        if (!saveCosmetics()) {
            ownedCosmetics.get(player).remove(cosmetic.id);
            coins.put(player, previousBalance);
            if (!saveLocalCoinBalance(player, previousBalance)) {
                getLogger().severe("Could not roll back coin balance after cosmetic purchase failed for " + player + ".");
            }
            return CosmeticPurchaseResult.FAILED;
        }
        return CosmeticPurchaseResult.PURCHASED;
    }

    public synchronized boolean equipCosmetic(UUID player, CosmeticCatalog.Cosmetic cosmetic) {
        if (!getOwnedCosmetics(player).contains(cosmetic.id)) return false;
        if (playerDatabase != null) {
            try {
                boolean equipped = playerDatabase.equipCosmetic(player, cosmetic.id, cosmetic.category.name());
                if (equipped) {
                    equippedCosmetics.computeIfAbsent(player, ignored -> new HashMap<>())
                            .put(cosmetic.category.name(), cosmetic.id);
                }
                return equipped;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("equip cosmetic", exception);
                return false;
            }
        }

        Map<String, String> equipped = equippedCosmetics.computeIfAbsent(player, ignored -> new HashMap<>());
        String previous = equipped.put(cosmetic.category.name(), cosmetic.id);
        if (saveCosmetics()) return true;
        if (previous == null) equipped.remove(cosmetic.category.name());
        else equipped.put(cosmetic.category.name(), previous);
        saveCosmetics();
        return false;
    }

    public synchronized boolean unequipCosmetic(UUID player, CosmeticCatalog.Category category) {
        if (playerDatabase != null) {
            try {
                playerDatabase.unequipCosmetic(player, category.name());
                equippedCosmetics.computeIfAbsent(player, ignored -> new HashMap<>()).remove(category.name());
                return true;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("unequip cosmetic", exception);
                return false;
            }
        }

        Map<String, String> equipped = equippedCosmetics.computeIfAbsent(player, ignored -> new HashMap<>());
        String previous = equipped.remove(category.name());
        if (saveCosmetics()) return true;
        if (previous != null) equipped.put(category.name(), previous);
        saveCosmetics();
        return false;
    }

    private boolean saveLocalCoinBalance(UUID player, long balance) {
        if (coinsYaml == null) return false;
        coinsYaml.set("coins." + player, balance);
        try {
            coinsYaml.save(coinsFile);
            return true;
        } catch (IOException exception) {
            getLogger().log(java.util.logging.Level.SEVERE, "Could not save cosmetic purchase coin balance.", exception);
            return false;
        }
    }

    private boolean saveCosmetics() {
        if (cosmeticsYaml == null) return false;
        cosmeticsYaml.set("players", null);
        for (Map.Entry<UUID, Set<String>> entry : ownedCosmetics.entrySet()) {
            cosmeticsYaml.set("players." + entry.getKey() + ".owned", new ArrayList<>(entry.getValue()));
        }
        for (Map.Entry<UUID, Map<String, String>> entry : equippedCosmetics.entrySet()) {
            for (Map.Entry<String, String> cosmetic : entry.getValue().entrySet()) {
                cosmeticsYaml.set("players." + entry.getKey() + ".equipped." + cosmetic.getKey(),
                        cosmetic.getValue());
            }
        }
        try {
            cosmeticsYaml.save(cosmeticsFile);
            return true;
        } catch (IOException exception) {
            getLogger().log(java.util.logging.Level.SEVERE, "Could not save cosmetic data.", exception);
            return false;
        }
    }

    private void loadCosmetics() {
        ownedCosmetics.clear();
        equippedCosmetics.clear();
        if (cosmeticsYaml == null || !cosmeticsYaml.contains("players")) return;
        for (String key : cosmeticsYaml.getConfigurationSection("players").getKeys(false)) {
            try {
                UUID player = UUID.fromString(key);
                Set<String> owned = new HashSet<>();
                for (String id : cosmeticsYaml.getStringList("players." + key + ".owned")) {
                    if (CosmeticCatalog.get(id) != null) owned.add(id);
                }
                if (!owned.isEmpty()) ownedCosmetics.put(player, owned);
                for (CosmeticCatalog.Category category : CosmeticCatalog.Category.values()) {
                    String cosmeticId = cosmeticsYaml.getString(
                            "players." + key + ".equipped." + category.name());
                    CosmeticCatalog.Cosmetic cosmetic = CosmeticCatalog.get(cosmeticId);
                    if (cosmetic != null && cosmetic.category == category && owned.contains(cosmeticId)) {
                        equippedCosmetics.computeIfAbsent(player, ignored -> new HashMap<>())
                                .put(category.name(), cosmeticId);
                    }
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void playKillCosmetic(UUID player, Location location) {
        String cosmeticId = getEquippedCosmetic(player, CosmeticCatalog.Category.KILL_EFFECT);
        CosmeticCatalog.Cosmetic cosmetic = CosmeticCatalog.get(cosmeticId);
        if (cosmetic == null || cosmetic.particle == null || location.getWorld() == null) return;
        location.getWorld().spawnParticle(cosmetic.particle, location.clone().add(0, 0.6, 0),
                24, 0.45, 0.55, 0.45, 0.1);
    }

    public void playMaceSmashCosmetic(UUID player, Location location) {
        String cosmeticId = getEquippedCosmetic(player, CosmeticCatalog.Category.MACE_SMASH_EFFECT);
        CosmeticCatalog.Cosmetic cosmetic = CosmeticCatalog.get(cosmeticId);
        if (cosmetic == null || cosmetic.particle == null || location.getWorld() == null) return;
        Location effectLocation = location.clone().add(0, 0.3, 0);
        location.getWorld().spawnParticle(cosmetic.particle, effectLocation,
                32, 0.65, 0.25, 0.65, 0.08);
        if (cosmetic.sound != null) {
            location.getWorld().playSound(effectLocation, cosmetic.sound, 1.0f, 0.8f);
        }
    }

    public void playCosmeticEmote(Player player, CosmeticCatalog.Cosmetic cosmetic) {
        if (cosmetic.category != CosmeticCatalog.Category.EMOTE || cosmetic.emote == null) return;
        Location effectLocation = player.getLocation();
        switch (cosmetic.emote) {
            case WAVE:
                scheduleEmoteSwings(player, 4, false, 5L);
                player.playSound(effectLocation, cosmetic.sound, 0.8f, 1.4f);
                break;
            case CHEER:
                player.swingMainHand();
                player.swingOffHand();
                player.getWorld().spawnParticle(org.bukkit.Particle.VILLAGER_HAPPY,
                        effectLocation.add(0, 1, 0), 24, 0.6, 0.7, 0.6, 0.05);
                player.playSound(effectLocation, cosmetic.sound, 1.0f, 1.0f);
                break;
            case HEARTS:
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1.2, 0), 12, 0.5, 0.5, 0.5, 0.02);
                player.playSound(effectLocation, cosmetic.sound, 1.0f, 1.0f);
                break;
            case DANCE:
                scheduleEmoteSwings(player, 8, true, 4L);
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 18, 0.6, 0.8, 0.6, 0.03);
                player.playSound(effectLocation, cosmetic.sound, 1.0f, 1.2f);
                break;
            case SHRUG:
                player.swingOffHand();
                player.swingMainHand();
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 12, 0.5, 0.4, 0.5, 0.02);
                player.playSound(effectLocation, cosmetic.sound, 0.8f, 1.0f);
                break;
            case CLAP:
                scheduleEmoteSwings(player, 6, true, 3L);
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 8, 0.35, 0.35, 0.35, 0.02);
                player.playSound(effectLocation, cosmetic.sound, 0.9f, 1.0f);
                break;
            case LAUGH:
                scheduleEmoteSwings(player, 2, false, 4L);
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 16, 0.45, 0.55, 0.45, 0.02);
                player.playSound(effectLocation, cosmetic.sound, 0.8f, 1.1f);
                break;
            case SPARKLE:
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 28, 0.65, 0.8, 0.65, 0.03);
                player.playSound(effectLocation, cosmetic.sound, 1.0f, 1.3f);
                break;
            case CRY:
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1.2, 0), 20, 0.25, 0.25, 0.25, 0.02);
                player.playSound(effectLocation, cosmetic.sound, 0.6f, 1.0f);
                break;
            case MAGIC:
                player.swingMainHand();
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 32, 0.55, 0.75, 0.55, 0.02);
                player.playSound(effectLocation, cosmetic.sound, 0.8f, 1.2f);
                break;
            case ANGRY:
                scheduleEmoteSwings(player, 3, false, 4L);
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 16, 0.35, 0.5, 0.35, 0.01);
                player.playSound(effectLocation, cosmetic.sound, 0.7f, 0.8f);
                break;
            case SPIN:
                for (int step = 0; step < 8; step++) {
                    final double angle = step * Math.PI / 4.0;
                    Bukkit.getScheduler().runTaskLater(this, () -> {
                        if (!player.isOnline()) return;
                        Location particleLocation = player.getLocation().add(
                                Math.cos(angle) * 0.7, 0.8, Math.sin(angle) * 0.7);
                        player.getWorld().spawnParticle(cosmetic.particle, particleLocation,
                                4, 0.1, 0.15, 0.1, 0.02);
                    }, step * 2L);
                }
                player.playSound(effectLocation, cosmetic.sound, 0.8f, 1.2f);
                break;
            case FACEPALM:
                player.swingMainHand();
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1.5, 0), 16, 0.25, 0.2, 0.25, 0.02);
                player.playSound(effectLocation, cosmetic.sound, 0.7f, 0.8f);
                break;
            case PORTAL:
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 36, 0.35, 0.75, 0.35, 0.1);
                player.playSound(effectLocation, cosmetic.sound, 0.7f, 1.0f);
                break;
            case FANFARE:
                player.swingMainHand();
                player.swingOffHand();
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 30, 0.7, 0.8, 0.7, 0.05);
                player.playSound(effectLocation, cosmetic.sound, 0.8f, 1.0f);
                break;
            case HIGH_FIVE:
                player.swingMainHand();
                player.swingOffHand();
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1.3, 0), 12, 0.3, 0.2, 0.3, 0.02);
                player.playSound(effectLocation, cosmetic.sound, 0.9f, 1.4f);
                break;
            case MEDITATE:
                player.getWorld().spawnParticle(cosmetic.particle,
                        effectLocation.add(0, 1, 0), 24, 0.5, 0.75, 0.5, 0.05);
                player.playSound(effectLocation, cosmetic.sound, 0.8f, 1.0f);
                break;
        }
    }

    private void scheduleEmoteSwings(Player player, int count, boolean alternateHands, long intervalTicks) {
        for (int swing = 0; swing < count; swing++) {
            boolean mainHand = !alternateHands || swing % 2 == 0;
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (!player.isOnline()) return;
                if (mainHand) player.swingMainHand();
                else player.swingOffHand();
            }, swing * intervalTicks);
        }
    }

    public enum BattlePassClaimResult {
        CLAIMED, LOCKED, ALREADY_CLAIMED, NO_REWARD, FAILED
    }

    public int getBattlePassPoints(UUID player) {
        if (playerDatabase != null) {
            try {
                int points = playerDatabase.getBattlePassPoints(player);
                battlePassPoints.put(player, points);
                return points;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("read battle pass progress", exception);
                return battlePassPoints.getOrDefault(player, 0);
            }
        }
        return battlePassPoints.getOrDefault(player, 0);
    }

    public int getBattlePassLevel(UUID player) {
        return BattlePass.getLevel(getBattlePassPoints(player));
    }

    public void addBattlePassPoints(UUID player, int amount) {
        if (amount <= 0) return;
        int previousPoints = getBattlePassPoints(player);
        if (BattlePass.getLevel(previousPoints) >= BattlePass.MAX_LEVEL) return;

        int updatedPoints;
        if (playerDatabase != null) {
            try {
                updatedPoints = playerDatabase.addBattlePassPoints(player, amount);
            } catch (SQLException exception) {
                logDatabaseOperationFailure("update battle pass progress", exception);
                Player onlinePlayer = Bukkit.getPlayer(player);
                if (onlinePlayer != null) onlinePlayer.sendMessage("§cYour battle pass points could not be saved.");
                return;
            }
        } else {
            updatedPoints = (int) Math.min(BattlePass.maximumPoints(), (long) previousPoints + amount);
            battlePassPoints.put(player, updatedPoints);
            if (!saveBattlePassData()) {
                battlePassPoints.put(player, previousPoints);
                Player onlinePlayer = Bukkit.getPlayer(player);
                if (onlinePlayer != null) onlinePlayer.sendMessage("§cYour battle pass points could not be saved.");
                return;
            }
        }
        battlePassPoints.put(player, updatedPoints);
        int previousLevel = BattlePass.getLevel(previousPoints);
        int updatedLevel = BattlePass.getLevel(updatedPoints);
        Player onlinePlayer = Bukkit.getPlayer(player);
        if (onlinePlayer != null && updatedLevel > previousLevel) {
            onlinePlayer.sendMessage("§6§lYOU'VE RANKED UP FROM BATTLE PASS LEVEL §e"
                    + previousLevel + " §6§lTO LEVEL §e" + updatedLevel + "§6§l!");
        }
    }

    public BattlePassClaimResult claimBattlePassReward(UUID player, int level) {
        BattlePass.Reward reward = BattlePass.getReward(level);
        if (reward == null) return BattlePassClaimResult.NO_REWARD;
        if (level > getBattlePassLevel(player)) return BattlePassClaimResult.LOCKED;
        if (hasClaimedBattlePassReward(player, level)) return BattlePassClaimResult.ALREADY_CLAIMED;

        if (playerDatabase != null) {
            try {
                if (!playerDatabase.claimBattlePassReward(player, level, reward)) {
                    if (playerDatabase.hasClaimedBattlePassReward(player, level)) {
                        return BattlePassClaimResult.ALREADY_CLAIMED;
                    }
                    return BattlePassClaimResult.LOCKED;
                }
                claimedBattlePassLevels.computeIfAbsent(player, ignored -> new HashSet<>()).add(level);
                if (reward.type == BattlePass.RewardType.KIT) {
                    ownedKits.computeIfAbsent(player, ignored -> new HashSet<>()).add(reward.id);
                } else if (reward.type == BattlePass.RewardType.COSMETIC) {
                    ownedCosmetics.computeIfAbsent(player, ignored -> new HashSet<>()).add(reward.id);
                }
                coins.put(player, playerDatabase.getStats(player).coins);
                return BattlePassClaimResult.CLAIMED;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("claim battle pass reward", exception);
                return BattlePassClaimResult.FAILED;
            }
        }

        return claimLocalBattlePassReward(player, reward);
    }

    private BattlePassClaimResult claimLocalBattlePassReward(UUID player, BattlePass.Reward reward) {
        String oldCoinsYaml = coinsYaml.saveToString();
        String oldKitsYaml = kitsYaml.saveToString();
        String oldCosmeticsYaml = cosmeticsYaml.saveToString();
        String oldBattlePassYaml = battlePassYaml.saveToString();
        long oldCoins = getCoins(player);
        Set<String> oldKits = new HashSet<>(ownedKits.getOrDefault(player, Collections.emptySet()));
        Set<String> oldCosmetics = new HashSet<>(ownedCosmetics.getOrDefault(player, Collections.emptySet()));
        Set<Integer> oldClaims = new HashSet<>(
                claimedBattlePassLevels.getOrDefault(player, Collections.emptySet()));

        long coinReward = 0;
        switch (reward.type) {
            case COINS:
                coinReward = reward.amount;
                break;
            case KIT:
                if (oldKits.contains(reward.id)) coinReward = 250;
                else {
                    oldKits.add(reward.id);
                    ownedKits.put(player, oldKits);
                    kitsYaml.set("owned." + player, new ArrayList<>(oldKits));
                }
                break;
            case COSMETIC:
                if (oldCosmetics.contains(reward.id)) coinReward = 250;
                else {
                    oldCosmetics.add(reward.id);
                    ownedCosmetics.put(player, oldCosmetics);
                    cosmeticsYaml.set("players." + player + ".owned", new ArrayList<>(oldCosmetics));
                }
                break;
        }

        if (coinReward > 0) {
            long updatedCoins = oldCoins + coinReward;
            coins.put(player, updatedCoins);
            coinsYaml.set("coins." + player, updatedCoins);
        }
        claimedBattlePassLevels.computeIfAbsent(player, ignored -> new HashSet<>()).add(reward.level);
        persistBattlePassPlayer(player);

        try {
            if (coinReward > 0) coinsYaml.save(coinsFile);
            if (reward.type == BattlePass.RewardType.KIT && coinReward == 0) kitsYaml.save(kitsFile);
            if (reward.type == BattlePass.RewardType.COSMETIC && coinReward == 0) cosmeticsYaml.save(cosmeticsFile);
            battlePassYaml.save(battlePassFile);
            return BattlePassClaimResult.CLAIMED;
        } catch (IOException exception) {
            restoreYamlSnapshot(coinsYaml, coinsFile, oldCoinsYaml);
            restoreYamlSnapshot(kitsYaml, kitsFile, oldKitsYaml);
            restoreYamlSnapshot(cosmeticsYaml, cosmeticsFile, oldCosmeticsYaml);
            restoreYamlSnapshot(battlePassYaml, battlePassFile, oldBattlePassYaml);
            if (oldCoins == 0) coins.remove(player);
            else coins.put(player, oldCoins);
            if (oldKits.isEmpty()) ownedKits.remove(player);
            else ownedKits.put(player, oldKits);
            if (oldCosmetics.isEmpty()) ownedCosmetics.remove(player);
            else ownedCosmetics.put(player, oldCosmetics);
            if (oldClaims.isEmpty()) claimedBattlePassLevels.remove(player);
            else claimedBattlePassLevels.put(player, oldClaims);
            getLogger().log(java.util.logging.Level.SEVERE, "Could not save battle pass reward claim.", exception);
            return BattlePassClaimResult.FAILED;
        }
    }

    public boolean hasClaimedBattlePassReward(UUID player, int level) {
        if (playerDatabase != null) {
            try {
                return playerDatabase.hasClaimedBattlePassReward(player, level);
            } catch (SQLException exception) {
                logDatabaseOperationFailure("check battle pass reward claim", exception);
                return claimedBattlePassLevels.getOrDefault(player, Collections.emptySet()).contains(level);
            }
        }
        return claimedBattlePassLevels.getOrDefault(player, Collections.emptySet()).contains(level);
    }

    private void persistBattlePassPlayer(UUID player) {
        battlePassYaml.set("players." + player + ".points", battlePassPoints.getOrDefault(player, 0));
        battlePassYaml.set("players." + player + ".claimed",
                new ArrayList<>(claimedBattlePassLevels.getOrDefault(player, Collections.emptySet())));
    }

    private boolean saveBattlePassData() {
        battlePassYaml.set("players", null);
        Set<UUID> players = new HashSet<>(battlePassPoints.keySet());
        players.addAll(claimedBattlePassLevels.keySet());
        for (UUID player : players) persistBattlePassPlayer(player);
        try {
            battlePassYaml.save(battlePassFile);
            return true;
        } catch (IOException exception) {
            getLogger().log(java.util.logging.Level.SEVERE, "Could not save battle pass progress.", exception);
            return false;
        }
    }

    private void restoreYamlSnapshot(YamlConfiguration yaml, File file, String snapshot) {
        try {
            yaml.loadFromString(snapshot);
            yaml.save(file);
        } catch (org.bukkit.configuration.InvalidConfigurationException | IOException exception) {
            getLogger().log(java.util.logging.Level.SEVERE,
                    "Could not restore a YAML file after a battle pass save failure.", exception);
        }
    }

    public synchronized boolean startNextSeason() {
        if (lobbies.values().stream().anyMatch(Lobby::isActiveGame)) return false;
        if (playerDatabase != null) {
            try {
                playerDatabase.resetNextSeason();
            } catch (SQLException exception) {
                logDatabaseOperationFailure("reset season data", exception);
                return false;
            }
        }

        eloYaml.set("elo", null);
        eloYaml.set("elo-range-version", 1);
        coinsYaml.set("coins", null);
        kitsYaml.set("owned", null);
        cosmeticsYaml.set("players", null);
        battlePassYaml.set("players", null);
        boolean saved = saveSeasonFile(eloYaml, eloFile)
                & saveSeasonFile(coinsYaml, coinsFile)
                & saveSeasonFile(kitsYaml, kitsFile)
                & saveSeasonFile(cosmeticsYaml, cosmeticsFile)
                & saveSeasonFile(battlePassYaml, battlePassFile);

        elo.clear();
        coins.clear();
        ownedKits.clear();
        ownedCosmetics.clear();
        equippedCosmetics.clear();
        battlePassPoints.clear();
        claimedBattlePassLevels.clear();
        pendingKits.clear();
        return saved;
    }

    private boolean saveSeasonFile(YamlConfiguration yaml, File file) {
        try {
            yaml.save(file);
            return true;
        } catch (IOException exception) {
            getLogger().log(java.util.logging.Level.SEVERE,
                    "Could not save season reset data to " + file.getName() + ".", exception);
            return false;
        }
    }

    public void sendVictoryCosmetic(Player player) {
        String cosmeticId = getEquippedCosmetic(player.getUniqueId(), CosmeticCatalog.Category.VICTORY_TITLE);
        CosmeticCatalog.Cosmetic cosmetic = CosmeticCatalog.get(cosmeticId);
        String title = cosmetic == null || cosmetic.title == null ? "§a§lYOU WON" : cosmetic.title;
        player.sendTitle(title, "", 0, 100, 10);
    }

    private void addCustomRecipes() {
        // golden apple recipe: 8 gold ingots around apple
        NamespacedKey gaKey = new NamespacedKey(this, "custom_golden_apple");
        ShapedRecipe ga = new ShapedRecipe(gaKey, new ItemStack(Material.GOLDEN_APPLE));
        ga.shape("GGG", "GAG", "GGG");
        ga.setIngredient('G', Material.GOLD_INGOT);
        ga.setIngredient('A', Material.APPLE);
        getServer().addRecipe(ga);

        // auto-smelter pickaxe: iron pickaxe with coal in top corners
        NamespacedKey apKey = new NamespacedKey(this, "autosmelter_pickaxe");
        ItemStack auto = new ItemStack(Material.IRON_PICKAXE);
        ShapedRecipe ap = new ShapedRecipe(apKey, auto);
        ap.shape("CIC", " I ", " I ");
        ap.setIngredient('C', Material.COAL);
        ap.setIngredient('I', Material.IRON_INGOT);
        getServer().addRecipe(ap);
    }

    // Coin management
    private void loadCoins() {
        if (coinsYaml != null && coinsYaml.contains("coins")) {
            for (String key : coinsYaml.getConfigurationSection("coins").getKeys(false)) {
                try {
                    UUID id = UUID.fromString(key);
                    long val = coinsYaml.getLong("coins." + key, 0);
                    coins.put(id, val);
                } catch (IllegalArgumentException ignore) {
                }
            }
        }
    }

    public long getCoins(UUID player) {
        if (playerDatabase != null) {
            try {
                long balance = playerDatabase.getStats(player).coins;
                coins.put(player, balance);
                return balance;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("read coins", exception);
            }
        }
        return coins.computeIfAbsent(player, u -> {
            long val = 0;
            if (coinsYaml != null) val = coinsYaml.getLong("coins." + u.toString(), 0);
            else val = getConfig().getLong("coins." + u.toString(), 0);
            return val;
        });
    }

    public void addCoins(UUID player, long amount) {
        if (playerDatabase != null) {
            try {
                coins.put(player, playerDatabase.addCoins(player, amount));
            } catch (SQLException exception) {
                logDatabaseOperationFailure("add coins", exception);
            }
            return;
        }
        long current = getCoins(player);
        long updated = current + amount;
        coins.put(player, updated);
        if (coinsYaml != null) {
            coinsYaml.set("coins." + player.toString(), updated);
            try {
                coinsYaml.save(coinsFile);
            } catch (IOException exception) {
                getLogger().log(java.util.logging.Level.SEVERE, "Could not save player coin balance.", exception);
            }
        }
    }

    private boolean addQuestCoins(UUID player, long amount) {
        long current = getCoins(player);
        long updated = current + amount;
        if (coinsYaml == null) {
            coins.put(player, updated);
            return true;
        }

        coinsYaml.set("coins." + player, updated);
        try {
            coinsYaml.save(coinsFile);
            coins.put(player, updated);
            return true;
        } catch (IOException exception) {
            coinsYaml.set("coins." + player, current);
            getLogger().log(java.util.logging.Level.SEVERE, "Could not save quest coin reward.", exception);
            return false;
        }
    }

    public QuestManager.Progress getQuestProgress(UUID player, QuestManager.Quest quest) throws SQLException {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (playerDatabase != null) {
            return playerDatabase.getQuestProgress(player, quest.getId(), quest.isDaily(), today);
        }

        String path = "players." + player + "." + quest.getId();
        if (quest.isDaily() && !today.toString().equals(questsYaml.getString(path + ".date"))) {
            return new QuestManager.Progress(0, false, false, 0);
        }
        int progress = questsYaml.getInt(path + ".progress", 0);
        return new QuestManager.Progress(progress, questsYaml.getBoolean(path + ".completed"), false, 0);
    }

    public void progressQuest(UUID player, QuestManager.Quest quest, int increment) {
        if (increment <= 0) return;

        QuestManager.Progress updated;
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (playerDatabase != null) {
            try {
                updated = playerDatabase.advanceQuest(player, quest.getId(), today, quest.isDaily(),
                        increment, quest.getGoal(), quest.getReward());
            } catch (SQLException exception) {
                logDatabaseOperationFailure("update quest progress", exception);
                Player onlinePlayer = Bukkit.getPlayer(player);
                if (onlinePlayer != null) onlinePlayer.sendMessage("§cYour quest progress could not be saved.");
                return;
            }
            if (updated.isNewlyCompleted()) coins.put(player, updated.getCoinBalance());
        } else {
            String path = "players." + player + "." + quest.getId();
            String previousDate = questsYaml.getString(path + ".date");
            int previousProgress = questsYaml.getInt(path + ".progress", 0);
            boolean previousCompleted = questsYaml.getBoolean(path + ".completed", false);
            boolean isCurrentDay = today.toString().equals(previousDate);
            int currentProgress = quest.isDaily() && !isCurrentDay ? 0 : previousProgress;
            boolean currentCompleted = quest.isDaily() && !isCurrentDay ? false : previousCompleted;
            if (currentCompleted) return;

            int progress = Math.min(quest.getGoal(), currentProgress + increment);
            boolean completed = progress >= quest.getGoal();
            if (quest.isDaily()) questsYaml.set(path + ".date", today.toString());
            questsYaml.set(path + ".progress", progress);
            questsYaml.set(path + ".completed", completed);
            try {
                questsYaml.save(questsFile);
            } catch (IOException exception) {
                restoreQuestProgress(path, previousDate, previousProgress, previousCompleted);
                getLogger().log(java.util.logging.Level.SEVERE, "Could not save quest progress.", exception);
                Player onlinePlayer = Bukkit.getPlayer(player);
                if (onlinePlayer != null) onlinePlayer.sendMessage("§cYour quest progress could not be saved.");
                return;
            }

            if (completed && !addQuestCoins(player, quest.getReward())) {
                restoreQuestProgress(path, previousDate, previousProgress, previousCompleted);
                Player onlinePlayer = Bukkit.getPlayer(player);
                if (onlinePlayer != null) onlinePlayer.sendMessage("§cYour quest reward could not be saved.");
                return;
            }
            updated = new QuestManager.Progress(progress, completed, completed, 0);
        }

        if (updated.isNewlyCompleted()) {
            Player onlinePlayer = Bukkit.getPlayer(player);
            if (onlinePlayer != null) {
                onlinePlayer.sendMessage("§aQuest completed: §f" + quest.getDescription()
                        + " §7(+" + quest.getReward() + " coins)");
            }
        }
    }

    private void restoreQuestProgress(String path, String date, int progress, boolean completed) {
        if (date == null) {
            questsYaml.set(path, null);
        } else {
            questsYaml.set(path + ".date", date);
            questsYaml.set(path + ".progress", progress);
            questsYaml.set(path + ".completed", completed);
        }
        try {
            questsYaml.save(questsFile);
        } catch (IOException exception) {
            getLogger().log(java.util.logging.Level.SEVERE, "Could not roll back quest progress.", exception);
        }
    }

    public void progressQuest(UUID player, String questId, int increment) {
        QuestManager.Quest quest = QuestManager.getQuest(questId);
        if (quest == null) throw new IllegalArgumentException("Unknown quest: " + questId);
        progressQuest(player, quest, increment);
    }

    public boolean removeCoins(UUID player, long amount) {
        if (playerDatabase != null) {
            try {
                boolean removed = playerDatabase.removeCoins(player, amount);
                if (removed) coins.put(player, playerDatabase.getStats(player).coins);
                return removed;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("remove coins", exception);
                return false;
            }
        }
        long current = getCoins(player);
        if (current < amount) return false;
        long updated = current - amount;
        coins.put(player, updated);
        if (coinsYaml != null) {
            coinsYaml.set("coins." + player.toString(), updated);
            try { coinsYaml.save(coinsFile); } catch (IOException ignored) {}
        }
        return true;
    }

    private void setupDataFiles() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        eloFile = new File(getDataFolder(), "elo.yml");
        coinsFile = new File(getDataFolder(), "coins.yml");
        kitsFile = new File(getDataFolder(), "kits.yml");
        questsFile = new File(getDataFolder(), "quests.yml");
        cosmeticsFile = new File(getDataFolder(), "cosmetics.yml");
        battlePassFile = new File(getDataFolder(), "battlepass.yml");
        try {
            if (!eloFile.exists()) eloFile.createNewFile();
            if (!coinsFile.exists()) coinsFile.createNewFile();
            if (!kitsFile.exists()) kitsFile.createNewFile();
            if (!questsFile.exists()) questsFile.createNewFile();
            if (!cosmeticsFile.exists()) cosmeticsFile.createNewFile();
            if (!battlePassFile.exists()) battlePassFile.createNewFile();
        } catch (IOException ignored) {}
        eloYaml = YamlConfiguration.loadConfiguration(eloFile);
        migrateLegacyEloFile();
        coinsYaml = YamlConfiguration.loadConfiguration(coinsFile);
        kitsYaml = YamlConfiguration.loadConfiguration(kitsFile);
        questsYaml = YamlConfiguration.loadConfiguration(questsFile);
        cosmeticsYaml = YamlConfiguration.loadConfiguration(cosmeticsFile);
        battlePassYaml = YamlConfiguration.loadConfiguration(battlePassFile);
    }

    private void loadBattlePassData() {
        battlePassPoints.clear();
        claimedBattlePassLevels.clear();
        if (battlePassYaml == null || !battlePassYaml.isConfigurationSection("players")) return;
        for (String key : battlePassYaml.getConfigurationSection("players").getKeys(false)) {
            try {
                UUID player = UUID.fromString(key);
                int points = Math.max(0, Math.min(BattlePass.maximumPoints(),
                        battlePassYaml.getInt("players." + key + ".points", 0)));
                if (points > 0) battlePassPoints.put(player, points);
                Set<Integer> claimed = new HashSet<>();
                for (int level : battlePassYaml.getIntegerList("players." + key + ".claimed")) {
                    if (BattlePass.getReward(level) != null) claimed.add(level);
                }
                if (!claimed.isEmpty()) claimedBattlePassLevels.put(player, claimed);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void migrateLegacyEloFile() {
        if (eloYaml.getInt("elo-range-version", 0) >= 1) return;

        Map<String, Object> previousRatings = new HashMap<>();
        if (eloYaml.isConfigurationSection("elo")) {
            for (String key : eloYaml.getConfigurationSection("elo").getKeys(false)) {
                String path = "elo." + key;
                previousRatings.put(path, eloYaml.get(path));
                eloYaml.set(path, EloRank.rescaleLegacy(eloYaml.getInt(path, EloRank.DEFAULT_RATING)));
            }
        }
        Object previousVersion = eloYaml.get("elo-range-version");
        eloYaml.set("elo-range-version", 1);
        try {
            eloYaml.save(eloFile);
        } catch (IOException exception) {
            for (Map.Entry<String, Object> entry : previousRatings.entrySet()) {
                eloYaml.set(entry.getKey(), entry.getValue());
            }
            eloYaml.set("elo-range-version", previousVersion);
            getLogger().log(java.util.logging.Level.SEVERE,
                    "Could not migrate saved ELO ratings to the 500-4,000 range.", exception);
        }
    }

    private void loadKits() {
        ownedKits.clear();
        KitData.clearCustomKits();
        if (kitsYaml == null) return;

        if (kitsYaml.contains("owned")) {
            for (String key : kitsYaml.getConfigurationSection("owned").getKeys(false)) {
                try {
                    UUID playerId = UUID.fromString(key);
                    ownedKits.put(playerId,
                            new HashSet<>(kitsYaml.getStringList("owned." + key)));
                } catch (IllegalArgumentException ignored) {}
            }
        }

        for (KitData.Kit kit : KitData.KITS) {
            if (kitsYaml.contains("prices." + kit.name)) {
                kit.price = kitsYaml.getInt("prices." + kit.name, kit.price);
            }
        }

        if (kitsYaml.contains("custom-kits")) {
            for (String name : kitsYaml.getConfigurationSection("custom-kits").getKeys(false)) {
                String path = "custom-kits." + name;
                Material icon = Material.matchMaterial(kitsYaml.getString(path + ".icon", "CHEST"));
                List<?> storedItems = kitsYaml.getList(path + ".items", new ArrayList<>());
                List<ItemStack> items = new ArrayList<>();
                for (Object storedItem : storedItems) {
                    if (storedItem instanceof ItemStack) items.add(((ItemStack) storedItem).clone());
                }
                if (icon == null || items.isEmpty()) continue;
                KitData.addCustomKit(new KitData.Kit(name,
                        kitsYaml.getInt(path + ".price", 0), icon, items.toArray(new ItemStack[0])));
            }
        }
    }

    public boolean createCustomKit(String name, int price, ItemStack[] items, Material icon) {
        if (price < 0 || items == null || items.length == 0 || icon == null) return false;
        KitData.Kit kit = new KitData.Kit(name, price, icon, items);
        if (!KitData.addCustomKit(kit)) return false;
        saveKitDefinitions();
        saveKitDefinitionToDatabase(kit);
        return true;
    }

    public boolean setKitPrice(String name, int price) {
        if (price < 0) return false;
        KitData.Kit kit = KitData.getKit(name);
        if (kit == null) return false;
        kit.price = price;
        saveKitDefinitions();
        saveKitDefinitionToDatabase(kit);
        return true;
    }

    private void saveKitDefinitions() {
        if (kitsYaml == null) return;
        kitsYaml.set("prices", null);
        for (KitData.Kit kit : KitData.KITS) {
            kitsYaml.set("prices." + kit.name, kit.price);
        }
        kitsYaml.set("custom-kits", null);
        for (KitData.Kit kit : KitData.getCustomKits()) {
            String path = "custom-kits." + kit.name;
            kitsYaml.set(path + ".price", kit.price);
            kitsYaml.set(path + ".icon", kit.icon.name());
            kitsYaml.set(path + ".items", java.util.Arrays.asList(kit.items));
        }
        try { kitsYaml.save(kitsFile); } catch (IOException ignored) {}
    }

    public boolean ownsKit(UUID player, String kitName) {
        if (playerDatabase != null) {
            try {
                return playerDatabase.ownsKit(player, kitName);
            } catch (SQLException exception) {
                logDatabaseOperationFailure("check kit ownership", exception);
                return false;
            }
        }
        Set<String> kits = ownedKits.get(player);
        return kits != null && kits.contains(kitName);
    }

    public boolean purchaseKit(UUID player, String kitName, long price) {
        if (playerDatabase != null) {
            try {
                boolean purchased = playerDatabase.purchaseKit(player, kitName, price);
                if (purchased) {
                    ownedKits.computeIfAbsent(player, id -> new HashSet<>()).add(kitName);
                    coins.put(player, playerDatabase.getStats(player).coins);
                }
                return purchased;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("purchase kit", exception);
                return false;
            }
        }
        if (ownsKit(player, kitName)) return false;
        if (!removeCoins(player, price)) return false;
        ownedKits.computeIfAbsent(player, id -> new HashSet<>()).add(kitName);
        saveOwnedKits();
        return true;
    }

    public void loadKitForNextGame(UUID player, String kitName) {
        pendingKits.put(player, kitName);
    }

    public void clearPendingKit(UUID player) {
        pendingKits.remove(player);
    }

    public void grantPendingKit(Player player) {
        String kitName = pendingKits.remove(player.getUniqueId());
        if (kitName == null) return;
        for (KitData.Kit kit : KitData.KITS) {
            if (kit.name.equals(kitName) && ownsKit(player.getUniqueId(), kitName)) {
                kit.grantToPlayer(player);
                return;
            }
        }
    }

    private void saveOwnedKits() {
        if (kitsYaml == null) return;
        kitsYaml.set("owned", null);
        for (Map.Entry<UUID, Set<String>> entry : ownedKits.entrySet()) {
            kitsYaml.set("owned." + entry.getKey(), new ArrayList<>(entry.getValue()));
        }
        try { kitsYaml.save(kitsFile); } catch (IOException ignored) {}
    }

    public void sendCoinLeaderboard(org.bukkit.command.CommandSender sender) {
        if (playerDatabase != null) {
            try {
                sender.sendMessage("§6§l---- Coin Leaderboard ----");
                int rank = 1;
                for (PlayerDataDatabase.PlayerStats stats : playerDatabase.getLeaderboard("coins", 10)) {
                    String name = Bukkit.getOfflinePlayer(stats.playerId).getName();
                    sender.sendMessage("§e" + rank++ + ". §f"
                            + (name == null ? "Unknown" : name) + " §7- §6" + stats.coins + " coins");
                }
                return;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("load coin leaderboard", exception);
            }
        }
        List<Map.Entry<UUID,Long>> list = new ArrayList<>(coins.entrySet());
        list.sort((a,b) -> b.getValue().compareTo(a.getValue()));
        sender.sendMessage("§6§l---- Coin Leaderboard ----");
        int rank=1;
        for (Map.Entry<UUID,Long> e : list) {
            if (rank>10) break;
            String name = Bukkit.getOfflinePlayer(e.getKey()).getName();
            sender.sendMessage("§e" + rank + ". §f" + name + " §7- §6" + e.getValue() + " coins");
            rank++;
        }
    }

    public String getCoinLeaderboardEntry(int rank) {
        if (rank < 1 || rank > 10) return "";
        if (playerDatabase != null) {
            try {
                List<PlayerDataDatabase.PlayerStats> entries = playerDatabase.getLeaderboard("coins", 10);
                if (rank > entries.size()) return "";
                PlayerDataDatabase.PlayerStats stats = entries.get(rank - 1);
                String name = Bukkit.getOfflinePlayer(stats.playerId).getName();
                return (name == null ? "Unknown" : name) + " - " + stats.coins + " coins";
            } catch (SQLException exception) {
                logDatabaseOperationFailure("load coin leaderboard entry", exception);
            }
        }
        List<Map.Entry<UUID,Long>> list = new ArrayList<>(coins.entrySet());
        list.sort((a,b) -> b.getValue().compareTo(a.getValue()));
        if (rank > list.size()) return "";
        Map.Entry<UUID,Long> entry = list.get(rank - 1);
        String name = Bukkit.getOfflinePlayer(entry.getKey()).getName();
        return (name == null ? "Unknown" : name) + " - " + entry.getValue() + " coins";
    }

    private void logDatabaseOperationFailure(String operation, SQLException exception) {
        getLogger().log(java.util.logging.Level.SEVERE,
                "Database failed to " + operation + ". Check connectivity; cached values may be stale.", exception);
    }
}
