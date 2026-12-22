package com.turbolane.game;

import android.graphics.Color;

public final class CarSkin {
    public static final int STYLE_COUPE = 0;
    public static final int STYLE_SEDAN = 1;
    public static final int STYLE_TAXI = 2;
    public static final int STYLE_MUSCLE = 3;
    public static final int STYLE_POLICE = 4;
    public static final int STYLE_CYBER = 5;
    public static final int STYLE_FLAME = 6;
    public static final int STYLE_HYPER = 7;

    public final String name;
    public final String desc;
    public final int style;
    public final int bodyColor;
    public final int darkColor;
    public final int secondaryColor;
    public final int accentColor;
    public final int underglowColor; // 0 = none
    public final int cost;

    public CarSkin(
        String name,
        String desc,
        int style,
        int bodyColor,
        int darkColor,
        int secondaryColor,
        int accentColor,
        int underglowColor,
        int cost
    ) {
        this.name = name;
        this.desc = desc;
        this.style = style;
        this.bodyColor = bodyColor;
        this.darkColor = darkColor;
        this.secondaryColor = secondaryColor;
        this.accentColor = accentColor;
        this.underglowColor = underglowColor;
        this.cost = cost;
    }

    public static final CarSkin[] SKINS = new CarSkin[] {
        new CarSkin(
            "ЧЕРВОНИЙ GT",
            "Спорткупе зі смугами",
            STYLE_COUPE,
            Color.rgb(239, 68, 68),
            Color.rgb(153, 27, 27),
            Color.rgb(248, 250, 252),
            Color.rgb(252, 165, 165),
            0,
            0
        ),
        new CarSkin(
            "СИНІЙ RS",
            "Класичний міський седан",
            STYLE_SEDAN,
            Color.rgb(59, 130, 246),
            Color.rgb(29, 78, 216),
            Color.rgb(15, 23, 42),
            Color.rgb(147, 197, 253),
            0,
            0
        ),
        new CarSkin(
            "ТАКСІ PRO",
            "Шашечки та плафон",
            STYLE_TAXI,
            Color.rgb(250, 204, 21),
            Color.rgb(161, 98, 7),
            Color.rgb(15, 23, 42),
            Color.rgb(254, 249, 195),
            0,
            30
        ),
        new CarSkin(
            "СМАРАГД V8",
            "Маслкар із повітрозабірником",
            STYLE_MUSCLE,
            Color.rgb(16, 185, 129),
            Color.rgb(6, 95, 70),
            Color.rgb(15, 23, 42),
            Color.rgb(110, 231, 183),
            0,
            60
        ),
        new CarSkin(
            "ПОЛІЦІЯ",
            "Перехоплювач із мигалками",
            STYLE_POLICE,
            Color.rgb(15, 23, 42),
            Color.rgb(2, 6, 23),
            Color.rgb(248, 250, 252),
            Color.rgb(59, 130, 246),
            0,
            90
        ),
        new CarSkin(
            "НЕОН КІБЕР",
            "Підсвітка днища та кібер-обвіс",
            STYLE_CYBER,
            Color.rgb(88, 28, 135),
            Color.rgb(46, 16, 101),
            Color.rgb(34, 211, 238),
            Color.rgb(232, 121, 249),
            Color.rgb(34, 211, 238),
            130
        ),
        new CarSkin(
            "ПОЛУМ'Я",
            "Матовий чорний із вогнем",
            STYLE_FLAME,
            Color.rgb(30, 41, 59),
            Color.rgb(15, 23, 42),
            Color.rgb(249, 115, 22),
            Color.rgb(250, 204, 21),
            Color.rgb(249, 115, 22),
            180
        ),
        new CarSkin(
            "ЗОЛОТО ЛЮКС",
            "Гіперкар із карбоновим капотом",
            STYLE_HYPER,
            Color.rgb(245, 158, 11),
            Color.rgb(146, 64, 14),
            Color.rgb(24, 24, 27),
            Color.rgb(254, 240, 138),
            Color.rgb(250, 204, 21),
            250
        )
    };
}
