package com.turbolane.game;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Shared high-craft top-down car renderer for player skins, showcase previews, and traffic AI.
 */
final class CarRenderer {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private float density = 1f;

    void setDensity(float density) {
        this.density = density;
    }

    private float dp(float v) {
        return v * density;
    }

    void drawPlayerCar(
        Canvas canvas,
        float x,
        float y,
        float w,
        float h,
        float tiltDeg,
        CarSkin skin,
        float night,
        float worldTime,
        boolean hasShield,
        float shieldTimeLeft,
        boolean hasMagnet,
        boolean blinkInvincible
    ) {
        if (blinkInvincible && ((int) (worldTime * 16f) % 2 == 0)) {
            return;
        }

        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(tiltDeg);

        // Soft headlight beams at dusk/night (always pointing UP / forward)
        if (night > 0.08f) {
            drawHeadlightBeam(canvas, w, h, night * 130f, 2.65f);
        }

        // Neon underglow for special skins
        if (skin.underglowColor != 0) {
            float glowStrength = 0.25f + night * 0.45f;
            int c = skin.underglowColor;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb((int) (glowStrength * 140), Color.red(c), Color.green(c), Color.blue(c)));
            rect.set(-w * 0.60f, -h * 0.56f, w * 0.60f, h * 0.56f);
            canvas.drawRoundRect(rect, w * 0.34f, w * 0.34f, paint);
        }

        // Ground shadow
        drawShadowAndTires(canvas, w, h, 115);

        // Base chassis silhouette
        float bodyRadius = (skin.style == CarSkin.STYLE_HYPER || skin.style == CarSkin.STYLE_CYBER) ? w * 0.28f : w * 0.23f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(skin.darkColor);
        rect.set(-w * 0.48f, -h * 0.50f, w * 0.48f, h * 0.50f);
        canvas.drawRoundRect(rect, bodyRadius, bodyRadius, paint);

        paint.setColor(skin.bodyColor);
        rect.set(-w * 0.44f, -h * 0.47f, w * 0.44f, h * 0.45f);
        canvas.drawRoundRect(rect, bodyRadius * 0.86f, bodyRadius * 0.86f, paint);

        // Skin-specific decals & hood details
        drawSkinDecals(canvas, w, h, skin, worldTime);

        // Windshield
        paint.setColor(Color.rgb(15, 23, 42));
        rect.set(-w * 0.36f, -h * 0.21f, w * 0.36f, h * 0.01f);
        canvas.drawRoundRect(rect, w * 0.11f, w * 0.11f, paint);

        // Windshield reflection glint
        paint.setColor(Color.argb(115, 186, 230, 253));
        path.reset();
        path.moveTo(-w * 0.28f, -h * 0.17f);
        path.lineTo(-w * 0.08f, -h * 0.17f);
        path.lineTo(-w * 0.16f, -h * 0.03f);
        path.lineTo(-w * 0.32f, -h * 0.03f);
        path.close();
        canvas.drawPath(path, paint);

        // Cabin roof
        int roofOuter = (skin.style == CarSkin.STYLE_SEDAN || skin.style == CarSkin.STYLE_HYPER)
            ? Color.rgb(15, 23, 42) : (skin.style == CarSkin.STYLE_POLICE ? Color.rgb(248, 250, 252) : skin.darkColor);
        int roofInner = (skin.style == CarSkin.STYLE_SEDAN || skin.style == CarSkin.STYLE_HYPER)
            ? Color.rgb(30, 41, 59) : (skin.style == CarSkin.STYLE_POLICE ? Color.rgb(226, 232, 240) : skin.bodyColor);
        paint.setColor(roofOuter);
        rect.set(-w * 0.34f, -h * 0.02f, w * 0.34f, h * 0.24f);
        canvas.drawRoundRect(rect, w * 0.10f, w * 0.10f, paint);
        paint.setColor(roofInner);
        rect.set(-w * 0.30f, h * 0.01f, w * 0.30f, h * 0.21f);
        canvas.drawRoundRect(rect, w * 0.08f, w * 0.08f, paint);

        // Roof attachments (Taxi sign / Police lightbar)
        if (skin.style == CarSkin.STYLE_TAXI) {
            paint.setColor(Color.rgb(15, 23, 42));
            rect.set(-w * 0.18f, h * 0.07f, w * 0.18f, h * 0.16f);
            canvas.drawRoundRect(rect, dp(3), dp(3), paint);
            paint.setColor(Color.rgb(254, 240, 138));
            canvas.drawRect(-w * 0.13f, h * 0.09f, w * 0.13f, h * 0.14f, paint);
        } else if (skin.style == CarSkin.STYLE_POLICE) {
            drawPoliceBar(canvas, w, h, worldTime, night);
        }

        // Rear glass
        paint.setColor(Color.rgb(15, 23, 42));
        rect.set(-w * 0.30f, h * 0.24f, w * 0.30f, h * 0.35f);
        canvas.drawRoundRect(rect, w * 0.08f, w * 0.08f, paint);

        // Spoiler for sporty skins
        if (skin.style == CarSkin.STYLE_COUPE || skin.style == CarSkin.STYLE_MUSCLE
            || skin.style == CarSkin.STYLE_CYBER || skin.style == CarSkin.STYLE_HYPER) {
            paint.setColor(Color.rgb(15, 23, 42));
            rect.set(-w * 0.49f, h * 0.39f, w * 0.49f, h * 0.475f);
            canvas.drawRoundRect(rect, dp(3), dp(3), paint);
            paint.setColor(skin.accentColor);
            canvas.drawRect(-w * 0.44f, h * 0.42f, w * 0.44f, h * 0.445f, paint);
        }

        // Headlights (front = top edge)
        paint.setColor(Color.rgb(254, 249, 195));
        rect.set(-w * 0.38f, -h * 0.485f, -w * 0.17f, -h * 0.42f);
        canvas.drawRoundRect(rect, dp(3), dp(3), paint);
        rect.set(w * 0.17f, -h * 0.485f, w * 0.38f, -h * 0.42f);
        canvas.drawRoundRect(rect, dp(3), dp(3), paint);

        // Taillights (rear = bottom edge)
        paint.setColor(Color.rgb(239, 68, 68));
        rect.set(-w * 0.38f, h * 0.455f, -w * 0.17f, h * 0.495f);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);
        rect.set(w * 0.17f, h * 0.455f, w * 0.38f, h * 0.495f);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);

        if (night > 0.25f) {
            paint.setColor(Color.argb((int) (night * 95), 239, 68, 68));
            canvas.drawCircle(-w * 0.27f, h * 0.48f, dp(10), paint);
            canvas.drawCircle(w * 0.27f, h * 0.48f, dp(10), paint);
        }

        // Side mirrors
        paint.setColor(skin.darkColor);
        canvas.drawOval(-w * 0.56f, -h * 0.14f, -w * 0.42f, -h * 0.04f, paint);
        canvas.drawOval(w * 0.42f, -h * 0.14f, w * 0.56f, -h * 0.04f, paint);

        // Shield bubble
        if (hasShield) {
            float blink = (shieldTimeLeft < 2.5f && ((int) (worldTime * 10f) % 2 == 0)) ? 0.28f : 1f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb((int) (45 * blink), 56, 189, 248));
            canvas.drawOval(-w * 0.72f, -h * 0.62f, w * 0.72f, h * 0.62f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(3.2f));
            paint.setColor(Color.argb((int) (220 * blink), 125, 211, 252));
            canvas.drawOval(-w * 0.72f, -h * 0.62f, w * 0.72f, h * 0.62f, paint);
        }

        // Magnet pulse ring
        if (hasMagnet) {
            float wave = (worldTime * 2.1f) % 1f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2.5f));
            paint.setColor(Color.argb((int) ((1f - wave) * 180), 244, 114, 182));
            canvas.drawCircle(0, 0, w * (0.65f + wave * 0.90f), paint);
        }

        canvas.restore();
    }

    private void drawSkinDecals(Canvas canvas, float w, float h, CarSkin skin, float worldTime) {
        switch (skin.style) {
            case CarSkin.STYLE_COUPE:
                paint.setColor(skin.secondaryColor);
                float sw = w * 0.085f;
                canvas.drawRect(-w * 0.13f, -h * 0.46f, -w * 0.13f + sw, h * 0.43f, paint);
                canvas.drawRect(w * 0.13f - sw, -h * 0.46f, w * 0.13f, h * 0.43f, paint);
                break;

            case CarSkin.STYLE_SEDAN:
                // Clean subtle center crease
                paint.setColor(Color.argb(60, 255, 255, 255));
                canvas.drawRect(-w * 0.03f, -h * 0.45f, w * 0.03f, -h * 0.22f, paint);
                break;

            case CarSkin.STYLE_TAXI:
                // Checkered racing band across hood & trunk
                float sq = w * 0.09f;
                paint.setColor(Color.rgb(15, 23, 42));
                for (int i = 0; i < 8; i++) {
                    if (i % 2 == 0) {
                        float cx = -w * 0.36f + i * sq;
                        canvas.drawRect(cx, -h * 0.36f, cx + sq, -h * 0.31f, paint);
                        canvas.drawRect(cx, h * 0.37f, cx + sq, h * 0.42f, paint);
                    }
                }
                break;

            case CarSkin.STYLE_MUSCLE:
                // Hood scoop + twin black stripes
                paint.setColor(skin.secondaryColor);
                canvas.drawRect(-w * 0.18f, -h * 0.46f, w * 0.18f, -h * 0.22f, paint);
                paint.setColor(skin.accentColor);
                canvas.drawRect(-w * 0.08f, -h * 0.39f, w * 0.08f, -h * 0.26f, paint);
                paint.setColor(Color.rgb(15, 23, 42));
                canvas.drawRect(-w * 0.055f, -h * 0.37f, w * 0.055f, -h * 0.28f, paint);
                break;

            case CarSkin.STYLE_POLICE:
                // White front hood & trunk panels
                paint.setColor(skin.secondaryColor);
                canvas.drawRoundRect(-w * 0.38f, -h * 0.43f, w * 0.38f, -h * 0.24f, dp(4), dp(4), paint);
                canvas.drawRect(-w * 0.38f, h * 0.35f, w * 0.38f, h * 0.44f, paint);
                break;

            case CarSkin.STYLE_CYBER:
                // Glowing cyan V-stripe & side strips
                paint.setColor(skin.secondaryColor);
                canvas.drawRect(-w * 0.42f, -h * 0.35f, -w * 0.37f, h * 0.35f, paint);
                canvas.drawRect(w * 0.37f, -h * 0.35f, w * 0.42f, h * 0.35f, paint);
                path.reset();
                path.moveTo(0, -h * 0.44f);
                path.lineTo(-w * 0.22f, -h * 0.22f);
                path.lineTo(-w * 0.12f, -h * 0.22f);
                path.lineTo(0, -h * 0.34f);
                path.lineTo(w * 0.12f, -h * 0.22f);
                path.lineTo(w * 0.22f, -h * 0.22f);
                path.close();
                canvas.drawPath(path, paint);
                break;

            case CarSkin.STYLE_FLAME:
                // Orange-yellow flame tongues shooting back from front bumper
                float flicker = (float) Math.sin(worldTime * 12f) * h * 0.01f;
                paint.setColor(skin.secondaryColor);
                path.reset();
                path.moveTo(-w * 0.38f, -h * 0.46f);
                path.lineTo(-w * 0.25f, -h * 0.18f + flicker);
                path.lineTo(-w * 0.12f, -h * 0.31f);
                path.lineTo(0, -h * 0.15f - flicker);
                path.lineTo(w * 0.12f, -h * 0.31f);
                path.lineTo(w * 0.25f, -h * 0.18f + flicker);
                path.lineTo(w * 0.38f, -h * 0.46f);
                path.close();
                canvas.drawPath(path, paint);
                paint.setColor(skin.accentColor);
                path.reset();
                path.moveTo(-w * 0.28f, -h * 0.46f);
                path.lineTo(-w * 0.16f, -h * 0.28f);
                path.lineTo(0, -h * 0.24f);
                path.lineTo(w * 0.16f, -h * 0.28f);
                path.lineTo(w * 0.28f, -h * 0.46f);
                path.close();
                canvas.drawPath(path, paint);
                break;

            case CarSkin.STYLE_HYPER:
                // Carbon fiber hood + gold pinstripe
                paint.setColor(skin.secondaryColor);
                path.reset();
                path.moveTo(-w * 0.30f, -h * 0.45f);
                path.lineTo(w * 0.30f, -h * 0.45f);
                path.lineTo(w * 0.20f, -h * 0.21f);
                path.lineTo(-w * 0.20f, -h * 0.21f);
                path.close();
                canvas.drawPath(path, paint);
                paint.setColor(skin.accentColor);
                canvas.drawRect(-w * 0.025f, -h * 0.45f, w * 0.025f, h * 0.43f, paint);
                break;
        }
    }

    void drawTrafficCar(Canvas canvas, RoadEntities.TrafficCar c, float night, float worldTime) {
        canvas.save();
        canvas.translate(c.x, c.y);
        if (c.smashed) {
            canvas.rotate(c.smashRot);
        } else if (c.oncoming) {
            // Rotate 180 degrees so oncoming cars drive HEAD-FIRST toward the player!
            canvas.rotate(180f);
        } else if (c.changingLane) {
            canvas.rotate(c.signalDir * 6.5f);
        }

        float w = c.width;
        float h = c.height;

        // Headlight beams at night OR always faintly for oncoming cars so player reads direction immediately!
        if (!c.smashed && (night > 0.12f || c.oncoming)) {
            float alpha = c.oncoming ? Math.max(85f, night * 145f) : (night * 85f);
            drawHeadlightBeam(canvas, w, h, alpha, c.oncoming ? 2.15f : 1.35f);
        }

        drawShadowAndTires(canvas, w, h, 100);

        // Main body
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(c.darkColor);
        rect.set(-w * 0.47f, -h * 0.49f, w * 0.47f, h * 0.49f);
        canvas.drawRoundRect(rect, w * 0.22f, w * 0.22f, paint);
        paint.setColor(c.bodyColor);
        rect.set(-w * 0.43f, -h * 0.46f, w * 0.43f, h * 0.45f);
        canvas.drawRoundRect(rect, w * 0.19f, w * 0.19f, paint);

        if (c.type == RoadEntities.TYPE_VAN) {
            paint.setColor(Color.rgb(226, 232, 240));
            rect.set(-w * 0.36f, -h * 0.20f, w * 0.36f, h * 0.41f);
            canvas.drawRoundRect(rect, dp(5), dp(5), paint);
            paint.setColor(Color.rgb(15, 23, 42));
            rect.set(-w * 0.36f, -h * 0.36f, w * 0.36f, -h * 0.22f);
            canvas.drawRoundRect(rect, dp(4), dp(4), paint);
        } else {
            // Windshield
            paint.setColor(Color.rgb(15, 23, 42));
            rect.set(-w * 0.35f, -h * 0.21f, w * 0.35f, h * 0.01f);
            canvas.drawRoundRect(rect, w * 0.09f, w * 0.09f, paint);

            // Roof
            paint.setColor(c.type == RoadEntities.TYPE_POLICE ? Color.rgb(248, 250, 252) : c.darkColor);
            rect.set(-w * 0.32f, -h * 0.02f, w * 0.32f, h * 0.24f);
            canvas.drawRoundRect(rect, w * 0.08f, w * 0.08f, paint);

            // Rear window
            paint.setColor(Color.rgb(15, 23, 42));
            rect.set(-w * 0.30f, h * 0.25f, w * 0.30f, h * 0.36f);
            canvas.drawRoundRect(rect, w * 0.06f, w * 0.06f, paint);

            if (c.type == RoadEntities.TYPE_TAXI) {
                paint.setColor(Color.rgb(15, 23, 42));
                rect.set(-w * 0.18f, h * 0.06f, w * 0.18f, h * 0.16f);
                canvas.drawRoundRect(rect, dp(3), dp(3), paint);
                paint.setColor(Color.rgb(254, 240, 138));
                canvas.drawRect(-w * 0.12f, h * 0.08f, w * 0.12f, h * 0.14f, paint);
            } else if (c.type == RoadEntities.TYPE_POLICE) {
                drawPoliceBar(canvas, w, h, worldTime, night);
            } else if (c.type == RoadEntities.TYPE_MUSCLE) {
                paint.setColor(Color.argb(200, 248, 250, 252));
                canvas.drawRect(-w * 0.06f, -h * 0.45f, w * 0.06f, -h * 0.22f, paint);
            }
        }

        // Front headlights
        paint.setColor(Color.rgb(254, 249, 195));
        rect.set(-w * 0.36f, -h * 0.48f, -w * 0.16f, -h * 0.42f);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);
        rect.set(w * 0.16f, -h * 0.48f, w * 0.36f, -h * 0.42f);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);

        // Rear taillights (brighten strongly when braking behind another car!)
        int tailColor = c.braking ? Color.rgb(255, 55, 55) : Color.rgb(200, 32, 32);
        paint.setColor(tailColor);
        rect.set(-w * 0.36f, h * 0.44f, -w * 0.16f, h * 0.49f);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);
        rect.set(w * 0.16f, h * 0.44f, w * 0.36f, h * 0.49f);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);

        if (c.braking || night > 0.2f) {
            int haloA = c.braking ? 145 : (int) (night * 95);
            paint.setColor(Color.argb(haloA, 239, 68, 68));
            canvas.drawCircle(-w * 0.26f, h * 0.47f, c.braking ? dp(13) : dp(10), paint);
            canvas.drawCircle(w * 0.26f, h * 0.47f, c.braking ? dp(13) : dp(10), paint);
        }

        // Blinking amber turn signal before/during lane change!
        if (!c.smashed && c.signalDir != 0 && ((int) (worldTime * 7f) % 2 == 0)) {
            float sx = c.signalDir < 0 ? -w * 0.42f : w * 0.42f;
            paint.setColor(Color.rgb(251, 191, 36));
            canvas.drawCircle(sx, -h * 0.41f, dp(5.5f), paint);
            canvas.drawCircle(sx, h * 0.42f, dp(5.5f), paint);
            paint.setColor(Color.argb(115, 251, 191, 36));
            canvas.drawCircle(sx, -h * 0.41f, dp(10), paint);
            canvas.drawCircle(sx, h * 0.42f, dp(10), paint);
        }

        canvas.restore();
    }

    private void drawShadowAndTires(Canvas canvas, float w, float h, int shadowAlpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(shadowAlpha, 0, 0, 0));
        rect.set(-w * 0.49f + dp(4), -h * 0.47f + dp(6), w * 0.49f + dp(4), h * 0.50f + dp(6));
        canvas.drawRoundRect(rect, w * 0.24f, w * 0.24f, paint);

        paint.setColor(Color.rgb(15, 23, 42));
        float tw = w * 0.15f;
        float th = h * 0.21f;
        rect.set(-w * 0.53f, -h * 0.34f, -w * 0.53f + tw, -h * 0.34f + th);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);
        rect.set(w * 0.53f - tw, -h * 0.34f, w * 0.53f, -h * 0.34f + th);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);
        rect.set(-w * 0.53f, h * 0.14f, -w * 0.53f + tw, h * 0.14f + th);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);
        rect.set(w * 0.53f - tw, h * 0.14f, w * 0.53f, h * 0.14f + th);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);
    }

    private void drawHeadlightBeam(Canvas canvas, float w, float h, float alpha, float lenMult) {
        path.reset();
        path.moveTo(-w * 0.34f, -h * 0.45f);
        path.lineTo(-w * 0.90f, -h * lenMult);
        path.lineTo(w * 0.90f, -h * lenMult);
        path.lineTo(w * 0.34f, -h * 0.45f);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, -h * 0.45f, 0, -h * lenMult,
            Color.argb((int) Math.min(200f, alpha), 254, 249, 195),
            Color.argb(0, 254, 249, 195),
            Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    private void drawPoliceBar(Canvas canvas, float w, float h, float worldTime, float night) {
        boolean flashRed = ((int) (worldTime * 8f) % 2 == 0);
        paint.setColor(flashRed ? Color.rgb(239, 68, 68) : Color.rgb(30, 64, 175));
        rect.set(-w * 0.28f, h * 0.05f, -dp(1.5f), h * 0.15f);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);
        paint.setColor(flashRed ? Color.rgb(127, 29, 29) : Color.rgb(59, 130, 246));
        rect.set(dp(1.5f), h * 0.05f, w * 0.28f, h * 0.15f);
        canvas.drawRoundRect(rect, dp(2), dp(2), paint);

        int glowAlpha = night > 0.2f ? 115 : 75;
        paint.setColor(flashRed ? Color.argb(glowAlpha, 239, 68, 68) : Color.argb(glowAlpha, 59, 130, 246));
        canvas.drawCircle(flashRed ? -w * 0.15f : w * 0.15f, h * 0.10f, w * 0.62f, paint);
    }
}
