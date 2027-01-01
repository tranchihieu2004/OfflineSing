package com.tranchihieu.offlinesing.separation

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * In-place complex FFT. The size is a power of two, or three times one, which covers the
 * 4096 and 6144 sample windows the models use. Not safe to share between threads.
 */
internal class Fft(val size: Int) {
    private val thirds = if (size % 3 == 0) 3 else 1
    private val half = size / thirds
    private val cosines = FloatArray(size) { cos(-2 * PI * it / size).toFloat() }
    private val sines = FloatArray(size) { sin(-2 * PI * it / size).toFloat() }
    private val partsRe = Array(thirds) { FloatArray(half) }
    private val partsIm = Array(thirds) { FloatArray(half) }

    init {
        require(half >= 2 && half and (half - 1) == 0) { "Unsupported FFT size $size" }
    }

    fun forward(re: FloatArray, im: FloatArray) {
        if (thirds == 1) {
            powerOfTwo(re, im)
            return
        }
        for (part in 0 until 3) {
            val partRe = partsRe[part]
            val partIm = partsIm[part]
            for (i in 0 until half) {
                partRe[i] = re[3 * i + part]
                partIm[i] = im[3 * i + part]
            }
            powerOfTwo(partRe, partIm)
        }
        for (k in 0 until size) {
            val i = k % half
            var sumRe = partsRe[0][i]
            var sumIm = partsIm[0][i]
            for (part in 1 until 3) {
                val twiddle = (part * k) % size
                val wr = cosines[twiddle]
                val wi = sines[twiddle]
                sumRe += partsRe[part][i] * wr - partsIm[part][i] * wi
                sumIm += partsRe[part][i] * wi + partsIm[part][i] * wr
            }
            re[k] = sumRe
            im[k] = sumIm
        }
    }

    /** Includes the division by [size]. */
    fun inverse(re: FloatArray, im: FloatArray) {
        for (i in 0 until size) im[i] = -im[i]
        forward(re, im)
        val scale = 1f / size
        for (i in 0 until size) {
            re[i] *= scale
            im[i] *= -scale
        }
    }

    private fun powerOfTwo(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var length = 2
        while (length <= n) {
            val step = size / length
            val middle = length / 2
            for (start in 0 until n step length) {
                for (k in 0 until middle) {
                    val wr = cosines[k * step]
                    val wi = sines[k * step]
                    val even = start + k
                    val odd = even + middle
                    val vr = re[odd] * wr - im[odd] * wi
                    val vi = re[odd] * wi + im[odd] * wr
                    re[odd] = re[even] - vr
                    im[odd] = im[even] - vi
                    re[even] += vr
                    im[even] += vi
                }
            }
            length *= 2
        }
    }
}
