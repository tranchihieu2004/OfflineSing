package com.tranchihieu.offlinesing.separation

import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.ai.edge.litert.CompiledModel
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val TAG = "RoformerGpuTest"

/** Probes Mel-Band RoFormer on the device GPU using files pushed to /data/local/tmp/roformer/. */
@RunWith(AndroidJUnit4::class)
class RoformerGpuTest {
    private val context = InstrumentationRegistry.getInstrumentation().context

    @Test
    fun probeFp32ModelWithGpuFp16() {
        runProbe("mbr_clean_float32.tflite", CompiledModel.GpuOptions.Precision.FP16, "fp16_v1", runs = 3, useCache = false)
    }

    @Test
    fun probeFp32ModelWithGpuFp32() {
        runProbe("mbr_clean_float32.tflite", CompiledModel.GpuOptions.Precision.FP32, "fp32_v1", runs = 3, useCache = false)
    }

    @Test
    fun probeFp16ModelWithGpuFp16() {
        runProbe("mbr_clean_float16.tflite", CompiledModel.GpuOptions.Precision.FP16, "fp16m_fp16", runs = 3, useCache = false)
    }

    @Test
    fun probeFp16ModelWithGpuFp32() {
        runProbe("mbr_clean_float16.tflite", CompiledModel.GpuOptions.Precision.FP32, "fp16m_fp32", runs = 3, useCache = false)
    }

    private fun runProbe(
        modelName: String,
        precision: CompiledModel.GpuOptions.Precision,
        cacheKey: String,
        runs: Int,
        useCache: Boolean,
    ) {
        val dir = File("/data/local/tmp/roformer")
        val model = File(dir, modelName)
        val metaFile = File(dir, "mel_band_roformer_8s_clean.meta")
        val inFile = File(dir, "test_bands_in_8s_clean.f32")
        val refFile = File(dir, "test_masks_flat_8s_clean.f32")
        assumeTrue("missing roformer files in $dir", model.exists() && metaFile.exists() && inFile.exists() && refFile.exists())

        val cacheDir = if (useCache) File(context.cacheDir, "roformer_gpu_cache") else null
        val power = context.getSystemService(PowerManager::class.java)
        val memInfo = Debug.MemoryInfo()
        val thermalBefore = power.currentThermalStatus
        val meta = RoformerMeta.read(metaFile)
        val bandsIn = readFloats(inFile)
        val refMasks = readFloats(refFile)

        val loadStart = SystemClock.elapsedRealtime()
        val separator = RoformerSeparator(meta, model.path, precision, cacheDir, if (useCache) cacheKey else null)
        val loadMs = SystemClock.elapsedRealtime() - loadStart
        Log.i(TAG, "[$precision/$cacheKey] loaded in ${loadMs} ms, fullyAccelerated=${separator.fullyAccelerated}")

        separator.use {
            val times = mutableListOf<Long>()
            var lastOut = FloatArray(0)
            for (i in 0 until runs) {
                val t0 = SystemClock.elapsedRealtime()
                lastOut = it.runRaw(bandsIn)
                val dt = SystemClock.elapsedRealtime() - t0
                times.add(dt)
                Debug.getMemoryInfo(memInfo)
                Log.i(TAG, "[$precision] run=$i ms=$dt pss_mb=${memInfo.totalPss / 1024} thermal=${power.currentThermalStatus}")
            }
            val snr = snrDb(refMasks, lastOut)
            Log.i(TAG, "[$precision] masks SNR=${"%.2f".format(snr)} dB, times=$times ms, thermal=$thermalBefore->${power.currentThermalStatus}")
        }
    }

    private fun readFloats(file: File): FloatArray {
        val bytes = file.readBytes()
        val fb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(fb.remaining()).also { fb.get(it) }
    }

    private fun snrDb(ref: FloatArray, got: FloatArray): Double {
        var sig = 0.0
        var diff = 0.0
        for (i in ref.indices) {
            sig += ref[i].toDouble() * ref[i].toDouble()
            val d = (ref[i] - got[i]).toDouble()
            diff += d * d
        }
        return 10.0 * log10(sig / (diff + 1e-18))
    }
}
