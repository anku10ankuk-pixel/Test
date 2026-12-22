package com.turbolane.game;

final class RoadEntities {
    static final int TYPE_SEDAN = 0;
    static final int TYPE_TAXI = 1;
    static final int TYPE_MUSCLE = 2;
    static final int TYPE_VAN = 3;
    static final int TYPE_POLICE = 4;

    static final int POWER_SHIELD = 0;
    static final int POWER_MAGNET = 1;

    static final class TrafficCar {
        int lane;
        int targetLane;
        float x;
        float y;
        float width;
        float height;

        // Realistic independent road speeds (same units as playerRoadSpeed)
        float cruiseSpeed;
        float currentSpeed;
        boolean oncoming; // true = drives DOWN toward player (rotated 180 deg)
        boolean braking;  // true = brake lights glow brightly

        // Turn signal & lane changing AI
        int signalDir; // -1 left, +1 right, 0 none
        float signalTimer;
        float laneChangeCooldown;
        boolean changingLane;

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

    static final class Gate {
        int lane;
        float x;
        float y;
        float width;
        boolean isTimeBonus; // true = +5s checkpoint (Time Attack), false = Slalom gate
        boolean passed;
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
        int kind; // 0 = pine tree, 1 = round tree, 2 = street lamp, 3 = bush, 4 = building roof
        int tint;
        boolean rightSide;
    }
}
