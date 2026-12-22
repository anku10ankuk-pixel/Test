package com.turbolane.game;

import android.graphics.Color;

public final class CarPalette {
    public final String name;
    public final int bodyColor;
    public final int darkColor;
    public final int stripeColor;
    public final int accentColor;
    public final int cost;

    public CarPalette(String name, int bodyColor, int darkColor, int stripeColor, int accentColor, int cost) {
        this.name = name;
        this.bodyColor = bodyColor;
        this.darkColor = darkColor;
        this.stripeColor = stripeColor;
        this.accentColor = accentColor;
        this.cost = cost;
    }

    public static final CarPalette[] CARS = new CarPalette[] {
        new CarPalette(
            "БЛИСК GT",
            Color.rgb(239, 68, 68),
            Color.rgb(153, 27, 27),
            Color.rgb(248, 250, 252),
            Color.rgb(251, 146, 60),
            0
        ),
        new CarPalette(
            "ВОЛЬТ RS",
            Color.rgb(6, 182, 212),
            Color.rgb(14, 116, 144),
            Color.rgb(224, 242, 254),
            Color.rgb(56, 189, 248),
            0
        ),
        new CarPalette(
            "СОЛАР X",
            Color.rgb(245, 158, 11),
            Color.rgb(180, 83, 9),
            Color.rgb(30, 41, 59),
            Color.rgb(254, 240, 138),
            50
        ),
        new CarPalette(
            "ФАНТОМ V",
            Color.rgb(16, 185, 129),
            Color.rgb(6, 95, 70),
            Color.rgb(209, 250, 229),
            Color.rgb(52, 211, 153),
            120
        )
    };
}
