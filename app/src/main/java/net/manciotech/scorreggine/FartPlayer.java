package net.manciotech.scorreggine;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Random;

/** Plays the farts, also overlapping, and can silence all of them at once. */
final class FartPlayer {
    record Fart(String name, int sound) {}

    /** First names only. They are the same in every language and are never translated. */
    static final List<Fart> FARTS = List.of(
            new Fart("Pierino", R.raw.fart1),
            new Fart("Gertrude", R.raw.fart2),
            new Fart("Osvaldo", R.raw.fart3),
            new Fart("Pina", R.raw.fart4),
            new Fart("Bruno", R.raw.fart5),
            new Fart("Carmela", R.raw.fart6),
            new Fart("Ugo", R.raw.fart7),
            new Fart("Concetta", R.raw.fart8),
            new Fart("Armando", R.raw.fart9),
            new Fart("Adalgisa", R.raw.fart10),
            new Fart("Ernesto", R.raw.fart11),
            new Fart("Amadeo", R.raw.fart12),
            new Fart("Gino", R.raw.fart13),
            new Fart("Brunilde", R.raw.fart14));
    static final String GRANDPA = "Il nonno";

    private static final int MAX_STREAMS = 8;
    private static final int GRANDPA_FARTS = 50;
    private static final long GRANDPA_INTERVAL_MS = 500;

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
    private int grandpaRemaining;

    FartPlayer(Context context) {
        for (int i = 0; i < sounds.length; i++) sounds[i] = pool.load(context, FARTS.get(i).sound(), 1);
    }

    void play(int index) {
        int stream = pool.play(sounds[index], 1, 1, 1, 0, 1);
        if (stream == 0) return;
        streams.addLast(stream);
        if (streams.size() > MAX_STREAMS) streams.removeFirst();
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

    void stopAll() {
        handler.removeCallbacks(grandpaStep);
        grandpaRemaining = 0;
        while (!streams.isEmpty()) pool.stop(streams.removeFirst());
    }

    void close() {
        stopAll();
        pool.release();
    }
}
