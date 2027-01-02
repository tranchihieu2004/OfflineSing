package com.tranchihieu.offlinesing.separation

import android.content.Context
import android.util.Log
import java.io.File

// Spectrum frames a run of an MDX model takes.
private const val MDX_FRAMES = 256

/**
 * The models under test, with the file names that scripts/fetch_separation_models.sh writes.
 *
 * @param segmentSize frames that fill one run of the model exactly
 * @param gpuFile the model converted for the graphics processor, made by scripts/convert_voc_ft.sh
 */
enum class Model(
    val key: String,
    val files: List<String>,
    val segmentSize: Int,
    val gpuFile: String? = null,
    val npuFile: String? = null,
) {
    // 512 spectrum frames, less the silence the separator adds at both ends.
    SPLEETER("spleeter", listOf("spleeter_vocals.onnx", "spleeter_accompaniment.onnx"), 511 * 1024 - 4096),

    // One window of 256 frames, less what is cut from its ends and one frame so that no second window starts.
    MDX_9482("mdx_9482", listOf("mdx_9482.onnx"), 1024 * 255 - 4096 - 1),
    MDX_VOC_FT("mdx_voc_ft", listOf("mdx_voc_ft.onnx"), 1024 * 255 - 6144 - 1, "mdx_voc_ft.tflite", "mdx_voc_ft_npu.tflite"),

    // 8-second Mel-Band RoFormer chunk (352,800 frames) running on LiteRT GPU (with CPU fallback).
    ROFORMER("roformer", listOf("mel_band_roformer.tflite", "mel_band_roformer.meta"), 352_800, "mel_band_roformer.tflite");

    /** With [gpu] the graphics processor is used if the model can run on it, and else the processor. */
    fun open(
        directory: File,
        threads: Int,
        lowMemory: Boolean = false,
        gpu: Boolean = false,
        npu: Boolean = false,
        context: Context? = null,
    ): VocalSeparator {
        val paths = files.map { File(directory, it).path }
        return when (this) {
            SPLEETER -> SpleeterSeparator(paths[0], paths[1], threads, lowMemory)
            MDX_9482 -> mdx(directory, 4096, 2048, threads, lowMemory, gpu)
            MDX_VOC_FT -> mdx(directory, 6144, 3072, threads, lowMemory, gpu, npu, context)
            ROFORMER -> {
                val meta = RoformerMeta.read(File(paths[1]))
                if (gpu) {
                    try {
                        RoformerSeparator(meta, paths[0], gpu = true)
                    } catch (failure: Throwable) {
                        Log.w("Separation", "$key does not run on the graphics processor", failure)
                        RoformerSeparator(meta, paths[0], gpu = false)
                    }
                } else {
                    RoformerSeparator(meta, paths[0], gpu = false)
                }
            }
        }
    }

    private fun mdx(
        directory: File,
        window: Int,
        bins: Int,
        threads: Int,
        lowMemory: Boolean,
        gpu: Boolean,
        npu: Boolean = false,
        context: Context? = null,
    ): VocalSeparator {
        val compiled = npuFile?.let { File(directory, it) }?.takeIf { npu && context != null && it.exists() }
        val npuNetwork = compiled?.let {
            try {
                NpuNetwork(context!!, it.path)
            } catch (failure: Throwable) {
                // The NPU can refuse the model or the phone; the graphics processor or the processor does the work.
                Log.w("Separation", "$key does not run on the NPU", failure)
                null
            }
        }
        val converted = gpuFile?.let { File(directory, it) }?.takeIf { gpu && it.exists() }
        val network = npuNetwork ?: converted?.let {
            try {
                GpuNetwork(it.path)
            } catch (failure: Throwable) {
                // A missing library is an Error, and the processor can still do the work.
                Log.w("Separation", "$key does not run on the graphics processor", failure)
                null
            }
        } ?: OrtNetwork(File(directory, files[0]).path, bins, MDX_FRAMES, threads, lowMemory)
        return MdxSeparator(network, window, bins)
    }
}
