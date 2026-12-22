package com.turbolane.game;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight procedural sound synthesizer so the APK needs no external audio assets.
 */
public final class SoundEngine {
    private static final int SAMPLE_RATE = 22050;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Random random = new Random();
    private volatile boolean enabled = true;
    private volatile boolean released = false;

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void playClick() {
        playTone(620, 820, 45, 0.16f, false);
    }

    public void playCoin(int combo) {
        float boost = Math.min(combo, 8) * 55f;
        playSequence(new double[] { 880 + boost, 1320 + boost }, new int[] { 55, 95 }, 0.22f);
    }

    public void playNearMiss(int combo) {
        float base = 420f + Math.min(combo, 6) * 45f;
        playTone(base, base * 1.9f, 130, 0.20f, false);
    }

    public void playPowerUp() {
        playSequence(new double[] { 523.25, 659.25, 783.99, 1046.5 }, new int[] { 55, 55, 55, 110 }, 0.24f);
    }

    public void playNitro() {
        playTone(180, 620, 260, 0.24f, true);
    }

    public void playShieldBreak() {
        playTone(540, 110, 260, 0.30f, true);
    }

    public void playCrash() {
        playTone(160, 42, 420, 0.42f, true);
    }

    public void release() {
        released = true;
        executor.shutdownNow();
    }

    private void playTone(double startFreq, double endFreq, int durationMs, float volume, boolean addNoise) {
        if (!enabled || released) return;
        executor.execute(() -> {
            if (!enabled || released) return;
            int samples = Math.max(1, (SAMPLE_RATE * durationMs) / 1000);
            short[] pcm = new short[samples];
            double phase = 0.0;
            for (int i = 0; i < samples; i++) {
                float t = (float) i / samples;
                double freq = startFreq + (endFreq - startFreq) * t;
                phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
                double wave = Math.sin(phase);
                if (addNoise) {
                    wave = wave * 0.55 + (random.nextDouble() * 2.0 - 1.0) * 0.45;
                }
                float env = (1.0f - t);
                if (t < 0.06f) {
                    env *= t / 0.06f;
                }
                pcm[i] = (short) (wave * env * volume * Short.MAX_VALUE);
            }
            writePcm(pcm);
        });
    }

    private void playSequence(double[] freqs, int[] durationsMs, float volume) {
        if (!enabled || released) return;
        executor.execute(() -> {
            if (!enabled || released) return;
            int totalSamples = 0;
            for (int d : durationsMs) {
                totalSamples += Math.max(1, (SAMPLE_RATE * d) / 1000);
            }
            short[] pcm = new short[totalSamples];
            int offset = 0;
            for (int n = 0; n < freqs.length; n++) {
                int len = Math.max(1, (SAMPLE_RATE * durationsMs[n]) / 1000);
                double phase = 0.0;
                double freq = freqs[n];
                for (int i = 0; i < len; i++) {
                    float t = (float) i / len;
                    phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;
                    float env = 1.0f - t * 0.75f;
                    if (t < 0.08f) env *= t / 0.08f;
                    pcm[offset + i] = (short) (Math.sin(phase) * env * volume * Short.MAX_VALUE);
                }
                offset += len;
            }
            writePcm(pcm);
        });
    }

    private void writePcm(short[] pcm) {
        AudioTrack track = null;
        try {
            int byteSize = pcm.length * 2;
            track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                .setAudioFormat(new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build())
                .setBufferSizeInBytes(Math.max(byteSize, AudioTrack.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build();
            track.write(pcm, 0, pcm.length);
            track.play();
            int sleepMs = (int) ((pcm.length * 1000L) / SAMPLE_RATE) + 25;
            Thread.sleep(sleepMs);
        } catch (Throwable ignored) {
            // Audio playback is best-effort on constrained devices/emulators.
        } finally {
            if (track != null) {
                try {
                    track.release();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
