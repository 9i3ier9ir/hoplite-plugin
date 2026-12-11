package com.example.hoplite;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class CosmeticCatalog {
    public enum Category {
        KILL_EFFECT, MACE_SMASH_EFFECT, EMOTE, VICTORY_TITLE
    }

    public enum Emote {
        WAVE, CHEER, HEARTS, DANCE, SHRUG, CLAP, LAUGH, SPARKLE, CRY, MAGIC, ANGRY,
        SPIN, FACEPALM, PORTAL, FANFARE, HIGH_FIVE, MEDITATE
    }

    public static final class Cosmetic {
        public final String id;
        public final String name;
        public final Category category;
        public final Material icon;
        public final int price;
        public final Particle particle;
        public final Sound sound;
        public final String title;
        public final Emote emote;

        private Cosmetic(String id, String name, Category category, Material icon, int price,
                         Particle particle, String title) {
            this(id, name, category, icon, price, particle, null, title);
        }

        private Cosmetic(String id, String name, Category category, Material icon, int price,
                         Particle particle, Sound sound, String title) {
            this(id, name, category, icon, price, particle, sound, title, null);
        }

        private Cosmetic(String id, String name, Category category, Material icon, int price,
                         Particle particle, Sound sound, String title, Emote emote) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.icon = icon;
            this.price = price;
            this.particle = particle;
            this.sound = sound;
            this.title = title;
            this.emote = emote;
        }
    }

    private static final List<Cosmetic> COSMETICS = Collections.unmodifiableList(Arrays.asList(
            new Cosmetic("kill_hearts", "Heart Burst", Category.KILL_EFFECT,
                    Material.POPPY, 500, Particle.HEART, null),
            new Cosmetic("kill_flames", "Flame Burst", Category.KILL_EFFECT,
                    Material.BLAZE_POWDER, 750, Particle.FLAME, null),
            new Cosmetic("kill_critical", "Critical Hit", Category.KILL_EFFECT,
                    Material.IRON_SWORD, 1000, Particle.CRIT, null),
            new Cosmetic("kill_souls", "Soul Burst", Category.KILL_EFFECT,
                    Material.SOUL_LANTERN, 1250, Particle.SOUL_FIRE_FLAME, null),
            new Cosmetic("kill_stardust", "Stardust Burst", Category.KILL_EFFECT,
                    Material.END_ROD, 1500, Particle.END_ROD, null),
            new Cosmetic("kill_spark", "Spark Burst", Category.KILL_EFFECT,
                    Material.FIREWORK_ROCKET, 1750, Particle.FIREWORKS_SPARK, null),
            new Cosmetic("mace_shockwave", "Mace Shockwave", Category.MACE_SMASH_EFFECT,
                    Material.ANVIL, 1000, Particle.EXPLOSION_LARGE, Sound.ENTITY_GENERIC_EXPLODE, null),
            new Cosmetic("mace_magma", "Magma Impact", Category.MACE_SMASH_EFFECT,
                    Material.BLAZE_ROD, 1250, Particle.FLAME, Sound.BLOCK_ANVIL_LAND, null),
            new Cosmetic("mace_soul", "Soul Shatter", Category.MACE_SMASH_EFFECT,
                    Material.SOUL_LANTERN, 1500, Particle.SOUL_FIRE_FLAME, Sound.BLOCK_ANVIL_LAND, null),
            new Cosmetic("mace_thunder", "Thunder Slam", Category.MACE_SMASH_EFFECT,
                    Material.LIGHTNING_ROD, 1800, Particle.ELECTRIC_SPARK,
                    Sound.ENTITY_LIGHTNING_BOLT_THUNDER, null),
            new Cosmetic("mace_void", "Void Impact", Category.MACE_SMASH_EFFECT,
                    Material.OBSIDIAN, 2000, Particle.PORTAL,
                    Sound.ENTITY_ENDERMAN_TELEPORT, null),
            new Cosmetic("emote_wave", "Wave", Category.EMOTE,
                    Material.PAPER, 500, null, Sound.UI_BUTTON_CLICK, null, Emote.WAVE),
            new Cosmetic("emote_cheer", "Cheer", Category.EMOTE,
                    Material.FIREWORK_ROCKET, 750, Particle.FIREWORKS_SPARK,
                    Sound.ENTITY_PLAYER_LEVELUP, null, Emote.CHEER),
            new Cosmetic("emote_hearts", "Heart Toss", Category.EMOTE,
                    Material.POPPY, 750, Particle.HEART,
                    Sound.ENTITY_EXPERIENCE_ORB_PICKUP, null, Emote.HEARTS),
            new Cosmetic("emote_dance", "Dance", Category.EMOTE,
                    Material.JUKEBOX, 1000, Particle.VILLAGER_HAPPY,
                    Sound.BLOCK_NOTE_BLOCK_PLING, null, Emote.DANCE),
            new Cosmetic("emote_shrug", "Shrug", Category.EMOTE,
                    Material.ARMOR_STAND, 500, Particle.CLOUD,
                    Sound.ENTITY_VILLAGER_NO, null, Emote.SHRUG),
            new Cosmetic("emote_clap", "Clap", Category.EMOTE,
                    Material.PAPER, 500, Particle.CRIT,
                    Sound.BLOCK_NOTE_BLOCK_HAT, null, Emote.CLAP),
            new Cosmetic("emote_laugh", "Laugh", Category.EMOTE,
                    Material.CARVED_PUMPKIN, 750, Particle.VILLAGER_HAPPY,
                    Sound.ENTITY_VILLAGER_YES, null, Emote.LAUGH),
            new Cosmetic("emote_sparkle", "Sparkle", Category.EMOTE,
                    Material.GLOWSTONE_DUST, 800, Particle.END_ROD,
                    Sound.BLOCK_AMETHYST_BLOCK_CHIME, null, Emote.SPARKLE),
            new Cosmetic("emote_cry", "Cry", Category.EMOTE,
                    Material.GHAST_TEAR, 600, Particle.WATER_SPLASH,
                    Sound.ENTITY_GHAST_AMBIENT, null, Emote.CRY),
            new Cosmetic("emote_magic", "Magic", Category.EMOTE,
                    Material.AMETHYST_SHARD, 1000, Particle.SPELL_WITCH,
                    Sound.BLOCK_BEACON_ACTIVATE, null, Emote.MAGIC),
            new Cosmetic("emote_angry", "Angry", Category.EMOTE,
                    Material.BLAZE_POWDER, 750, Particle.FLAME,
                    Sound.ENTITY_BLAZE_AMBIENT, null, Emote.ANGRY),
            new Cosmetic("emote_spin", "Spin", Category.EMOTE,
                    Material.CLOCK, 900, Particle.PORTAL,
                    Sound.ENTITY_ENDERMAN_TELEPORT, null, Emote.SPIN),
            new Cosmetic("emote_facepalm", "Facepalm", Category.EMOTE,
                    Material.MAP, 650, Particle.CLOUD,
                    Sound.ENTITY_VILLAGER_NO, null, Emote.FACEPALM),
            new Cosmetic("emote_portal", "Portal", Category.EMOTE,
                    Material.ENDER_PEARL, 1000, Particle.PORTAL,
                    Sound.ENTITY_ENDERMAN_TELEPORT, null, Emote.PORTAL),
            new Cosmetic("emote_fanfare", "Fanfare", Category.EMOTE,
                    Material.FIREWORK_ROCKET, 1250, Particle.FIREWORKS_SPARK,
                    Sound.ENTITY_FIREWORK_ROCKET_BLAST, null, Emote.FANFARE),
            new Cosmetic("emote_highfive", "High Five", Category.EMOTE,
                    Material.GOLDEN_CARROT, 900, Particle.CRIT,
                    Sound.BLOCK_NOTE_BLOCK_HAT, null, Emote.HIGH_FIVE),
            new Cosmetic("emote_meditate", "Meditate", Category.EMOTE,
                    Material.LODESTONE, 1100, Particle.ENCHANTMENT_TABLE,
                    Sound.BLOCK_BEACON_AMBIENT, null, Emote.MEDITATE),
            new Cosmetic("title_gold", "Golden Victory", Category.VICTORY_TITLE,
                    Material.GOLD_INGOT, 500, null, "§6§lVICTORY!"),
            new Cosmetic("title_aqua", "Aqua Victory", Category.VICTORY_TITLE,
                    Material.DIAMOND, 750, null, "§b§lVICTORY!"),
            new Cosmetic("title_purple", "Royal Victory", Category.VICTORY_TITLE,
                    Material.AMETHYST_SHARD, 1000, null, "§5§lVICTORY!"),
            new Cosmetic("title_fire", "Champion's Victory", Category.VICTORY_TITLE,
                    Material.NETHER_STAR, 1500, null, "§c§lCHAMPION!"),
            new Cosmetic("title_legend", "Legend's Arrival", Category.VICTORY_TITLE,
                    Material.DRAGON_BREATH, 2000, null, "§d§lLEGEND!"),
            new Cosmetic("title_champion", "Battle Pass Champion", Category.VICTORY_TITLE,
                    Material.NETHER_STAR, 5000, null, "§6§lBATTLE PASS CHAMPION!")
    ));

    private CosmeticCatalog() {}

    public static List<Cosmetic> getCosmetics() {
        return COSMETICS;
    }

    public static Cosmetic get(String id) {
        for (Cosmetic cosmetic : COSMETICS) {
            if (cosmetic.id.equals(id)) return cosmetic;
        }
        return null;
    }

    public static List<Cosmetic> getEmotes() {
        List<Cosmetic> emotes = new java.util.ArrayList<>();
        for (Cosmetic cosmetic : COSMETICS) {
            if (cosmetic.category == Category.EMOTE) emotes.add(cosmetic);
        }
        return Collections.unmodifiableList(emotes);
    }

    public static Cosmetic getEmote(String name) {
        String normalized = normalize(name);
        for (Cosmetic cosmetic : COSMETICS) {
            if (cosmetic.category != Category.EMOTE) continue;
            if (normalize(cosmetic.id).equals(normalized)
                    || normalize(cosmetic.id.substring("emote_".length())).equals(normalized)
                    || normalize(cosmetic.name).equals(normalized)
                    || normalize(cosmetic.emote.name()).equals(normalized)) {
                return cosmetic;
            }
        }
        return null;
    }

    private static String normalize(String value) {
        return value.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
