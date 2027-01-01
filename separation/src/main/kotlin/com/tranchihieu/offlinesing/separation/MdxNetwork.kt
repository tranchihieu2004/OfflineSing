package com.tranchihieu.offlinesing.separation

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OnnxTensor
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel

/**
 * What runs the network of an MDX model. It takes four planes of bins by frames, the real and
 * imaginary part of both channels, and returns the same shape for the voice.
 */
internal interface MdxNetwork : AutoCloseable {
    /** Whether the values come bin by bin, frame by frame, plane by plane, not a plane at a time. */
    val planesLast: Boolean

    fun run(input: FloatArray, into: FloatArray)
}

/** The ONNX model on the processor. */
internal class OrtNetwork(
    model: String,
    private val bins: Int,
    private val frames: Int,
    threads: Int,
    lowMemory: Boolean,
) : MdxNetwork {
    private val session = openSession(model, threads, lowMemory)
    private val buffer = directFloats(4 * bins * frames)

    override val planesLast = false

    override fun run(input: FloatArray, into: FloatArray) {
        buffer.clear()
        buffer.put(input)
        buffer.flip()
        val shape = longArrayOf(1, 4, bins.toLong(), frames.toLong())
        OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), buffer, shape).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                (result[0] as OnnxTensor).floatBuffer.get(into)
            }
        }
    }

    override fun close() = session.close()
}

/**
 * The same network on the graphics processor, converted by scripts/convert_voc_ft.sh. At full
 * precision it gives what the ONNX model gives. Throws where the graphics processor cannot run
 * all of it.
 */
internal class GpuNetwork(model: String) : MdxNetwork {
    private val compiled = CompiledModel.create(
        model,
        CompiledModel.Options(Accelerator.GPU).apply {
            gpuOptions = CompiledModel.GpuOptions(
                precision = CompiledModel.GpuOptions.Precision.FP32,
                backend = CompiledModel.GpuOptions.Backend.OPENCL,
            )
        },
    )
    private val inputs = compiled.createInputBuffers()
    private val outputs = compiled.createOutputBuffers()

    override val planesLast = true

    override fun run(input: FloatArray, into: FloatArray) {
        inputs[0].writeFloat(input)
        compiled.run(inputs, outputs)
        outputs[0].readFloat().copyInto(into)
    }

    override fun close() {
        inputs.forEach { it.close() }
        outputs.forEach { it.close() }
        compiled.close()
    }
}
