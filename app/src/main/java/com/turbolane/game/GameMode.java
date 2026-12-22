package com.turbolane.game;

import android.graphics.Color;

public enum GameMode {
    CLASSIC(
        0,
        "КЛАСИКА",
        "4 смуги, нескінченний заїзд",
        "1x",
        Color.rgb(59, 130, 246),
        Color.rgb(30, 64, 175)
    ),
    TWO_WAY(
        1,
        "ЗУСТРІЧНА",
        "2 смуги назустріч • x2 очки",
        "x2",
        Color.rgb(239, 68, 68),
        Color.rgb(153, 27, 27)
    ),
    TIME_ATTACK(
        2,
        "НА ЧАС",
        "60 сек + чекпоінти +5с",
        "60с",
        Color.rgb(245, 158, 11),
        Color.rgb(180, 83, 9)
    ),
    SLALOM(
        3,
        "СЛАЛОМ",
        "Обгони + ворота на трасі",
        "x3",
        Color.rgb(168, 85, 247),
        Color.rgb(107, 33, 168)
    ),
    FREE_RIDE(
        4,
        "ВІЛЬНА ЇЗДА",
        "3 життя для спокійної гри",
        "3 ♥",
        Color.rgb(16, 185, 129),
        Color.rgb(6, 95, 70)
    ),
    NIGHT(
        5,
        "НІЧНЕ МІСТО",
        "Нічна траса • +50% монет",
        "+50%",
        Color.rgb(6, 182, 212),
        Color.rgb(14, 116, 144)
    );

    public final int id;
    public final String title;
    public final String subtitle;
    public final String badge;
    public final int accentColor;
    public final int darkColor;

    GameMode(int id, String title, String subtitle, String badge, int accentColor, int darkColor) {
        this.id = id;
        this.title = title;
        this.subtitle = subtitle;
        this.badge = badge;
        this.accentColor = accentColor;
        this.darkColor = darkColor;
    }

    public static GameMode fromId(int id) {
        for (GameMode m : values()) {
            if (m.id == id) return m;
        }
        return CLASSIC;
    }
}
