package com.mancio.scorreggine

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

data class Fart(val name: String, val resId: Int)

val farts: List<Fart> = listOf(
    Fart("Toot Toot", R.raw.fart1),
    Fart("Jack the Ripper", R.raw.fart2),
    Fart("Snap Crackle Plop", R.raw.fart3),
    Fart("Squit", R.raw.fart4),
    Fart("Squat", R.raw.fart5),
    Fart("Raspberry", R.raw.fart6),
    Fart("Tuppence", R.raw.fart7),
    Fart("Lift Off", R.raw.fart8),
    Fart("Trouser Trumpet", R.raw.fart9),
    Fart("The Fizzler", R.raw.fart10),
    Fart("Windy Valley", R.raw.fart11),
    Fart("Eine Kleine Fartmusik", R.raw.fart12),
    Fart("Fartception", R.raw.fart13),
    Fart("Fart The Return", R.raw.fart14),
)

/** Plays farts through a SoundPool so overlapping playback works like the web version. */
class FartPlayer(context: Context) {

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(8)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val soundIds: Map<Int, Int> =
        farts.associate { it.resId to soundPool.load(context, it.resId, 1) }

    fun play(fart: Fart) {
        soundIds[fart.resId]?.let { soundPool.play(it, 1f, 1f, 1, 0, 1f) }
    }

    fun playRandom() = play(farts.random())

    fun release() = soundPool.release()
}
