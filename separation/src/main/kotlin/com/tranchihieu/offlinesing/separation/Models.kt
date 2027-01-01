package com.tranchihieu.offlinesing.separation

import java.io.File

/** The models under test, with the file names that scripts/fetch_separation_models.sh writes. */
enum class Model(val key: String, val files: List<String>) {
    SPLEETER("spleeter", listOf("spleeter_vocals.onnx", "spleeter_accompaniment.onnx")),
    MDX_9482("mdx_9482", listOf("mdx_9482.onnx")),
    MDX_VOC_FT("mdx_voc_ft", listOf("mdx_voc_ft.onnx"));

    fun open(directory: File, threads: Int, lowMemory: Boolean = false): VocalSeparator {
        val paths = files.map { File(directory, it).path }
        return when (this) {
            SPLEETER -> SpleeterSeparator(paths[0], paths[1], threads, lowMemory)
            MDX_9482 -> MdxSeparator(paths[0], 4096, 2048, threads, lowMemory)
            MDX_VOC_FT -> MdxSeparator(paths[0], 6144, 3072, threads, lowMemory)
        }
    }
}
