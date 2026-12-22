package com.turbolane.game;

final class RoadEntities {
    static final int TYPE_SEDAN = 0;
    static final int TYPE_TAXI = 1;
    static final int TYPE_MUSCLE = 2;
    static final int TYPE_VAN = 3;
    static final int TYPE_POLICE = 4;

    static final int POWER_NITRO = 0;
    static final int POWER_SHIELD = 1;
    static final int POWER_MAGNET = 2;

    static final class TrafficCar {
        int lane;
        float x;
        float y;
        float width;
        float height;
        float speedFactor;
        int type;
        int bodyColor;
        int darkColor;
        boolean nearMissed;
        boolean smashed;
        float smashVx;
        float smashVy;
        float smashRot;
        float smashSpin;
    }

    static final class Coin {
        float x;
        float y;
        float radius;
        float phase;
    }

    static final class PowerUp {
        int type;
        float x;
        float y;
        float radius;
        float phase;
    }

    static final class Particle {
        float x;
        float y;
        float vx;
        float vy;
        float life;
        float maxLife;
        float size;
        int color;
        boolean ring;
    }

    static final class SkidMark {
        float x;
        float y;
        float width;
        float height;
        float alpha;
    }

    static final class FloatingText {
        String text;
        float x;
        float y;
        float vy;
        float life;
        float maxLife;
        float scale;
        int color;
    }

    static final class SceneryProp {
        float x;
        float y;
        float size;
        int kind; // 0 = pine tree, 1 = round tree, 2 = lamp, 3 = bush
        int tint;
        boolean rightSide;
    }
}
