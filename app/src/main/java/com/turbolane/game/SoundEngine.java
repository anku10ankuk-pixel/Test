package com.turbolane.game;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Low-latency non-blocking PCM sound synthesizer.
 * Pre-generates short clips and plays overlapping sounds concurrently without queue lag.
 */
public final class SoundEngine {
    private static final int SAMPLE_RATE = 22050;
    private static final int MAX_CONCURRENT_VOICES = 4;

    private final ExecutorService executor = Executors.newFixedThreadPool(MAX_CONCURRENT_VOICES);
    private final AtomicInteger activeVoices = new AtomicInteger(0);
    private final Random random = new Random();

    private final short[] clipClick;
    private final short[] clipGate;
    private final short[] clipPowerUp;
    private final short[] clipShieldBreak;
    private final short[] clipCrash;
    private final short[] clipError;

    private volatile boolean enabled = true;
    private volatile boolean released = false;

    public SoundEngine() {
        clipClick = makeTone(680, 860, 32, 0.14f, false);
        clipGate = makeSequence(new double[] { 587.33, 880.0 }, new int[] { 48, 82 }, 0.22f);
        clipPowerUp = makeSequence(new double[] { 523.25, 659.25, 783.99, 1046.5 }, new int[] { 42, 42, 42, 90 }, 0.22f);
        clipShieldBreak = makeTone(460, 120, 210, 0.28f, true);
        clipCrash = makeTone(145, 38, 340, 0.36f, true);
        clipError = makeTone(240, 165, 110, 0.18f, false);
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void playClick() {
        playBuffer(clipClick);
    }

    public void playError() {
        playBuffer(clipError);
    }

    public void playCoin(int combo) {
        if (!enabled || released) return;
        float boost = Math.min(combo, 8) * 52f;
        playBuffer(makeSequence(new double[] { 880 + boost, 1320 + boost }, new int[] { 40, 72 }, 0.20f));
    }

    public void playNearMiss(int combo) {
        if (!enabled || released) return;
        float base = 440f + Math.min(combo, 6) * 45f;
        playBuffer(makeTone(base, base * 1.75f, 105, 0.18f, false));
    }

    public void playGate() {
        playBuffer(clipGate);
    }

    public void playPowerUp() {
        playBuffer(clipPowerUp);
    }

    public void playShieldBreak() {
        playBuffer(clipShieldBreak);
    }

    public void playCrash() {
        playBuffer(clipCrash);
    }

    public void release() {
        released = true;
        executor.shutdownNow();
    }

    private void playBuffer(short[] pcm) {
        if (!enabled || released || pcm == null || pcm.length == 0) return;
        if (activeVoices.get() >= MAX_CONCURRENT_VOICES) return;
        activeVoices.incrementAndGet();
        executor.execute(() -> {
            AudioTrack track = null;
            try {
                int minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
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
                    .setBufferSizeInBytes(Math.max(byteSize, minBuf))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build();
                track.write(pcm, 0, pcm.length);
                track.play();
                int ms = Math.max(25, (int) ((pcm.length * 1000L) / SAMPLE_RATE) + 12);
                Thread.sleep(ms);
            } catch (Throwable ignored) {
                // Best-effort audio playback.
            } finally {
                if (track != null) {
                    try {
                        track.release();
                    } catch (Throwable ignored) {
                    }
                }
                activeVoices.decrementAndGet();
            }
        });
    }

    private short[] makeTone(double startFreq, double endFreq, int durationMs, float volume, boolean addNoise) {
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
            float env = 1.0f - t;
            if (t < 0.05f) env *= t / 0.05f;
            pcm[i] = (short) (wave * env * volume * Short.MAX_VALUE);
        }
        return pcm;
    }

    private short[] makeSequence(double[] freqs, int[] durationsMs, float volume) {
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
                float env = 1.0f - t * 0.72f;
                if (t < 0.06f) env *= t / 0.06f;
                pcm[offset + i] = (short) (Math.sin(phase) * env * volume * Short.MAX_VALUE);
            }
            offset += len;
        }
        return pcm;
    }
}
