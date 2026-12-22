package com.turbolane.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * High-FPS 2D top-down arcade highway racer built on Android SurfaceView Canvas.
 */
public final class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    private static final int LANE_COUNT = 4;
    private static final float PLAYER_START_Y_RATIO = 0.78f;

    private static final int[][] TRAFFIC_COLORS = new int[][] {
        { Color.rgb(59, 130, 246), Color.rgb(29, 78, 216) },   // Blue
        { Color.rgb(226, 232, 240), Color.rgb(148, 163, 184) }, // Silver/White
        { Color.rgb(168, 85, 247), Color.rgb(107, 33, 168) },  // Purple
        { Color.rgb(34, 197, 94), Color.rgb(21, 128, 61) },    // Green
        { Color.rgb(249, 115, 22), Color.rgb(194, 65, 12) },   // Orange
        { Color.rgb(71, 85, 105), Color.rgb(30, 41, 59) }      // Slate
    };

    private final SaveData saveData;
    private final SoundEngine sound;
    private final Random rng = new Random();
    private final SurfaceHolder holder;

    private Thread gameThread;
    private volatile boolean running = false;
    private volatile boolean surfaceReady = false;

    private GameState state = GameState.MENU;

    // Screen metrics
    private int viewW = 1080;
    private int viewH = 1920;
    private float density = 1f;
    private float roadLeft;
    private float roadRight;
    private float roadWidth;
    private float laneWidth;
    private float carWidth;
    private float carHeight;
    private float baseSpeed;

    // Game world variables
    private float worldTime = 0f;
    private float scrollOffset = 0f;
    private float speed = 0f;
    private float distanceMeters = 0f;
    private float scoreFloat = 0f;
    private int score = 0;
    private int runCoins = 0;
    private int combo = 0;
    private float comboTimer = 0f;
    private int nearMissCount = 0;
    private boolean isNewBest = false;

    // Player state
    private float playerX;
    private float playerY;
    private float targetPlayerX;
    private float playerTilt = 0f;
    private float playerVx = 0f;
    private int selectedCarIndex = 0;

    // Abilities / Power-ups
    private float nitroCharge = 0.5f; // Start with 50% so player can try nitro quickly
    private float nitroTimer = 0f;
    private float shieldTimer = 0f;
    private float magnetTimer = 0f;
    private float invincibleTimer = 0f;

    // Juice / FX
    private float shakeTimer = 0f;
    private float shakePower = 0f;
    private float flashAlpha = 0f;
    private int flashColor = Color.WHITE;
    private float skidTimer = 0f;
    private float flameTimer = 0f;

    // Spawners
    private float trafficSpawnTimer = 0.8f;
    private float coinSpawnTimer = 1.4f;
    private float powerUpSpawnTimer = 7.5f;
    private float scenerySpawnTimer = 0.0f;

    // Input tracking
    private int activePointerId = -1;
    private float dragStartX = 0f;
    private float dragStartPlayerX = 0f;
    private boolean isDragging = false;
    private int steerButtonDir = 0; // -1 left, +1 right, 0 none
    private float lastTouchDownX = 0f;
    private float lastTouchDownY = 0f;
    private long lastTouchDownMs = 0L;

    // Entities
    private final List<RoadEntities.TrafficCar> traffic = new ArrayList<>();
    private final List<RoadEntities.Coin> coins = new ArrayList<>();
    private final List<RoadEntities.PowerUp> powerUps = new ArrayList<>();
    private final List<RoadEntities.Particle> particles = new ArrayList<>();
    private final List<RoadEntities.SkidMark> skids = new ArrayList<>();
    private final List<RoadEntities.FloatingText> popups = new ArrayList<>();
    private final List<RoadEntities.SceneryProp> scenery = new ArrayList<>();

    // UI hit rects
    private final RectF btnPlay = new RectF();
    private final RectF btnPause = new RectF();
    private final RectF btnSound = new RectF();
    private final RectF btnNitro = new RectF();
    private final RectF btnCarPrev = new RectF();
    private final RectF btnCarNext = new RectF();
    private final RectF btnBuyCar = new RectF();
    private final RectF btnResume = new RectF();
    private final RectF btnRestart = new RectF();
    private final RectF btnMenu = new RectF();
    private final RectF tmpRect = new RectF();

    // Reusable paints & paths
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tmpPath = new Path();

    public GameView(Context context, SaveData saveData, SoundEngine sound) {
        super(context);
        this.saveData = saveData;
        this.sound = sound;
        this.holder = getHolder();
        this.holder.addCallback(this);
        this.density = context.getResources().getDisplayMetrics().density;
        this.selectedCarIndex = clampCarIndex(saveData.getSelectedCar());
        if (!saveData.isCarUnlocked(selectedCarIndex)) {
            selectedCarIndex = 0;
            saveData.setSelectedCar(0);
        }
        setFocusable(true);
        setKeepScreenOn(true);
    }

    private int clampCarIndex(int idx) {
        if (idx < 0) return CarPalette.CARS.length - 1;
        if (idx >= CarPalette.CARS.length) return 0;
        return idx;
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        surfaceReady = true;
        if (getWidth() > 0 && getHeight() > 0) {
            onLayoutSized(getWidth(), getHeight());
        }
        startLoop();
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (width > 0 && height > 0) {
            onLayoutSized(width, height);
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        surfaceReady = false;
        stopLoop();
    }

    public void onHostResume() {
        if (surfaceReady) {
            startLoop();
        }
    }

    public void onHostPause() {
        synchronized (this) {
            if (state == GameState.PLAYING) {
                state = GameState.PAUSED;
            }
        }
        stopLoop();
    }

    public boolean handleBackPressed() {
        synchronized (this) {
            if (state == GameState.PLAYING) {
                state = GameState.PAUSED;
                sound.playClick();
                return true;
            } else if (state == GameState.PAUSED || state == GameState.GAME_OVER) {
                state = GameState.MENU;
                sound.playClick();
                return true;
            }
        }
        return false;
    }

    private void startLoop() {
        if (running) return;
        running = true;
        gameThread = new Thread(this, "TurboLaneLoop");
        gameThread.start();
    }

    private void stopLoop() {
        running = false;
        Thread t = gameThread;
        gameThread = null;
        if (t != null && t != Thread.currentThread()) {
            try {
                t.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private synchronized void onLayoutSized(int w, int h) {
        viewW = w;
        viewH = h;

        // Keep road nicely proportioned on both narrow phones and wide tablets.
        float maxRoad = Math.min(w * 0.78f, h * 0.56f);
        roadWidth = Math.max(w * 0.62f, maxRoad);
        roadLeft = (w - roadWidth) * 0.5f;
        roadRight = roadLeft + roadWidth;
        laneWidth = roadWidth / LANE_COUNT;

        carWidth = laneWidth * 0.60f;
        carHeight = carWidth * 1.92f;
        baseSpeed = h * 0.44f;

        if (playerX <= 0f || playerX < roadLeft || playerX > roadRight) {
            playerX = getLaneCenter(1);
            targetPlayerX = playerX;
        }
        playerY = h * PLAYER_START_Y_RATIO;

        layoutButtons();

        if (scenery.isEmpty()) {
            seedInitialScenery();
        }
    }

    private void layoutButtons() {
        float pad = Math.min(viewW, viewH) * 0.045f;
        float iconSize = Math.max(dp(44), viewW * 0.115f);

        btnPause.set(viewW - pad - iconSize, pad + dp(6), viewW - pad, pad + dp(6) + iconSize);
        btnSound.set(btnPause.left - pad * 0.6f - iconSize, btnPause.top, btnPause.left - pad * 0.6f, btnPause.bottom);

        float playW = Math.min(viewW * 0.68f, dp(290));
        float playH = Math.max(dp(60), viewH * 0.08f);
        btnPlay.set(
            viewW * 0.5f - playW * 0.5f,
            viewH * 0.73f,
            viewW * 0.5f + playW * 0.5f,
            viewH * 0.73f + playH
        );

        float arrowSize = Math.max(dp(46), viewW * 0.12f);
        float carCenterY = viewH * 0.50f;
        btnCarPrev.set(viewW * 0.14f - arrowSize * 0.5f, carCenterY - arrowSize * 0.5f,
            viewW * 0.14f + arrowSize * 0.5f, carCenterY + arrowSize * 0.5f);
        btnCarNext.set(viewW * 0.86f - arrowSize * 0.5f, carCenterY - arrowSize * 0.5f,
            viewW * 0.86f + arrowSize * 0.5f, carCenterY + arrowSize * 0.5f);

        float buyW = Math.min(viewW * 0.46f, dp(200));
        float buyH = dp(44);
        btnBuyCar.set(
            viewW * 0.5f - buyW * 0.5f,
            viewH * 0.615f,
            viewW * 0.5f + buyW * 0.5f,
            viewH * 0.615f + buyH
        );

        float nitroSize = Math.max(dp(74), viewW * 0.19f);
        btnNitro.set(
            viewW - pad - nitroSize,
            viewH - pad * 1.4f - nitroSize,
            viewW - pad,
            viewH - pad * 1.4f
        );

        float modalBtnW = Math.min(viewW * 0.64f, dp(260));
        float modalBtnH = dp(54);
        btnResume.set(viewW * 0.5f - modalBtnW * 0.5f, viewH * 0.46f, viewW * 0.5f + modalBtnW * 0.5f, viewH * 0.46f + modalBtnH);
        btnRestart.set(viewW * 0.5f - modalBtnW * 0.5f, viewH * 0.56f, viewW * 0.5f + modalBtnW * 0.5f, viewH * 0.56f + modalBtnH);
        btnMenu.set(viewW * 0.5f - modalBtnW * 0.5f, viewH * 0.66f, viewW * 0.5f + modalBtnW * 0.5f, viewH * 0.66f + modalBtnH);
    }

    private float dp(float v) {
        return v * density;
    }

    private float getLaneCenter(int lane) {
        return roadLeft + laneWidth * (lane + 0.5f);
    }

    private float getPlayerMinX() {
        return roadLeft + carWidth * 0.56f;
    }

    private float getPlayerMaxX() {
        return roadRight - carWidth * 0.56f;
    }

    private void seedInitialScenery() {
        scenery.clear();
        for (float y = -viewH * 0.2f; y < viewH * 1.2f; y += viewH * 0.12f) {
            spawnSceneryRow(y);
        }
    }

    private void spawnSceneryRow(float y) {
        spawnSideProp(y + rng.nextFloat() * dp(26) - dp(13), false);
        spawnSideProp(y + rng.nextFloat() * dp(26) - dp(13), true);
    }

    private void spawnSideProp(float y, boolean rightSide) {
        float shoulderW = rightSide ? (viewW - roadRight) : roadLeft;
        if (shoulderW < dp(16)) return;

        RoadEntities.SceneryProp p = new RoadEntities.SceneryProp();
        p.rightSide = rightSide;
        p.y = y;

        // Periodically place roadside streetlamps right near the road edge.
        if (rng.nextFloat() < 0.26f) {
            p.kind = 2;
            p.size = dp(10);
            p.x = rightSide ? roadRight + dp(10) : roadLeft - dp(10);
        } else {
            float margin = Math.min(dp(24), shoulderW * 0.35f);
            float span = Math.max(dp(4), shoulderW - margin * 1.3f);
            p.x = rightSide ? (roadRight + margin + rng.nextFloat() * span)
                : (roadLeft - margin - rng.nextFloat() * span);
            float r = rng.nextFloat();
            p.kind = r < 0.45f ? 0 : (r < 0.80f ? 1 : 3);
            p.size = (p.kind == 3 ? dp(14) : dp(22)) + rng.nextFloat() * dp(18);
            p.tint = rng.nextInt(3);
        }
        scenery.add(p);
    }

    private void resetGame() {
        traffic.clear();
        coins.clear();
        powerUps.clear();
        particles.clear();
        skids.clear();
        popups.clear();

        distanceMeters = 0f;
        scoreFloat = 0f;
        score = 0;
        runCoins = 0;
        combo = 0;
        comboTimer = 0f;
        nearMissCount = 0;
        isNewBest = false;

        playerX = getLaneCenter(1 + rng.nextInt(2));
        targetPlayerX = playerX;
        playerY = viewH * PLAYER_START_Y_RATIO;
        playerTilt = 0f;
        playerVx = 0f;

        speed = baseSpeed;
        nitroCharge = 0.45f;
        nitroTimer = 0f;
        shieldTimer = 0f;
        magnetTimer = 0f;
        invincibleTimer = 0.8f;

        shakeTimer = 0f;
        flashAlpha = 0f;
        trafficSpawnTimer = 0.7f;
        coinSpawnTimer = 1.2f;
        powerUpSpawnTimer = 6.5f;
        activePointerId = -1;
        isDragging = false;
        steerButtonDir = 0;

        state = GameState.PLAYING;
        addPopup("ПОЇХАЛИ!", viewW * 0.5f, viewH * 0.36f, Color.rgb(254, 240, 138), 1.35f);
    }

    @Override
    public void run() {
        long lastNs = System.nanoTime();
        while (running) {
            long nowNs = System.nanoTime();
            float dt = (nowNs - lastNs) / 1_000_000_000f;
            lastNs = nowNs;
            if (dt > 0.05f) dt = 0.05f;
            if (dt < 0.001f) dt = 0.001f;

            synchronized (this) {
                update(dt);
                drawFrame();
            }

            // Cap lightly around 60 FPS for battery & thermals.
            long elapsedMs = (System.nanoTime() - nowNs) / 1_000_000L;
            long sleepMs = 15L - elapsedMs;
            if (sleepMs > 0) {
                try {
                    Thread.sleep(sleepMs);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private void update(float dt) {
        if (state == GameState.PAUSED) {
            return;
        }

        worldTime += dt;

        if (flashAlpha > 0f) {
            flashAlpha = Math.max(0f, flashAlpha - dt * 2.8f);
        }
        if (shakeTimer > 0f) {
            shakeTimer = Math.max(0f, shakeTimer - dt);
        }

        if (state == GameState.MENU) {
            float menuSpeed = baseSpeed * 0.62f;
            scrollOffset = (scrollOffset + menuSpeed * dt) % dp(180);
            updateScenery(dt, menuSpeed);
            updateParticles(dt);
            return;
        }

        if (state == GameState.GAME_OVER) {
            // Let crash particles & smashed debris settle cleanly.
            updateParticles(dt);
            updatePopups(dt);
            for (Iterator<RoadEntities.TrafficCar> it = traffic.iterator(); it.hasNext(); ) {
                RoadEntities.TrafficCar c = it.next();
                if (c.smashed) {
                    c.x += c.smashVx * dt;
                    c.y += c.smashVy * dt;
                    c.smashRot += c.smashSpin * dt;
                }
            }
            return;
        }

        // === PLAYING ===
        float difficulty = Math.min(1.0f, distanceMeters / 2200f);
        float targetSpeed = baseSpeed * (1.0f + difficulty * 1.15f);
        if (nitroTimer > 0f) {
            nitroTimer = Math.max(0f, nitroTimer - dt);
            targetSpeed *= 1.62f;
        }
        speed += (targetSpeed - speed) * Math.min(1f, dt * 6.0f);

        scrollOffset = (scrollOffset + speed * dt) % dp(180);
        float metersDelta = (speed * dt) / dp(18);
        distanceMeters += metersDelta;

        float scoreMult = (nitroTimer > 0f ? 2.0f : 1.0f) * (1.0f + Math.min(combo, 5) * 0.25f);
        scoreFloat += metersDelta * scoreMult;
        score = (int) scoreFloat;

        if (shieldTimer > 0f) shieldTimer = Math.max(0f, shieldTimer - dt);
        if (magnetTimer > 0f) magnetTimer = Math.max(0f, magnetTimer - dt);
        if (invincibleTimer > 0f) invincibleTimer = Math.max(0f, invincibleTimer - dt);
        if (comboTimer > 0f) {
            comboTimer -= dt;
            if (comboTimer <= 0f) {
                combo = 0;
            }
        }

        // Steering physics
        if (steerButtonDir != 0) {
            targetPlayerX += steerButtonDir * roadWidth * 1.42f * dt;
        }
        float minX = getPlayerMinX();
        float maxX = getPlayerMaxX();
        if (targetPlayerX < minX) targetPlayerX = minX;
        if (targetPlayerX > maxX) targetPlayerX = maxX;

        float prevX = playerX;
        float steerResp = isDragging ? 20f : 14f;
        playerX += (targetPlayerX - playerX) * Math.min(1f, dt * steerResp);
        if (playerX < minX) playerX = minX;
        if (playerX > maxX) playerX = maxX;

        playerVx = (playerX - prevX) / dt;
        float targetTilt = Math.max(-18f, Math.min(18f, (playerVx / (roadWidth * 1.1f)) * 18f));
        playerTilt += (targetTilt - playerTilt) * Math.min(1f, dt * 16f);

        // Skid marks on hard steering
        skidTimer -= dt;
        if (Math.abs(playerTilt) > 8.5f && skidTimer <= 0f) {
            skidTimer = 0.025f;
            float offset = carWidth * 0.34f;
            addSkid(playerX - offset, playerY + carHeight * 0.33f);
            addSkid(playerX + offset, playerY + carHeight * 0.33f);
        }

        // Nitro exhaust flames
        flameTimer -= dt;
        if (nitroTimer > 0f && flameTimer <= 0f) {
            flameTimer = 0.02f;
            spawnFlame(playerX - carWidth * 0.22f, playerY + carHeight * 0.49f);
            spawnFlame(playerX + carWidth * 0.22f, playerY + carHeight * 0.49f);
        }

        updateScenery(dt, speed);
        updateSpawners(dt, difficulty);
        updateSkids(dt, speed);
        updateCoins(dt, speed);
        updatePowerUps(dt, speed);
        updateTraffic(dt, speed);
        updateParticles(dt);
        updatePopups(dt);
    }

    private void updateScenery(float dt, float currentSpeed) {
        scenerySpawnTimer -= dt;
        float interval = Math.max(0.11f, dp(95) / Math.max(1f, currentSpeed));
        if (scenerySpawnTimer <= 0f) {
            scenerySpawnTimer = interval;
            spawnSceneryRow(-dp(60));
        }

        for (Iterator<RoadEntities.SceneryProp> it = scenery.iterator(); it.hasNext(); ) {
            RoadEntities.SceneryProp p = it.next();
            p.y += currentSpeed * dt;
            if (p.y > viewH + dp(100)) {
                it.remove();
            }
        }
    }

    private void updateSpawners(float dt, float difficulty) {
        // Traffic spawning with guaranteed open lane!
        trafficSpawnTimer -= dt;
        if (trafficSpawnTimer <= 0f) {
            spawnTrafficWave(difficulty);
            float minGap = 0.46f;
            float maxGap = 1.18f - difficulty * 0.50f;
            trafficSpawnTimer = minGap + rng.nextFloat() * Math.max(0.15f, maxGap - minGap);
            if (nitroTimer > 0f) trafficSpawnTimer *= 0.80f;
        }

        // Coin arc spawning
        coinSpawnTimer -= dt;
        if (coinSpawnTimer <= 0f) {
            spawnCoinLine();
            coinSpawnTimer = 1.8f + rng.nextFloat() * 1.9f;
        }

        // Power-up spawning
        powerUpSpawnTimer -= dt;
        if (powerUpSpawnTimer <= 0f) {
            spawnPowerUp();
            powerUpSpawnTimer = 9.0f + rng.nextFloat() * 6.5f;
        }
    }

    private void spawnTrafficWave(float difficulty) {
        boolean[] blocked = new boolean[LANE_COUNT];
        float safeTopZone = carHeight * 2.4f;
        for (RoadEntities.TrafficCar c : traffic) {
            if (!c.smashed && c.y < safeTopZone) {
                blocked[c.lane] = true;
            }
        }

        List<Integer> freeLanes = new ArrayList<>(LANE_COUNT);
        for (int i = 0; i < LANE_COUNT; i++) {
            if (!blocked[i]) freeLanes.add(i);
        }
        // Always preserve at least 1 open lane.
        if (freeLanes.size() <= 1) return;

        int maxInWave = (difficulty > 0.35f && rng.nextFloat() < 0.32f + difficulty * 0.25f) ? 2 : 1;
        int allowed = Math.min(maxInWave, freeLanes.size() - 1);

        for (int n = 0; n < allowed; n++) {
            int pickIdx = rng.nextInt(freeLanes.size());
            int lane = freeLanes.remove(pickIdx);
            RoadEntities.TrafficCar c = new RoadEntities.TrafficCar();
            c.lane = lane;
            c.x = getLaneCenter(lane);
            c.y = -carHeight * (1.2f + n * 0.65f + rng.nextFloat() * 0.4f);

            float tRoll = rng.nextFloat();
            if (tRoll < 0.14f) {
                c.type = RoadEntities.TYPE_POLICE;
                c.bodyColor = Color.rgb(15, 23, 42);
                c.darkColor = Color.rgb(2, 6, 23);
                c.width = carWidth * 0.98f;
                c.height = carHeight * 1.00f;
                c.speedFactor = 0.66f + rng.nextFloat() * 0.12f;
            } else if (tRoll < 0.30f) {
                c.type = RoadEntities.TYPE_VAN;
                c.bodyColor = Color.rgb(241, 245, 249);
                c.darkColor = Color.rgb(148, 163, 184);
                c.width = carWidth * 1.04f;
                c.height = carHeight * 1.22f;
                c.speedFactor = 0.46f + rng.nextFloat() * 0.10f;
            } else if (tRoll < 0.50f) {
                c.type = RoadEntities.TYPE_TAXI;
                c.bodyColor = Color.rgb(250, 204, 21);
                c.darkColor = Color.rgb(161, 98, 7);
                c.width = carWidth * 0.96f;
                c.height = carHeight * 0.98f;
                c.speedFactor = 0.56f + rng.nextFloat() * 0.14f;
            } else if (tRoll < 0.72f) {
                c.type = RoadEntities.TYPE_MUSCLE;
                int[] pal = TRAFFIC_COLORS[rng.nextInt(TRAFFIC_COLORS.length)];
                c.bodyColor = pal[0];
                c.darkColor = pal[1];
                c.width = carWidth * 0.96f;
                c.height = carHeight * 0.96f;
                c.speedFactor = 0.62f + rng.nextFloat() * 0.16f;
            } else {
                c.type = RoadEntities.TYPE_SEDAN;
                int[] pal = TRAFFIC_COLORS[rng.nextInt(TRAFFIC_COLORS.length)];
                c.bodyColor = pal[0];
                c.darkColor = pal[1];
                c.width = carWidth * 0.94f;
                c.height = carHeight * 0.94f;
                c.speedFactor = 0.52f + rng.nextFloat() * 0.16f;
            }
            traffic.add(c);
        }
    }

    private void spawnCoinLine() {
        int lane = rng.nextInt(LANE_COUNT);
        float x = getLaneCenter(lane);
        int count = 3 + rng.nextInt(3);
        float spacing = carHeight * 0.62f;
        for (int i = 0; i < count; i++) {
            RoadEntities.Coin coin = new RoadEntities.Coin();
            coin.x = x;
            coin.y = -dp(40) - i * spacing;
            coin.radius = dp(13);
            coin.phase = i * 0.45f;
            coins.add(coin);
        }
    }

    private void spawnPowerUp() {
        int lane = rng.nextInt(LANE_COUNT);
        RoadEntities.PowerUp p = new RoadEntities.PowerUp();
        float r = rng.nextFloat();
        p.type = r < 0.36f ? RoadEntities.POWER_NITRO : (r < 0.70f ? RoadEntities.POWER_SHIELD : RoadEntities.POWER_MAGNET);
        p.x = getLaneCenter(lane);
        p.y = -dp(50);
        p.radius = dp(19);
        p.phase = rng.nextFloat() * 6.28f;
        powerUps.add(p);
    }

    private void updateSkids(float dt, float currentSpeed) {
        for (Iterator<RoadEntities.SkidMark> it = skids.iterator(); it.hasNext(); ) {
            RoadEntities.SkidMark s = it.next();
            s.y += currentSpeed * dt;
            s.alpha -= dt * 0.9f;
            if (s.alpha <= 0f || s.y > viewH + dp(40)) {
                it.remove();
            }
        }
    }

    private void updateCoins(float dt, float currentSpeed) {
        float pickupDist = carWidth * 0.62f + dp(14);
        float magnetRadius = roadWidth * 0.56f;
        for (Iterator<RoadEntities.Coin> it = coins.iterator(); it.hasNext(); ) {
            RoadEntities.Coin c = it.next();
            c.phase += dt * 5.2f;
            c.y += currentSpeed * dt;

            float dx = playerX - c.x;
            float dy = playerY - c.y;
            float distSq = dx * dx + dy * dy;

            if (magnetTimer > 0f && distSq < magnetRadius * magnetRadius) {
                float dist = (float) Math.sqrt(Math.max(1f, distSq));
                float pull = dp(620) * dt;
                c.x += (dx / dist) * pull;
                c.y += (dy / dist) * pull;
                dx = playerX - c.x;
                dy = playerY - c.y;
                distSq = dx * dx + dy * dy;
            }

            if (distSq < pickupDist * pickupDist) {
                runCoins += 1;
                scoreFloat += 15f;
                nitroCharge = Math.min(1.0f, nitroCharge + 0.06f);
                sound.playCoin(combo);
                spawnBurst(c.x, c.y, Color.rgb(250, 204, 21), 7, dp(160));
                addPopup("+15", c.x, c.y - dp(16), Color.rgb(254, 240, 138), 0.9f);
                it.remove();
            } else if (c.y > viewH + dp(60)) {
                it.remove();
            }
        }
    }

    private void updatePowerUps(float dt, float currentSpeed) {
        float pickupDist = carWidth * 0.68f + dp(20);
        for (Iterator<RoadEntities.PowerUp> it = powerUps.iterator(); it.hasNext(); ) {
            RoadEntities.PowerUp p = it.next();
            p.phase += dt * 4.5f;
            p.y += currentSpeed * 0.88f * dt;

            float dx = playerX - p.x;
            float dy = playerY - p.y;
            if (dx * dx + dy * dy < pickupDist * pickupDist) {
                sound.playPowerUp();
                if (p.type == RoadEntities.POWER_NITRO) {
                    nitroCharge = 1.0f;
                    activateNitro();
                } else if (p.type == RoadEntities.POWER_SHIELD) {
                    shieldTimer = 9.0f;
                    spawnRing(playerX, playerY, Color.rgb(56, 189, 248));
                    addPopup("ЩИТ!", playerX, playerY - carHeight * 0.6f, Color.rgb(56, 189, 248), 1.15f);
                } else {
                    magnetTimer = 9.0f;
                    spawnRing(playerX, playerY, Color.rgb(244, 114, 182));
                    addPopup("МАГНІТ!", playerX, playerY - carHeight * 0.6f, Color.rgb(244, 114, 182), 1.15f);
                }
                it.remove();
            } else if (p.y > viewH + dp(80)) {
                it.remove();
            }
        }
    }

    private void activateNitro() {
        if (nitroCharge < 0.99f && nitroTimer <= 0f) return;
        nitroCharge = 0f;
        nitroTimer = 4.2f;
        sound.playNitro();
        triggerShake(0.28f, dp(7));
        flash(Color.rgb(56, 189, 248), 0.25f);
        spawnRing(playerX, playerY, Color.rgb(251, 146, 60));
        addPopup("НІТРО!", playerX, playerY - carHeight * 0.65f, Color.rgb(251, 146, 60), 1.3f);
    }

    private void updateTraffic(float dt, float currentSpeed) {
        // Slight hitbox forgiveness feels much fairer on touchscreens.
        float pHalfW = carWidth * 0.37f;
        float pHalfH = carHeight * 0.40f;

        for (Iterator<RoadEntities.TrafficCar> it = traffic.iterator(); it.hasNext(); ) {
            RoadEntities.TrafficCar c = it.next();
            if (c.smashed) {
                c.x += c.smashVx * dt;
                c.y += c.smashVy * dt;
                c.smashRot += c.smashSpin * dt;
                if (c.y > viewH + dp(200) || c.y < -dp(300) || c.x < -dp(200) || c.x > viewW + dp(200)) {
                    it.remove();
                }
                continue;
            }

            float relativeSpeed = currentSpeed * (1.0f - c.speedFactor * 0.58f);
            c.y += relativeSpeed * dt;

            float cHalfW = c.width * 0.39f;
            float cHalfH = c.height * 0.42f;
            float dx = Math.abs(playerX - c.x);
            float dy = Math.abs(playerY - c.y);

            if (dx < (pHalfW + cHalfW) && dy < (pHalfH + cHalfH)) {
                if (nitroTimer > 0f) {
                    // Smash right through traffic during Nitro!
                    smashCar(c, 100);
                    scoreFloat += 100f;
                    continue;
                } else if (shieldTimer > 0f) {
                    shieldTimer = 0f;
                    invincibleTimer = 1.0f;
                    sound.playShieldBreak();
                    smashCar(c, 0);
                    triggerShake(0.32f, dp(11));
                    flash(Color.rgb(56, 189, 248), 0.35f);
                    spawnRing(playerX, playerY, Color.rgb(56, 189, 248));
                    addPopup("ЩИТ ВРЯТУВАВ!", playerX, playerY - carHeight * 0.6f, Color.rgb(125, 211, 252), 1.15f);
                    continue;
                } else if (invincibleTimer <= 0f) {
                    triggerGameOver(c);
                    return;
                }
            }

            // Near-miss bonus when squeezing past a car!
            if (!c.nearMissed && c.y > playerY + pHalfH * 0.4f && c.y < playerY + carHeight * 1.15f) {
                float nearDist = (pHalfW + cHalfW) + laneWidth * 0.32f;
                if (dx < nearDist) {
                    c.nearMissed = true;
                    nearMissCount++;
                    combo = Math.min(5, combo + 1);
                    comboTimer = 3.2f;
                    int bonus = 50 * combo;
                    scoreFloat += bonus;
                    nitroCharge = Math.min(1.0f, nitroCharge + 0.14f);
                    sound.playNearMiss(combo);
                    spawnBurst((playerX + c.x) * 0.5f, playerY, Color.rgb(251, 191, 36), 8, dp(190));
                    String label = combo > 1 ? ("МАЙЖЕ! +" + bonus + " x" + combo) : ("МАЙЖЕ! +" + bonus);
                    addPopup(label, playerX, playerY - carHeight * 0.55f, Color.rgb(56, 189, 248), 1.05f);
                }
            }

            if (c.y > viewH + carHeight * 1.6f) {
                it.remove();
            }
        }
    }

    private void smashCar(RoadEntities.TrafficCar c, int bonusPoints) {
        c.smashed = true;
        float pushDir = c.x >= playerX ? 1f : -1f;
        if (Math.abs(c.x - playerX) < dp(6)) {
            pushDir = rng.nextBoolean() ? 1f : -1f;
        }
        c.smashVx = pushDir * (dp(380) + rng.nextFloat() * dp(180));
        c.smashVy = -dp(260) - rng.nextFloat() * dp(180);
        c.smashSpin = pushDir * (380f + rng.nextFloat() * 240f);
        spawnBurst(c.x, c.y, Color.rgb(251, 146, 60), 16, dp(290));
        triggerShake(0.18f, dp(8));
        if (bonusPoints > 0) {
            sound.playShieldBreak();
            addPopup("ТАРАН! +" + bonusPoints, c.x, c.y - dp(20), Color.rgb(251, 146, 60), 1.1f);
        }
    }

    private void triggerGameOver(RoadEntities.TrafficCar hitCar) {
        state = GameState.GAME_OVER;
        sound.playCrash();
        triggerShake(0.55f, dp(18));
        flash(Color.rgb(239, 68, 68), 0.55f);

        float midX = (playerX + hitCar.x) * 0.5f;
        float midY = (playerY + hitCar.y) * 0.5f;
        spawnBurst(midX, midY, Color.rgb(251, 146, 60), 28, dp(340));
        spawnBurst(midX, midY, Color.rgb(239, 68, 68), 18, dp(260));
        spawnBurst(midX, midY, Color.rgb(254, 240, 138), 14, dp(210));
        spawnRing(midX, midY, Color.rgb(251, 146, 60));

        smashCar(hitCar, 0);

        int prevBest = saveData.getBestScore();
        isNewBest = score > prevBest;
        saveData.setBestScore(score);
        saveData.setBestDistance((int) distanceMeters);
        saveData.addCoins(runCoins);
    }

    private void addSkid(float x, float y) {
        if (skids.size() > 70) skids.remove(0);
        RoadEntities.SkidMark s = new RoadEntities.SkidMark();
        s.x = x;
        s.y = y;
        s.width = dp(6);
        s.height = dp(18);
        s.alpha = 0.45f;
        skids.add(s);
    }

    private void spawnFlame(float x, float y) {
        RoadEntities.Particle p = new RoadEntities.Particle();
        p.x = x + (rng.nextFloat() - 0.5f) * dp(6);
        p.y = y;
        p.vx = (rng.nextFloat() - 0.5f) * dp(35);
        p.vy = dp(220) + rng.nextFloat() * dp(180);
        p.maxLife = 0.22f + rng.nextFloat() * 0.12f;
        p.life = p.maxLife;
        p.size = dp(8) + rng.nextFloat() * dp(6);
        p.color = rng.nextBoolean() ? Color.rgb(56, 189, 248) : Color.rgb(251, 146, 60);
        particles.add(p);
    }

    private void spawnBurst(float x, float y, int color, int count, float maxSpeed) {
        for (int i = 0; i < count; i++) {
            double ang = rng.nextDouble() * Math.PI * 2.0;
            float spd = maxSpeed * (0.25f + rng.nextFloat() * 0.75f);
            RoadEntities.Particle p = new RoadEntities.Particle();
            p.x = x;
            p.y = y;
            p.vx = (float) Math.cos(ang) * spd;
            p.vy = (float) Math.sin(ang) * spd;
            p.maxLife = 0.35f + rng.nextFloat() * 0.35f;
            p.life = p.maxLife;
            p.size = dp(4) + rng.nextFloat() * dp(6);
            p.color = color;
            particles.add(p);
        }
    }

    private void spawnRing(float x, float y, int color) {
        RoadEntities.Particle p = new RoadEntities.Particle();
        p.x = x;
        p.y = y;
        p.maxLife = 0.45f;
        p.life = 0.45f;
        p.size = carWidth * 0.45f;
        p.color = color;
        p.ring = true;
        particles.add(p);
    }

    private void addPopup(String text, float x, float y, int color, float scale) {
        RoadEntities.FloatingText ft = new RoadEntities.FloatingText();
        ft.text = text;
        ft.x = Math.max(dp(64), Math.min(viewW - dp(64), x));
        ft.y = y;
        ft.vy = -dp(72);
        ft.maxLife = 0.95f;
        ft.life = 0.95f;
        ft.color = color;
        ft.scale = scale;
        popups.add(ft);
    }

    private void updateParticles(float dt) {
        for (Iterator<RoadEntities.Particle> it = particles.iterator(); it.hasNext(); ) {
            RoadEntities.Particle p = it.next();
            p.life -= dt;
            if (p.life <= 0f) {
                it.remove();
                continue;
            }
            if (p.ring) {
                p.size += dp(320) * dt;
            } else {
                p.x += p.vx * dt;
                p.y += p.vy * dt;
                p.vx *= 0.94f;
                p.vy *= 0.94f;
            }
        }
    }

    private void updatePopups(float dt) {
        for (Iterator<RoadEntities.FloatingText> it = popups.iterator(); it.hasNext(); ) {
            RoadEntities.FloatingText ft = it.next();
            ft.life -= dt;
            ft.y += ft.vy * dt;
            ft.vy *= 0.95f;
            if (ft.life <= 0f) {
                it.remove();
            }
        }
    }

    private void triggerShake(float duration, float power) {
        shakeTimer = Math.max(shakeTimer, duration);
        shakePower = Math.max(shakePower, power);
    }

    private void flash(int color, float alpha) {
        flashColor = color;
        flashAlpha = alpha;
    }

    // ======================
    // Touch Handling
    // ======================

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int idx = event.getActionIndex();
        float tx = event.getX(idx);
        float ty = event.getY(idx);

        synchronized (this) {
            if (action == MotionEvent.ACTION_DOWN) {
                if (btnSound.contains(tx, ty) && (state == GameState.MENU || state == GameState.PLAYING)) {
                    boolean next = !sound.isEnabled();
                    sound.setEnabled(next);
                    saveData.setSoundEnabled(next);
                    if (next) sound.playClick();
                    return true;
                }

                if (state == GameState.MENU) {
                    handleMenuTouch(tx, ty);
                    return true;
                }
                if (state == GameState.PAUSED) {
                    if (btnResume.contains(tx, ty)) {
                        sound.playClick();
                        state = GameState.PLAYING;
                    } else if (btnRestart.contains(tx, ty)) {
                        sound.playClick();
                        resetGame();
                    } else if (btnMenu.contains(tx, ty)) {
                        sound.playClick();
                        state = GameState.MENU;
                    }
                    return true;
                }
                if (state == GameState.GAME_OVER) {
                    if (btnRestart.contains(tx, ty)) {
                        sound.playClick();
                        resetGame();
                    } else if (btnMenu.contains(tx, ty)) {
                        sound.playClick();
                        state = GameState.MENU;
                    }
                    return true;
                }

                // === PLAYING ===
                if (btnPause.contains(tx, ty)) {
                    sound.playClick();
                    state = GameState.PAUSED;
                    return true;
                }
                if (nitroCharge >= 0.99f && btnNitro.contains(tx, ty)) {
                    activateNitro();
                    return true;
                }

                activePointerId = event.getPointerId(idx);
                dragStartX = tx;
                dragStartPlayerX = playerX;
                isDragging = false;
                lastTouchDownX = tx;
                lastTouchDownY = ty;
                lastTouchDownMs = System.currentTimeMillis();
                // Hold left/right side steers smoothly even before dragging!
                steerButtonDir = (tx < viewW * 0.5f) ? -1 : 1;
                return true;
            }

            if (action == MotionEvent.ACTION_POINTER_DOWN && state == GameState.PLAYING) {
                if (nitroCharge >= 0.99f && btnNitro.contains(tx, ty)) {
                    activateNitro();
                }
                return true;
            }

            if (action == MotionEvent.ACTION_MOVE && state == GameState.PLAYING && activePointerId != -1) {
                int pIdx = event.findPointerIndex(activePointerId);
                if (pIdx >= 0) {
                    float mx = event.getX(pIdx);
                    float delta = mx - dragStartX;
                    if (Math.abs(delta) > dp(10)) {
                        isDragging = true;
                        steerButtonDir = 0;
                    }
                    if (isDragging) {
                        targetPlayerX = dragStartPlayerX + delta * 1.15f;
                    }
                }
                return true;
            }

            if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
                && state == GameState.PLAYING) {
                long heldMs = System.currentTimeMillis() - lastTouchDownMs;
                if (!isDragging && heldMs < 190 && Math.abs(tx - lastTouchDownX) < dp(18) && Math.abs(ty - lastTouchDownY) < dp(18)) {
                    // Quick tap nudges directly by one lane toward the tapped side.
                    float step = laneWidth * 0.96f;
                    targetPlayerX = playerX + (tx < viewW * 0.5f ? -step : step);
                }
                activePointerId = -1;
                isDragging = false;
                steerButtonDir = 0;
                return true;
            }
        }
        return true;
    }

    private void handleMenuTouch(float tx, float ty) {
        if (btnCarPrev.contains(tx, ty)) {
            sound.playClick();
            selectedCarIndex = clampCarIndex(selectedCarIndex - 1);
            if (saveData.isCarUnlocked(selectedCarIndex)) {
                saveData.setSelectedCar(selectedCarIndex);
            }
            return;
        }
        if (btnCarNext.contains(tx, ty)) {
            sound.playClick();
            selectedCarIndex = clampCarIndex(selectedCarIndex + 1);
            if (saveData.isCarUnlocked(selectedCarIndex)) {
                saveData.setSelectedCar(selectedCarIndex);
            }
            return;
        }
        if (!saveData.isCarUnlocked(selectedCarIndex) && btnBuyCar.contains(tx, ty)) {
            CarPalette pal = CarPalette.CARS[selectedCarIndex];
            if (saveData.spendCoins(pal.cost)) {
                saveData.unlockCar(selectedCarIndex);
                saveData.setSelectedCar(selectedCarIndex);
                sound.playPowerUp();
                spawnBurst(viewW * 0.5f, viewH * 0.50f, pal.accentColor, 20, dp(240));
            } else {
                sound.playShieldBreak();
            }
            return;
        }
        if (btnPlay.contains(tx, ty)) {
            if (!saveData.isCarUnlocked(selectedCarIndex)) {
                selectedCarIndex = saveData.getSelectedCar();
                if (!saveData.isCarUnlocked(selectedCarIndex)) selectedCarIndex = 0;
            }
            sound.playClick();
            resetGame();
        }
    }

    // ======================
    // Rendering
    // ======================

    private float getNightFactor() {
        // Smoothly cycles Day -> Sunset -> Night -> Day every ~1600m.
        if (state == GameState.MENU) return 0.15f;
        float cycle = (distanceMeters % 1600f) / 1600f;
        if (cycle < 0.35f) return 0f;
        if (cycle < 0.50f) return (cycle - 0.35f) / 0.15f;
        if (cycle < 0.85f) return 1f;
        return 1f - (cycle - 0.85f) / 0.15f;
    }

    private int blendColor(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ra = Color.red(a), ga = Color.green(a), ba = Color.blue(a);
        int rb = Color.red(b), gb = Color.green(b), bb = Color.blue(b);
        return Color.rgb(
            (int) (ra + (rb - ra) * t),
            (int) (ga + (gb - ga) * t),
            (int) (ba + (bb - ba) * t)
        );
    }

    private void drawFrame() {
        Canvas canvas = null;
        try {
            canvas = holder.lockCanvas();
            if (canvas == null) return;

            canvas.save();
            if (shakeTimer > 0f) {
                float sx = (rng.nextFloat() * 2f - 1f) * shakePower * (shakeTimer / 0.35f);
                float sy = (rng.nextFloat() * 2f - 1f) * shakePower * (shakeTimer / 0.35f);
                canvas.translate(sx, sy);
            }

            float night = getNightFactor();
            drawEnvironment(canvas, night);
            drawRoad(canvas, night);
            drawSkids(canvas);
            drawCoins(canvas);
            drawPowerUps(canvas);

            // Traffic cars
            for (RoadEntities.TrafficCar c : traffic) {
                drawTrafficCar(canvas, c, night);
            }

            // Player car (hide on menu because we show it bigger in the garage showcase)
            if (state != GameState.MENU) {
                drawPlayerCar(canvas, playerX, playerY, carWidth, carHeight, playerTilt, selectedCarIndex, night);
            }

            drawParticles(canvas);
            drawScenery(canvas, night);

            // Subtle ambient tint at night + speed lines on nitro
            if (night > 0.01f) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb((int) (night * 78), 10, 18, 42));
                canvas.drawRect(0, 0, viewW, viewH, paint);
            }
            if (nitroTimer > 0f && state == GameState.PLAYING) {
                drawSpeedLines(canvas);
            }

            drawPopups(canvas);

            // Screen flash
            if (flashAlpha > 0.01f) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb((int) (flashAlpha * 255),
                    Color.red(flashColor), Color.green(flashColor), Color.blue(flashColor)));
                canvas.drawRect(0, 0, viewW, viewH, paint);
            }

            canvas.restore();

            // UI overlays (not shaken)
            if (state == GameState.MENU) {
                drawMenuOverlay(canvas, night);
            } else if (state == GameState.PLAYING) {
                drawHud(canvas);
            } else if (state == GameState.PAUSED) {
                drawHud(canvas);
                drawPauseOverlay(canvas);
            } else if (state == GameState.GAME_OVER) {
                drawHud(canvas);
                drawGameOverOverlay(canvas);
            }
        } catch (Throwable ignored) {
            // Protect render thread if surface dies mid-frame.
        } finally {
            if (canvas != null) {
                try {
                    holder.unlockCanvasAndPost(canvas);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void drawEnvironment(Canvas canvas, float night) {
        int grassDay = Color.rgb(34, 139, 76);
        int grassNight = Color.rgb(15, 42, 34);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(blendColor(grassDay, grassNight, night));
        canvas.drawRect(0, 0, viewW, viewH, paint);

        // Subtle mowed grass stripes for sense of speed.
        int stripeColor = blendColor(Color.rgb(40, 152, 84), Color.rgb(19, 51, 41), night);
        paint.setColor(stripeColor);
        float band = dp(90);
        for (float y = -band + (scrollOffset % (band * 2f)); y < viewH + band; y += band * 2f) {
            canvas.drawRect(0, y, roadLeft, y + band, paint);
            canvas.drawRect(roadRight, y, viewW, y + band, paint);
        }
    }

    private void drawRoad(Canvas canvas, float night) {
        // Gravel shoulder
        float shoulder = dp(16);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(blendColor(Color.rgb(148, 140, 124), Color.rgb(42, 46, 56), night));
        canvas.drawRect(roadLeft - shoulder, 0, roadRight + shoulder, viewH, paint);

        // Asphalt surface
        int roadBase = blendColor(Color.rgb(51, 58, 69), Color.rgb(26, 31, 42), night);
        paint.setColor(roadBase);
        canvas.drawRect(roadLeft, 0, roadRight, viewH, paint);

        // Subtle asphalt edge shading
        paint.setColor(Color.argb(40, 0, 0, 0));
        canvas.drawRect(roadLeft, 0, roadLeft + dp(8), viewH, paint);
        canvas.drawRect(roadRight - dp(8), 0, roadRight, viewH, paint);

        // Racing red/white rumble curbs
        float curbW = dp(9);
        float curbLen = dp(45);
        int redCurb = blendColor(Color.rgb(220, 38, 38), Color.rgb(153, 27, 27), night);
        int whiteCurb = blendColor(Color.rgb(241, 245, 249), Color.rgb(148, 163, 184), night);
        for (float y = -curbLen * 2f + (scrollOffset % (curbLen * 2f)); y < viewH + curbLen; y += curbLen) {
            boolean alt = Math.floor((y - scrollOffset) / curbLen) % 2 == 0;
            paint.setColor(alt ? redCurb : whiteCurb);
            canvas.drawRect(roadLeft - curbW, y, roadLeft, y + curbLen, paint);
            canvas.drawRect(roadRight, y, roadRight + curbW, y + curbLen, paint);
        }

        // Solid outer white lane lines
        paint.setColor(blendColor(Color.rgb(241, 245, 249), Color.rgb(180, 195, 215), night));
        canvas.drawRect(roadLeft + dp(6), 0, roadLeft + dp(10), viewH, paint);
        canvas.drawRect(roadRight - dp(10), 0, roadRight - dp(6), viewH, paint);

        // Dashed lane dividers
        float dashPeriod = dp(90);
        float dashLen = dp(44);
        float dashW = dp(5);
        for (int lane = 1; lane < LANE_COUNT; lane++) {
            float lx = roadLeft + lane * laneWidth;
            // Double yellow center line feels highway-authentic.
            if (lane == 2) {
                paint.setColor(blendColor(Color.rgb(250, 204, 21), Color.rgb(202, 138, 4), night));
                canvas.drawRect(lx - dp(5), 0, lx - dp(1.5f), viewH, paint);
                canvas.drawRect(lx + dp(1.5f), 0, lx + dp(5), viewH, paint);
            } else {
                paint.setColor(blendColor(Color.argb(215, 241, 245, 249), Color.argb(175, 148, 163, 184), night));
                for (float y = -dashPeriod + (scrollOffset % dashPeriod); y < viewH + dashPeriod; y += dashPeriod) {
                    canvas.drawRoundRect(lx - dashW * 0.5f, y, lx + dashW * 0.5f, y + dashLen, dp(2), dp(2), paint);
                }
            }
        }
    }

    private void drawSkids(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        for (RoadEntities.SkidMark s : skids) {
            paint.setColor(Color.argb((int) (Math.max(0f, s.alpha) * 255), 15, 23, 42));
            canvas.drawRect(s.x - s.width * 0.5f, s.y - s.height * 0.5f, s.x + s.width * 0.5f, s.y + s.height * 0.5f, paint);
        }
    }

    private void drawScenery(Canvas canvas, float night) {
        for (RoadEntities.SceneryProp p : scenery) {
            if (p.kind == 2) {
                // Street lamp
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(71, 85, 105));
                canvas.drawCircle(p.x, p.y, dp(4), paint);
                float armX = p.rightSide ? p.x - dp(16) : p.x + dp(16);
                paint.setStrokeWidth(dp(2.6f));
                paint.setColor(Color.rgb(100, 116, 139));
                canvas.drawLine(p.x, p.y, armX, p.y, paint);
                if (night > 0.15f) {
                    paint.setColor(Color.argb((int) (night * 95), 254, 240, 138));
                    canvas.drawCircle(armX, p.y, dp(38), paint);
                    paint.setColor(Color.argb((int) (night * 220), 254, 249, 195));
                    canvas.drawCircle(armX, p.y, dp(5), paint);
                }
                continue;
            }

            // Ground shadow
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(65, 0, 0, 0));
            canvas.drawCircle(p.x + dp(5), p.y + dp(6), p.size * 0.92f, paint);

            if (p.kind == 0) {
                // Pine tree layered circles
                int outer = blendColor(Color.rgb(20, 83, 45), Color.rgb(9, 34, 26), night);
                int mid = blendColor(Color.rgb(22, 101, 52), Color.rgb(12, 46, 33), night);
                int inner = blendColor(Color.rgb(21, 128, 61), Color.rgb(16, 58, 41), night);
                paint.setColor(outer);
                canvas.drawCircle(p.x, p.y, p.size, paint);
                paint.setColor(mid);
                canvas.drawCircle(p.x - p.size * 0.1f, p.y - p.size * 0.1f, p.size * 0.72f, paint);
                paint.setColor(inner);
                canvas.drawCircle(p.x - p.size * 0.16f, p.y - p.size * 0.16f, p.size * 0.42f, paint);
            } else if (p.kind == 1) {
                // Lush round tree
                int base = p.tint == 0 ? Color.rgb(34, 150, 74) : (p.tint == 1 ? Color.rgb(74, 165, 65) : Color.rgb(26, 132, 86));
                int top = blendColor(base, Color.rgb(14, 52, 36), night);
                paint.setColor(blendColor(Color.rgb(22, 101, 52), Color.rgb(10, 35, 25), night));
                canvas.drawCircle(p.x, p.y, p.size * 0.95f, paint);
                paint.setColor(top);
                canvas.drawCircle(p.x - p.size * 0.12f, p.y - p.size * 0.14f, p.size * 0.76f, paint);
            } else {
                // Bush
                paint.setColor(blendColor(Color.rgb(22, 118, 56), Color.rgb(10, 40, 28), night));
                canvas.drawCircle(p.x, p.y, p.size * 0.85f, paint);
                canvas.drawCircle(p.x + p.size * 0.45f, p.y + p.size * 0.2f, p.size * 0.55f, paint);
            }
        }
    }

    private void drawCoins(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        for (RoadEntities.Coin c : coins) {
            float spinW = Math.max(0.28f, (float) Math.abs(Math.cos(c.phase)));
            float r = c.radius;

            // Soft glow
            paint.setColor(Color.argb(65, 250, 204, 21));
            canvas.drawCircle(c.x, c.y, r * 1.45f, paint);

            // Outer rim
            paint.setColor(Color.rgb(202, 138, 4));
            canvas.drawOval(c.x - r * spinW, c.y - r, c.x + r * spinW, c.y + r, paint);

            // Bright gold face
            paint.setColor(Color.rgb(250, 204, 21));
            canvas.drawOval(c.x - r * 0.78f * spinW, c.y - r * 0.78f, c.x + r * 0.78f * spinW, c.y + r * 0.78f, paint);

            // Highlight
            paint.setColor(Color.rgb(254, 249, 195));
            canvas.drawOval(c.x - r * 0.35f * spinW, c.y - r * 0.52f, c.x + r * 0.25f * spinW, c.y - r * 0.08f, paint);
        }
    }

    private void drawPowerUps(Canvas canvas) {
        for (RoadEntities.PowerUp p : powerUps) {
            float pulse = 1.0f + (float) Math.sin(p.phase) * 0.09f;
            float r = p.radius * pulse;
            int color;
            String icon;
            if (p.type == RoadEntities.POWER_NITRO) {
                color = Color.rgb(251, 146, 60);
                icon = "N";
            } else if (p.type == RoadEntities.POWER_SHIELD) {
                color = Color.rgb(56, 189, 248);
                icon = "S";
            } else {
                color = Color.rgb(244, 114, 182);
                icon = "M";
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(70, Color.red(color), Color.green(color), Color.blue(color)));
            canvas.drawCircle(p.x, p.y, r * 1.48f, paint);

            paint.setColor(Color.rgb(15, 23, 42));
            canvas.drawCircle(p.x, p.y, r, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3.2f));
            paint.setColor(color);
            canvas.drawCircle(p.x, p.y, r, paint);

            textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(r * 1.15f);
            textPaint.setColor(color);
            canvas.drawText(icon, p.x, p.y + r * 0.39f, textPaint);
        }
    }

    private void drawPlayerCar(Canvas canvas, float x, float y, float w, float h, float tiltDeg, int carIdx, float night) {
        CarPalette pal = CarPalette.CARS[clampCarIndex(carIdx)];

        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(tiltDeg);

        // Headlight beams at night (or subtle during dusk)
        if (night > 0.08f) {
            tmpPath.reset();
            tmpPath.moveTo(-w * 0.34f, -h * 0.45f);
            tmpPath.lineTo(-w * 0.95f, -h * 2.55f);
            tmpPath.lineTo(w * 0.95f, -h * 2.55f);
            tmpPath.lineTo(w * 0.34f, -h * 0.45f);
            tmpPath.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, -h * 0.45f, 0, -h * 2.55f,
                Color.argb((int) (night * 125), 254, 249, 195),
                Color.argb(0, 254, 249, 195),
                Shader.TileMode.CLAMP));
            canvas.drawPath(tmpPath, paint);
            paint.setShader(null);
        }

        // Nitro aura
        if (nitroTimer > 0f && state != GameState.MENU) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(85, 56, 189, 248));
            canvas.drawOval(-w * 0.72f, -h * 0.62f, w * 0.72f, h * 0.72f, paint);
        }

        // Shadow
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(115, 0, 0, 0));
        tmpRect.set(-w * 0.5f + dp(5), -h * 0.47f + dp(7), w * 0.5f + dp(5), h * 0.5f + dp(7));
        canvas.drawRoundRect(tmpRect, w * 0.24f, w * 0.24f, paint);

        // Tires
        paint.setColor(Color.rgb(15, 23, 42));
        float tw = w * 0.16f;
        float th = h * 0.22f;
        canvas.drawRoundRect(-w * 0.54f, -h * 0.34f, -w * 0.54f + tw, -h * 0.34f + th, dp(3), dp(3), paint);
        canvas.drawRoundRect(w * 0.54f - tw, -h * 0.34f, w * 0.54f, -h * 0.34f + th, dp(3), dp(3), paint);
        canvas.drawRoundRect(-w * 0.54f, h * 0.14f, -w * 0.54f + tw, h * 0.14f + th, dp(3), dp(3), paint);
        canvas.drawRoundRect(w * 0.54f - tw, h * 0.14f, w * 0.54f, h * 0.14f + th, dp(3), dp(3), paint);

        // Main body
        paint.setColor(pal.darkColor);
        tmpRect.set(-w * 0.48f, -h * 0.5f, w * 0.48f, h * 0.5f);
        canvas.drawRoundRect(tmpRect, w * 0.26f, w * 0.26f, paint);

        paint.setColor(pal.bodyColor);
        tmpRect.set(-w * 0.44f, -h * 0.47f, w * 0.44f, h * 0.44f);
        canvas.drawRoundRect(tmpRect, w * 0.22f, w * 0.22f, paint);

        // Twin racing stripes
        paint.setColor(pal.stripeColor);
        float sw = w * 0.085f;
        canvas.drawRect(-w * 0.13f, -h * 0.46f, -w * 0.13f + sw, h * 0.43f, paint);
        canvas.drawRect(w * 0.13f - sw, -h * 0.46f, w * 0.13f, h * 0.43f, paint);

        // Windshield
        paint.setColor(Color.rgb(15, 23, 42));
        tmpRect.set(-w * 0.36f, -h * 0.22f, w * 0.36f, h * 0.01f);
        canvas.drawRoundRect(tmpRect, w * 0.12f, w * 0.12f, paint);

        // Glass glint
        paint.setColor(Color.argb(115, 186, 230, 253));
        tmpPath.reset();
        tmpPath.moveTo(-w * 0.28f, -h * 0.18f);
        tmpPath.lineTo(-w * 0.08f, -h * 0.18f);
        tmpPath.lineTo(-w * 0.16f, -h * 0.03f);
        tmpPath.lineTo(-w * 0.32f, -h * 0.03f);
        tmpPath.close();
        canvas.drawPath(tmpPath, paint);

        // Cabin roof
        paint.setColor(pal.darkColor);
        tmpRect.set(-w * 0.34f, -h * 0.02f, w * 0.34f, h * 0.24f);
        canvas.drawRoundRect(tmpRect, w * 0.10f, w * 0.10f, paint);

        paint.setColor(pal.bodyColor);
        tmpRect.set(-w * 0.30f, h * 0.01f, w * 0.30f, h * 0.21f);
        canvas.drawRoundRect(tmpRect, w * 0.08f, w * 0.08f, paint);

        // Rear window
        paint.setColor(Color.rgb(15, 23, 42));
        tmpRect.set(-w * 0.30f, h * 0.24f, w * 0.30f, h * 0.35f);
        canvas.drawRoundRect(tmpRect, w * 0.08f, w * 0.08f, paint);

        // Rear spoiler
        paint.setColor(Color.rgb(15, 23, 42));
        canvas.drawRoundRect(-w * 0.48f, h * 0.38f, w * 0.48f, h * 0.47f, dp(4), dp(4), paint);
        paint.setColor(pal.accentColor);
        canvas.drawRect(-w * 0.44f, h * 0.41f, w * 0.44f, h * 0.44f, paint);

        // Headlights
        paint.setColor(Color.rgb(254, 249, 195));
        canvas.drawRoundRect(-w * 0.38f, -h * 0.48f, -w * 0.18f, -h * 0.41f, dp(3), dp(3), paint);
        canvas.drawRoundRect(w * 0.18f, -h * 0.48f, w * 0.38f, -h * 0.41f, dp(3), dp(3), paint);

        // Taillights
        paint.setColor(Color.rgb(239, 68, 68));
        canvas.drawRoundRect(-w * 0.38f, h * 0.45f, -w * 0.18f, h * 0.495f, dp(2), dp(2), paint);
        canvas.drawRoundRect(w * 0.18f, h * 0.45f, w * 0.38f, h * 0.495f, dp(2), dp(2), paint);

        // Side mirrors
        paint.setColor(pal.darkColor);
        canvas.drawOval(-w * 0.56f, -h * 0.14f, -w * 0.42f, -h * 0.04f, paint);
        canvas.drawOval(w * 0.42f, -h * 0.14f, w * 0.56f, -h * 0.04f, paint);

        // Shield bubble
        if (shieldTimer > 0f && state != GameState.MENU) {
            float blink = (shieldTimer < 2.5f && ((int) (worldTime * 10) % 2 == 0)) ? 0.25f : 1f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb((int) (45 * blink), 56, 189, 248));
            canvas.drawOval(-w * 0.72f, -h * 0.62f, w * 0.72f, h * 0.62f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3.5f));
            paint.setColor(Color.argb((int) (220 * blink), 125, 211, 252));
            canvas.drawOval(-w * 0.72f, -h * 0.62f, w * 0.72f, h * 0.62f, paint);
        }

        // Magnet ring
        if (magnetTimer > 0f && state != GameState.MENU) {
            float wave = (worldTime * 2.2f) % 1f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2.5f));
            paint.setColor(Color.argb((int) ((1f - wave) * 180), 244, 114, 182));
            float mr = w * (0.65f + wave * 0.85f);
            canvas.drawCircle(0, 0, mr, paint);
        }

        canvas.restore();
    }

    private void drawTrafficCar(Canvas canvas, RoadEntities.TrafficCar c, float night) {
        canvas.save();
        canvas.translate(c.x, c.y);
        if (c.smashed) {
            canvas.rotate(c.smashRot);
        }

        float w = c.width;
        float h = c.height;

        // Soft headlight beam for traffic at night
        if (night > 0.15f && !c.smashed) {
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, -h * 0.45f, 0, -h * 1.45f,
                Color.argb((int) (night * 75), 254, 249, 195),
                Color.argb(0, 254, 249, 195),
                Shader.TileMode.CLAMP));
            canvas.drawRect(-w * 0.42f, -h * 1.45f, w * 0.42f, -h * 0.45f, paint);
            paint.setShader(null);
        }

        // Shadow
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(105, 0, 0, 0));
        canvas.drawRoundRect(-w * 0.48f + dp(5), -h * 0.47f + dp(6), w * 0.48f + dp(5), h * 0.5f + dp(6), w * 0.22f, w * 0.22f, paint);

        // Tires
        paint.setColor(Color.rgb(15, 23, 42));
        float tw = w * 0.14f;
        float th = h * 0.20f;
        canvas.drawRoundRect(-w * 0.52f, -h * 0.32f, -w * 0.52f + tw, -h * 0.32f + th, dp(2), dp(2), paint);
        canvas.drawRoundRect(w * 0.52f - tw, -h * 0.32f, w * 0.52f, -h * 0.32f + th, dp(2), dp(2), paint);
        canvas.drawRoundRect(-w * 0.52f, h * 0.14f, -w * 0.52f + tw, h * 0.14f + th, dp(2), dp(2), paint);
        canvas.drawRoundRect(w * 0.52f - tw, h * 0.14f, w * 0.52f, h * 0.14f + th, dp(2), dp(2), paint);

        // Body
        paint.setColor(c.darkColor);
        canvas.drawRoundRect(-w * 0.47f, -h * 0.49f, w * 0.47f, h * 0.49f, w * 0.22f, w * 0.22f, paint);
        paint.setColor(c.bodyColor);
        canvas.drawRoundRect(-w * 0.43f, -h * 0.46f, w * 0.43f, h * 0.45f, w * 0.19f, w * 0.19f, paint);

        if (c.type == RoadEntities.TYPE_VAN) {
            // Large white roof cargo panel
            paint.setColor(Color.rgb(226, 232, 240));
            canvas.drawRoundRect(-w * 0.36f, -h * 0.20f, w * 0.36f, h * 0.41f, dp(6), dp(6), paint);
            paint.setColor(Color.rgb(15, 23, 42));
            canvas.drawRoundRect(-w * 0.36f, -h * 0.36f, w * 0.36f, -h * 0.22f, dp(5), dp(5), paint);
        } else {
            // Windshield
            paint.setColor(Color.rgb(15, 23, 42));
            canvas.drawRoundRect(-w * 0.35f, -h * 0.21f, w * 0.35f, h * 0.01f, w * 0.09f, w * 0.09f, paint);

            // Roof
            paint.setColor(c.type == RoadEntities.TYPE_POLICE ? Color.rgb(248, 250, 252) : c.darkColor);
            canvas.drawRoundRect(-w * 0.32f, -h * 0.02f, w * 0.32f, h * 0.24f, w * 0.08f, w * 0.08f, paint);

            // Rear glass
            paint.setColor(Color.rgb(15, 23, 42));
            canvas.drawRoundRect(-w * 0.30f, h * 0.25f, w * 0.30f, h * 0.36f, w * 0.06f, w * 0.06f, paint);

            if (c.type == RoadEntities.TYPE_TAXI) {
                paint.setColor(Color.rgb(15, 23, 42));
                canvas.drawRoundRect(-w * 0.18f, h * 0.06f, w * 0.18f, h * 0.16f, dp(3), dp(3), paint);
                paint.setColor(Color.rgb(254, 240, 138));
                canvas.drawRect(-w * 0.12f, h * 0.08f, w * 0.12f, h * 0.14f, paint);
            } else if (c.type == RoadEntities.TYPE_POLICE) {
                boolean flashRed = ((int) (worldTime * 8f) % 2 == 0);
                paint.setColor(flashRed ? Color.rgb(239, 68, 68) : Color.rgb(30, 64, 175));
                canvas.drawRoundRect(-w * 0.28f, h * 0.05f, -dp(2), h * 0.15f, dp(3), dp(3), paint);
                paint.setColor(flashRed ? Color.rgb(153, 27, 27) : Color.rgb(59, 130, 246));
                canvas.drawRoundRect(dp(2), h * 0.05f, w * 0.28f, h * 0.15f, dp(3), dp(3), paint);

                // Siren glow halo
                paint.setColor(flashRed ? Color.argb(85, 239, 68, 68) : Color.argb(85, 59, 130, 246));
                canvas.drawCircle(flashRed ? -w * 0.15f : w * 0.15f, h * 0.10f, w * 0.62f, paint);
            } else if (c.type == RoadEntities.TYPE_MUSCLE) {
                paint.setColor(Color.argb(200, 248, 250, 252));
                canvas.drawRect(-w * 0.06f, -h * 0.45f, w * 0.06f, -h * 0.22f, paint);
            }
        }

        // Taillights
        paint.setColor(Color.rgb(239, 68, 68));
        canvas.drawRoundRect(-w * 0.36f, h * 0.44f, -w * 0.16f, h * 0.49f, dp(2), dp(2), paint);
        canvas.drawRoundRect(w * 0.16f, h * 0.44f, w * 0.36f, h * 0.49f, dp(2), dp(2), paint);
        if (night > 0.2f) {
            paint.setColor(Color.argb((int) (night * 95), 239, 68, 68));
            canvas.drawCircle(-w * 0.26f, h * 0.47f, dp(11), paint);
            canvas.drawCircle(w * 0.26f, h * 0.47f, dp(11), paint);
        }

        // Headlights
        paint.setColor(Color.rgb(254, 249, 195));
        canvas.drawRoundRect(-w * 0.36f, -h * 0.48f, -w * 0.16f, -h * 0.42f, dp(2), dp(2), paint);
        canvas.drawRoundRect(w * 0.16f, -h * 0.48f, w * 0.36f, -h * 0.42f, dp(2), dp(2), paint);

        canvas.restore();
    }

    private void drawParticles(Canvas canvas) {
        for (RoadEntities.Particle p : particles) {
            float alpha = Math.max(0f, p.life / p.maxLife);
            if (p.ring) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(5) * alpha);
                paint.setColor(Color.argb((int) (alpha * 220),
                    Color.red(p.color), Color.green(p.color), Color.blue(p.color)));
                canvas.drawCircle(p.x, p.y, p.size, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb((int) (alpha * 255),
                    Color.red(p.color), Color.green(p.color), Color.blue(p.color)));
                canvas.drawCircle(p.x, p.y, p.size * (0.4f + alpha * 0.6f), paint);
            }
        }
    }

    private void drawSpeedLines(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.5f));
        paint.setColor(Color.argb(120, 224, 242, 254));
        for (int i = 0; i < 10; i++) {
            boolean right = i % 2 == 0;
            float x = right ? (viewW - dp(8) - rng.nextFloat() * dp(48)) : (dp(8) + rng.nextFloat() * dp(48));
            float y = rng.nextFloat() * viewH;
            canvas.drawLine(x, y, x, y + dp(65) + rng.nextFloat() * dp(75), paint);
        }
    }

    private void drawPopups(Canvas canvas) {
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);
        for (RoadEntities.FloatingText ft : popups) {
            float a = Math.max(0f, Math.min(1f, ft.life / ft.maxLife));
            float sz = dp(18) * ft.scale;
            textPaint.setTextSize(sz);
            textPaint.setColor(Color.argb((int) (a * 200), 15, 23, 42));
            canvas.drawText(ft.text, ft.x + dp(2), ft.y + dp(2), textPaint);
            textPaint.setColor(Color.argb((int) (a * 255),
                Color.red(ft.color), Color.green(ft.color), Color.blue(ft.color)));
            canvas.drawText(ft.text, ft.x, ft.y, textPaint);
        }
    }

    private void drawHud(Canvas canvas) {
        float pad = Math.min(viewW, viewH) * 0.045f;

        // Score pill (top-left)
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(175, 15, 23, 42));
        tmpRect.set(pad, pad + dp(6), pad + dp(148), pad + dp(64));
        canvas.drawRoundRect(tmpRect, dp(16), dp(16), paint);

        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextSize(dp(11));
        textPaint.setColor(Color.rgb(148, 163, 184));
        canvas.drawText("РАХУНОК", tmpRect.left + dp(14), tmpRect.top + dp(19), textPaint);

        textPaint.setTextSize(dp(23));
        textPaint.setColor(Color.WHITE);
        canvas.drawText(String.valueOf(score), tmpRect.left + dp(14), tmpRect.top + dp(47), textPaint);

        // Coins badge underneath score
        tmpRect.set(pad, tmpRect.bottom + dp(8), pad + dp(104), tmpRect.bottom + dp(38));
        paint.setColor(Color.argb(170, 15, 23, 42));
        canvas.drawRoundRect(tmpRect, dp(12), dp(12), paint);
        paint.setColor(Color.rgb(250, 204, 21));
        canvas.drawCircle(tmpRect.left + dp(16), tmpRect.centerY(), dp(7.5f), paint);
        textPaint.setTextSize(dp(15));
        textPaint.setColor(Color.rgb(254, 240, 138));
        canvas.drawText(String.valueOf(runCoins), tmpRect.left + dp(30), tmpRect.centerY() + dp(5.5f), textPaint);

        // Speed & distance compact badge (top center)
        int kmh = (int) (75 + (speed / Math.max(1f, baseSpeed)) * 85);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(13));
        textPaint.setColor(Color.argb(235, 255, 255, 255));
        canvas.drawText(kmh + " км/год • " + (int) distanceMeters + " м", viewW * 0.5f, pad + dp(84), textPaint);

        // Combo pill when active
        if (combo > 1) {
            textPaint.setTextSize(dp(15));
            textPaint.setColor(Color.rgb(56, 189, 248));
            canvas.drawText("КОМБО x" + combo, viewW * 0.5f, pad + dp(106), textPaint);
        }

        // Top-right sound & pause buttons
        drawSoundButton(canvas, btnSound);
        drawPauseButton(canvas, btnPause);

        // Bottom-left Nitro charge bar + Bottom-right NITRO trigger button
        float barW = Math.min(viewW * 0.42f, dp(165));
        float barH = dp(14);
        float barX = pad;
        float barY = viewH - pad * 1.4f - dp(22);

        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(dp(12));
        textPaint.setColor(Color.argb(225, 248, 250, 252));
        canvas.drawText(nitroTimer > 0f ? "ТУРБО!" : "НІТРО", barX, barY - dp(6), textPaint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(170, 15, 23, 42));
        canvas.drawRoundRect(barX, barY, barX + barW, barY + barH, dp(7), dp(7), paint);

        float fillRatio = nitroTimer > 0f ? (nitroTimer / 4.2f) : nitroCharge;
        if (fillRatio > 0.01f) {
            paint.setColor(nitroCharge >= 0.99f || nitroTimer > 0f
                ? Color.rgb(251, 146, 60)
                : Color.rgb(56, 189, 248));
            canvas.drawRoundRect(barX + dp(2), barY + dp(2),
                barX + dp(2) + (barW - dp(4)) * Math.min(1f, fillRatio),
                barY + barH - dp(2), dp(5), dp(5), paint);
        }

        // Active power-up mini bars above nitro bar
        float ay = barY - dp(32);
        if (shieldTimer > 0f) {
            drawActiveChip(canvas, barX, ay, "ЩИТ " + (int) Math.ceil(shieldTimer) + "с", Color.rgb(56, 189, 248));
            ay -= dp(26);
        }
        if (magnetTimer > 0f) {
            drawActiveChip(canvas, barX, ay, "МАГНІТ " + (int) Math.ceil(magnetTimer) + "с", Color.rgb(244, 114, 182));
        }

        // NITRO circular button
        boolean ready = nitroCharge >= 0.99f;
        float cx = btnNitro.centerX();
        float cy = btnNitro.centerY();
        float nr = btnNitro.width() * 0.5f;
        paint.setStyle(Paint.Style.FILL);
        if (ready) {
            float pulse = 1f + (float) Math.sin(worldTime * 8f) * 0.06f;
            paint.setColor(Color.argb(95, 251, 146, 60));
            canvas.drawCircle(cx, cy, nr * 1.18f * pulse, paint);
            paint.setColor(Color.rgb(234, 88, 12));
        } else {
            paint.setColor(Color.argb(140, 15, 23, 42));
        }
        canvas.drawCircle(cx, cy, nr, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3.5f));
        paint.setColor(ready ? Color.rgb(254, 215, 170) : Color.argb(150, 100, 116, 139));
        canvas.drawCircle(cx, cy, nr - dp(2), paint);

        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(14));
        textPaint.setColor(ready ? Color.WHITE : Color.rgb(148, 163, 184));
        canvas.drawText("НІТРО", cx, cy + dp(5), textPaint);
    }

    private void drawActiveChip(Canvas canvas, float x, float y, String label, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(180, 15, 23, 42));
        canvas.drawRoundRect(x, y - dp(16), x + dp(104), y + dp(6), dp(10), dp(10), paint);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(dp(11.5f));
        textPaint.setColor(color);
        canvas.drawText(label, x + dp(10), y - dp(1), textPaint);
    }

    private void drawSoundButton(Canvas canvas, RectF r) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(175, 15, 23, 42));
        canvas.drawRoundRect(r, dp(14), dp(14), paint);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(r.height() * 0.42f);
        textPaint.setColor(sound.isEnabled() ? Color.WHITE : Color.rgb(248, 113, 113));
        canvas.drawText(sound.isEnabled() ? "♪" : "✕", r.centerX(), r.centerY() + r.height() * 0.16f, textPaint);
    }

    private void drawPauseButton(Canvas canvas, RectF r) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(175, 15, 23, 42));
        canvas.drawRoundRect(r, dp(14), dp(14), paint);
        paint.setColor(Color.WHITE);
        float bw = r.width() * 0.13f;
        float bh = r.height() * 0.42f;
        float cx = r.centerX();
        float cy = r.centerY();
        canvas.drawRoundRect(cx - bw * 1.6f, cy - bh * 0.5f, cx - bw * 0.6f, cy + bh * 0.5f, dp(2), dp(2), paint);
        canvas.drawRoundRect(cx + bw * 0.6f, cy - bh * 0.5f, cx + bw * 1.6f, cy + bh * 0.5f, dp(2), dp(2), paint);
    }

    private void drawMenuOverlay(Canvas canvas, float night) {
        // Dark gradient scrim for crisp title readability
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, viewH,
            Color.argb(165, 9, 14, 28),
            Color.argb(205, 9, 14, 28),
            Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, viewW, viewH, paint);
        paint.setShader(null);

        drawSoundButton(canvas, btnSound);

        // Top stats bar: best score + total coins
        float pad = Math.min(viewW, viewH) * 0.045f;
        paint.setColor(Color.argb(185, 15, 23, 42));
        tmpRect.set(pad, pad + dp(6), pad + dp(122), pad + dp(50));
        canvas.drawRoundRect(tmpRect, dp(14), dp(14), paint);
        paint.setColor(Color.rgb(250, 204, 21));
        canvas.drawCircle(tmpRect.left + dp(18), tmpRect.centerY(), dp(8), paint);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(dp(17));
        textPaint.setColor(Color.rgb(254, 240, 138));
        canvas.drawText(String.valueOf(saveData.getTotalCoins()), tmpRect.left + dp(34), tmpRect.centerY() + dp(6), textPaint);

        // Game Title
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(Math.min(dp(50), viewW * 0.125f));
        textPaint.setColor(Color.rgb(15, 23, 42));
        canvas.drawText("ТУРБО ТРАСА", viewW * 0.5f + dp(3), viewH * 0.21f + dp(4), textPaint);
        textPaint.setColor(Color.WHITE);
        canvas.drawText("ТУРБО ТРАСА", viewW * 0.5f, viewH * 0.21f, textPaint);

        // Orange underline accent
        paint.setColor(Color.rgb(251, 146, 60));
        canvas.drawRoundRect(viewW * 0.26f, viewH * 0.228f, viewW * 0.74f, viewH * 0.228f + dp(5), dp(3), dp(3), paint);

        textPaint.setTextSize(dp(16));
        textPaint.setColor(Color.rgb(186, 230, 253));
        canvas.drawText("РЕКОРД: " + saveData.getBestScore() + "  •  " + saveData.getBestDistance() + " м",
            viewW * 0.5f, viewH * 0.285f, textPaint);

        // Showcase car on circular glowing pad
        float showX = viewW * 0.5f;
        float showY = viewH * 0.485f;
        float bob = (float) Math.sin(worldTime * 3.0f) * dp(5);
        paint.setColor(Color.argb(60, 56, 189, 248));
        canvas.drawOval(showX - dp(95), showY - dp(45), showX + dp(95), showY + dp(90), paint);
        drawPlayerCar(canvas, showX, showY + bob, carWidth * 1.48f, carHeight * 1.48f,
            (float) Math.sin(worldTime * 1.8f) * 4f, selectedCarIndex, night);

        // Left / Right garage arrows
        drawRoundArrowButton(canvas, btnCarPrev, "‹");
        drawRoundArrowButton(canvas, btnCarNext, "›");

        // Selected car name & unlock button
        CarPalette pal = CarPalette.CARS[selectedCarIndex];
        boolean unlocked = saveData.isCarUnlocked(selectedCarIndex);
        textPaint.setTextSize(dp(19));
        textPaint.setColor(Color.WHITE);
        canvas.drawText(pal.name, viewW * 0.5f, viewH * 0.60f, textPaint);

        if (!unlocked) {
            boolean canAfford = saveData.getTotalCoins() >= pal.cost;
            drawStyledButton(canvas, btnBuyCar,
                "КУПИТИ: " + pal.cost + " мон.",
                canAfford ? Color.rgb(245, 158, 11) : Color.rgb(71, 85, 105),
                canAfford ? Color.rgb(15, 23, 42) : Color.rgb(203, 213, 225),
                dp(15));
        } else {
            textPaint.setTextSize(dp(13));
            textPaint.setColor(Color.rgb(52, 211, 153));
            canvas.drawText("✓ ОБРАНО", viewW * 0.5f, viewH * 0.635f, textPaint);
        }

        // Play button
        drawStyledButton(canvas, btnPlay, "ГРАТИ", Color.rgb(234, 88, 12), Color.WHITE, dp(24));

        // Short Ukrainian control hint
        textPaint.setTextSize(dp(13.5f));
        textPaint.setColor(Color.rgb(203, 213, 225));
        canvas.drawText("Тягни пальцем або тисни ліво / право", viewW * 0.5f, viewH * 0.875f, textPaint);
        textPaint.setTextSize(dp(12));
        textPaint.setColor(Color.rgb(148, 163, 184));
        canvas.drawText("Збирай монети • Обганяй • Вмикай НІТРО", viewW * 0.5f, viewH * 0.91f, textPaint);
    }

    private void drawPauseOverlay(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(175, 9, 14, 28));
        canvas.drawRect(0, 0, viewW, viewH, paint);

        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(38));
        textPaint.setColor(Color.WHITE);
        canvas.drawText("ПАУЗА", viewW * 0.5f, viewH * 0.36f, textPaint);

        drawStyledButton(canvas, btnResume, "ДАЛІ", Color.rgb(16, 185, 129), Color.WHITE, dp(20));
        drawStyledButton(canvas, btnRestart, "ЗАНОВО", Color.rgb(234, 88, 12), Color.WHITE, dp(20));
        drawStyledButton(canvas, btnMenu, "МЕНЮ", Color.rgb(51, 65, 85), Color.WHITE, dp(20));
    }

    private void drawGameOverOverlay(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(190, 9, 14, 28));
        canvas.drawRect(0, 0, viewW, viewH, paint);

        // Card
        float cardW = Math.min(viewW * 0.84f, dp(340));
        float cardH = dp(175);
        tmpRect.set(viewW * 0.5f - cardW * 0.5f, viewH * 0.25f, viewW * 0.5f + cardW * 0.5f, viewH * 0.25f + cardH);
        paint.setColor(Color.rgb(30, 41, 59));
        canvas.drawRoundRect(tmpRect, dp(22), dp(22), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.5f));
        paint.setColor(isNewBest ? Color.rgb(250, 204, 21) : Color.rgb(239, 68, 68));
        canvas.drawRoundRect(tmpRect, dp(22), dp(22), paint);

        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(34));
        textPaint.setColor(Color.rgb(248, 113, 113));
        canvas.drawText("АВАРІЯ!", viewW * 0.5f, viewH * 0.21f, textPaint);

        if (isNewBest) {
            textPaint.setTextSize(dp(15));
            textPaint.setColor(Color.rgb(250, 204, 21));
            canvas.drawText("★ НОВИЙ РЕКОРД! ★", viewW * 0.5f, tmpRect.top + dp(32), textPaint);
        }

        textPaint.setTextSize(dp(42));
        textPaint.setColor(Color.WHITE);
        canvas.drawText(String.valueOf(score), viewW * 0.5f, tmpRect.top + dp(84), textPaint);

        textPaint.setTextSize(dp(14));
        textPaint.setColor(Color.rgb(148, 163, 184));
        canvas.drawText("РЕКОРД: " + saveData.getBestScore(), viewW * 0.5f, tmpRect.top + dp(112), textPaint);

        textPaint.setTextSize(dp(14.5f));
        textPaint.setColor(Color.rgb(254, 240, 138));
        canvas.drawText("+" + runCoins + " монет  •  " + (int) distanceMeters + " м  •  Обгонів: " + nearMissCount,
            viewW * 0.5f, tmpRect.top + dp(148), textPaint);

        drawStyledButton(canvas, btnRestart, "ЗАНОВО", Color.rgb(234, 88, 12), Color.WHITE, dp(20));
        drawStyledButton(canvas, btnMenu, "МЕНЮ", Color.rgb(51, 65, 85), Color.WHITE, dp(20));
    }

    private void drawRoundArrowButton(Canvas canvas, RectF r, String symbol) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(185, 30, 41, 59));
        canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.5f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(Color.argb(180, 148, 163, 184));
        canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.5f, paint);
        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(r.height() * 0.65f);
        textPaint.setColor(Color.WHITE);
        canvas.drawText(symbol, r.centerX(), r.centerY() + r.height() * 0.21f, textPaint);
    }

    private void drawStyledButton(Canvas canvas, RectF r, String label, int bgColor, int fgColor, float textSize) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(110, 0, 0, 0));
        canvas.drawRoundRect(r.left, r.top + dp(4), r.right, r.bottom + dp(4), dp(18), dp(18), paint);
        paint.setColor(bgColor);
        canvas.drawRoundRect(r, dp(18), dp(18), paint);

        // Top gloss highlight
        paint.setColor(Color.argb(45, 255, 255, 255));
        canvas.drawRoundRect(r.left + dp(3), r.top + dp(3), r.right - dp(3), r.centerY(), dp(15), dp(15), paint);

        textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(textSize);
        textPaint.setColor(fgColor);
        canvas.drawText(label, r.centerX(), r.centerY() + textSize * 0.34f, textPaint);
    }
}
