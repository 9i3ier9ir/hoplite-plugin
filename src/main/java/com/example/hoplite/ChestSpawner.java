package com.example.hoplite;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class ChestSpawner {
    public enum Rarity {
        COMMON, UNCOMMON, MYTHIC, LEGENDARY, GODLY, ENCHANTING
    }

    private static final Random RANDOM = new Random();

    // approximate distribution weights (as percentages)
    private static final int WEIGHT_UNCOMMON = 25;
    private static final int WEIGHT_MYTHIC = 15;
    private static final int WEIGHT_LEGENDARY = 10;
    private static final int WEIGHT_ENCHANTING = 15;
    private static final int WEIGHT_COMMON = 100 - (WEIGHT_UNCOMMON + WEIGHT_MYTHIC + WEIGHT_LEGENDARY + WEIGHT_ENCHANTING);
    private static final int LOCATION_ATTEMPTS = 80;

    // spawn a fixed number of chests, distribution according to weights
    public static List<Location> populate(World world, int totalChests) {
        List<Location> locations = new ArrayList<>();
        if (totalChests <= 0) return locations;
        int godlyChestIndex = RANDOM.nextInt(totalChests);
        boolean godlyPlaced = false;
        for (int i = 0; i < totalChests; i++) {
            Rarity rarity = i == godlyChestIndex ? Rarity.GODLY : pickRarity();
            Location location = spawnChest(world, rarity);
            if (location != null) {
                locations.add(location);
                if (rarity == Rarity.GODLY) godlyPlaced = true;
            }
        }
        if (!godlyPlaced && !locations.isEmpty()) {
            Location location = locations.get(RANDOM.nextInt(locations.size()));
            Block block = world.getBlockAt(location);
            if (block.getState() instanceof Chest chest) {
                fillInventory(chest.getBlockInventory(), Rarity.GODLY);
                godlyPlaced = true;
            }
        }
        if (!godlyPlaced) {
            Bukkit.getLogger().warning("[Hoplite] Could not place the match's Godly chest in " + world.getName() + ".");
        }
        if (locations.size() < totalChests) {
            Bukkit.getLogger().warning("[Hoplite] Could only place " + locations.size() + " of " + totalChests
                    + " loot chests on safe land in " + world.getName() + ".");
        }
        return locations;
    }

    public static int restock(World world, List<Location> locations) {
        List<Block> chestBlocks = new ArrayList<>();
        for (Location location : locations) {
            Block block = world.getBlockAt(location);
            if (block.getType() == Material.CHEST || block.getType().isAir()) {
                if (block.getType().isAir()) block.setType(Material.CHEST);
                chestBlocks.add(block);
            }
        }
        if (chestBlocks.isEmpty()) return 0;

        int godlyChestIndex = RANDOM.nextInt(chestBlocks.size());
        for (int i = 0; i < chestBlocks.size(); i++) {
            Block block = chestBlocks.get(i);
            if (!(block.getState() instanceof Chest chest)) continue;
            fillInventory(chest.getBlockInventory(), i == godlyChestIndex ? Rarity.GODLY : pickRarity());
            world.spawnParticle(Particle.VILLAGER_HAPPY,
                    block.getLocation().add(0.5, 0.8, 0.5), 10, 0.35, 0.35, 0.35, 0.02);
        }
        return chestBlocks.size();
    }

    public static Location spawnMaceChest(World world) {
        Material mace = Material.matchMaterial("MACE");
        if (mace == null) {
            Bukkit.getLogger().severe("[Hoplite] Cannot spawn the match mace: this server does not support MACE.");
            return null;
        }

        Location location = findSafeSurfaceLocation(world);
        if (location == null) {
            Bukkit.getLogger().warning("[Hoplite] Could not find safe dry land for the Mace chest in "
                    + world.getName() + ".");
            return null;
        }
        Block block = world.getBlockAt(location);
        block.setType(Material.CHEST);
        Chest chest = (Chest) block.getState();
        chest.getBlockInventory().setItem(13, new ItemStack(mace));
        return block.getLocation();
    }

    private static Rarity pickRarity() {
        int roll = RANDOM.nextInt(100) + 1;
        if (roll <= WEIGHT_LEGENDARY) return Rarity.LEGENDARY;
        if (roll <= WEIGHT_LEGENDARY + WEIGHT_MYTHIC) return Rarity.MYTHIC;
        if (roll <= WEIGHT_LEGENDARY + WEIGHT_MYTHIC + WEIGHT_ENCHANTING) return Rarity.ENCHANTING;
        if (roll <= WEIGHT_LEGENDARY + WEIGHT_MYTHIC + WEIGHT_ENCHANTING + WEIGHT_UNCOMMON) return Rarity.UNCOMMON;
        return Rarity.COMMON;
    }

    private static Location spawnChest(World world, Rarity rarity) {
        Location location = findSafeSurfaceLocation(world);
        if (location == null) return null;
        Block b = world.getBlockAt(location);
        b.setType(Material.CHEST);
        Chest chest = (Chest) b.getState();
        fillInventory(chest.getBlockInventory(), rarity);
        return b.getLocation();
    }

    private static Location findSafeSurfaceLocation(World world) {
        WorldBorder border = world.getWorldBorder();
        Location center = border.getCenter();
        double radius = border.getSize() / 2.0 - 16.0;
        if (radius <= 0) return null;

        for (int attempt = 0; attempt < LOCATION_ATTEMPTS; attempt++) {
            int x = (int) Math.floor(center.getX() + (RANDOM.nextDouble() * 2.0 - 1.0) * radius);
            int z = (int) Math.floor(center.getZ() + (RANDOM.nextDouble() * 2.0 - 1.0) * radius);
            int groundY = world.getHighestBlockYAt(x, z);
            Block ground = world.getBlockAt(x, groundY, z);
            Block chestBlock = world.getBlockAt(x, groundY + 1, z);
            Block aboveChest = world.getBlockAt(x, groundY + 2, z);
            if (ground.getType().isSolid() && ground.getType() != Material.CHEST
                    && ground.getType() != Material.TRAPPED_CHEST && !ground.isLiquid()
                    && chestBlock.getType().isAir() && aboveChest.getType().isAir()) {
                return new Location(world, x, groundY + 1, z);
            }
        }
        return null;
    }

    private static void fillInventory(Inventory inv, Rarity rarity) {
        inv.clear();
        List<ItemStack> contents = itemsForRarity(rarity);
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < inv.getSize(); slot++) {
            slots.add(slot);
        }
        Collections.shuffle(slots, RANDOM);
        for (int i = 0; i < contents.size(); i++) {
            inv.setItem(slots.get(i), contents.get(i));
        }
    }

    private static List<ItemStack> itemsForRarity(Rarity r) {
        List<ItemStack> items = new ArrayList<>();
        switch (r) {
            case COMMON:
                items.add(new ItemStack(Material.COBBLESTONE, randomBetween(8,16)));
                items.add(new ItemStack(Material.OAK_LOG, randomBetween(4,8)));
                items.add(new ItemStack(randomBetween(0,1)==0?Material.BREAD:Material.APPLE, randomBetween(1,3)));
                items.add(new ItemStack(Material.IRON_INGOT, randomBetween(1,2)));
                items.add(new ItemStack(Material.TORCH, randomBetween(1,2)));
                break;
            case UNCOMMON:
                items.add(new ItemStack(Material.IRON_NUGGET, randomBetween(4,8)));
                // pick either pick or sword
                items.add(new ItemStack(RANDOM.nextBoolean()?Material.IRON_PICKAXE:Material.IRON_SWORD, 1));
                items.add(new ItemStack(RANDOM.nextBoolean()?Material.COOKED_PORKCHOP:Material.COOKED_BEEF, randomBetween(4,6)));
                // random leather piece
                Material leather = new Material[]{Material.LEATHER_HELMET,Material.LEATHER_CHESTPLATE,Material.LEATHER_LEGGINGS,Material.LEATHER_BOOTS}[RANDOM.nextInt(4)];
                items.add(new ItemStack(leather, 1));
                items.add(new ItemStack(Material.GOLD_NUGGET, randomBetween(1,3)));
                break;
            case MYTHIC:
                items.add(new ItemStack(Material.DIAMOND_SWORD, 1));
                items.get(items.size()-1).addEnchantment(Enchantment.DAMAGE_ALL,1);
                items.add(new ItemStack(Material.BOW,1));
                items.get(items.size()-1).addEnchantment(Enchantment.ARROW_DAMAGE,1);
                items.add(new ItemStack(Material.ARROW,8));
                items.add(new ItemStack(Material.IRON_HORSE_ARMOR,1));
                items.add(new ItemStack(Material.GOLDEN_APPLE, randomBetween(4,6)));
                for (int i = 0; i < randomBetween(1, 2); i++) {
                    items.add(createEnchantedBook());
                }
                break;
            case LEGENDARY:
                items.add(new ItemStack(Material.DIAMOND_CHESTPLATE,1));
                items.get(items.size()-1).addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL,2);
                items.add(new ItemStack(Material.NETHERITE_SWORD,1));
                items.get(items.size()-1).addEnchantment(Enchantment.DAMAGE_ALL,2);
                items.add(new ItemStack(Material.ELYTRA,1));
                items.add(new ItemStack(Material.FIREWORK_ROCKET, randomBetween(1,5)));
                items.add(new ItemStack(Material.TOTEM_OF_UNDYING,1));
                items.add(createEnchantedBook(Enchantment.MENDING, 1));
                break;
            case GODLY:
                List<ItemStack> godlyItems = new ArrayList<>();
                for (Material armor : new Material[]{Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE,
                        Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS}) {
                    ItemStack piece = new ItemStack(armor);
                    piece.addEnchantment(Enchantment.PROTECTION_ENVIRONMENTAL, 3);
                    godlyItems.add(piece);
                }
                ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
                sword.addEnchantment(Enchantment.DAMAGE_ALL, 4);
                sword.addEnchantment(Enchantment.DURABILITY, 3);
                godlyItems.add(sword);
                ItemStack bow = new ItemStack(Material.BOW);
                bow.addEnchantment(Enchantment.ARROW_DAMAGE, 4);
                bow.addEnchantment(Enchantment.DURABILITY, 3);
                godlyItems.add(bow);
                Collections.shuffle(godlyItems, RANDOM);
                items.addAll(godlyItems.subList(0, randomBetween(1, 2)));
                items.add(new ItemStack(Material.GOLDEN_APPLE, randomBetween(1, 2)));
                items.add(new ItemStack(Material.ENDER_PEARL, randomBetween(1, 2)));
                items.add(new ItemStack(Material.ARROW, 16));
                items.add(new ItemStack(Material.IRON_INGOT, randomBetween(4, 8)));
                break;
            case ENCHANTING:
                items.add(new ItemStack(Material.LAPIS_LAZULI, randomBetween(15,20)));
                for (int i = 0; i < randomBetween(2, 3); i++) {
                    items.add(createEnchantedBook());
                }
                items.add(new ItemStack(Material.EXPERIENCE_BOTTLE,1));
                items.add(new ItemStack(Material.WRITTEN_BOOK,1)); // BOOK_AND_QUILL replaced by WRITTEN_BOOK
                items.add(new ItemStack(Material.ANVIL,1));
                break;
        }
        return items;
    }

    private static void addStoredEnchantment(ItemStack item, Enchantment enchantment, int level) {
        if (item.getType() != Material.ENCHANTED_BOOK
                || !(item.getItemMeta() instanceof EnchantmentStorageMeta meta)) return;
        meta.addStoredEnchant(enchantment, level, true);
        item.setItemMeta(meta);
    }

    private static ItemStack createEnchantedBook() {
        Enchantment[] enchantments = {
                Enchantment.DAMAGE_ALL,
                Enchantment.PROTECTION_ENVIRONMENTAL,
                Enchantment.DIG_SPEED,
                Enchantment.ARROW_DAMAGE,
                Enchantment.DURABILITY,
                Enchantment.PROTECTION_FALL,
                Enchantment.FIRE_ASPECT
        };
        Enchantment enchantment = enchantments[RANDOM.nextInt(enchantments.length)];
        int level = enchantment == Enchantment.FIRE_ASPECT
                ? 1
                : randomBetween(2, enchantment == Enchantment.DAMAGE_ALL
                        || enchantment == Enchantment.DIG_SPEED
                        || enchantment == Enchantment.ARROW_DAMAGE ? 3 : 2);
        return createEnchantedBook(enchantment, level);
    }

    private static ItemStack createEnchantedBook(Enchantment enchantment, int level) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        addStoredEnchantment(book, enchantment, level);
        return book;
    }

    private static int randomBetween(int a, int b) {
        return a + RANDOM.nextInt(b - a + 1);
    }
}
