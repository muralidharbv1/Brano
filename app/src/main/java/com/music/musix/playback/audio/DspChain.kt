package com.music.musix.playback.audio

import android.util.Log
import com.music.musix.BuildConfig
import com.music.musix.playback.EqualizerProcessor
import com.music.musix.playback.LoudnessProcessor
import com.music.musix.playback.ReverbProcessor
import com.music.musix.playback.SpatialAudioProcessor

/**
 * Composite DSP chain executing Brano's custom audio processors in sequence:
 *
 * AudioBlock(Float32) -> SpatialAudioProcessor -> EqualizerProcessor
 *   -> ReverbProcessor -> LoudnessProcessor -> AudioBlock(Float32)
 *
 * Reverb follows the equaliser so the room hears the listener's tone, and
 * before loudness so the limiter sees whatever energy the tail adds.
 *
 * Operates purely on in-place Float32 audio blocks without intermediate fixed-point quantization,
 * preserving full dynamic range and headroom.
 */
class DspChain(
    val spatial: SpatialAudioProcessor = SpatialAudioProcessor(),
    val equalizer: EqualizerProcessor = EqualizerProcessor(),
    val loudness: LoudnessProcessor = LoudnessProcessor(),
    val reverb: ReverbProcessor = ReverbProcessor(),
) : FloatAudioProcessor {

    private var currentSampleRate: Int = 0
    private var processCounter: Long = 0L

    override fun configure(sampleRate: Int, channelCount: Int) {
        this.currentSampleRate = sampleRate
        spatial.configure(sampleRate, channelCount)
        equalizer.configure(sampleRate, channelCount)
        reverb.configure(sampleRate, channelCount)
        loudness.configure(sampleRate, channelCount)
    }

    /** A new track has begun gaplessly on this sink; see [LoudnessProcessor.onStreamBoundary]. */
    fun onStreamBoundary() {
        loudness.onStreamBoundary()
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0) return

        if (BuildConfig.DEBUG) {
            processCounter++
            if (processCounter == 1L || processCounter % 500L == 0L) {
                try {
                    val count = processCounter
                    val frames = block.frameCount
                    val sr = currentSampleRate
                    val spatialOn = spatial.enabled
                    val eqOn = equalizer.isEnabled
                    val reverbOn = reverb.isActive
                    Log.d(
                        TAG,
                        "process() #$count frames=$frames sr=$sr " +
                            "spatial=$spatialOn eq=$eqOn reverb=$reverbOn",
                    )
                } catch (_: Throwable) {
                }
            }
        }

        spatial.process(block)
        equalizer.process(block)
        reverb.process(block.samples, block.sampleCount)
        loudness.holdLimiter = equalizer.isShaping
        loudness.process(block)
    }

    @Suppress("DEPRECATION")
    override fun flush() {
        spatial.flush()
        equalizer.flush()
        reverb.reset()
        loudness.flush()
    }

    override fun reset() {
        processCounter = 0L
        spatial.reset()
        equalizer.reset()
        reverb.reset()
        loudness.reset()
    }

    companion object {
        private const val TAG = "DspChain"
    }
}
