package com.example.hoplite;

public final class EloRank {
    public static final int MIN_RATING = 500;
    public static final int MAX_RATING = 4000;
    public static final int DEFAULT_RATING = 1813;

    public static final int LEGACY_MIN_RATING = 1000;
    public static final int LEGACY_MAX_RATING = 23000;
    private static final String[] TIERS = {
            "Wood", "Stone", "Coal", "Iron", "Gold", "Emerald", "Diamond", "Netherite"
    };
    private static final int DIVISIONS_PER_TIER = 3;
    private static final int DIVISION_COUNT = TIERS.length * DIVISIONS_PER_TIER;

    private EloRank() {}

    public static String display(int rating, boolean champion) {
        int boundedRating = clamp(rating);
        if (champion && boundedRating > MAX_RATING) return "§cChampion";
        boundedRating = Math.min(MAX_RATING, boundedRating);
        int divisionIndex = (int) (((long) boundedRating - MIN_RATING) * DIVISION_COUNT
                / (MAX_RATING - MIN_RATING + 1L));
        int tierIndex = Math.min(TIERS.length - 1, divisionIndex / DIVISIONS_PER_TIER);
        int division = divisionIndex % DIVISIONS_PER_TIER + 1;
        return colorForTier(tierIndex) + TIERS[tierIndex] + " " + roman(division);
    }

    private static String colorForTier(int tierIndex) {
        switch (tierIndex) {
            case 0: return "§6";
            case 1: return "§7";
            case 2: return "§8";
            case 3: return "§f";
            case 4: return "§e";
            case 5: return "§a";
            case 6: return "§b";
            default: return "§5";
        }
    }

    public static int clamp(int rating) {
        return Math.max(MIN_RATING, rating);
    }

    public static int rescaleLegacy(int rating) {
        int boundedRating = Math.max(LEGACY_MIN_RATING, Math.min(LEGACY_MAX_RATING, rating));
        long oldRange = LEGACY_MAX_RATING - LEGACY_MIN_RATING;
        long newRange = MAX_RATING - MIN_RATING;
        return MIN_RATING + (int) Math.round((boundedRating - LEGACY_MIN_RATING) * newRange / (double) oldRange);
    }

    private static String roman(int number) {
        switch (number) {
            case 1: return "I";
            case 2: return "II";
            default: return "III";
        }
    }
}
