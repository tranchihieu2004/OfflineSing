package com.tranchihieu.offlinesing.separation

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.os.PowerManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.log10
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val SAMPLE_RATE = 44_100

/**
 * Measures how fast one model separates on this device. Run one model per process, so that the
 * peak memory belongs to it:
 *
 *     am instrument -w -e model spleeter -e threads 4 -e lowMemory false -e seconds 0 <package>/<runner>
 *
 * `seconds` keeps it running that long afterwards, to see what heat does to the speed.
 */
@RunWith(AndroidJUnit4::class)
class SeparationBenchmark {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.context

    @Test
    fun benchmark() {
        val arguments = InstrumentationRegistry.getArguments()
        val model = Model.entries.first { it.key == arguments.getString("model", "spleeter") }
        val threads = arguments.getString("threads", "4").toInt()
        val seconds = arguments.getString("seconds", "0").toInt()

        val lowMemory = arguments.getString("lowMemory", "false").toBoolean()

        model.files.forEach(::unpack)
        val mix = read("reference_input.f32")
        val duration = mix.size.toDouble() / SAMPLE_RATE
        report("model=${model.key} threads=$threads low_memory=$lowMemory clip=${format(duration)}s cpuset=${cpuset()} ${heat()}")
        val memoryBefore = memory("VmRSS")

        val loading = System.nanoTime()
        model.open(context.cacheDir, threads, lowMemory).use { separator ->
            report("load=${format(since(loading))}s")
            var voice = measure("warmup", separator, mix, duration)
            repeat(2) { voice = measure("run${it + 1}", separator, mix, duration) }

            val expected = read("reference_${model.key}.f32")
            val ratio = minOf(ratio(expected.left, voice.left), ratio(expected.right, voice.right))
            report("difference_from_reference=${format(ratio)}dB")
            report("memory_peak=${memory("VmHWM") / 1024}MB before_model=${memoryBefore / 1024}MB")

            val started = System.nanoTime()
            var pass = 0
            while (since(started) < seconds) {
                measure("sustained${++pass}@${since(started).toInt()}s", separator, mix, duration)
            }
            assertTrue("output differs from the reference: $ratio dB", ratio > 40)
        }
    }

    private fun measure(name: String, separator: VocalSeparator, mix: Stereo, duration: Double): Stereo {
        val modelBefore = separator.inferenceNanos
        val started = System.nanoTime()
        val voice = separator.vocals(mix)
        val total = since(started)
        val inModel = (separator.inferenceNanos - modelBefore) / 1e9
        report(
            "$name rtf=${format(total / duration)} model_rtf=${format(inModel / duration)} " +
                "cpuset=${cpuset()} ${heat()}",
        )
        return voice
    }

    private fun report(line: String) {
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "BENCH $line\n") })
    }

    private fun unpack(name: String) {
        context.assets.open(name).use { input ->
            File(context.cacheDir, name).outputStream().use(input::copyTo)
        }
    }

    private fun read(name: String): Stereo {
        val bytes = context.assets.open(name).use { it.readBytes() }
        val floats = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val half = floats.remaining() / 2
        return Stereo(FloatArray(half).also { floats.get(it) }, FloatArray(half).also { floats.get(it) })
    }

    private fun ratio(expected: FloatArray, found: FloatArray): Double {
        var signal = 0.0
        var difference = 0.0
        for (i in expected.indices) {
            signal += expected[i] * expected[i].toDouble()
            difference += (expected[i] - found[i]) * (expected[i] - found[i]).toDouble()
        }
        return 10 * log10(signal / difference)
    }

    /** In kB, from the line of /proc/self/status that starts with [key]. */
    private fun memory(key: String): Long = File("/proc/self/status").useLines { lines ->
        lines.first { it.startsWith(key) }.filter(Char::isDigit).toLong()
    }

    /** Which group of processor cores the system lets this process use. */
    private fun cpuset(): String = File("/proc/self/cpuset").readText().trim()

    private fun heat(): String {
        val power = context.getSystemService(PowerManager::class.java)
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val celsius = (battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        return "thermal=${power.currentThermalStatus} battery=${celsius}C screen_on=${power.isInteractive}"
    }

    private fun since(started: Long) = (System.nanoTime() - started) / 1e9

    private fun format(value: Double) = String.format(Locale.US, "%.3f", value)
}
