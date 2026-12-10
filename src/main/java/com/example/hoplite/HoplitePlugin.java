package com.example.hoplite;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.List;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashSet;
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
    private final Queue<UUID> waitingQueue = new LinkedList<>();
    private final Queue<UUID> waitingQueueDuos = new LinkedList<>();
    private final Map<UUID,Integer> elo = new HashMap<>();
    private final Map<UUID,Long> coins = new HashMap<>();
    private final Set<UUID> teamChatEnabled = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Set<UUID>> parties = new HashMap<>();
    private final Map<UUID, UUID> partyOwnerByMember = new HashMap<>();
    private final Map<UUID, UUID> partyInvitations = new HashMap<>();
    private final Map<UUID, Set<String>> ownedKits = new HashMap<>();
    private final Map<UUID, String> pendingKits = new HashMap<>();
    private File eloFile;
    private File coinsFile;
    private File kitsFile;
    private File questsFile;
    private YamlConfiguration eloYaml;
    private YamlConfiguration coinsYaml;
    private YamlConfiguration kitsYaml;
    private YamlConfiguration questsYaml;
    private PlayerDataDatabase playerDatabase;

    @Override
    public void onEnable() {
        getLogger().info("HoplitePlugin enabling...");

        saveDefaultConfig();
        setupDataFiles();
        loadElo();
        loadCoins();
        loadKits();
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
        loadElo();
        loadCoins();
        loadKits();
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
            playerDatabase.importLegacyData(new HashMap<>(coins), new HashMap<>(elo),
                    copyOwnedKits());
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
                    int val = eloYaml.getInt("elo." + key, 1000);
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
            int val = 1000;
            if (eloYaml != null) val = eloYaml.getInt("elo." + u.toString(), 1000);
            else val = getConfig().getInt("elo." + u.toString(), 1000);
            return val;
        });
    }

    public void changeElo(UUID player, int delta) {
        if (playerDatabase != null) {
            try {
                elo.put(player, playerDatabase.changeElo(player, delta));
                return;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("update ELO", exception);
                return;
            }
        }
        int current = getElo(player);
        int updated = current + delta;
        elo.put(player, updated);
        if (eloYaml != null) {
            eloYaml.set("elo." + player.toString(), updated);
            try { eloYaml.save(eloFile); } catch (IOException ignored) {}
        }
    }

    public void adjustEloAfterMatch(Set<UUID> participants, UUID winner) {
        // simple system: winner +25, losers -5
        for (UUID p : participants) {
            if (p.equals(winner)) {
                changeElo(p, 25);
            } else {
                changeElo(p, -5);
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
                    sender.sendMessage("§e" + rank++ + ". §f"
                            + (name == null ? "Unknown" : name) + " §7- §a" + stats.elo);
                }
                return;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("load ELO leaderboard", exception);
            }
        }
        List<Map.Entry<UUID,Integer>> list = new ArrayList<>(elo.entrySet());
        list.sort((a,b) -> b.getValue().compareTo(a.getValue()));
        sender.sendMessage("§6§l---- ELO Leaderboard ----");
        int rank=1;
        for (Map.Entry<UUID,Integer> e : list) {
            if (rank>10) break;
            String name = Bukkit.getOfflinePlayer(e.getKey()).getName();
            sender.sendMessage("§e" + rank + ". §f" + name + " §7- §a" + e.getValue());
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
                return (name == null ? "Unknown" : name) + " - " + stats.elo;
            } catch (SQLException exception) {
                logDatabaseOperationFailure("load ELO leaderboard entry", exception);
            }
        }
        List<Map.Entry<UUID,Integer>> list = new ArrayList<>(elo.entrySet());
        list.sort((a,b) -> b.getValue().compareTo(a.getValue()));
        if (rank > list.size()) return "";
        Map.Entry<UUID,Integer> entry = list.get(rank - 1);
        String name = Bukkit.getOfflinePlayer(entry.getKey()).getName();
        return (name == null ? "Unknown" : name) + " - " + entry.getValue();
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
        try {
            if (!eloFile.exists()) eloFile.createNewFile();
            if (!coinsFile.exists()) coinsFile.createNewFile();
            if (!kitsFile.exists()) kitsFile.createNewFile();
            if (!questsFile.exists()) questsFile.createNewFile();
        } catch (IOException ignored) {}
        eloYaml = YamlConfiguration.loadConfiguration(eloFile);
        coinsYaml = YamlConfiguration.loadConfiguration(coinsFile);
        kitsYaml = YamlConfiguration.loadConfiguration(kitsFile);
        questsYaml = YamlConfiguration.loadConfiguration(questsFile);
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
