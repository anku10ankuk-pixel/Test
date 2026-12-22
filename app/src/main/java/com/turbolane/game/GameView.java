package com.turbolane.game;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Low-latency, 60/90/120Hz 2D arcade car game engine.
 * Features realistic non-overlapping traffic AI, 6 game modes, 8 skins, and zero-lag controls.
 */
public final class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    private static final int LANE_COUNT = 4;
    private static final float PLAYER_START_Y_RATIO = 0.72f;

    private static final int[][] TRAFFIC_COLORS = new int[][] {
        { Color.rgb(59, 130, 246), Color.rgb(29, 78, 216) },    // Blue
        { Color.rgb(226, 232, 240), Color.rgb(148, 163, 184) }, // Silver
        { Color.rgb(168, 85, 247), Color.rgb(107, 33, 168) },   // Purple
        { Color.rgb(34, 197, 94), Color.rgb(21, 128, 61) },     // Green
        { Color.rgb(249, 115, 22), Color.rgb(194, 65, 12) },    // Orange
        { Color.rgb(100, 116, 139), Color.rgb(51, 65, 85) }     // Slate
    };

    private final SaveData saveData;
    private final SoundEngine sound;
    private final CarRenderer carRenderer = new CarRenderer();
    private final Random rng = new Random();
    private final SurfaceHolder holder;

    private Thread gameThread;
    private volatile boolean running = false;
    private volatile boolean surfaceReady = false;

    private GameState state = GameState.MENU;
    private GameMode currentMode;
    private int selectedSkinIndex;
    private int previewSkinIndex;

    // Screen metrics & safe area insets
    private int viewW = 1080;
    private int viewH = 1920;
    private float density = 1f;
    private float safeTop = 0f;
    private float safeBottom = 0f;
    private float roadLeft;
    private float roadRight;
    private float roadWidth;
    private float laneWidth;
    private float carWidth;
    private float carHeight;
    private float baseRoadSpeed;

    // World & scoring state
    private float worldTime = 0f;
    private float scrollOffset = 0f;
    private float roadSpeed = 0f;
    private float distanceMeters = 0f;
    private float scoreFloat = 0f;
    private int score = 0;
    private int runCoins = 0;
    private int combo = 0;
    private float comboTimer = 0f;
    private int nearMissCount = 0;
    private int gatesPassed = 0;
    private boolean isNewBest = false;

    // Mode-specific state
    private float timeLeft = 60f;
    private int lives = 3;

    // Player physics
    private float playerX;
    private float playerY;
    private float playerVx = 0f;
    private float playerTilt = 0f;
    private float shieldTimer = 0f;
    private float magnetTimer = 0f;
    private float invincibleTimer = 0f;

    // Juice / FX
    private float shakeTimer = 0f;
    private float shakePower = 0f;
    private float flashAlpha = 0f;
    private int flashColor = Color.WHITE;
    private float skidTimer = 0f;

    // Spawners
    private float trafficSpawnTimer = 0.7f;
    private float coinSpawnTimer = 1.4f;
    private float powerUpSpawnTimer = 9.0f;
    private float gateSpawnTimer = 5.0f;
    private float scenerySpawnTimer = 0f;

    // Low-latency multi-touch tracking
    private int steerLeftPointers = 0;
    private int steerRightPointers = 0;
    private int dragPointerId = -1;
    private float dragLastX = 0f;
    private final Map<Integer, Integer> pointerRoles = new HashMap<>(); // 0=drag, 1=left, 2=right

    // Entities
    private final List<RoadEntities.TrafficCar> traffic = new ArrayList<>();
    private final List<RoadEntities.Coin> coins = new ArrayList<>();
    private final List<RoadEntities.PowerUp> powerUps = new ArrayList<>();
    private final List<RoadEntities.Gate> gates = new ArrayList<>();
    private final List<RoadEntities.Particle> particles = new ArrayList<>();
    private final List<RoadEntities.SkidMark> skids = new ArrayList<>();
    private final List<RoadEntities.FloatingText> popups = new ArrayList<>();
    private final List<RoadEntities.SceneryProp> scenery = new ArrayList<>();

    // UI button rectangles
    private final RectF btnSound = new RectF();
    private final RectF btnPause = new RectF();
    private final RectF btnBack = new RectF();

    // Main menu buttons
    private final RectF btnMenuPlay = new RectF();
    private final RectF btnMenuSkins = new RectF();
    private final RectF btnMenuModes = new RectF();

    // Mode screen cards + start button
    private final RectF[] modeCardRects = new RectF[GameMode.values().length];
    private final RectF btnModesPlay = new RectF();

    // Skin screen cards + action button
    private final RectF[] skinCardRects = new RectF[CarSkin.SKINS.length];
    private final RectF btnSkinAction = new RectF();

    // Steering buttons
    private final RectF btnSteerLeft = new RectF();
    private final RectF btnSteerRight = new RectF();

    // Pause / Game Over modal buttons
    private final RectF btnModalPrimary = new RectF();
    private final RectF btnModalSecondary = new RectF();
    private final RectF btnModalTertiary = new RectF();

    // Reusable drawing objects
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmpRect = new RectF();
    private final Typeface boldTypeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);

    public GameView(Context context, SaveData saveData, SoundEngine sound) {
        super(context);
        this.saveData = saveData;
        this.sound = sound;
        this.holder = getHolder();
        this.holder.addCallback(this);
        this.density = context.getResources().getDisplayMetrics().density;
        this.carRenderer.setDensity(this.density);

        this.currentMode = saveData.getSelectedMode();
        this.selectedSkinIndex = saveData.getSelectedSkin();
        if (!saveData.isSkinUnlocked(selectedSkinIndex)) {
            selectedSkinIndex = 0;
            saveData.setSelectedSkin(0);
        }
        this.previewSkinIndex = selectedSkinIndex;

        for (int i = 0; i < modeCardRects.length; i++) modeCardRects[i] = new RectF();
        for (int i = 0; i < skinCardRects.length; i++) skinCardRects[i] = new RectF();

        setFocusable(true);
        setKeepScreenOn(true);
    }

    public void setSafeInsets(int topPx, int bottomPx) {
        synchronized (this) {
            this.safeTop = topPx;
            this.safeBottom = bottomPx;
            if (viewW > 0 && viewH > 0) {
                layoutUI();
            }
        }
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
                clearInputs();
            }
        }
        stopLoop();
    }

    public boolean handleBackPressed() {
        synchronized (this) {
            if (state == GameState.PLAYING) {
                state = GameState.PAUSED;
                clearInputs();
                sound.playClick();
                return true;
            } else if (state == GameState.PAUSED || state == GameState.GAME_OVER
                || state == GameState.MODES || state == GameState.SKINS) {
                state = GameState.MENU;
                previewSkinIndex = selectedSkinIndex;
                clearInputs();
                sound.playClick();
                return true;
            }
        }
        return false;
    }

    private void startLoop() {
        if (running) return;
        running = true;
        gameThread = new Thread(this, "Trasa2DLoop");
        gameThread.setPriority(Thread.MAX_PRIORITY);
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

    private void clearInputs() {
        pointerRoles.clear();
        steerLeftPointers = 0;
        steerRightPointers = 0;
        dragPointerId = -1;
    }

    private float dp(float v) {
        return v * density;
    }

    private synchronized void onLayoutSized(int w, int h) {
        viewW = w;
        viewH = h;

        float maxRoad = Math.min(w * 0.80f, h * 0.54f);
        roadWidth = Math.max(w * 0.66f, maxRoad);
        roadLeft = (w - roadWidth) * 0.5f;
        roadRight = roadLeft + roadWidth;
        laneWidth = roadWidth / LANE_COUNT;

        carWidth = laneWidth * 0.58f;
        carHeight = carWidth * 1.90f;
        baseRoadSpeed = h * 0.45f;

        if (playerX <= 0f || playerX < roadLeft || playerX > roadRight) {
            playerX = getLaneCenter(2);
        }
        playerY = h * PLAYER_START_Y_RATIO - safeBottom * 0.25f;

        layoutUI();

        if (scenery.isEmpty()) {
            seedInitialScenery();
        }
    }

    private void layoutUI() {
        float topPad = Math.max(dp(12), safeTop + dp(8));
        float botPad = Math.max(dp(14), safeBottom + dp(10));
        float sidePad = Math.max(dp(14), viewW * 0.04f);

        float iconSize = Math.max(dp(46), Math.min(dp(54), viewW * 0.125f));
        btnPause.set(viewW - sidePad - iconSize, topPad, viewW - sidePad, topPad + iconSize);
        btnSound.set(btnPause.left - dp(8) - iconSize, topPad, btnPause.left - dp(8), topPad + iconSize);
        btnBack.set(sidePad, topPad, sidePad + dp(112), topPad + iconSize);

        // Main menu 3 big stacked buttons
        float menuBtnW = Math.min(viewW * 0.78f, dp(320));
        float menuLeft = viewW * 0.5f - menuBtnW * 0.5f;
        float playH = dp(60);
        float secH = dp(52);
        float gap = dp(12);
        float bottomAnchor = viewH - botPad - dp(26);
        btnMenuModes.set(menuLeft, bottomAnchor - secH, menuLeft + menuBtnW, bottomAnchor);
        btnMenuSkins.set(menuLeft, btnMenuModes.top - gap - secH, menuLeft + menuBtnW, btnMenuModes.top - gap);
        btnMenuPlay.set(menuLeft, btnMenuSkins.top - gap - playH, menuLeft + menuBtnW, btnMenuSkins.top - gap);

        // Modes 2x3 grid
        float modesTop = topPad + iconSize + dp(24);
        float modesPlayH = dp(56);
        btnModesPlay.set(menuLeft, viewH - botPad - modesPlayH, menuLeft + menuBtnW, viewH - botPad);
        float modesGridBottom = btnModesPlay.top - dp(16);
        float cardGap = dp(10);
        float modeCardW = (viewW - sidePad * 2f - cardGap) * 0.5f;
        float modeCardH = Math.min(dp(146), (modesGridBottom - modesTop - cardGap * 2f) / 3f);
        float actualModesH = modeCardH * 3f + cardGap * 2f;
        float modeStartY = modesTop + Math.max(0f, (modesGridBottom - modesTop - actualModesH) * 0.35f);
        for (int i = 0; i < modeCardRects.length; i++) {
            int col = i % 2;
            int row = i / 2;
            float l = sidePad + col * (modeCardW + cardGap);
            float t = modeStartY + row * (modeCardH + cardGap);
            modeCardRects[i].set(l, t, l + modeCardW, t + modeCardH);
        }

        // Skins 4x2 grid
        float skinActionH = dp(56);
        btnSkinAction.set(menuLeft, viewH - botPad - skinActionH, menuLeft + menuBtnW, viewH - botPad);
        float skinsGridBottom = btnSkinAction.top - dp(14);
        float skinsGridTop = Math.max(topPad + iconSize + dp(170), viewH * 0.44f);
        float skinGap = dp(8);
        float skinCardW = (viewW - sidePad * 2f - skinGap * 3f) / 4f;
        float skinCardH = Math.min(dp(122), (skinsGridBottom - skinsGridTop - skinGap) * 0.5f);
        float skinStartY = skinsGridBottom - (skinCardH * 2f + skinGap);
        for (int i = 0; i < skinCardRects.length; i++) {
            int col = i % 4;
            int row = i / 4;
            float l = sidePad + col * (skinCardW + skinGap);
            float t = skinStartY + row * (skinCardH + skinGap);
            skinCardRects[i].set(l, t, l + skinCardW, t + skinCardH);
        }

        // Ergonomic bottom steering buttons (large touch targets!)
        float steerW = Math.min(viewW * 0.36f, dp(148));
        float steerH = Math.min(dp(92), Math.max(dp(74), viewH * 0.11f));
        float steerY = viewH - botPad - steerH;
        btnSteerLeft.set(sidePad, steerY, sidePad + steerW, steerY + steerH);
        btnSteerRight.set(viewW - sidePad - steerW, steerY, viewW - sidePad, steerY + steerH);

        // Modal buttons (Pause & Game Over)
        float modalBtnW = Math.min(viewW * 0.68f, dp(270));
        float modalBtnH = dp(54);
        float modalLeft = viewW * 0.5f - modalBtnW * 0.5f;
        float modalTop = viewH * 0.49f;
        btnModalPrimary.set(modalLeft, modalTop, modalLeft + modalBtnW, modalTop + modalBtnH);
        btnModalSecondary.set(modalLeft, modalTop + modalBtnH + dp(12), modalLeft + modalBtnW, modalTop + modalBtnH * 2f + dp(12));
        btnModalTertiary.set(modalLeft, modalTop + (modalBtnH + dp(12)) * 2f, modalLeft + modalBtnW, modalTop + modalBtnH * 3f + dp(24));
    }

    private float getLaneCenter(int lane) {
        return roadLeft + laneWidth * (lane + 0.5f);
    }

    private float getPlayerMinX() {
        return roadLeft + carWidth * 0.54f;
    }

    private float getPlayerMaxX() {
        return roadRight - carWidth * 0.54f;
    }

    private void seedInitialScenery() {
        scenery.clear();
        for (float y = -viewH * 0.15f; y < viewH * 1.15f; y += dp(105)) {
            spawnSceneryRow(y);
        }
    }

    private void spawnSceneryRow(float y) {
        spawnSideProp(y + rng.nextFloat() * dp(20) - dp(10), false);
        spawnSideProp(y + rng.nextFloat() * dp(20) - dp(10), true);
    }

    private void spawnSideProp(float y, boolean rightSide) {
        float shoulderW = rightSide ? (viewW - roadRight) : roadLeft;
        if (shoulderW < dp(12)) return;

        RoadEntities.SceneryProp p = new RoadEntities.SceneryProp();
        p.rightSide = rightSide;
        p.y = y;

        if (rng.nextFloat() < 0.28f) {
            p.kind = 2; // Streetlamp
            p.size = dp(10);
            p.x = rightSide ? roadRight + dp(10) : roadLeft - dp(10);
        } else {
            float margin = Math.min(dp(20), shoulderW * 0.30f);
            float span = Math.max(dp(4), shoulderW - margin * 1.2f);
            p.x = rightSide ? (roadRight + margin + rng.nextFloat() * span)
                : (roadLeft - margin - rng.nextFloat() * span);
            if (currentMode == GameMode.NIGHT && rng.nextFloat() < 0.45f) {
                p.kind = 4; // City building block roof
                p.size = dp(24) + rng.nextFloat() * dp(20);
            } else {
                float r = rng.nextFloat();
                p.kind = r < 0.45f ? 0 : (r < 0.80f ? 1 : 3);
                p.size = (p.kind == 3 ? dp(13) : dp(20)) + rng.nextFloat() * dp(15);
            }
            p.tint = rng.nextInt(3);
        }
        scenery.add(p);
    }

    private void startGame() {
        traffic.clear();
        coins.clear();
        powerUps.clear();
        gates.clear();
        particles.clear();
        skids.clear();
        popups.clear();
        clearInputs();

        distanceMeters = 0f;
        scoreFloat = 0f;
        score = 0;
        runCoins = 0;
        combo = 0;
        comboTimer = 0f;
        nearMissCount = 0;
        gatesPassed = 0;
        isNewBest = false;

        timeLeft = 60f;
        lives = 3;

        // Spawn cleanly in right-hand lane so TWO_WAY oncoming traffic never surprises on start!
        playerX = getLaneCenter(2);
        playerY = viewH * PLAYER_START_Y_RATIO - safeBottom * 0.25f;
        playerVx = 0f;
        playerTilt = 0f;

        roadSpeed = baseRoadSpeed * 0.35f; // Smooth natural launch acceleration
        shieldTimer = 0f;
        magnetTimer = 0f;
        invincibleTimer = 1.0f;

        shakeTimer = 0f;
        flashAlpha = 0f;
        trafficSpawnTimer = 0.55f;
        coinSpawnTimer = 1.1f;
        powerUpSpawnTimer = 10.5f;
        gateSpawnTimer = (currentMode == GameMode.TIME_ATTACK) ? 9.5f : 4.2f;

        state = GameState.PLAYING;
        addPopup("ПОЇХАЛИ!", viewW * 0.5f, viewH * 0.34f, Color.rgb(254, 240, 138), 1.3f);
    }

    @Override
    public void run() {
        long lastNs = System.nanoTime();
        while (running) {
            long nowNs = System.nanoTime();
            float dt = (nowNs - lastNs) / 1_000_000_000f;
            lastNs = nowNs;
            if (dt > 0.04f) dt = 0.04f;
            if (dt < 0.0005f) dt = 0.0005f;

            synchronized (this) {
                update(dt);
                drawFrame();
            }

            // Do not oversleep: Surface VSync paces 60/90/120Hz naturally with zero lag.
            long elapsedUs = (System.nanoTime() - nowNs) / 1000L;
            if (elapsedUs < 2000L) {
                try {
                    Thread.sleep(1L);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private void update(float dt) {
        if (state == GameState.PAUSED) return;

        worldTime += dt;

        if (flashAlpha > 0f) flashAlpha = Math.max(0f, flashAlpha - dt * 3.0f);
        if (shakeTimer > 0f) shakeTimer = Math.max(0f, shakeTimer - dt);

        if (state == GameState.MENU || state == GameState.MODES || state == GameState.SKINS) {
            float menuSpeed = baseRoadSpeed * 0.55f;
            scrollOffset = (scrollOffset + menuSpeed * dt) % dp(180);
            updateScenery(dt, menuSpeed);
            updateParticles(dt);
            updateMenuTraffic(dt, menuSpeed);
            return;
        }

        if (state == GameState.GAME_OVER) {
            updateParticles(dt);
            updatePopups(dt);
            for (RoadEntities.TrafficCar c : traffic) {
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
        float targetSpeed = baseRoadSpeed * (0.95f + difficulty * 0.72f);
        if (currentMode == GameMode.FREE_RIDE) {
            targetSpeed = baseRoadSpeed * (0.85f + difficulty * 0.35f);
        } else if (currentMode == GameMode.NIGHT) {
            targetSpeed = baseRoadSpeed * (1.05f + difficulty * 0.70f);
        } else if (currentMode == GameMode.SLALOM) {
            targetSpeed = baseRoadSpeed * (0.98f + difficulty * 0.62f);
        }
        // Natural acceleration curve (no turbo spikes!)
        float accelRate = (roadSpeed < targetSpeed) ? 2.4f : 4.5f;
        roadSpeed += (targetSpeed - roadSpeed) * Math.min(1f, dt * accelRate);

        scrollOffset = (scrollOffset + roadSpeed * dt) % dp(180);
        float metersDelta = (roadSpeed * dt) / dp(18);
        distanceMeters += metersDelta;

        float modeMult = 1.0f;
        if (currentMode == GameMode.TWO_WAY && playerX < roadLeft + roadWidth * 0.5f) {
            modeMult = 2.0f; // Risk/reward for driving in oncoming lanes!
        } else if (currentMode == GameMode.SLALOM) {
            modeMult = 1.25f;
        }
        float comboMult = 1.0f + Math.min(combo, 6) * 0.25f;
        scoreFloat += metersDelta * modeMult * comboMult;
        score = (int) scoreFloat;

        if (currentMode == GameMode.TIME_ATTACK) {
            timeLeft = Math.max(0f, timeLeft - dt);
            if (timeLeft <= 0f) {
                finishRun(false);
                return;
            }
        }

        if (shieldTimer > 0f) shieldTimer = Math.max(0f, shieldTimer - dt);
        if (magnetTimer > 0f) magnetTimer = Math.max(0f, magnetTimer - dt);
        if (invincibleTimer > 0f) invincibleTimer = Math.max(0f, invincibleTimer - dt);
        if (comboTimer > 0f) {
            comboTimer -= dt;
            if (comboTimer <= 0f) combo = 0;
        }

        // ZERO-LATENCY steering from buttons (instant velocity, zero ramp delay!)
        int btnDir = (steerRightPointers > 0 ? 1 : 0) - (steerLeftPointers > 0 ? 1 : 0);
        float steerSpeed = roadWidth * 1.18f;
        float prevX = playerX;
        if (btnDir != 0) {
            playerX += btnDir * steerSpeed * dt;
        }
        float minX = getPlayerMinX();
        float maxX = getPlayerMaxX();
        if (playerX < minX) playerX = minX;
        if (playerX > maxX) playerX = maxX;

        float instVx = (playerX - prevX) / dt;
        playerVx += (instVx - playerVx) * Math.min(1f, dt * 26f);
        float targetTilt = Math.max(-16f, Math.min(16f, (playerVx / (roadWidth * 0.95f)) * 16f));
        playerTilt += (targetTilt - playerTilt) * Math.min(1f, dt * 22f);

        skidTimer -= dt;
        if (Math.abs(playerTilt) > 10f && skidTimer <= 0f) {
            skidTimer = 0.03f;
            float offset = carWidth * 0.34f;
            addSkid(playerX - offset, playerY + carHeight * 0.33f);
            addSkid(playerX + offset, playerY + carHeight * 0.33f);
        }

        updateScenery(dt, roadSpeed);
        updateSpawners(dt, difficulty);
        updateSkids(dt, roadSpeed);
        updateCoins(dt, roadSpeed);
        updatePowerUps(dt, roadSpeed);
        updateGates(dt, roadSpeed);
        updateTraffic(dt, roadSpeed);
        updateParticles(dt);
        updatePopups(dt);
    }

    private void updateMenuTraffic(float dt, float menuSpeed) {
        trafficSpawnTimer -= dt;
        if (trafficSpawnTimer <= 0f && traffic.size() < 4) {
            spawnTrafficCar(false, 0.25f);
            trafficSpawnTimer = 1.1f + rng.nextFloat() * 0.9f;
        }
        updateTrafficAI(dt, menuSpeed, false);
    }

    private void updateScenery(float dt, float currentSpeed) {
        scenerySpawnTimer -= dt;
        float interval = Math.max(0.12f, dp(105) / Math.max(1f, currentSpeed));
        if (scenerySpawnTimer <= 0f) {
            scenerySpawnTimer = interval;
            spawnSceneryRow(-dp(70));
        }

        for (Iterator<RoadEntities.SceneryProp> it = scenery.iterator(); it.hasNext(); ) {
            RoadEntities.SceneryProp p = it.next();
            p.y += currentSpeed * dt;
            if (p.y > viewH + dp(110)) it.remove();
        }
    }

    private void updateSpawners(float dt, float difficulty) {
        trafficSpawnTimer -= dt;
        if (trafficSpawnTimer <= 0f) {
            float maxGap = (currentMode == GameMode.SLALOM) ? (0.85f - difficulty * 0.28f)
                : (currentMode == GameMode.FREE_RIDE) ? 1.25f
                : (1.05f - difficulty * 0.38f);
            float minGap = Math.max(0.42f, maxGap * 0.62f);
            spawnTrafficCar(true, difficulty);
            trafficSpawnTimer = minGap + rng.nextFloat() * (maxGap - minGap);
        }

        coinSpawnTimer -= dt;
        if (coinSpawnTimer <= 0f) {
            spawnCoinLine();
            coinSpawnTimer = (currentMode == GameMode.NIGHT ? 1.45f : 1.9f) + rng.nextFloat() * 1.4f;
        }

        powerUpSpawnTimer -= dt;
        if (powerUpSpawnTimer <= 0f) {
            spawnPowerUp();
            powerUpSpawnTimer = 11.5f + rng.nextFloat() * 6.5f;
        }

        if (currentMode == GameMode.TIME_ATTACK || currentMode == GameMode.SLALOM) {
            gateSpawnTimer -= dt;
            if (gateSpawnTimer <= 0f) {
                spawnGate(currentMode == GameMode.TIME_ATTACK);
                gateSpawnTimer = (currentMode == GameMode.TIME_ATTACK) ? 11.0f : (4.2f + rng.nextFloat() * 2.0f);
            }
        }
    }

    private void spawnTrafficCar(boolean allowOncoming, float difficulty) {
        // Check which lanes are free in the spawn zone AND ensure we never block all 4 lanes horizontally!
        float spawnY = -carHeight * 1.25f;
        float clearZone = carHeight * 2.1f;
        boolean[] occupiedTop = new boolean[LANE_COUNT];
        for (RoadEntities.TrafficCar c : traffic) {
            if (!c.smashed && c.y < spawnY + clearZone && c.y > spawnY - clearZone) {
                occupiedTop[c.lane] = true;
                if (c.changingLane && c.targetLane >= 0 && c.targetLane < LANE_COUNT) {
                    occupiedTop[c.targetLane] = true;
                }
            }
        }

        List<Integer> freeLanes = new ArrayList<>(LANE_COUNT);
        for (int i = 0; i < LANE_COUNT; i++) {
            if (!occupiedTop[i]) freeLanes.add(i);
        }
        // Always keep at least 1 corridor open across the road!
        if (freeLanes.size() <= 1) return;

        int lane = freeLanes.get(rng.nextInt(freeLanes.size()));
        boolean oncoming = allowOncoming && currentMode == GameMode.TWO_WAY && (lane < 2);

        RoadEntities.TrafficCar c = new RoadEntities.TrafficCar();
        c.lane = lane;
        c.targetLane = lane;
        c.x = getLaneCenter(lane);
        c.y = spawnY - rng.nextFloat() * carHeight * 0.55f;
        c.oncoming = oncoming;
        c.laneChangeCooldown = 2.0f + rng.nextFloat() * 3.5f;

        float tRoll = rng.nextFloat();
        if (tRoll < 0.13f) {
            c.type = RoadEntities.TYPE_POLICE;
            c.bodyColor = Color.rgb(15, 23, 42);
            c.darkColor = Color.rgb(2, 6, 23);
            c.width = carWidth * 0.96f;
            c.height = carHeight * 0.98f;
            c.cruiseSpeed = baseRoadSpeed * (0.64f + rng.nextFloat() * 0.14f);
        } else if (tRoll < 0.28f) {
            c.type = RoadEntities.TYPE_VAN;
            c.bodyColor = Color.rgb(241, 245, 249);
            c.darkColor = Color.rgb(148, 163, 184);
            c.width = carWidth * 1.02f;
            c.height = carHeight * 1.18f;
            c.cruiseSpeed = baseRoadSpeed * (0.45f + rng.nextFloat() * 0.10f);
        } else if (tRoll < 0.48f) {
            c.type = RoadEntities.TYPE_TAXI;
            c.bodyColor = Color.rgb(250, 204, 21);
            c.darkColor = Color.rgb(161, 98, 7);
            c.width = carWidth * 0.95f;
            c.height = carHeight * 0.96f;
            c.cruiseSpeed = baseRoadSpeed * (0.52f + rng.nextFloat() * 0.14f);
        } else if (tRoll < 0.72f) {
            c.type = RoadEntities.TYPE_MUSCLE;
            int[] pal = TRAFFIC_COLORS[rng.nextInt(TRAFFIC_COLORS.length)];
            c.bodyColor = pal[0];
            c.darkColor = pal[1];
            c.width = carWidth * 0.95f;
            c.height = carHeight * 0.95f;
            c.cruiseSpeed = baseRoadSpeed * (0.60f + rng.nextFloat() * 0.16f);
        } else {
            c.type = RoadEntities.TYPE_SEDAN;
            int[] pal = TRAFFIC_COLORS[rng.nextInt(TRAFFIC_COLORS.length)];
            c.bodyColor = pal[0];
            c.darkColor = pal[1];
            c.width = carWidth * 0.93f;
            c.height = carHeight * 0.94f;
            c.cruiseSpeed = baseRoadSpeed * (0.50f + rng.nextFloat() * 0.15f);
        }

        if (oncoming) {
            c.cruiseSpeed = baseRoadSpeed * (0.40f + rng.nextFloat() * 0.25f + difficulty * 0.12f);
        }
        c.currentSpeed = c.cruiseSpeed;
        traffic.add(c);
    }

    private void spawnCoinLine() {
        int lane = rng.nextInt(LANE_COUNT);
        float x = getLaneCenter(lane);
        int count = 3 + rng.nextInt(3);
        float spacing = carHeight * 0.58f;
        for (int i = 0; i < count; i++) {
            RoadEntities.Coin coin = new RoadEntities.Coin();
            coin.x = x;
            coin.y = -dp(40) - i * spacing;
            coin.radius = dp(12.5f);
            coin.phase = i * 0.45f;
            coins.add(coin);
        }
    }

    private void spawnPowerUp() {
        int lane = rng.nextInt(LANE_COUNT);
        RoadEntities.PowerUp p = new RoadEntities.PowerUp();
        p.type = rng.nextBoolean() ? RoadEntities.POWER_SHIELD : RoadEntities.POWER_MAGNET;
        p.x = getLaneCenter(lane);
        p.y = -dp(50);
        p.radius = dp(19);
        p.phase = rng.nextFloat() * 6.28f;
        powerUps.add(p);
    }

    private void spawnGate(boolean isTimeBonus) {
        int lane = (currentMode == GameMode.TWO_WAY) ? (2 + rng.nextInt(2)) : rng.nextInt(LANE_COUNT);
        RoadEntities.Gate g = new RoadEntities.Gate();
        g.lane = lane;
        g.x = getLaneCenter(lane);
        g.y = -dp(60);
        g.width = laneWidth * 0.86f;
        g.isTimeBonus = isTimeBonus;
        gates.add(g);
    }

    private void updateSkids(float dt, float currentSpeed) {
        for (Iterator<RoadEntities.SkidMark> it = skids.iterator(); it.hasNext(); ) {
            RoadEntities.SkidMark s = it.next();
            s.y += currentSpeed * dt;
            s.alpha -= dt * 0.9f;
            if (s.alpha <= 0f || s.y > viewH + dp(40)) it.remove();
        }
    }

    private void updateCoins(float dt, float currentSpeed) {
        float pickupDist = carWidth * 0.62f + dp(14);
        float magnetRadius = roadWidth * 0.60f;
        int coinValue = (currentMode == GameMode.NIGHT) ? 2 : 1;

        for (Iterator<RoadEntities.Coin> it = coins.iterator(); it.hasNext(); ) {
            RoadEntities.Coin c = it.next();
            c.phase += dt * 5.0f;
            c.y += currentSpeed * dt;

            float dx = playerX - c.x;
            float dy = playerY - c.y;
            float distSq = dx * dx + dy * dy;

            if (magnetTimer > 0f && distSq < magnetRadius * magnetRadius) {
                float dist = (float) Math.sqrt(Math.max(1f, distSq));
                float pull = dp(650) * dt;
                c.x += (dx / dist) * pull;
                c.y += (dy / dist) * pull;
                dx = playerX - c.x;
                dy = playerY - c.y;
                distSq = dx * dx + dy * dy;
            }

            if (distSq < pickupDist * pickupDist) {
                runCoins += coinValue;
                scoreFloat += 15f;
                sound.playCoin(combo);
                spawnBurst(c.x, c.y, Color.rgb(250, 204, 21), 6, dp(150));
                addPopup("+" + coinValue + " мон.", c.x, c.y - dp(16), Color.rgb(254, 240, 138), 0.85f);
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
            p.y += currentSpeed * 0.86f * dt;

            float dx = playerX - p.x;
            float dy = playerY - p.y;
            if (dx * dx + dy * dy < pickupDist * pickupDist) {
                sound.playPowerUp();
                if (p.type == RoadEntities.POWER_SHIELD) {
                    shieldTimer = 10.0f;
                    spawnRing(playerX, playerY, Color.rgb(56, 189, 248));
                    addPopup("ЩИТ!", playerX, playerY - carHeight * 0.62f, Color.rgb(56, 189, 248), 1.15f);
                } else {
                    magnetTimer = 10.0f;
                    spawnRing(playerX, playerY, Color.rgb(244, 114, 182));
                    addPopup("МАГНІТ!", playerX, playerY - carHeight * 0.62f, Color.rgb(244, 114, 182), 1.15f);
                }
                it.remove();
            } else if (p.y > viewH + dp(80)) {
                it.remove();
            }
        }
    }

    private void updateGates(float dt, float currentSpeed) {
        for (Iterator<RoadEntities.Gate> it = gates.iterator(); it.hasNext(); ) {
            RoadEntities.Gate g = it.next();
            g.phase += dt * 5f;
            g.y += currentSpeed * dt;

            if (!g.passed && Math.abs(playerY - g.y) < carHeight * 0.55f && Math.abs(playerX - g.x) < g.width * 0.58f) {
                g.passed = true;
                gatesPassed++;
                sound.playGate();
                if (g.isTimeBonus) {
                    timeLeft += 5f;
                    scoreFloat += 50f;
                    spawnBurst(g.x, g.y, Color.rgb(52, 211, 153), 12, dp(220));
                    addPopup("+5 СЕК!", g.x, g.y - dp(22), Color.rgb(52, 211, 153), 1.25f);
                } else {
                    combo = Math.min(8, combo + 1);
                    comboTimer = 4.0f;
                    int bonus = 100 * combo;
                    scoreFloat += bonus;
                    spawnBurst(g.x, g.y, Color.rgb(192, 132, 252), 12, dp(220));
                    addPopup("ВОРОТА! +" + bonus, g.x, g.y - dp(22), Color.rgb(216, 180, 254), 1.15f);
                }
            }

            if (g.y > viewH + dp(90)) it.remove();
        }
    }

    /**
     * Realistic traffic AI: maintains safe bumper-to-bumper following distance so cars NEVER overlap,
     * turns on brake lights when slowing down, and signals cleanly before optional lane changes.
     */
    private void updateTrafficAI(float dt, float currentRoadSpeed, boolean checkPlayerSafety) {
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

            // 1. Check car directly ahead in the same lane & same direction (prevent overlapping!)
            float leadGap = Float.MAX_VALUE;
            float leadSpeed = c.cruiseSpeed;
            for (RoadEntities.TrafficCar other : traffic) {
                if (other == c || other.smashed || other.oncoming != c.oncoming) continue;
                boolean sameLane = (other.lane == c.lane) || (other.changingLane && other.targetLane == c.lane);
                if (!sameLane) continue;

                // For same-direction traffic moving UP the world, smaller y means AHEAD.
                // For oncoming traffic moving DOWN the world, larger y means AHEAD.
                float gap;
                if (!c.oncoming) {
                    gap = (c.y - c.height * 0.5f) - (other.y + other.height * 0.5f);
                } else {
                    gap = (other.y - other.height * 0.5f) - (c.y + c.height * 0.5f);
                }
                if (gap > -c.height * 0.25f && gap < leadGap) {
                    leadGap = gap;
                    leadSpeed = other.currentSpeed;
                }
            }

            float desiredSpeed = c.cruiseSpeed;
            float safeGap = carHeight * 0.95f;
            float hardGap = carHeight * 0.42f;
            if (leadGap < safeGap) {
                float factor = Math.max(0f, (leadGap - hardGap) / (safeGap - hardGap));
                desiredSpeed = Math.min(c.cruiseSpeed, leadSpeed * factor);
                c.braking = desiredSpeed < c.currentSpeed - baseRoadSpeed * 0.03f || leadGap < safeGap * 0.85f;
            } else {
                c.braking = false;
            }

            float accel = (desiredSpeed < c.currentSpeed) ? 7.5f : 2.8f;
            c.currentSpeed += (desiredSpeed - c.currentSpeed) * Math.min(1f, dt * accel);

            // Hard separation guard so two cars can NEVER clip inside each other
            float relSpeed = c.oncoming ? (currentRoadSpeed + c.currentSpeed) : (currentRoadSpeed - c.currentSpeed);
            c.y += relSpeed * dt;

            // 2. Optional smooth lane change with turn signal (same-direction cars only!)
            if (!c.oncoming && checkPlayerSafety) {
                c.laneChangeCooldown -= dt;
                if (!c.changingLane && c.signalDir == 0 && c.laneChangeCooldown <= 0f
                    && c.y > dp(30) && c.y < viewH * 0.52f) {
                    int minLane = (currentMode == GameMode.TWO_WAY) ? 2 : 0;
                    int maxLane = LANE_COUNT - 1;
                    int dir = rng.nextBoolean() ? 1 : -1;
                    int candidate = c.lane + dir;
                    if (candidate < minLane || candidate > maxLane) {
                        dir = -dir;
                        candidate = c.lane + dir;
                    }
                    if (candidate >= minLane && candidate <= maxLane && isLaneClearForMerge(c, candidate)) {
                        c.signalDir = dir;
                        c.targetLane = candidate;
                        c.signalTimer = 0.65f; // Signal visibly before moving!
                    } else {
                        c.laneChangeCooldown = 2.0f + rng.nextFloat() * 2.5f;
                    }
                } else if (c.signalDir != 0 && !c.changingLane) {
                    c.signalTimer -= dt;
                    if (c.signalTimer <= 0f) {
                        if (isLaneClearForMerge(c, c.targetLane)) {
                            c.changingLane = true;
                        } else {
                            c.signalDir = 0;
                            c.targetLane = c.lane;
                            c.laneChangeCooldown = 2.0f;
                        }
                    }
                } else if (c.changingLane) {
                    float targetX = getLaneCenter(c.targetLane);
                    float moveSpeed = laneWidth * 1.45f * dt;
                    float dx = targetX - c.x;
                    if (Math.abs(dx) <= moveSpeed) {
                        c.x = targetX;
                        c.lane = c.targetLane;
                        c.changingLane = false;
                        c.signalDir = 0;
                        c.laneChangeCooldown = 3.5f + rng.nextFloat() * 3.0f;
                    } else {
                        c.x += Math.signum(dx) * moveSpeed;
                    }
                }
            }

            if (c.y > viewH + carHeight * 1.8f || c.y < -carHeight * 3.5f) {
                it.remove();
            }
        }
    }

    private boolean isLaneClearForMerge(RoadEntities.TrafficCar mover, int targetLane) {
        // Keep clear of player
        float tx = getLaneCenter(targetLane);
        if (Math.abs(playerX - tx) < laneWidth * 0.72f && Math.abs(playerY - mover.y) < carHeight * 2.4f) {
            return false;
        }
        // Keep clear of other traffic in target lane
        for (RoadEntities.TrafficCar other : traffic) {
            if (other == mover || other.smashed) continue;
            if (other.lane == targetLane || other.targetLane == targetLane) {
                if (Math.abs(other.y - mover.y) < carHeight * 1.9f) {
                    return false;
                }
            }
        }
        return true;
    }

    private void updateTraffic(float dt, float currentRoadSpeed) {
        updateTrafficAI(dt, currentRoadSpeed, true);

        float pHalfW = carWidth * 0.37f;
        float pHalfH = carHeight * 0.40f;

        for (RoadEntities.TrafficCar c : traffic) {
            if (c.smashed) continue;

            float cHalfW = c.width * 0.39f;
            float cHalfH = c.height * 0.41f;
            float dx = Math.abs(playerX - c.x);
            float dy = Math.abs(playerY - c.y);

            if (dx < (pHalfW + cHalfW) && dy < (pHalfH + cHalfH)) {
                if (shieldTimer > 0f) {
                    shieldTimer = 0f;
                    invincibleTimer = 1.0f;
                    sound.playShieldBreak();
                    smashCar(c);
                    triggerShake(0.28f, dp(10));
                    flash(Color.rgb(56, 189, 248), 0.32f);
                    spawnRing(playerX, playerY, Color.rgb(56, 189, 248));
                    addPopup("ЩИТ ВРЯТУВАВ!", playerX, playerY - carHeight * 0.6f, Color.rgb(125, 211, 252), 1.15f);
                } else if (invincibleTimer <= 0f) {
                    handlePlayerCrash(c);
                    if (state != GameState.PLAYING) return;
                }
            }

            // Near-miss reward
            if (!c.nearMissed && c.y > playerY + pHalfH * 0.4f && c.y < playerY + carHeight * 1.1f) {
                float nearDist = (pHalfW + cHalfW) + laneWidth * 0.34f;
                if (dx < nearDist) {
                    c.nearMissed = true;
                    nearMissCount++;
                    combo = Math.min(8, combo + 1);
                    comboTimer = 3.5f;
                    int bonus = (c.oncoming ? 80 : 50) * combo;
                    scoreFloat += bonus;
                    sound.playNearMiss(combo);
                    spawnBurst((playerX + c.x) * 0.5f, playerY, Color.rgb(251, 191, 36), 8, dp(180));
                    String label = combo > 1 ? ("МАЙЖЕ! +" + bonus + " x" + combo) : ("МАЙЖЕ! +" + bonus);
                    addPopup(label, playerX, playerY - carHeight * 0.55f, Color.rgb(56, 189, 248), 1.02f);
                }
            }
        }
    }

    private void handlePlayerCrash(RoadEntities.TrafficCar hitCar) {
        if (currentMode == GameMode.FREE_RIDE && lives > 1) {
            lives--;
            invincibleTimer = 1.8f;
            sound.playShieldBreak();
            triggerShake(0.32f, dp(12));
            flash(Color.rgb(239, 68, 68), 0.35f);
            smashCar(hitCar);
            roadSpeed *= 0.62f;
            addPopup("−1 ЖИТТЯ", playerX, playerY - carHeight * 0.6f, Color.rgb(248, 113, 113), 1.2f);
            return;
        }
        if (currentMode == GameMode.TIME_ATTACK && timeLeft > 5f) {
            timeLeft = Math.max(0f, timeLeft - 4f);
            invincibleTimer = 1.6f;
            sound.playCrash();
            triggerShake(0.35f, dp(13));
            flash(Color.rgb(239, 68, 68), 0.40f);
            smashCar(hitCar);
            roadSpeed = baseRoadSpeed * 0.42f;
            addPopup("−4 СЕК!", playerX, playerY - carHeight * 0.6f, Color.rgb(248, 113, 113), 1.25f);
            return;
        }

        // Standard crash -> Game Over
        sound.playCrash();
        triggerShake(0.45f, dp(16));
        flash(Color.rgb(239, 68, 68), 0.50f);
        float midX = (playerX + hitCar.x) * 0.5f;
        float midY = (playerY + hitCar.y) * 0.5f;
        spawnBurst(midX, midY, Color.rgb(251, 146, 60), 26, dp(330));
        spawnBurst(midX, midY, Color.rgb(239, 68, 68), 16, dp(250));
        spawnRing(midX, midY, Color.rgb(251, 146, 60));
        smashCar(hitCar);
        finishRun(true);
    }

    private void finishRun(boolean crashed) {
        state = GameState.GAME_OVER;
        clearInputs();
        int prevBest = saveData.getBestScore(currentMode);
        isNewBest = score > prevBest;
        saveData.setBestScore(currentMode, score);
        saveData.setBestDistance(currentMode, (int) distanceMeters);
        // Bonus coins for Time Attack completion!
        if (!crashed && currentMode == GameMode.TIME_ATTACK) {
            int finishBonus = 20;
            runCoins += finishBonus;
            sound.playPowerUp();
        }
        saveData.addCoins(runCoins);
    }

    private void smashCar(RoadEntities.TrafficCar c) {
        c.smashed = true;
        float pushDir = c.x >= playerX ? 1f : -1f;
        if (Math.abs(c.x - playerX) < dp(6)) pushDir = rng.nextBoolean() ? 1f : -1f;
        c.smashVx = pushDir * (dp(360) + rng.nextFloat() * dp(160));
        c.smashVy = -dp(240) - rng.nextFloat() * dp(150);
        c.smashSpin = pushDir * (340f + rng.nextFloat() * 200f);
        spawnBurst(c.x, c.y, Color.rgb(251, 146, 60), 14, dp(260));
    }

    private void addSkid(float x, float y) {
        if (skids.size() > 60) skids.remove(0);
        RoadEntities.SkidMark s = new RoadEntities.SkidMark();
        s.x = x;
        s.y = y;
        s.width = dp(5.5f);
        s.height = dp(16);
        s.alpha = 0.42f;
        skids.add(s);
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
            p.maxLife = 0.32f + rng.nextFloat() * 0.30f;
            p.life = p.maxLife;
            p.size = dp(4) + rng.nextFloat() * dp(5);
            p.color = color;
            particles.add(p);
        }
    }

    private void spawnRing(float x, float y, int color) {
        RoadEntities.Particle p = new RoadEntities.Particle();
        p.x = x;
        p.y = y;
        p.maxLife = 0.42f;
        p.life = 0.42f;
        p.size = carWidth * 0.42f;
        p.color = color;
        p.ring = true;
        particles.add(p);
    }

    private void addPopup(String text, float x, float y, int color, float scale) {
        RoadEntities.FloatingText ft = new RoadEntities.FloatingText();
        ft.text = text;
        ft.x = Math.max(dp(72), Math.min(viewW - dp(72), x));
        ft.y = y;
        ft.vy = -dp(76);
        ft.maxLife = 0.90f;
        ft.life = 0.90f;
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
                p.size += dp(300) * dt;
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
            if (ft.life <= 0f) it.remove();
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
    // Zero-Lag Touch Handling
    // ======================

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int idx = event.getActionIndex();
        int pid = event.getPointerId(idx);
        float tx = event.getX(idx);
        float ty = event.getY(idx);

        synchronized (this) {
            if (state == GameState.PLAYING) {
                return handlePlayingTouch(event, action, idx, pid, tx, ty);
            }

            if (action != MotionEvent.ACTION_DOWN) {
                return true;
            }

            // Global sound button in MENU / MODES / SKINS
            if (state == GameState.MENU && btnSound.contains(tx, ty)) {
                toggleSound();
                return true;
            }

            if (state == GameState.MENU) {
                if (btnMenuPlay.contains(tx, ty)) {
                    sound.playClick();
                    startGame();
                } else if (btnMenuSkins.contains(tx, ty)) {
                    sound.playClick();
                    previewSkinIndex = selectedSkinIndex;
                    state = GameState.SKINS;
                } else if (btnMenuModes.contains(tx, ty)) {
                    sound.playClick();
                    state = GameState.MODES;
                }
                return true;
            }

            if (state == GameState.MODES) {
                if (btnBack.contains(tx, ty)) {
                    sound.playClick();
                    state = GameState.MENU;
                    return true;
                }
                for (int i = 0; i < modeCardRects.length; i++) {
                    if (modeCardRects[i].contains(tx, ty)) {
                        sound.playClick();
                        currentMode = GameMode.values()[i];
                        saveData.setSelectedMode(currentMode);
                        return true;
                    }
                }
                if (btnModesPlay.contains(tx, ty)) {
                    sound.playClick();
                    startGame();
                }
                return true;
            }

            if (state == GameState.SKINS) {
                if (btnBack.contains(tx, ty)) {
                    sound.playClick();
                    previewSkinIndex = selectedSkinIndex;
                    state = GameState.MENU;
                    return true;
                }
                for (int i = 0; i < skinCardRects.length; i++) {
                    if (skinCardRects[i].contains(tx, ty)) {
                        sound.playClick();
                        previewSkinIndex = i;
                        if (saveData.isSkinUnlocked(i)) {
                            selectedSkinIndex = i;
                            saveData.setSelectedSkin(i);
                        }
                        return true;
                    }
                }
                if (btnSkinAction.contains(tx, ty)) {
                    CarSkin skin = CarSkin.SKINS[previewSkinIndex];
                    if (saveData.isSkinUnlocked(previewSkinIndex)) {
                        selectedSkinIndex = previewSkinIndex;
                        saveData.setSelectedSkin(previewSkinIndex);
                        sound.playClick();
                        state = GameState.MENU;
                    } else if (saveData.spendCoins(skin.cost)) {
                        saveData.unlockSkin(previewSkinIndex);
                        selectedSkinIndex = previewSkinIndex;
                        saveData.setSelectedSkin(previewSkinIndex);
                        sound.playPowerUp();
                        spawnBurst(viewW * 0.5f, viewH * 0.30f, skin.accentColor, 20, dp(220));
                    } else {
                        sound.playError();
                    }
                }
                return true;
            }

            if (state == GameState.PAUSED) {
                if (btnModalPrimary.contains(tx, ty)) {
                    sound.playClick();
                    state = GameState.PLAYING;
                } else if (btnModalSecondary.contains(tx, ty)) {
                    sound.playClick();
                    startGame();
                } else if (btnModalTertiary.contains(tx, ty)) {
                    sound.playClick();
                    state = GameState.MENU;
                }
                return true;
            }

            if (state == GameState.GAME_OVER) {
                if (btnModalPrimary.contains(tx, ty)) {
                    sound.playClick();
                    startGame();
                } else if (btnModalSecondary.contains(tx, ty)) {
                    sound.playClick();
                    state = GameState.MODES;
                } else if (btnModalTertiary.contains(tx, ty)) {
                    sound.playClick();
                    state = GameState.MENU;
                }
                return true;
            }
        }
        return true;
    }

    private boolean handlePlayingTouch(MotionEvent event, int action, int idx, int pid, float tx, float ty) {
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (btnPause.contains(tx, ty)) {
                sound.playClick();
                state = GameState.PAUSED;
                clearInputs();
                return true;
            }
            if (btnSound.contains(tx, ty)) {
                toggleSound();
                return true;
            }
            if (btnSteerLeft.contains(tx, ty)) {
                pointerRoles.put(pid, 1);
                recountSteerButtons();
                return true;
            }
            if (btnSteerRight.contains(tx, ty)) {
                pointerRoles.put(pid, 2);
                recountSteerButtons();
                return true;
            }
            // Instant direct drag anywhere on the road (ZERO deadzone!)
            pointerRoles.put(pid, 0);
            dragPointerId = pid;
            dragLastX = tx;
            return true;
        }

        if (action == MotionEvent.ACTION_MOVE) {
            int pCount = event.getPointerCount();
            for (int i = 0; i < pCount; i++) {
                int id = event.getPointerId(i);
                float mx = event.getX(i);
                float my = event.getY(i);
                Integer role = pointerRoles.get(id);
                if (role == null) continue;

                if (role == 1 || role == 2) {
                    // Allow sliding finger directly from Left button to Right button smoothly!
                    if (btnSteerLeft.contains(mx, my)) {
                        pointerRoles.put(id, 1);
                    } else if (btnSteerRight.contains(mx, my)) {
                        pointerRoles.put(id, 2);
                    }
                } else if (id == dragPointerId) {
                    float dx = mx - dragLastX;
                    dragLastX = mx;
                    playerX = Math.max(getPlayerMinX(), Math.min(getPlayerMaxX(), playerX + dx * 1.18f));
                }
            }
            recountSteerButtons();
            return true;
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL) {
            if (action == MotionEvent.ACTION_CANCEL) {
                clearInputs();
            } else {
                pointerRoles.remove(pid);
                if (pid == dragPointerId) dragPointerId = -1;
                recountSteerButtons();
            }
            return true;
        }
        return true;
    }

    private void recountSteerButtons() {
        int l = 0, r = 0;
        for (int role : pointerRoles.values()) {
            if (role == 1) l++;
            else if (role == 2) r++;
        }
        steerLeftPointers = l;
        steerRightPointers = r;
    }

    private void toggleSound() {
        boolean next = !sound.isEnabled();
        sound.setEnabled(next);
        saveData.setSoundEnabled(next);
        if (next) sound.playClick();
    }

    // ======================
    // Rendering
    // ======================

    private float getNightFactor() {
        if (currentMode == GameMode.NIGHT) return 1.0f;
        if (state == GameState.MENU || state == GameState.MODES || state == GameState.SKINS) return 0.12f;
        float cycle = (distanceMeters % 1800f) / 1800f;
        if (cycle < 0.45f) return 0f;
        if (cycle < 0.60f) return (cycle - 0.45f) / 0.15f;
        if (cycle < 0.85f) return 1f;
        return 1f - (cycle - 0.85f) / 0.15f;
    }

    private int blendColor(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return Color.rgb(
            (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
            (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
            (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t)
        );
    }

    private void drawFrame() {
        Canvas canvas = null;
        boolean hardware = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                canvas = holder.lockHardwareCanvas();
                hardware = true;
            } else {
                canvas = holder.lockCanvas();
            }
            if (canvas == null) return;

            canvas.save();
            if (shakeTimer > 0f) {
                float mag = shakePower * (shakeTimer / 0.35f);
                canvas.translate((rng.nextFloat() * 2f - 1f) * mag, (rng.nextFloat() * 2f - 1f) * mag);
            }

            float night = getNightFactor();
            drawEnvironment(canvas, night);
            drawRoad(canvas, night);
            drawSkids(canvas);
            drawGates(canvas);
            drawCoins(canvas);
            drawPowerUps(canvas);

            for (RoadEntities.TrafficCar c : traffic) {
                carRenderer.drawTrafficCar(canvas, c, night, worldTime);
            }

            if (state == GameState.PLAYING || state == GameState.PAUSED || state == GameState.GAME_OVER) {
                carRenderer.drawPlayerCar(
                    canvas, playerX, playerY, carWidth, carHeight, playerTilt,
                    CarSkin.SKINS[selectedSkinIndex], night, worldTime,
                    shieldTimer > 0f, shieldTimer, magnetTimer > 0f, invincibleTimer > 0f && state == GameState.PLAYING
                );
            }

            drawParticles(canvas);
            drawScenery(canvas, night);

            if (night > 0.01f) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb((int) (night * 86), 8, 14, 34));
                canvas.drawRect(0, 0, viewW, viewH, paint);
            }

            drawPopups(canvas);

            if (flashAlpha > 0.01f) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb((int) (flashAlpha * 255),
                    Color.red(flashColor), Color.green(flashColor), Color.blue(flashColor)));
                canvas.drawRect(0, 0, viewW, viewH, paint);
            }

            canvas.restore();

            switch (state) {
                case MENU:
                    drawMainMenu(canvas, night);
                    break;
                case MODES:
                    drawModesMenu(canvas);
                    break;
                case SKINS:
                    drawSkinsMenu(canvas, night);
                    break;
                case PLAYING:
                    drawHud(canvas);
                    drawSteerButtons(canvas);
                    break;
                case PAUSED:
                    drawHud(canvas);
                    drawPauseOverlay(canvas);
                    break;
                case GAME_OVER:
                    drawHud(canvas);
                    drawGameOverOverlay(canvas);
                    break;
            }
        } catch (Throwable ignored) {
            if (!hardware) return;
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
        paint.setStyle(Paint.Style.FILL);
        int bg = (currentMode == GameMode.NIGHT)
            ? Color.rgb(15, 23, 42)
            : blendColor(Color.rgb(34, 139, 76), Color.rgb(15, 42, 34), night);
        paint.setColor(bg);
        canvas.drawRect(0, 0, viewW, viewH, paint);

        int stripe = (currentMode == GameMode.NIGHT)
            ? Color.rgb(20, 29, 50)
            : blendColor(Color.rgb(42, 152, 84), Color.rgb(19, 51, 41), night);
        paint.setColor(stripe);
        float band = dp(90);
        for (float y = -band * 2f + scrollOffset; y < viewH + band; y += band * 2f) {
            canvas.drawRect(0, y, roadLeft, y + band, paint);
            canvas.drawRect(roadRight, y, viewW, y + band, paint);
        }
    }

    private void drawRoad(Canvas canvas, float night) {
        float shoulder = dp(14);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(blendColor(Color.rgb(138, 132, 120), Color.rgb(38, 42, 54), night));
        canvas.drawRect(roadLeft - shoulder, 0, roadRight + shoulder, viewH, paint);

        paint.setColor(blendColor(Color.rgb(51, 58, 69), Color.rgb(24, 29, 40), night));
        canvas.drawRect(roadLeft, 0, roadRight, viewH, paint);

        // Racing rumble curbs
        float curbW = dp(8.5f);
        float curbLen = dp(45);
        int c1 = (currentMode == GameMode.NIGHT) ? Color.rgb(6, 182, 212)
            : blendColor(Color.rgb(220, 38, 38), Color.rgb(153, 27, 27), night);
        int c2 = blendColor(Color.rgb(241, 245, 249), Color.rgb(100, 116, 139), night);
        for (float y = -curbLen * 2f + (scrollOffset % (curbLen * 2f)); y < viewH + curbLen; y += curbLen) {
            boolean alt = Math.floor((y - scrollOffset) / curbLen) % 2 == 0;
            paint.setColor(alt ? c1 : c2);
            canvas.drawRect(roadLeft - curbW, y, roadLeft, y + curbLen, paint);
            canvas.drawRect(roadRight, y, roadRight + curbW, y + curbLen, paint);
        }

        // Solid outer road edges
        paint.setColor(blendColor(Color.rgb(241, 245, 249), Color.rgb(160, 175, 195), night));
        canvas.drawRect(roadLeft + dp(5), 0, roadLeft + dp(8.5f), viewH, paint);
        canvas.drawRect(roadRight - dp(8.5f), 0, roadRight - dp(5), viewH, paint);

        // Lane dividers
        float dashPeriod = dp(90);
        float dashLen = dp(42);
        float dashW = dp(4.5f);
        for (int lane = 1; lane < LANE_COUNT; lane++) {
            float lx = roadLeft + lane * laneWidth;
            if (lane == 2 && currentMode == GameMode.TWO_WAY) {
                // Bright double yellow barrier line separating oncoming lanes!
                paint.setColor(Color.rgb(250, 204, 21));
                canvas.drawRect(lx - dp(5.5f), 0, lx - dp(1.5f), viewH, paint);
                canvas.drawRect(lx + dp(1.5f), 0, lx + dp(5.5f), viewH, paint);
            } else {
                paint.setColor(blendColor(Color.argb(210, 241, 245, 249), Color.argb(170, 148, 163, 184), night));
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
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(71, 85, 105));
                canvas.drawCircle(p.x, p.y, dp(3.8f), paint);
                float armX = p.rightSide ? p.x - dp(15) : p.x + dp(15);
                paint.setStrokeWidth(dp(2.5f));
                paint.setColor(Color.rgb(100, 116, 139));
                canvas.drawLine(p.x, p.y, armX, p.y, paint);
                if (night > 0.15f) {
                    paint.setColor(Color.argb((int) (night * 95), 254, 240, 138));
                    canvas.drawCircle(armX, p.y, dp(38), paint);
                    paint.setColor(Color.argb((int) (night * 230), 254, 249, 195));
                    canvas.drawCircle(armX, p.y, dp(4.5f), paint);
                }
                continue;
            }
            if (p.kind == 4) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(30, 41, 59));
                canvas.drawRoundRect(p.x - p.size * 0.7f, p.y - p.size, p.x + p.size * 0.7f, p.y + p.size, dp(4), dp(4), paint);
                paint.setColor(p.tint == 0 ? Color.rgb(56, 189, 248) : (p.tint == 1 ? Color.rgb(250, 204, 21) : Color.rgb(244, 114, 182)));
                canvas.drawRect(p.x - p.size * 0.35f, p.y - p.size * 0.45f, p.x - p.size * 0.1f, p.y - p.size * 0.2f, paint);
                canvas.drawRect(p.x + p.size * 0.1f, p.y + p.size * 0.1f, p.x + p.size * 0.35f, p.y + p.size * 0.35f, paint);
                continue;
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(60, 0, 0, 0));
            canvas.drawCircle(p.x + dp(4), p.y + dp(5), p.size * 0.9f, paint);
            if (p.kind == 0) {
                paint.setColor(blendColor(Color.rgb(20, 83, 45), Color.rgb(9, 34, 26), night));
                canvas.drawCircle(p.x, p.y, p.size, paint);
                paint.setColor(blendColor(Color.rgb(21, 128, 61), Color.rgb(16, 58, 41), night));
                canvas.drawCircle(p.x - p.size * 0.12f, p.y - p.size * 0.12f, p.size * 0.56f, paint);
            } else if (p.kind == 1) {
                int base = p.tint == 0 ? Color.rgb(34, 150, 74) : (p.tint == 1 ? Color.rgb(74, 165, 65) : Color.rgb(26, 132, 86));
                paint.setColor(blendColor(Color.rgb(22, 101, 52), Color.rgb(10, 35, 25), night));
                canvas.drawCircle(p.x, p.y, p.size * 0.95f, paint);
                paint.setColor(blendColor(base, Color.rgb(14, 52, 36), night));
                canvas.drawCircle(p.x - p.size * 0.12f, p.y - p.size * 0.12f, p.size * 0.72f, paint);
            } else {
                paint.setColor(blendColor(Color.rgb(22, 118, 56), Color.rgb(10, 40, 28), night));
                canvas.drawCircle(p.x, p.y, p.size * 0.85f, paint);
            }
        }
    }

    private void drawGates(Canvas canvas) {
        for (RoadEntities.Gate g : gates) {
            if (g.passed) continue;
            int col = g.isTimeBonus ? Color.rgb(52, 211, 153) : Color.rgb(192, 132, 252);
            float pulse = 0.72f + (float) Math.sin(g.phase) * 0.25f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb((int) (pulse * 75), Color.red(col), Color.green(col), Color.blue(col)));
            canvas.drawRoundRect(g.x - g.width * 0.5f, g.y - dp(12), g.x + g.width * 0.5f, g.y + dp(12), dp(8), dp(8), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
            paint.setColor(col);
            canvas.drawRoundRect(g.x - g.width * 0.5f, g.y - dp(12), g.x + g.width * 0.5f, g.y + dp(12), dp(8), dp(8), paint);
            textPaint.setTypeface(boldTypeface);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(dp(13));
            textPaint.setColor(Color.WHITE);
            canvas.drawText(g.isTimeBonus ? "+5 СЕК" : "ВОРОТА", g.x, g.y + dp(4.5f), textPaint);
        }
    }

    private void drawCoins(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        for (RoadEntities.Coin c : coins) {
            float spinW = Math.max(0.28f, (float) Math.abs(Math.cos(c.phase)));
            float r = c.radius;
            paint.setColor(Color.argb(65, 250, 204, 21));
            canvas.drawCircle(c.x, c.y, r * 1.42f, paint);
            paint.setColor(Color.rgb(202, 138, 4));
            canvas.drawOval(c.x - r * spinW, c.y - r, c.x + r * spinW, c.y + r, paint);
            paint.setColor(Color.rgb(250, 204, 21));
            canvas.drawOval(c.x - r * 0.78f * spinW, c.y - r * 0.78f, c.x + r * 0.78f * spinW, c.y + r * 0.78f, paint);
            paint.setColor(Color.rgb(254, 249, 195));
            canvas.drawOval(c.x - r * 0.35f * spinW, c.y - r * 0.5f, c.x + r * 0.25f * spinW, c.y - r * 0.08f, paint);
        }
    }

    private void drawPowerUps(Canvas canvas) {
        for (RoadEntities.PowerUp p : powerUps) {
            float pulse = 1.0f + (float) Math.sin(p.phase) * 0.08f;
            float r = p.radius * pulse;
            int color = (p.type == RoadEntities.POWER_SHIELD) ? Color.rgb(56, 189, 248) : Color.rgb(244, 114, 182);
            String icon = (p.type == RoadEntities.POWER_SHIELD) ? "S" : "M";
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(75, Color.red(color), Color.green(color), Color.blue(color)));
            canvas.drawCircle(p.x, p.y, r * 1.45f, paint);
            paint.setColor(Color.rgb(15, 23, 42));
            canvas.drawCircle(p.x, p.y, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3));
            paint.setColor(color);
            canvas.drawCircle(p.x, p.y, r, paint);
            textPaint.setTypeface(boldTypeface);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(r * 1.1f);
            textPaint.setColor(color);
            canvas.drawText(icon, p.x, p.y + r * 0.38f, textPaint);
        }
    }

    private void drawParticles(Canvas canvas) {
        for (RoadEntities.Particle p : particles) {
            float alpha = Math.max(0f, p.life / p.maxLife);
            if (p.ring) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(4.5f) * alpha);
                paint.setColor(Color.argb((int) (alpha * 220), Color.red(p.color), Color.green(p.color), Color.blue(p.color)));
                canvas.drawCircle(p.x, p.y, p.size, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb((int) (alpha * 255), Color.red(p.color), Color.green(p.color), Color.blue(p.color)));
                canvas.drawCircle(p.x, p.y, p.size * (0.4f + alpha * 0.6f), paint);
            }
        }
    }

    private void drawPopups(Canvas canvas) {
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.CENTER);
        for (RoadEntities.FloatingText ft : popups) {
            float a = Math.max(0f, Math.min(1f, ft.life / ft.maxLife));
            textPaint.setTextSize(dp(17) * ft.scale);
            textPaint.setColor(Color.argb((int) (a * 200), 15, 23, 42));
            canvas.drawText(ft.text, ft.x + dp(1.5f), ft.y + dp(2), textPaint);
            textPaint.setColor(Color.argb((int) (a * 255), Color.red(ft.color), Color.green(ft.color), Color.blue(ft.color)));
            canvas.drawText(ft.text, ft.x, ft.y, textPaint);
        }
    }

    // ======================
    // Menus, HUD & Controls
    // ======================

    private void drawScrim(Canvas canvas, int topAlpha, int botAlpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, 0, 0, viewH,
            Color.argb(topAlpha, 9, 14, 28),
            Color.argb(botAlpha, 9, 14, 28),
            Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, viewW, viewH, paint);
        paint.setShader(null);
    }

    private void drawMainMenu(Canvas canvas, float night) {
        drawScrim(canvas, 175, 225);

        float topPad = Math.max(dp(12), safeTop + dp(8));
        float sidePad = Math.max(dp(14), viewW * 0.04f);

        // Top bar: Coins pill (left) + Sound button (right)
        drawCoinPill(canvas, sidePad, topPad, saveData.getTotalCoins());
        drawSoundButton(canvas, btnSound);

        // Title
        float titleY = Math.max(topPad + dp(96), viewH * 0.19f);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(Math.min(dp(50), viewW * 0.125f));
        textPaint.setColor(Color.rgb(15, 23, 42));
        canvas.drawText("ТРАСА 2D", viewW * 0.5f + dp(3), titleY + dp(4), textPaint);
        textPaint.setColor(Color.WHITE);
        canvas.drawText("ТРАСА 2D", viewW * 0.5f, titleY, textPaint);

        // Active mode chip right under title
        String chip = currentMode.title + "  •  Рекорд: " + saveData.getBestScore(currentMode);
        float chipW = Math.min(viewW * 0.82f, dp(290));
        tmpRect.set(viewW * 0.5f - chipW * 0.5f, titleY + dp(16), viewW * 0.5f + chipW * 0.5f, titleY + dp(48));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(200, 30, 41, 59));
        canvas.drawRoundRect(tmpRect, dp(16), dp(16), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(currentMode.accentColor);
        canvas.drawRoundRect(tmpRect, dp(16), dp(16), paint);
        textPaint.setTextSize(dp(13.5f));
        textPaint.setColor(Color.WHITE);
        canvas.drawText(chip, viewW * 0.5f, tmpRect.centerY() + dp(5), textPaint);

        // Clean car showcase centered between title chip and buttons
        float showTop = tmpRect.bottom + dp(12);
        float showBot = btnMenuPlay.top - dp(16);
        float showY = (showTop + showBot) * 0.5f;
        float showScale = Math.min(1.55f, Math.max(1.0f, (showBot - showTop) / (carHeight * 1.45f)));

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(145, 15, 23, 42));
        float padW = Math.min(dp(210), viewW * 0.52f);
        float padH = Math.max(dp(110), (showBot - showTop) * 0.84f);
        tmpRect.set(viewW * 0.5f - padW * 0.5f, showY - padH * 0.5f, viewW * 0.5f + padW * 0.5f, showY + padH * 0.5f);
        canvas.drawRoundRect(tmpRect, dp(24), dp(24), paint);

        CarSkin skin = CarSkin.SKINS[selectedSkinIndex];
        carRenderer.drawPlayerCar(
            canvas, viewW * 0.5f, showY - dp(10) + (float) Math.sin(worldTime * 3f) * dp(4),
            carWidth * showScale, carHeight * showScale,
            (float) Math.sin(worldTime * 1.4f) * 3.5f,
            skin, night, worldTime, false, 0f, false, false
        );
        textPaint.setTextSize(dp(13.5f));
        textPaint.setColor(Color.rgb(203, 213, 225));
        canvas.drawText(skin.name, viewW * 0.5f, tmpRect.bottom - dp(12), textPaint);

        // 3 clear stacked buttons
        drawStyledButton(canvas, btnMenuPlay, "▶  ГРАТИ", Color.rgb(16, 185, 129), Color.WHITE, dp(22));
        drawStyledButton(canvas, btnMenuSkins, "СКІНИ (" + CarSkin.SKINS.length + ")", Color.rgb(59, 130, 246), Color.WHITE, dp(18));
        drawStyledButton(canvas, btnMenuModes, "РЕЖИМИ (" + GameMode.values().length + ")", Color.rgb(234, 88, 12), Color.WHITE, dp(18));
    }

    private void drawModesMenu(Canvas canvas) {
        drawScrim(canvas, 210, 240);
        float topPad = Math.max(dp(12), safeTop + dp(8));

        drawBackButton(canvas, btnBack);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(22));
        textPaint.setColor(Color.WHITE);
        canvas.drawText("РЕЖИМИ ГРИ", viewW * 0.5f + dp(18), btnBack.centerY() + dp(8), textPaint);

        GameMode[] modes = GameMode.values();
        for (int i = 0; i < modes.length; i++) {
            GameMode m = modes[i];
            RectF r = modeCardRects[i];
            boolean sel = (m == currentMode);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(sel ? Color.rgb(30, 41, 59) : Color.argb(210, 15, 23, 42));
            canvas.drawRoundRect(r, dp(18), dp(18), paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(sel ? dp(3) : dp(1.5f));
            paint.setColor(sel ? m.accentColor : Color.rgb(71, 85, 105));
            canvas.drawRoundRect(r, dp(18), dp(18), paint);

            // Badge pill
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(m.accentColor);
            canvas.drawRoundRect(r.left + dp(12), r.top + dp(12), r.left + dp(62), r.top + dp(34), dp(9), dp(9), paint);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(dp(12));
            textPaint.setColor(Color.WHITE);
            canvas.drawText(m.badge, r.left + dp(37), r.top + dp(27.5f), textPaint);

            // Title
            textPaint.setTextAlign(Paint.Align.LEFT);
            textPaint.setTextSize(Math.min(dp(16), r.width() * 0.095f));
            textPaint.setColor(Color.WHITE);
            canvas.drawText(m.title, r.left + dp(12), r.top + dp(58), textPaint);

            // Subtitle (short)
            textPaint.setTypeface(Typeface.DEFAULT);
            textPaint.setTextSize(Math.min(dp(11f), r.width() * 0.065f));
            textPaint.setColor(Color.rgb(203, 213, 225));
            canvas.drawText(m.subtitle, r.left + dp(12), r.top + dp(79), textPaint);

            // Per-mode best score
            textPaint.setTypeface(boldTypeface);
            textPaint.setTextSize(dp(12));
            textPaint.setColor(sel ? m.accentColor : Color.rgb(148, 163, 184));
            canvas.drawText("Рекорд: " + saveData.getBestScore(m), r.left + dp(12), r.bottom - dp(14), textPaint);
        }

        drawStyledButton(canvas, btnModesPlay, "ГРАТИ: " + currentMode.title, currentMode.accentColor, Color.WHITE, dp(18));
    }

    private void drawSkinsMenu(Canvas canvas, float night) {
        drawScrim(canvas, 210, 240);
        float topPad = Math.max(dp(12), safeTop + dp(8));
        float sidePad = Math.max(dp(14), viewW * 0.04f);

        drawBackButton(canvas, btnBack);
        drawCoinPill(canvas, viewW - sidePad - dp(112), topPad, saveData.getTotalCoins());

        // Large live preview of selected/previewed skin
        CarSkin preview = CarSkin.SKINS[previewSkinIndex];
        boolean unlocked = saveData.isSkinUnlocked(previewSkinIndex);
        float prevTop = btnBack.bottom + dp(12);
        float prevBot = skinCardRects[0].top - dp(12);
        float prevMidY = (prevTop + prevBot) * 0.5f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(190, 15, 23, 42));
        tmpRect.set(sidePad, prevTop, viewW - sidePad, prevBot);
        canvas.drawRoundRect(tmpRect, dp(22), dp(22), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(unlocked ? Color.rgb(52, 211, 153) : Color.rgb(245, 158, 11));
        canvas.drawRoundRect(tmpRect, dp(22), dp(22), paint);

        float pScale = Math.min(1.55f, Math.max(0.95f, (prevBot - prevTop) / (carHeight * 1.48f)));
        carRenderer.drawPlayerCar(
            canvas, viewW * 0.30f, prevMidY,
            carWidth * pScale, carHeight * pScale,
            (float) Math.sin(worldTime * 1.8f) * 6f,
            preview, night, worldTime, false, 0f, false, false
        );

        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(Math.min(dp(22), viewW * 0.055f));
        textPaint.setColor(Color.WHITE);
        canvas.drawText(preview.name, viewW * 0.48f, prevMidY - dp(14), textPaint);

        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(dp(13));
        textPaint.setColor(Color.rgb(203, 213, 225));
        canvas.drawText(preview.desc, viewW * 0.48f, prevMidY + dp(10), textPaint);

        textPaint.setTypeface(boldTypeface);
        textPaint.setTextSize(dp(14));
        if (previewSkinIndex == selectedSkinIndex) {
            textPaint.setColor(Color.rgb(52, 211, 153));
            canvas.drawText("✓ ЗАРАЗ ОБРАНО", viewW * 0.48f, prevMidY + dp(34), textPaint);
        } else if (unlocked) {
            textPaint.setColor(Color.rgb(96, 165, 250));
            canvas.drawText("ВІДКРИТО", viewW * 0.48f, prevMidY + dp(34), textPaint);
        } else {
            textPaint.setColor(Color.rgb(250, 204, 21));
            canvas.drawText("ЦІНА: " + preview.cost + " монет", viewW * 0.48f, prevMidY + dp(34), textPaint);
        }

        // 4x2 grid of skin cards with live mini car thumbnails!
        for (int i = 0; i < CarSkin.SKINS.length; i++) {
            CarSkin s = CarSkin.SKINS[i];
            RectF r = skinCardRects[i];
            boolean isPrev = (i == previewSkinIndex);
            boolean isSel = (i == selectedSkinIndex);
            boolean isUn = saveData.isSkinUnlocked(i);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(isPrev ? Color.rgb(30, 41, 59) : Color.argb(215, 15, 23, 42));
            canvas.drawRoundRect(r, dp(14), dp(14), paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(isPrev ? dp(3) : dp(1.5f));
            paint.setColor(isPrev ? Color.rgb(56, 189, 248) : (isSel ? Color.rgb(52, 211, 153) : Color.rgb(71, 85, 105)));
            canvas.drawRoundRect(r, dp(14), dp(14), paint);

            float thumbH = r.height() * 0.56f;
            float thumbW = thumbH * 0.52f;
            carRenderer.drawPlayerCar(canvas, r.centerX(), r.top + r.height() * 0.39f,
                thumbW, thumbH, 0f, s, night, worldTime, false, 0f, false, false);

            textPaint.setTypeface(boldTypeface);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(dp(11));
            if (isSel) {
                textPaint.setColor(Color.rgb(52, 211, 153));
                canvas.drawText("✓ ОБРАНО", r.centerX(), r.bottom - dp(10), textPaint);
            } else if (isUn) {
                textPaint.setColor(Color.rgb(203, 213, 225));
                canvas.drawText("ВІДКРИТО", r.centerX(), r.bottom - dp(10), textPaint);
            } else {
                textPaint.setColor(Color.rgb(250, 204, 21));
                canvas.drawText(s.cost + " мон.", r.centerX(), r.bottom - dp(10), textPaint);
            }
        }

        // Action button
        if (unlocked) {
            drawStyledButton(canvas, btnSkinAction,
                previewSkinIndex == selectedSkinIndex ? "ГОТОВО" : "ОБРАТИ",
                Color.rgb(16, 185, 129), Color.WHITE, dp(19));
        } else {
            boolean canBuy = saveData.getTotalCoins() >= preview.cost;
            drawStyledButton(canvas, btnSkinAction,
                "КУПИТИ: " + preview.cost + " мон.",
                canBuy ? Color.rgb(245, 158, 11) : Color.rgb(71, 85, 105),
                canBuy ? Color.rgb(15, 23, 42) : Color.rgb(203, 213, 225),
                dp(18));
        }
    }

    private void drawHud(Canvas canvas) {
        float topPad = Math.max(dp(12), safeTop + dp(8));
        float sidePad = Math.max(dp(14), viewW * 0.04f);

        // Score pill (top-left)
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(185, 15, 23, 42));
        tmpRect.set(sidePad, topPad, sidePad + dp(126), topPad + dp(52));
        canvas.drawRoundRect(tmpRect, dp(14), dp(14), paint);

        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(dp(10.5f));
        textPaint.setColor(currentMode.accentColor);
        canvas.drawText(currentMode.title, tmpRect.left + dp(11), tmpRect.top + dp(17), textPaint);
        textPaint.setTextSize(dp(20));
        textPaint.setColor(Color.WHITE);
        canvas.drawText(String.valueOf(score), tmpRect.left + dp(11), tmpRect.top + dp(42), textPaint);

        // Compact coins badge below score
        tmpRect.set(sidePad, tmpRect.bottom + dp(6), sidePad + dp(84), tmpRect.bottom + dp(32));
        paint.setColor(Color.argb(175, 15, 23, 42));
        canvas.drawRoundRect(tmpRect, dp(10), dp(10), paint);
        paint.setColor(Color.rgb(250, 204, 21));
        canvas.drawCircle(tmpRect.left + dp(14), tmpRect.centerY(), dp(6.5f), paint);
        textPaint.setTextSize(dp(13));
        textPaint.setColor(Color.rgb(254, 240, 138));
        canvas.drawText(String.valueOf(runCoins), tmpRect.left + dp(26), tmpRect.centerY() + dp(4.5f), textPaint);

        // Center top info: speed + mode stat (Time / Lives / Distance)
        int kmh = (int) (Math.max(0f, roadSpeed / Math.max(1f, baseRoadSpeed)) * 115f);
        textPaint.setTextAlign(Paint.Align.CENTER);
        float centerMidX = viewW * 0.5f + dp(6);
        textPaint.setTextSize(dp(12.5f));
        textPaint.setColor(Color.WHITE);
        canvas.drawText(kmh + " км/год • " + (int) distanceMeters + " м", centerMidX, topPad + dp(68), textPaint);

        if (currentMode == GameMode.TIME_ATTACK) {
            textPaint.setTextSize(dp(19));
            textPaint.setColor(timeLeft < 10f ? Color.rgb(248, 113, 113) : Color.rgb(254, 240, 138));
            canvas.drawText(String.format("⏱ %.1fс", timeLeft), centerMidX, topPad + dp(94), textPaint);
        } else if (currentMode == GameMode.FREE_RIDE) {
            StringBuilder h = new StringBuilder();
            for (int i = 0; i < 3; i++) h.append(i < lives ? "♥ " : "♡ ");
            textPaint.setTextSize(dp(18));
            textPaint.setColor(Color.rgb(248, 113, 113));
            canvas.drawText(h.toString().trim(), centerMidX, topPad + dp(92), textPaint);
        } else if (combo > 1) {
            textPaint.setTextSize(dp(14));
            textPaint.setColor(Color.rgb(56, 189, 248));
            canvas.drawText("КОМБО x" + combo, centerMidX, topPad + dp(90), textPaint);
        }

        // Top-right sound & pause buttons
        drawSoundButton(canvas, btnSound);
        drawPauseButton(canvas, btnPause);

        // Active power-up chips right above left steering button
        float chipY = btnSteerLeft.top - dp(12);
        if (shieldTimer > 0f) {
            drawActiveChip(canvas, sidePad, chipY - dp(22), "ЩИТ " + (int) Math.ceil(shieldTimer) + "с", Color.rgb(56, 189, 248));
            chipY -= dp(28);
        }
        if (magnetTimer > 0f) {
            drawActiveChip(canvas, sidePad, chipY - dp(22), "МАГНІТ " + (int) Math.ceil(magnetTimer) + "с", Color.rgb(244, 114, 182));
        }
    }

    private void drawSteerButtons(Canvas canvas) {
        drawOneSteerButton(canvas, btnSteerLeft, "◀", steerLeftPointers > 0);
        drawOneSteerButton(canvas, btnSteerRight, "▶", steerRightPointers > 0);
    }

    private void drawOneSteerButton(Canvas canvas, RectF r, String symbol, boolean pressed) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(pressed ? Color.argb(215, 59, 130, 246) : Color.argb(145, 15, 23, 42));
        canvas.drawRoundRect(r, dp(22), dp(22), paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(pressed ? dp(3.5f) : dp(2f));
        paint.setColor(pressed ? Color.rgb(191, 219, 254) : Color.argb(190, 148, 163, 184));
        canvas.drawRoundRect(r, dp(22), dp(22), paint);

        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(r.height() * 0.44f);
        textPaint.setColor(Color.WHITE);
        canvas.drawText(symbol, r.centerX(), r.centerY() + r.height() * 0.16f, textPaint);
    }

    private void drawPauseOverlay(Canvas canvas) {
        drawScrim(canvas, 180, 200);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(38));
        textPaint.setColor(Color.WHITE);
        canvas.drawText("ПАУЗА", viewW * 0.5f, viewH * 0.36f, textPaint);

        textPaint.setTextSize(dp(15));
        textPaint.setColor(Color.rgb(186, 230, 253));
        canvas.drawText(currentMode.title + " • " + score + " очок", viewW * 0.5f, viewH * 0.41f, textPaint);

        drawStyledButton(canvas, btnModalPrimary, "ДАЛІ", Color.rgb(16, 185, 129), Color.WHITE, dp(20));
        drawStyledButton(canvas, btnModalSecondary, "ЗАНОВО", Color.rgb(234, 88, 12), Color.WHITE, dp(20));
        drawStyledButton(canvas, btnModalTertiary, "МЕНЮ", Color.rgb(51, 65, 85), Color.WHITE, dp(20));
    }

    private void drawGameOverOverlay(Canvas canvas) {
        drawScrim(canvas, 195, 215);

        float cardW = Math.min(viewW * 0.86f, dp(340));
        float cardH = dp(170);
        tmpRect.set(viewW * 0.5f - cardW * 0.5f, viewH * 0.22f, viewW * 0.5f + cardW * 0.5f, viewH * 0.22f + cardH);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(30, 41, 59));
        canvas.drawRoundRect(tmpRect, dp(22), dp(22), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2.5f));
        paint.setColor(isNewBest ? Color.rgb(250, 204, 21) : Color.rgb(239, 68, 68));
        canvas.drawRoundRect(tmpRect, dp(22), dp(22), paint);

        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(32));
        boolean timeUp = (currentMode == GameMode.TIME_ATTACK && timeLeft <= 0f);
        textPaint.setColor(timeUp ? Color.rgb(52, 211, 153) : Color.rgb(248, 113, 113));
        canvas.drawText(timeUp ? "ЧАС ВИЙШОВ!" : "АВАРІЯ!", viewW * 0.5f, tmpRect.top - dp(16), textPaint);

        if (isNewBest) {
            textPaint.setTextSize(dp(14));
            textPaint.setColor(Color.rgb(250, 204, 21));
            canvas.drawText("★ НОВИЙ РЕКОРД! ★", viewW * 0.5f, tmpRect.top + dp(30), textPaint);
        }

        textPaint.setTextSize(dp(42));
        textPaint.setColor(Color.WHITE);
        canvas.drawText(String.valueOf(score), viewW * 0.5f, tmpRect.top + dp(82), textPaint);

        textPaint.setTextSize(dp(13.5f));
        textPaint.setColor(Color.rgb(148, 163, 184));
        canvas.drawText(currentMode.title + " • Рекорд: " + saveData.getBestScore(currentMode),
            viewW * 0.5f, tmpRect.top + dp(110), textPaint);

        textPaint.setTextSize(dp(13.5f));
        textPaint.setColor(Color.rgb(254, 240, 138));
        canvas.drawText("+" + runCoins + " мон. • " + (int) distanceMeters + " м • Обгонів: " + nearMissCount,
            viewW * 0.5f, tmpRect.top + dp(144), textPaint);

        drawStyledButton(canvas, btnModalPrimary, "ЗАНОВО", Color.rgb(234, 88, 12), Color.WHITE, dp(20));
        drawStyledButton(canvas, btnModalSecondary, "ІНШИЙ РЕЖИМ", Color.rgb(59, 130, 246), Color.WHITE, dp(18));
        drawStyledButton(canvas, btnModalTertiary, "МЕНЮ", Color.rgb(51, 65, 85), Color.WHITE, dp(20));
    }

    private void drawCoinPill(Canvas canvas, float x, float y, int coinsAmount) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(195, 15, 23, 42));
        tmpRect.set(x, y, x + dp(112), y + dp(44));
        canvas.drawRoundRect(tmpRect, dp(14), dp(14), paint);
        paint.setColor(Color.rgb(250, 204, 21));
        canvas.drawCircle(tmpRect.left + dp(18), tmpRect.centerY(), dp(8), paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(dp(16));
        textPaint.setColor(Color.rgb(254, 240, 138));
        canvas.drawText(String.valueOf(coinsAmount), tmpRect.left + dp(34), tmpRect.centerY() + dp(5.5f), textPaint);
    }

    private void drawBackButton(Canvas canvas, RectF r) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(195, 30, 41, 59));
        canvas.drawRoundRect(r, dp(14), dp(14), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1.5f));
        paint.setColor(Color.rgb(100, 116, 139));
        canvas.drawRoundRect(r, dp(14), dp(14), paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(dp(15));
        textPaint.setColor(Color.WHITE);
        canvas.drawText("‹ НАЗАД", r.centerX(), r.centerY() + dp(5.5f), textPaint);
    }

    private void drawActiveChip(Canvas canvas, float x, float y, String label, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(185, 15, 23, 42));
        canvas.drawRoundRect(x, y, x + dp(104), y + dp(24), dp(10), dp(10), paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTextSize(dp(11.5f));
        textPaint.setColor(color);
        canvas.drawText(label, x + dp(10), y + dp(16), textPaint);
    }

    private void drawSoundButton(Canvas canvas, RectF r) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(190, 15, 23, 42));
        canvas.drawRoundRect(r, dp(14), dp(14), paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(r.height() * 0.44f);
        textPaint.setColor(sound.isEnabled() ? Color.WHITE : Color.rgb(248, 113, 113));
        canvas.drawText(sound.isEnabled() ? "♪" : "✕", r.centerX(), r.centerY() + r.height() * 0.16f, textPaint);
    }

    private void drawPauseButton(Canvas canvas, RectF r) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(190, 15, 23, 42));
        canvas.drawRoundRect(r, dp(14), dp(14), paint);
        paint.setColor(Color.WHITE);
        float bw = r.width() * 0.13f;
        float bh = r.height() * 0.40f;
        float cx = r.centerX();
        float cy = r.centerY();
        canvas.drawRoundRect(cx - bw * 1.6f, cy - bh * 0.5f, cx - bw * 0.6f, cy + bh * 0.5f, dp(2), dp(2), paint);
        canvas.drawRoundRect(cx + bw * 0.6f, cy - bh * 0.5f, cx + bw * 1.6f, cy + bh * 0.5f, dp(2), dp(2), paint);
    }

    private void drawStyledButton(Canvas canvas, RectF r, String label, int bgColor, int fgColor, float textSize) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(115, 0, 0, 0));
        canvas.drawRoundRect(r.left, r.top + dp(4), r.right, r.bottom + dp(4), dp(16), dp(16), paint);
        paint.setColor(bgColor);
        canvas.drawRoundRect(r, dp(16), dp(16), paint);
        paint.setColor(Color.argb(42, 255, 255, 255));
        canvas.drawRoundRect(r.left + dp(3), r.top + dp(3), r.right - dp(3), r.centerY(), dp(14), dp(14), paint);
        textPaint.setTypeface(boldTypeface);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(textSize);
        textPaint.setColor(fgColor);
        canvas.drawText(label, r.centerX(), r.centerY() + textSize * 0.34f, textPaint);
    }
}
