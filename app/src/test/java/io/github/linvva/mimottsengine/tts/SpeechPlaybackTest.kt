package io.github.linvva.mimottsengine.tts

import io.github.linvva.mimottsengine.data.TtsSettings
import io.github.linvva.mimottsengine.network.MimoTtsClient
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.PI
import kotlin.math.sin

class SpeechPlaybackTest {
    private val settings = TtsSettings(apiKey = "test-only")
    private val sampleRate = TtsAudioConfig.SAMPLE_RATE_HZ

    @Test fun callerAndAppRatesMultiplyWithoutClippingToTheSliderRange() {
        assertEquals(1f, systemSpeechSpeed(1f, 100), 0.0001f)
        assertEquals(0.3f, systemSpeechSpeed(0.6f, 50), 0.0001f)
        assertEquals(1.5f, systemSpeechSpeed(1f, 150), 0.0001f)
        assertEquals(1.8f, systemSpeechSpeed(1.2f, 150), 0.0001f)
        assertEquals(2.1f, systemSpeechSpeed(1.4f, 150), 0.0001f)
        assertEquals(2.8f, systemSpeechSpeed(1.4f, 200), 0.0001f)
        assertEquals(0.5f, systemSpeechSpeed(1f, 30), 0.0001f)
        assertEquals(2f, systemSpeechSpeed(1f, 300), 0.0001f)
    }

    @Test fun playbackChangesDurationAndPreservesPitchWithTheSameNormalSpeedPrompt() = runBlocking {
        val tone = ByteBuffer.allocate(sampleRate * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(sampleRate) { putShort((12000 * sin(2 * PI * 200 * it / sampleRate)).toInt().toShort()) }
        }.array()
        val client = clientReturning(tone)
        for (speed in listOf(0.3f, 0.6f, 0.8f, 1f, 1.2f, 1.4f, 1.5f, 2.1f, 2.8f)) {
            val pcm = ByteArrayOutputStream()
            client.synthesizeForPlayback("测试", settings.copy(speed = speed), onAudio = pcm::write)
            val output = pcm.toByteArray()
            if (speed == 1f) assertArrayEquals(tone, output)
            assertEquals(0, output.size % 2)
            val duration = output.size / (2.0 * sampleRate)
            assertEquals("speed=$speed", 1.0 / speed, duration, 0.02)
            val samples = ByteBuffer.wrap(output).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val cycles = (1 until samples.limit()).count { samples[it - 1] <= 0 && samples[it] > 0 }
            assertEquals("speed=$speed", 200.0, cycles / duration, 5.0)
        }
    }

    @Test fun splitSamplesAndShortFinalChunkAreFlushedTogether() = runBlocking {
        val input = ByteArray(480) { (it % 71).toByte() }
        val split = clientReturning(input.copyOfRange(0, 1), input.copyOfRange(1, 201), input.copyOfRange(201, 480))
        val slow = settings.copy(speed = 0.8f)
        val expected = ByteArrayOutputStream()
        val actual = ByteArrayOutputStream()
        clientReturning(input).synthesizeForPlayback("短句", slow, onAudio = expected::write)
        split.synthesizeForPlayback("短句", slow, onAudio = actual::write)
        assertTrue(actual.size() > input.size)
        assertArrayEquals(expected.toByteArray(), actual.toByteArray())
    }

    @Test fun localSymbolSilenceKeepsItsDurationAtAnySpeed() = runBlocking {
        val client = clientReturning()
        for (speed in listOf(0.6f, 1.4f, 2.8f)) {
            val pcm = ByteArrayOutputStream()
            client.synthesizeForPlayback("“……”", settings.copy(speed = speed), onAudio = pcm::write)
            assertArrayEquals(symbolSilencePcm(settings.symbolPauseMs), pcm.toByteArray())
        }
    }

    @Test fun cancellingDuringAChunkStopsOutputBeforeTheBufferedTail() = runBlocking {
        val client = clientReturning(ByteArray(sampleRate * 2))
        var calls = 0
        val job = async {
            client.synthesizeForPlayback("测试", settings.copy(speed = 0.6f)) {
                calls++
                currentCoroutineContext().cancel()
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1, calls)
    }

    @Test fun incompleteFinalSampleFailsPlayback() {
        val client = clientReturning(ByteArray(31))
        assertThrows(IllegalStateException::class.java) {
            runBlocking { client.synthesizeForPlayback("测试", settings.copy(speed = 1.2f)) {} }
        }
    }

    private fun clientReturning(vararg chunks: ByteArray): MimoTtsClient {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            check(chunks.isNotEmpty()) { "Unexpected request for local silence" }
            val request = chain.request()
            val body = Buffer().apply { request.body!!.writeTo(this) }.readUtf8()
            assertTrue(body.contains("正常语速的 100%"))
            val sse = buildString {
                for (chunk in chunks) {
                    val data = Base64.getEncoder().encodeToString(chunk)
                    append("data: {\"choices\":[{\"delta\":{\"audio\":{\"data\":\"$data\"}}}]}\n\n")
                }
                append("data: [DONE]\n\n")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(sse.toResponseBody()).build()
        }.build()
        return MimoTtsClient(httpClient = http, apiUrl = "http://127.0.0.1/tts")
    }
}
