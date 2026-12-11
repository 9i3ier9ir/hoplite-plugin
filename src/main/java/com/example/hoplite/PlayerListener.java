package com.example.hoplite;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.block.Block;
import org.bukkit.Material;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;


public class PlayerListener implements Listener {
    private final HoplitePlugin plugin;
    private final Map<UUID, Location> pendingMatchRespawns = new HashMap<>();

    public PlayerListener(HoplitePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        // ensure player has an ELO entry
        plugin.getElo(p.getUniqueId());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        UUID playerId = p.getUniqueId();
        boolean wasQueued = plugin.getWaitingQueue().contains(playerId)
                || plugin.getWaitingQueueDuos().contains(playerId);
        boolean wasInLobby = false;
        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.hasPlayer(playerId) || lobby.isParticipant(playerId)) {
                wasInLobby = true;
                break;
            }
        }
        if (wasQueued || wasInLobby) plugin.teleportToPlayerSpawn(p);

        pendingMatchRespawns.remove(p.getUniqueId());
        plugin.disableTeamChat(p.getUniqueId());
        plugin.clearPendingKit(p.getUniqueId());
        for (Lobby l : plugin.getLobbies()) l.cancelBalloonDrop(p.getUniqueId());
        // Remove from any lobby
        for (Lobby l : plugin.getLobbies()) {
            if (l.hasPlayer(playerId) || l.isParticipant(playerId)) l.removePlayer(p);
        }
        // also remove from waiting queue if present
        plugin.getWaitingQueue().remove(p.getUniqueId());
        plugin.getWaitingQueueDuos().remove(p.getUniqueId());
    }

    @EventHandler
    public void onPlayerToggleSneak(PlayerToggleSneakEvent e) {
        if (!e.isSneaking()) return;
        Player player = e.getPlayer();
        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.departFromBalloon(player)) return;
        }
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent e) {
        if (e.getTo() == null) return;
        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.clearSlowFallingOnLanding(e.getPlayer(), e.getTo())) return;
        }
    }

    @EventHandler
    public void onFallDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player) || e.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        Player player = (Player) e.getEntity();
        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.isProtectedFromFall(player.getUniqueId())) {
                e.setCancelled(true);
                player.setFallDistance(0);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        String[] commandParts = e.getMessage().trim().split("\\s+", 2);
        String rootCommand = commandParts[0].startsWith("/")
                ? commandParts[0].substring(1)
                : commandParts[0];
        rootCommand = rootCommand.toLowerCase(java.util.Locale.ROOT);

        String state = null;
        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.isActiveGame() && (lobby.hasPlayer(p.getUniqueId())
                    || lobby.isParticipant(p.getUniqueId()))) {
                state = "game";
                break;
            }
            if (!lobby.isActiveGame() && lobby.hasPlayer(p.getUniqueId())) {
                state = "lobby";
            }
        }
        if (state == null && (plugin.getWaitingQueue().contains(p.getUniqueId())
                || plugin.getWaitingQueueDuos().contains(p.getUniqueId()))) {
            state = "queue";
        }

        boolean battlePassAlias = rootCommand.equals("battlepass") || rootCommand.equals("bp");
        boolean battlePassAllowed = state != null && battlePassAlias
                && plugin.isCommandAllowed(state, "battleroyale");
        if (state != null && !rootCommand.equals("leaveq")
                && !plugin.isCommandAllowed(state, rootCommand)
                && !battlePassAllowed && !p.isOp()) {
            e.setCancelled(true);
            p.sendMessage("§cThat command is not allowed while you are in " + state + ".");
        }
    }

    @EventHandler
    public void onPlayerChat(AsyncPlayerChatEvent e) {
        Player sender = e.getPlayer();
        UUID senderId = sender.getUniqueId();
        Lobby senderLobby = null;
        boolean inActiveMatch = false;
        boolean inWaitingLobby = false;
        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.isActiveGame() && (lobby.isParticipant(senderId) || lobby.hasPlayer(senderId))) {
                senderLobby = lobby;
                inActiveMatch = true;
                break;
            }
            if (!lobby.isActiveGame() && lobby.hasPlayer(senderId)) {
                senderLobby = lobby;
                inWaitingLobby = true;
                break;
            }
        }

        if (inActiveMatch) {
            Lobby match = senderLobby;
            e.getRecipients().removeIf(recipient ->
                    !match.isParticipant(recipient.getUniqueId())
                            && !match.hasPlayer(recipient.getUniqueId()));
        } else if (inWaitingLobby) {
            Lobby waitingLobby = senderLobby;
            e.getRecipients().removeIf(recipient ->
                    !waitingLobby.hasPlayer(recipient.getUniqueId()));
        } else if (plugin.getWaitingQueue().contains(senderId)) {
            e.getRecipients().removeIf(recipient ->
                    !plugin.getWaitingQueue().contains(recipient.getUniqueId()));
        } else if (plugin.getWaitingQueueDuos().contains(senderId)) {
            e.getRecipients().removeIf(recipient ->
                    !plugin.getWaitingQueueDuos().contains(recipient.getUniqueId()));
        } else {
            e.getRecipients().removeIf(recipient -> isInQueueOrLobby(recipient.getUniqueId()));
        }

        if (!plugin.isTeamChatEnabled(senderId)) return;
        if (inActiveMatch && "duos".equalsIgnoreCase(senderLobby.getMode())) {
            UUID teammate = senderLobby.getTeammate(senderId);
            e.getRecipients().removeIf(recipient ->
                    !recipient.getUniqueId().equals(senderId)
                            && (teammate == null || !recipient.getUniqueId().equals(teammate)));
            return;
        }
        plugin.disableTeamChat(senderId);
    }

    private boolean isInQueueOrLobby(UUID playerId) {
        if (plugin.getWaitingQueue().contains(playerId)
                || plugin.getWaitingQueueDuos().contains(playerId)) return true;
        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.isParticipant(playerId) || lobby.hasPlayer(playerId)) return true;
        }
        return false;
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        for (Lobby lobby : plugin.getLobbies()) {
            if (!lobby.hasPlayer(p.getUniqueId())) continue;
            if (lobby.isActiveGame()) {
                Player killer = p.getKiller();
                if (killer != null && !killer.getUniqueId().equals(p.getUniqueId())
                        && lobby.hasPlayer(killer.getUniqueId())) {
                    lobby.recordKill(killer.getUniqueId());
                    plugin.playKillCosmetic(killer.getUniqueId(), p.getLocation());
                    if (killer.getInventory().getItemInMainHand().getType().name().equals("MACE")) {
                        plugin.playMaceSmashCosmetic(killer.getUniqueId(), p.getLocation());
                    }
                }
                Location spawn = plugin.getPlayerSpawn();
                if (spawn != null) pendingMatchRespawns.put(p.getUniqueId(), spawn.clone());
                lobby.playerDied(p.getUniqueId());
            } else {
                lobby.keepPlayerInQueue(p);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMacePickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player)) return;
        Player player = (Player) e.getEntity();
        if (!"MACE".equals(e.getItem().getItemStack().getType().name())) return;

        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.isActiveGame() && !lobby.isPartyMatch() && lobby.hasPlayer(player.getUniqueId())
                    && lobby.getGameWorld().equals(player.getWorld().getName())) {
                plugin.progressQuest(player.getUniqueId(), "get_mace", 1);
                plugin.progressQuest(player.getUniqueId(), "get_mace_3", 1);
                lobby.announceMacePickup(player.getName());
                return;
            }
        }
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Location pendingSpawn = pendingMatchRespawns.remove(p.getUniqueId());
        if (pendingSpawn != null) {
            e.setRespawnLocation(pendingSpawn);
            p.setFallDistance(0);
            return;
        }

        Lobby activeLobby = null;
        for (Lobby lobby : plugin.getLobbies()) {
            if (lobby.isParticipant(p.getUniqueId()) && lobby.isActiveGame()) {
                activeLobby = lobby;
                plugin.getWaitingQueue().remove(p.getUniqueId());
                plugin.getWaitingQueueDuos().remove(p.getUniqueId());
                break;
            }
            if (!lobby.isActiveGame() && lobby.hasPlayer(p.getUniqueId())) {
                Location center = plugin.getLobbyCenter(lobby.getId());
                if (center != null) e.setRespawnLocation(center);
                p.setFallDistance(0);
                return;
            }
        }
        if (activeLobby != null) {
            Location spawn = plugin.getPlayerSpawn();
            if (spawn != null) e.setRespawnLocation(spawn);
            p.setFallDistance(0);
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player) || !(e.getEntity() instanceof Player)) return;
        Player attacker = (Player) e.getDamager();
        Player victim = (Player) e.getEntity();
        for (Lobby l : plugin.getLobbies()) {
            if (l.hasPlayer(attacker.getUniqueId()) && l.hasPlayer(victim.getUniqueId())) {
                if (l.isGracePeriod()) {
                    e.setCancelled(true);
                    attacker.sendMessage("§eGrace period is active. No PvP until it ends.");
                    return;
                }
                if ("duos".equalsIgnoreCase(l.getMode())) {
                    java.util.UUID mate = l.getTeammate(attacker.getUniqueId());
                    if (mate != null && mate.equals(victim.getUniqueId())) {
                        e.setCancelled(true);
                        attacker.sendMessage("§cYou cannot hurt your teammate.");
                        return;
                    }
                }
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        String title = e.getView().getTitle();
        if (title.equals("§d§lCosmetics")) {
            e.setCancelled(true);
            int slot = e.getRawSlot();
            if (slot < 10 || slot >= 10 + CosmeticCatalog.getCosmetics().size()) return;

            Player player = (Player) e.getWhoClicked();
            boolean inActiveMatch = plugin.getLobbies().stream().anyMatch(lobby ->
                    lobby.isActiveGame() && (lobby.hasPlayer(player.getUniqueId())
                            || lobby.isParticipant(player.getUniqueId())));
            if (inActiveMatch) {
                player.closeInventory();
                player.sendMessage("§cYou cannot use cosmetics during a game.");
                return;
            }
            CosmeticCatalog.Cosmetic cosmetic = CosmeticCatalog.getCosmetics().get(slot - 10);
            if (plugin.getOwnedCosmetics(player.getUniqueId()).contains(cosmetic.id)) {
                if (cosmetic.category == CosmeticCatalog.Category.EMOTE) {
                    plugin.playCosmeticEmote(player, cosmetic);
                    player.sendMessage("§dYou performed " + cosmetic.name + ".");
                    player.closeInventory();
                    return;
                }
                if (cosmetic.id.equals(plugin.getEquippedCosmetic(player.getUniqueId(), cosmetic.category))) {
                    player.sendMessage("§eThat cosmetic is already equipped.");
                } else if (plugin.equipCosmetic(player.getUniqueId(), cosmetic)) {
                    player.sendMessage("§aEquipped " + cosmetic.name + ".");
                    player.closeInventory();
                } else {
                    player.sendMessage("§cCould not equip that cosmetic. Please try again.");
                }
                return;
            }

            HoplitePlugin.CosmeticPurchaseResult result =
                    plugin.purchaseCosmetic(player.getUniqueId(), cosmetic);
            switch (result) {
                case PURCHASED:
                    if (cosmetic.category == CosmeticCatalog.Category.EMOTE) {
                        plugin.playCosmeticEmote(player, cosmetic);
                        player.sendMessage("§aPurchased and performed " + cosmetic.name + "!");
                    } else if (plugin.equipCosmetic(player.getUniqueId(), cosmetic)) {
                        player.sendMessage("§aPurchased and equipped " + cosmetic.name + "!");
                    } else {
                        player.sendMessage("§aPurchased " + cosmetic.name
                                + ", but it could not be equipped. Use /cosmetics to try again.");
                    }
                    player.closeInventory();
                    break;
                case OWNED:
                    player.sendMessage("§eYou already own that cosmetic.");
                    break;
                case NOT_ENOUGH_COINS:
                    player.sendMessage("§cYou don't have enough coins. Need: " + cosmetic.price);
                    break;
                case FAILED:
                    player.sendMessage("§cThe purchase could not be completed. Please try again.");
                    break;
            }
        } else if (title.equals("§6§lBattle Pass")) {
            e.setCancelled(true);
            int slot = e.getRawSlot();
            if (slot < 0 || slot >= BattlePass.MAX_LEVEL) return;

            Player player = (Player) e.getWhoClicked();
            int level = slot + 1;
            BattlePass.Reward reward = BattlePass.getReward(level);
            if (reward == null) {
                player.sendMessage("§7There is no reward at level " + level + ".");
                return;
            }
            HoplitePlugin.BattlePassClaimResult result =
                    plugin.claimBattlePassReward(player.getUniqueId(), level);
            switch (result) {
                case CLAIMED:
                    player.sendMessage("§aClaimed your level " + level + " reward: §f"
                            + reward.getDescription() + "§a!");
                    player.closeInventory();
                    break;
                case LOCKED:
                    player.sendMessage("§cReach level " + level + " before claiming this reward.");
                    break;
                case ALREADY_CLAIMED:
                    player.sendMessage("§eYou have already claimed this reward.");
                    break;
                case NO_REWARD:
                    player.sendMessage("§7There is no reward at this level.");
                    break;
                case FAILED:
                    player.sendMessage("§cThe reward could not be claimed. Please try again.");
                    break;
            }
        } else if (title.equals("§e§lKits Menu")) {
            e.setCancelled(true);
            Player p = (Player) e.getWhoClicked();
            int slot = e.getRawSlot();
            if (slot >= 0 && slot < KitData.KITS.size()) {
                KitData.Kit kit = KitData.KITS.get(slot);
                if (e.isLeftClick()) {
                    if (plugin.ownsKit(p.getUniqueId(), kit.name)) {
                        plugin.loadKitForNextGame(p.getUniqueId(), kit.name);
                        p.sendMessage("§aKit loaded for next game: " + kit.name);
                        p.closeInventory();
                    } else if (plugin.purchaseKit(p.getUniqueId(), kit.name, kit.price)) {
                        p.sendMessage("§aPermanently purchased kit '" + kit.name + "'!");
                        p.closeInventory();
                    } else {
                        p.sendMessage("§cYou don't have enough coins. Need: " + kit.price);
                    }
                } else if (e.isRightClick()) {
                    // Preview kit
                    Inventory preview = Bukkit.createInventory(null, 27, "§6Preview: " + kit.name);
                    for (org.bukkit.inventory.ItemStack item : kit.items) {
                        preview.addItem(item.clone());
                    }
                    p.openInventory(preview);
                }
            }
        }
    }

    @EventHandler
    public void onInventoryClick2(InventoryClickEvent e) {
        // Prevent editing preview/menu inventories — block ALL interactions
        String title = e.getView().getTitle();
        if (title.startsWith("§6Preview:") || title.equals("§e§lKits Menu")
                || title.equals("§d§lCosmetics") || title.equals("§6§lBattle Pass")) {
            e.setCancelled(true);
            if (title.startsWith("§6Preview:")) {
                ((Player)e.getWhoClicked()).sendMessage("§cYou cannot modify the preview.");
            }
        }
    }
}

