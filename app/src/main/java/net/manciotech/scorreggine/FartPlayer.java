package net.manciotech.scorreggine;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Random;
import java.util.function.IntConsumer;

/** Plays the farts, also overlapping, and can silence all of them at once. */
final class FartPlayer {
    /** SoundPool does not report the end of a sound, so the length in milliseconds is kept here. */
    record Fart(String name, int sound, int millis) {}

    /** First names only. They are the same in every language and are never translated. */
    static final List<Fart> FARTS = List.of(
            new Fart("Pierino", R.raw.fart1, 473),
            new Fart("Gertrude", R.raw.fart2, 1323),
            new Fart("Osvaldo", R.raw.fart3, 3223),
            new Fart("Pina", R.raw.fart4, 823),
            new Fart("Bruno", R.raw.fart5, 573),
            new Fart("Carmela", R.raw.fart6, 1623),
            new Fart("Ugo", R.raw.fart7, 273),
            new Fart("Concetta", R.raw.fart8, 1823),
            new Fart("Armando", R.raw.fart9, 1123),
            new Fart("Adalgisa", R.raw.fart10, 1723),
            new Fart("Ernesto", R.raw.fart11, 2223),
            new Fart("Amadeo", R.raw.fart12, 2423),
            new Fart("Gino", R.raw.fart13, 1923),
            new Fart("Brunilde", R.raw.fart14, 2823));
    static final String GRANDPA = "Il nonno";

    private static final int MAX_STREAMS = 8;
    private static final int GRANDPA_FARTS = 50;
    private static final long GRANDPA_INTERVAL_MS = 500;
    private static final long QUIET_AFTER_MS = 400;

    private final SoundPool pool = new SoundPool.Builder()
            .setMaxStreams(MAX_STREAMS)
            .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
            .build();
    private final int[] sounds = new int[FARTS.size()];
    private final ArrayDeque<Integer> streams = new ArrayDeque<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Runnable grandpaStep = this::nextGrandpaFart;
    private final Runnable quiet = this::becameQuiet;
    private final IntConsumer onQuiet;
    private int grandpaRemaining;
    private int playedSinceQuiet;
    private long lastSoundEnds;

    /** @param onQuiet called with the number of farts just heard when they have all ended by themselves,
     *                 never when they are silenced with {@link #stopAll()} */
    FartPlayer(Context context, IntConsumer onQuiet) {
        this.onQuiet = onQuiet;
        for (int i = 0; i < sounds.length; i++) sounds[i] = pool.load(context, FARTS.get(i).sound(), 1);
    }

    void play(int index) {
        int stream = pool.play(sounds[index], 1, 1, 1, 0, 1);
        if (stream == 0) return;
        streams.addLast(stream);
        if (streams.size() > MAX_STREAMS) streams.removeFirst();
        playedSinceQuiet++;
        lastSoundEnds = Math.max(lastSoundEnds, SystemClock.uptimeMillis() + FARTS.get(index).millis());
        handler.removeCallbacks(quiet);
        handler.postAtTime(quiet, lastSoundEnds + QUIET_AFTER_MS);
    }

    void playRandom() {
        play(random.nextInt(sounds.length));
    }

    /** Fifty random farts, half a second apart. Pressing again starts over. */
    void startGrandpa() {
        handler.removeCallbacks(grandpaStep);
        grandpaRemaining = GRANDPA_FARTS;
        nextGrandpaFart();
    }

    boolean grandpaRunning() {
        return grandpaRemaining > 0;
    }

    private void nextGrandpaFart() {
        if (grandpaRemaining <= 0) return;
        grandpaRemaining--;
        playRandom();
        if (grandpaRemaining > 0) handler.postDelayed(grandpaStep, GRANDPA_INTERVAL_MS);
    }

    private void becameQuiet() {
        if (grandpaRunning()) return;
        int played = playedSinceQuiet;
        playedSinceQuiet = 0;
        onQuiet.accept(played);
    }

    void stopAll() {
        handler.removeCallbacks(grandpaStep);
        handler.removeCallbacks(quiet);
        playedSinceQuiet = 0;
        lastSoundEnds = 0;
        grandpaRemaining = 0;
        while (!streams.isEmpty()) pool.stop(streams.removeFirst());
    }

    void close() {
        stopAll();
        pool.release();
    }
}
