package com.tranchihieu.offlinesing.separation

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.min
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val TAG = "GpuSeparationTest"

/** The converted model on the graphics processor against the ONNX model on the processor. */
@RunWith(AndroidJUnit4::class)
class GpuSeparationTest {
    private val context = InstrumentationRegistry.getInstrumentation().context

    @Test
    fun givesWhatTheProcessorGives() {
        val model = Model.MDX_VOC_FT
        for (name in model.files + model.gpuFile!!) unpack(name)
        val mix = read("reference_input.f32")

        val expected = model.open(context.cacheDir, threads = 4, lowMemory = true).use { it.vocals(mix) }
        val found = model.open(context.cacheDir, threads = 4, lowMemory = true, gpu = true).use {
            assumeTrue("the model does not run on this graphics processor", it.onGpu)
            val started = System.nanoTime()
            it.vocals(mix).also { _ -> Log.i(TAG, "on the GPU in ${(System.nanoTime() - started) / 1_000_000} ms") }
        }

        val ratio = min(ratio(expected.left, found.left), ratio(expected.right, found.right))
        Log.i(TAG, "signal to difference $ratio dB")
        assertTrue("only $ratio dB", ratio > 60)
    }

    private fun unpack(name: String) {
        assumeTrue("no $name", name in context.assets.list("")!!)
        context.assets.open(name).use { input ->
            File(context.cacheDir, name).outputStream().use(input::copyTo)
        }
    }

    private fun read(name: String): Stereo {
        assumeTrue("no $name", name in context.assets.list("")!!)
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
}
