package com.example.hoplite;

import org.bukkit.Material;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class BattlePass {
    public static final int MAX_LEVEL = 50;
    public static final int POINTS_PER_KILL = 25;
    public static final int POINTS_PER_WIN = 100;

    public enum RewardType {
        COINS, KIT, COSMETIC
    }

    public static final class Reward {
        public final int level;
        public final RewardType type;
        public final String id;
        public final int amount;

        private Reward(int level, RewardType type, String id, int amount) {
            this.level = level;
            this.type = type;
            this.id = id;
            this.amount = amount;
        }

        public Material getIcon() {
            switch (type) {
                case COINS:
                    return Material.GOLD_INGOT;
                case KIT:
                    KitData.Kit kit = KitData.getKit(id);
                    return kit == null ? Material.CHEST : kit.icon;
                case COSMETIC:
                    CosmeticCatalog.Cosmetic cosmetic = CosmeticCatalog.get(id);
                    return cosmetic == null ? Material.BARRIER : cosmetic.icon;
                default:
                    throw new IllegalStateException("Unhandled battle pass reward type: " + type);
            }
        }

        public String getDescription() {
            switch (type) {
                case COINS:
                    return amount + " coins";
                case KIT:
                    return "Kit: " + id;
                case COSMETIC:
                    CosmeticCatalog.Cosmetic cosmetic = CosmeticCatalog.get(id);
                    return cosmetic == null ? "Cosmetic" : cosmetic.name;
                default:
                    throw new IllegalStateException("Unhandled battle pass reward type: " + type);
            }
        }
    }

    private static final List<Reward> REWARDS = Collections.unmodifiableList(Arrays.asList(
            new Reward(5, RewardType.COINS, null, 250),
            new Reward(10, RewardType.COSMETIC, "kill_stardust", 0),
            new Reward(15, RewardType.COSMETIC, "emote_highfive", 0),
            new Reward(20, RewardType.KIT, "Archer's Fury", 0),
            new Reward(25, RewardType.COINS, null, 500),
            new Reward(30, RewardType.COSMETIC, "mace_thunder", 0),
            new Reward(35, RewardType.COSMETIC, "title_legend", 0),
            new Reward(40, RewardType.KIT, "Assassin's Edge", 0),
            new Reward(45, RewardType.COSMETIC, "emote_meditate", 0),
            new Reward(50, RewardType.COSMETIC, "title_champion", 0)
    ));

    private BattlePass() {}

    public static List<Reward> getRewards() {
        return REWARDS;
    }

    public static Reward getReward(int level) {
        for (Reward reward : REWARDS) {
            if (reward.level == level) return reward;
        }
        return null;
    }

    public static int pointsRequiredForLevel(int targetLevel) {
        if (targetLevel < 2 || targetLevel > MAX_LEVEL) return 0;
        if (targetLevel <= 15) return 250;
        if (targetLevel <= 35) return 300;
        return 350;
    }

    public static int pointsToReachLevel(int targetLevel) {
        int total = 0;
        for (int level = 2; level <= targetLevel; level++) {
            total += pointsRequiredForLevel(level);
        }
        return total;
    }

    public static int maximumPoints() {
        return pointsToReachLevel(MAX_LEVEL);
    }

    public static int getLevel(int points) {
        int boundedPoints = Math.max(0, Math.min(maximumPoints(), points));
        int level = 1;
        while (level < MAX_LEVEL && boundedPoints >= pointsToReachLevel(level + 1)) {
            level++;
        }
        return level;
    }

    public static int pointsIntoLevel(int points) {
        int level = getLevel(points);
        return boundedPoints(points) - pointsToReachLevel(level);
    }

    public static int pointsNeededForNextLevel(int points) {
        int level = getLevel(points);
        return level >= MAX_LEVEL ? 0 : pointsRequiredForLevel(level + 1);
    }

    private static int boundedPoints(int points) {
        return Math.max(0, Math.min(maximumPoints(), points));
    }
}
