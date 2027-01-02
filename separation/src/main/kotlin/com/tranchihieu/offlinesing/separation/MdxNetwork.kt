package com.tranchihieu.offlinesing.separation

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OnnxTensor
import android.content.Context
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.BuiltinNpuAcceleratorProvider
import com.google.ai.edge.litert.Environment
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

/** Whether the phone has a MediaTek NPU that the runtime can use. */
fun npuSupported(context: Context): Boolean =
    try {
        BuiltinNpuAcceleratorProvider(context).isDeviceSupported()
    } catch (failure: Throwable) {
        false
    }

/**
 * The model compiled on the device for the NPU. The runtime compiles it the first time it opens, which
 * takes a few seconds; the file must have the same layout as [GpuNetwork]: planes last.
 */
internal class NpuNetwork(context: Context, model: String) : MdxNetwork {
    private val provider = BuiltinNpuAcceleratorProvider(context)
    private val environment = Environment.create(
        context,
        provider,
        mapOf(Environment.Option.DispatchLibraryDir to provider.getLibraryDir()),
    )
    private val compiled = try {
        CompiledModel.create(model, CompiledModel.Options(Accelerator.NPU), environment)
    } catch (failure: Throwable) {
        environment.close()
        throw failure
    }
    private val inputs = compiled.createInputBuffers()
    private val outputs = compiled.createOutputBuffers()

    init {
        // The NPU has to take the whole model; a model split between it and the CPU is no better.
        check(compiled.isFullyAccelerated()) { "the model is not fully on the NPU" }
    }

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
        environment.close()
    }
}
