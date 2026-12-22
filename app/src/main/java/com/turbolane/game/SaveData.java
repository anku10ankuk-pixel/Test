package com.turbolane.game;

import android.content.Context;
import android.content.SharedPreferences;

public final class SaveData {
    private static final String PREFS_NAME = "turbo_lane_prefs";
    private static final String KEY_BEST_SCORE = "best_score";
    private static final String KEY_TOTAL_COINS = "total_coins";
    private static final String KEY_SELECTED_CAR = "selected_car";
    private static final String KEY_UNLOCKED_MASK = "unlocked_mask";
    private static final String KEY_SOUND_ENABLED = "sound_enabled";
    private static final String KEY_BEST_DISTANCE = "best_distance";

    private final SharedPreferences prefs;

    public SaveData(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public int getBestScore() {
        return prefs.getInt(KEY_BEST_SCORE, 0);
    }

    public void setBestScore(int score) {
        if (score > getBestScore()) {
            prefs.edit().putInt(KEY_BEST_SCORE, score).apply();
        }
    }

    public int getBestDistance() {
        return prefs.getInt(KEY_BEST_DISTANCE, 0);
    }

    public void setBestDistance(int meters) {
        if (meters > getBestDistance()) {
            prefs.edit().putInt(KEY_BEST_DISTANCE, meters).apply();
        }
    }

    public int getTotalCoins() {
        return prefs.getInt(KEY_TOTAL_COINS, 0);
    }

    public void addCoins(int amount) {
        int next = Math.max(0, getTotalCoins() + amount);
        prefs.edit().putInt(KEY_TOTAL_COINS, next).apply();
    }

    public boolean spendCoins(int cost) {
        int current = getTotalCoins();
        if (current < cost) {
            return false;
        }
        prefs.edit().putInt(KEY_TOTAL_COINS, current - cost).apply();
        return true;
    }

    public int getSelectedCar() {
        return prefs.getInt(KEY_SELECTED_CAR, 0);
    }

    public void setSelectedCar(int index) {
        prefs.edit().putInt(KEY_SELECTED_CAR, index).apply();
    }

    public boolean isCarUnlocked(int index) {
        // First two cars (0 and 1) are unlocked by default.
        int mask = prefs.getInt(KEY_UNLOCKED_MASK, 0b0011);
        return (mask & (1 << index)) != 0;
    }

    public void unlockCar(int index) {
        int mask = prefs.getInt(KEY_UNLOCKED_MASK, 0b0011);
        mask |= (1 << index);
        prefs.edit().putInt(KEY_UNLOCKED_MASK, mask).apply();
    }

    public boolean isSoundEnabled() {
        return prefs.getBoolean(KEY_SOUND_ENABLED, true);
    }

    public void setSoundEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply();
    }
}
