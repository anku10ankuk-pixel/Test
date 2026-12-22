package com.turbolane.game;

import android.content.Context;
import android.content.SharedPreferences;

public final class SaveData {
    private static final String PREFS_NAME = "trasa_2d_prefs";
    private static final String KEY_BEST_SCORE_PREFIX = "best_score_mode_";
    private static final String KEY_BEST_DIST_PREFIX = "best_dist_mode_";
    private static final String KEY_TOTAL_COINS = "total_coins";
    private static final String KEY_SELECTED_SKIN = "selected_skin";
    private static final String KEY_UNLOCKED_SKINS = "unlocked_skins_mask";
    private static final String KEY_SELECTED_MODE = "selected_mode";
    private static final String KEY_SOUND_ENABLED = "sound_enabled";

    private final SharedPreferences prefs;

    public SaveData(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public int getBestScore(GameMode mode) {
        return prefs.getInt(KEY_BEST_SCORE_PREFIX + mode.id, 0);
    }

    public void setBestScore(GameMode mode, int score) {
        if (score > getBestScore(mode)) {
            prefs.edit().putInt(KEY_BEST_SCORE_PREFIX + mode.id, score).apply();
        }
    }

    public int getGlobalBestScore() {
        int best = 0;
        for (GameMode mode : GameMode.values()) {
            int s = getBestScore(mode);
            if (s > best) best = s;
        }
        return best;
    }

    public int getBestDistance(GameMode mode) {
        return prefs.getInt(KEY_BEST_DIST_PREFIX + mode.id, 0);
    }

    public void setBestDistance(GameMode mode, int meters) {
        if (meters > getBestDistance(mode)) {
            prefs.edit().putInt(KEY_BEST_DIST_PREFIX + mode.id, meters).apply();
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
        if (current < cost) return false;
        prefs.edit().putInt(KEY_TOTAL_COINS, current - cost).apply();
        return true;
    }

    public int getSelectedSkin() {
        int idx = prefs.getInt(KEY_SELECTED_SKIN, 0);
        if (idx < 0 || idx >= CarSkin.SKINS.length) return 0;
        return idx;
    }

    public void setSelectedSkin(int index) {
        prefs.edit().putInt(KEY_SELECTED_SKIN, index).apply();
    }

    public boolean isSkinUnlocked(int index) {
        // First two skins are unlocked by default.
        int mask = prefs.getInt(KEY_UNLOCKED_SKINS, 0b00000011);
        return (mask & (1 << index)) != 0;
    }

    public void unlockSkin(int index) {
        int mask = prefs.getInt(KEY_UNLOCKED_SKINS, 0b00000011);
        mask |= (1 << index);
        prefs.edit().putInt(KEY_UNLOCKED_SKINS, mask).apply();
    }

    public GameMode getSelectedMode() {
        return GameMode.fromId(prefs.getInt(KEY_SELECTED_MODE, GameMode.CLASSIC.id));
    }

    public void setSelectedMode(GameMode mode) {
        prefs.edit().putInt(KEY_SELECTED_MODE, mode.id).apply();
    }

    public boolean isSoundEnabled() {
        return prefs.getBoolean(KEY_SOUND_ENABLED, true);
    }

    public void setSoundEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply();
    }
}
