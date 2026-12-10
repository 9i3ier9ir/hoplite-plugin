package com.example.hoplite;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class QuestManager {
    public static final class Quest {
        private final String id;
        private final String description;
        private final int goal;
        private final long reward;
        private final boolean daily;

        private Quest(String id, String description, int goal, long reward, boolean daily) {
            this.id = id;
            this.description = description;
            this.goal = goal;
            this.reward = reward;
            this.daily = daily;
        }

        public String getId() {
            return id;
        }

        public String getDescription() {
            return description;
        }

        public int getGoal() {
            return goal;
        }

        public long getReward() {
            return reward;
        }

        public boolean isDaily() {
            return daily;
        }
    }

    public static final class Progress {
        private final int progress;
        private final boolean completed;
        private final boolean newlyCompleted;
        private final long coinBalance;

        public Progress(int progress, boolean completed, boolean newlyCompleted, long coinBalance) {
            this.progress = progress;
            this.completed = completed;
            this.newlyCompleted = newlyCompleted;
            this.coinBalance = coinBalance;
        }

        public int getProgress() {
            return progress;
        }

        public boolean isCompleted() {
            return completed;
        }

        public boolean isNewlyCompleted() {
            return newlyCompleted;
        }

        public long getCoinBalance() {
            return coinBalance;
        }
    }

    private static final List<Quest> QUESTS = Collections.unmodifiableList(Arrays.asList(
            new Quest("win_match", "Win 1 match", 1, 50, false),
            new Quest("win_3", "Win 3 matches", 3, 100, true),
            new Quest("kill_5", "Get 5 kills", 5, 25, true),
            new Quest("play_3", "Play 3 matches", 3, 20, true),
            new Quest("kill_10", "Get 10 kills", 10, 50, true),
            new Quest("kill_25", "Get 25 kills", 25, 100, false),
            new Quest("play_10", "Play 10 matches", 10, 75, false),
            new Quest("get_mace", "Pick up the event Mace", 1, 40, true),
            new Quest("get_mace_3", "Pick up the event Mace 3 times", 3, 100, false),
            new Quest("duo_win", "Win a duos match", 1, 50, false)
    ));

    private QuestManager() {
    }

    public static List<Quest> getQuests() {
        return QUESTS;
    }

    public static Quest getQuest(String id) {
        for (Quest quest : QUESTS) {
            if (quest.getId().equals(id)) return quest;
        }
        return null;
    }
}
