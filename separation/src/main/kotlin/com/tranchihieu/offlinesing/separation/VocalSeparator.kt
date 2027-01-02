package com.tranchihieu.offlinesing.separation

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Both channels of a piece of 44.1 kHz audio, equally long. */
class Stereo(val left: FloatArray, val right: FloatArray) {
    init {
        require(left.size == right.size)
    }

    val size get() = left.size
}

/** Finds the singing in a piece of music. The music without it is the input minus the result. */
abstract class VocalSeparator : AutoCloseable {
    /** Time spent inside the model so far, to tell it apart from the signal processing. */
    var inferenceNanos = 0L
        protected set

    /** Whether the model runs on the graphics processor. */
    open val onGpu: Boolean get() = false

    /** Whether the model runs on the NPU. */
    open val onNpu: Boolean get() = false

    abstract fun vocals(mix: Stereo): Stereo

    internal fun OrtSession.runFloats(input: FloatBuffer, shape: LongArray, into: FloatArray) {
        val started = System.nanoTime()
        OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), input, shape).use { tensor ->
            run(mapOf(inputNames.first() to tensor)).use { result ->
                (result[0] as OnnxTensor).floatBuffer.get(into)
            }
        }
        inferenceNanos += System.nanoTime() - started
    }
}

internal fun directFloats(size: Int): FloatBuffer =
    ByteBuffer.allocateDirect(size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()

/** With [lowMemory], the runtime gives buffers back after use instead of keeping them for the next run. */
internal fun openSession(model: String, threads: Int, lowMemory: Boolean): OrtSession =
    OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(threads)
        options.setInterOpNumThreads(1)
        if (lowMemory) {
            options.setCPUArenaAllocator(false)
            options.setMemoryPatternOptimization(false)
        }
        OrtEnvironment.getEnvironment().createSession(model, options)
    }
