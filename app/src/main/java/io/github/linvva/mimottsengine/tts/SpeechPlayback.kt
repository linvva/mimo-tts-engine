package io.github.linvva.mimottsengine.tts

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.linvva.mimottsengine.data.TtsSettings
import io.github.linvva.mimottsengine.network.MimoTtsClient
import io.github.linvva.mimottsengine.network.MimoTtsEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

// Android expresses the caller's rate as a percentage. The slider limits only the app multiplier.
internal fun systemSpeechSpeed(appSpeed: Float, requestRate: Int): Float =
    appSpeed * (requestRate / 100f).coerceIn(0.5f, 2f)

internal suspend fun MimoTtsClient.synthesizeForPlayback(
    text: String,
    settings: TtsSettings,
    onEvent: (MimoTtsEvent) -> Unit = {},
    onAudio: suspend (ByteArray) -> Unit,
) = withContext(Dispatchers.IO) {
    // Sonic treats near-unity speeds as inactive. Local pauses already have an exact duration.
    val normalSpeed = settings.copy(speed = 1f)
    if (abs(settings.speed - 1f) < 0.0001f || (settings.symbolPauseEnabled && isSymbolOnlyText(text))) {
        synthesize(text, normalSpeed, onEvent, onAudio = onAudio)
        return@withContext
    }

    val playback = SonicPlayback(settings.speed, onAudio)
    synthesize(text, normalSpeed, onEvent, onAudio = playback::write)
    playback.finish()
}

@OptIn(UnstableApi::class)
private class SonicPlayback(speed: Float, private val onAudio: suspend (ByteArray) -> Unit) {
    private val input = ByteBuffer.allocateDirect(8192).order(ByteOrder.nativeOrder())
    private val sonic = SonicAudioProcessor().apply {
        setSpeed(speed)
        configure(AudioProcessor.AudioFormat(
            TtsAudioConfig.SAMPLE_RATE_HZ, TtsAudioConfig.CHANNEL_COUNT, C.ENCODING_PCM_16BIT,
        ))
        flush(AudioProcessor.StreamMetadata.DEFAULT)
    }

    suspend fun write(bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) {
            coroutineContext.ensureActive()
            val count = minOf(input.remaining(), bytes.size - offset)
            input.put(bytes, offset, count)
            offset += count

            // An SSE chunk can split a PCM16 sample. Carry its first byte into the next chunk.
            val size = input.position()
            input.flip()
            input.limit(size - size % 2)
            sonic.queueInput(input)
            input.limit(size)
            input.compact()
            emitOutput()
        }
    }

    suspend fun finish() {
        coroutineContext.ensureActive()
        check(input.position() == 0) { "MiMo 返回的 PCM16 采样不完整" }
        sonic.queueEndOfStream()
        emitOutput()
    }

    private suspend fun emitOutput() {
        val output = sonic.output
        if (output.hasRemaining()) {
            coroutineContext.ensureActive()
            onAudio(ByteArray(output.remaining()).also { output.get(it) })
        }
    }
}
