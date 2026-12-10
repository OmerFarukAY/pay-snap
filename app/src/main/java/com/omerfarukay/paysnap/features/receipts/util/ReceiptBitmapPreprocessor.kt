package com.omerfarukay.paysnap.features.receipts.util

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fiş görsellerini ikinci geçiş (Pass-2) OCR için hazırlayan saf Kotlin IntArray DSP motoru ve
 * ince Android Bitmap sarmalayıcısı. Tüm algoritmik çekirdek Android framework'ten bağımsızdır.
 */
object ReceiptBitmapPreprocessor {

    internal const val DEFAULT_BLUR_THRESHOLD = 140.0
    internal const val DEFAULT_CLAHE_CLIP_LIMIT = 2.2f
    internal const val DEFAULT_UNSHARP_ALPHA = 0.85f
    internal const val DEFAULT_TARGET_BACKGROUND = 235
    internal const val DEFAULT_DESKEW_MIN_DEGREES = 3.0f

    fun extractLuma(argbPixels: IntArray, width: Int, height: Int): IntArray {
        val totalPixelsLong = width.toLong() * height.toLong()
        if (width <= 0 || height <= 0 || totalPixelsLong > argbPixels.size.toLong()) {
            return IntArray(0)
        }
        val size = totalPixelsLong.toInt()
        val luma = IntArray(size)
        for (i in 0 until size) {
            val p = argbPixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            luma[i] = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
        }
        return luma
    }

    fun lumaToArgbPixels(luma: IntArray): IntArray {
        val out = IntArray(luma.size)
        for (i in luma.indices) {
            val v = luma[i].coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return out
    }

    fun resizeLumaBilinear(
        luma: IntArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int
    ): IntArray {
        if (srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0 ||
            luma.size.toLong() < srcW.toLong() * srcH.toLong()
        ) {
            return IntArray(0)
        }
        if (srcW == dstW && srcH == dstH) {
            return luma.copyOf(srcW * srcH)
        }

        val out = IntArray(dstW * dstH)
        val x0Arr = IntArray(dstW)
        val x1Arr = IntArray(dstW)
        val fxArr = FloatArray(dstW)
        val maxSrcX = (srcW - 1).toFloat()
        for (x in 0 until dstW) {
            val srcX = (((x + 0.5f) * srcW.toFloat() / dstW.toFloat()) - 0.5f).coerceIn(0f, maxSrcX)
            val x0 = srcX.toInt().coerceIn(0, srcW - 1)
            x0Arr[x] = x0
            x1Arr[x] = (x0 + 1).coerceAtMost(srcW - 1)
            fxArr[x] = srcX - x0
        }

        val maxSrcY = (srcH - 1).toFloat()
        for (y in 0 until dstH) {
            val srcY = (((y + 0.5f) * srcH.toFloat() / dstH.toFloat()) - 0.5f).coerceIn(0f, maxSrcY)
            val y0 = srcY.toInt().coerceIn(0, srcH - 1)
            val y1 = (y0 + 1).coerceAtMost(srcH - 1)
            val fy = srcY - y0
            val row0 = y0 * srcW
            val row1 = y1 * srcW
            val dstRow = y * dstW

            for (x in 0 until dstW) {
                val x0 = x0Arr[x]
                val x1 = x1Arr[x]
                val fx = fxArr[x]

                val p00 = luma[row0 + x0]
                val p10 = luma[row0 + x1]
                val p01 = luma[row1 + x0]
                val p11 = luma[row1 + x1]

                val top = p00 + fx * (p10 - p00)
                val bottom = p01 + fx * (p11 - p01)
                out[dstRow + x] = (top + fy * (bottom - top)).roundToInt().coerceIn(0, 255)
            }
        }
        return out
    }

    /**
     * Sınır kenetlenmeli (clamped boundary indexing) O(W*H) ayrılabilir kutu bulanıklaştırma.
     * Tekdüze değerlerde kenar kararması üretmez ve küçük boyutlarda taşma/hata vermez.
     */
    fun boxBlurSeparable(
        src: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        passes: Int = 2
    ): IntArray {
        val totalLong = width.toLong() * height.toLong()
        if (width <= 0 || height <= 0 || totalLong > src.size.toLong()) {
            return IntArray(0)
        }
        val size = totalLong.toInt()
        if (radius <= 0 || passes <= 0) {
            return src.copyOf(size)
        }

        val r = min(radius, max(width, height))
        val win = 2L * r + 1L
        val halfWin = win / 2L
        val cur = src.copyOf(size)
        val tmp = IntArray(size)

        repeat(passes) {
            // Yatay geçiş: cur -> tmp
            for (y in 0 until height) {
                val rowOffset = y * width
                var sum = 0L
                for (k in -r..r) {
                    sum += cur[rowOffset + k.coerceIn(0, width - 1)].toLong()
                }
                for (x in 0 until width) {
                    tmp[rowOffset + x] = ((sum + halfWin) / win).toInt()
                    if (x + 1 < width) {
                        val addIdx = (x + r + 1).coerceIn(0, width - 1)
                        val subIdx = (x - r).coerceIn(0, width - 1)
                        sum += cur[rowOffset + addIdx].toLong() - cur[rowOffset + subIdx].toLong()
                    }
                }
            }

            // Dikey geçiş: tmp -> cur
            for (x in 0 until width) {
                var sum = 0L
                for (k in -r..r) {
                    sum += tmp[k.coerceIn(0, height - 1) * width + x].toLong()
                }
                for (y in 0 until height) {
                    cur[y * width + x] = ((sum + halfWin) / win).toInt()
                    if (y + 1 < height) {
                        val addY = (y + r + 1).coerceIn(0, height - 1)
                        val subY = (y - r).coerceIn(0, height - 1)
                        sum += tmp[addY * width + x].toLong() - tmp[subY * width + x].toLong()
                    }
                }
            }
        }
        return cur
    }

    /**
     * Gölge ve düzensiz aydınlatmayı bastırmak için 4x küçültülmüş 2-geçişli
     * ayrılabilir kutu bulanıklaştırma arka plan kestirimi + bölme normalizasyonu.
     */
    fun normalizeIlluminationBoxBlur(
        luma: IntArray,
        width: Int,
        height: Int,
        targetBackground: Int = DEFAULT_TARGET_BACKGROUND
    ): IntArray {
        val totalLong = width.toLong() * height.toLong()
        if (width <= 0 || height <= 0 || totalLong > luma.size.toLong()) {
            return IntArray(0)
        }
        val size = totalLong.toInt()
        val downW = max(1, width / 4)
        val downH = max(1, height / 4)
        val down = resizeLumaBilinear(luma, width, height, downW, downH)
        val radius = if (downW >= 32) max(15, downW / 16) else max(2, downW / 2)
        val bgDown = boxBlurSeparable(down, downW, downH, radius = radius, passes = 2)
        val bgFull = resizeLumaBilinear(bgDown, downW, downH, width, height)

        val out = IntArray(size)
        val target = targetBackground.coerceIn(1, 255).toLong()
        for (i in 0 until size) {
            val denom = max(bgFull[i], 1).toLong()
            out[i] = ((luma[i].coerceIn(0, 255).toLong() * target + denom / 2L) / denom)
                .toInt()
                .coerceIn(0, 255)
        }
        return out
    }

    /**
     * 8x8 karo tabanlı hafif CLAHE (Contrast Limited Adaptive Histogram Equalization).
     * 8x8'den küçük boyutlarda ve sıfır varyanslı karolarda sıfıra bölme hatası üretmez.
     */
    fun applyClahe8x8(
        luma: IntArray,
        width: Int,
        height: Int,
        clipLimit: Float = DEFAULT_CLAHE_CLIP_LIMIT
    ): IntArray {
        val totalLong = width.toLong() * height.toLong()
        if (width <= 0 || height <= 0 || totalLong > luma.size.toLong()) {
            return IntArray(0)
        }
        val size = totalLong.toInt()
        val gridCols = min(8, width)
        val gridRows = min(8, height)

        val xStarts = IntArray(gridCols) { c -> (c * width) / gridCols }
        val xEnds = IntArray(gridCols) { c -> ((c + 1) * width) / gridCols }
        val yStarts = IntArray(gridRows) { r -> (r * height) / gridRows }
        val yEnds = IntArray(gridRows) { r -> ((r + 1) * height) / gridRows }

        val luts = Array(gridCols * gridRows) { IntArray(256) }
        val hist = IntArray(256)

        for (r in 0 until gridRows) {
            val ys = yStarts[r]
            val ye = yEnds[r]
            for (c in 0 until gridCols) {
                val xs = xStarts[c]
                val xe = xEnds[c]
                val tilePixels = (xe - xs) * (ye - ys)
                hist.fill(0)

                var minBin = 256
                var maxBin = -1
                for (y in ys until ye) {
                    val rowOff = y * width
                    for (x in xs until xe) {
                        val bin = luma[rowOff + x].coerceIn(0, 255)
                        hist[bin]++
                        if (bin < minBin) minBin = bin
                        if (bin > maxBin) maxBin = bin
                    }
                }

                val lut = luts[r * gridCols + c]
                // Sıfır varyanslı (tek renkli veya <8x8'de tek pikselli) karoları bozmadan koru
                if (tilePixels <= 0 || minBin >= maxBin) {
                    for (b in 0 until 256) {
                        lut[b] = b
                    }
                    continue
                }

                if (clipLimit > 0f) {
                    val clipThreshold = max(1, (clipLimit * tilePixels.toFloat() / 256.0f).toInt())
                    var excess = 0
                    for (b in 0 until 256) {
                        if (hist[b] > clipThreshold) {
                            excess += hist[b] - clipThreshold
                            hist[b] = clipThreshold
                        }
                    }
                    if (excess > 0) {
                        val avgInc = excess / 256
                        val rem = excess % 256
                        for (b in 0 until 256) {
                            hist[b] += avgInc + if (b < rem) 1 else 0
                        }
                    }
                }

                var cdf = 0L
                val denom = max(1, tilePixels).toLong()
                val halfDenom = denom / 2L
                for (b in 0 until 256) {
                    cdf += hist[b].toLong()
                    lut[b] = ((cdf * 255L + halfDenom) / denom).toInt().coerceIn(0, 255)
                }
            }
        }

        val centerX = FloatArray(gridCols) { c -> (xStarts[c] + xEnds[c] - 1) / 2.0f }
        val centerY = FloatArray(gridRows) { r -> (yStarts[r] + yEnds[r] - 1) / 2.0f }

        val c0 = IntArray(width)
        val c1 = IntArray(width)
        val tx = FloatArray(width)
        for (x in 0 until width) {
            if (gridCols == 1 || x <= centerX[0]) {
                c0[x] = 0
                c1[x] = 0
                tx[x] = 0f
            } else if (x >= centerX[gridCols - 1]) {
                c0[x] = gridCols - 1
                c1[x] = gridCols - 1
                tx[x] = 0f
            } else {
                var idx = 0
                while (idx + 1 < gridCols && centerX[idx + 1] < x) {
                    idx++
                }
                val leftC = idx
                val rightC = min(idx + 1, gridCols - 1)
                val span = centerX[rightC] - centerX[leftC]
                c0[x] = leftC
                c1[x] = rightC
                tx[x] = if (span > 0f) ((x - centerX[leftC]) / span).coerceIn(0f, 1f) else 0f
            }
        }

        val r0 = IntArray(height)
        val r1 = IntArray(height)
        val ty = FloatArray(height)
        for (y in 0 until height) {
            if (gridRows == 1 || y <= centerY[0]) {
                r0[y] = 0
                r1[y] = 0
                ty[y] = 0f
            } else if (y >= centerY[gridRows - 1]) {
                r0[y] = gridRows - 1
                r1[y] = gridRows - 1
                ty[y] = 0f
            } else {
                var idx = 0
                while (idx + 1 < gridRows && centerY[idx + 1] < y) {
                    idx++
                }
                val topR = idx
                val botR = min(idx + 1, gridRows - 1)
                val span = centerY[botR] - centerY[topR]
                r0[y] = topR
                r1[y] = botR
                ty[y] = if (span > 0f) ((y - centerY[topR]) / span).coerceIn(0f, 1f) else 0f
            }
        }

        val out = IntArray(size)
        for (y in 0 until height) {
            val rowOff = y * width
            val rowTopBase = r0[y] * gridCols
            val rowBotBase = r1[y] * gridCols
            val fy = ty[y]

            for (x in 0 until width) {
                val v = luma[rowOff + x].coerceIn(0, 255)
                val fx = tx[x]
                val l00 = luts[rowTopBase + c0[x]][v]
                val l10 = luts[rowTopBase + c1[x]][v]
                val l01 = luts[rowBotBase + c0[x]][v]
                val l11 = luts[rowBotBase + c1[x]][v]

                val top = l00 + fx * (l10 - l00)
                val bottom = l01 + fx * (l11 - l01)
                out[rowOff + x] = (top + fy * (bottom - top)).roundToInt().coerceIn(0, 255)
            }
        }
        return out
    }

    /**
     * 500px prob genişliğinde 3x3 Laplace çekirdeği ile odak keskinliği varyansı hesaplar.
     */
    fun computeLaplacianVariance(
        luma: IntArray,
        width: Int,
        height: Int,
        probeWidth: Int = 500
    ): Double {
        if (width < 3 || height < 3 || luma.size.toLong() < width.toLong() * height.toLong()) {
            return 0.0
        }

        val probeW = if (width > probeWidth && probeWidth >= 3) probeWidth else width
        val probeH = if (probeW != width) {
            max(1, (height.toLong() * probeW.toLong() / width.toLong()).toInt())
        } else {
            height
        }
        if (probeW < 3 || probeH < 3) return 0.0

        val probeLuma = if (probeW != width || probeH != height) {
            resizeLumaBilinear(luma, width, height, probeW, probeH)
        } else {
            luma
        }

        var sum = 0.0
        var sumSq = 0.0
        var count = 0L

        for (y in 1 until probeH - 1) {
            val rowOff = y * probeW
            val prevOff = (y - 1) * probeW
            val nextOff = (y + 1) * probeW
            for (x in 1 until probeW - 1) {
                val center = probeLuma[rowOff + x]
                val lap = probeLuma[prevOff + x] +
                    probeLuma[nextOff + x] +
                    probeLuma[rowOff + x - 1] +
                    probeLuma[rowOff + x + 1] -
                    4 * center
                val lapD = lap.toDouble()
                sum += lapD
                sumSq += lapD * lapD
                count++
            }
        }

        if (count <= 0L) return 0.0
        val mean = sum / count.toDouble()
        return max(0.0, (sumSq / count.toDouble()) - (mean * mean))
    }

    fun applyUnsharpMask(
        luma: IntArray,
        width: Int,
        height: Int,
        alpha: Float = DEFAULT_UNSHARP_ALPHA
    ): IntArray {
        val totalLong = width.toLong() * height.toLong()
        if (width <= 0 || height <= 0 || totalLong > luma.size.toLong()) {
            return IntArray(0)
        }
        val size = totalLong.toInt()
        if (!alpha.isFinite() || alpha <= 0f) {
            return luma.copyOf(size)
        }

        val blurred = boxBlurSeparable(luma, width, height, radius = 1, passes = 1)
        val out = IntArray(size)
        for (i in 0 until size) {
            val orig = luma[i].coerceIn(0, 255)
            val sharpened = orig + alpha * (orig - blurred[i])
            out[i] = sharpened.roundToInt().coerceIn(0, 255)
        }
        return out
    }

    /**
     * Tam saf-Kotlin Pass-2 iyileştirme ardışık düzeni:
     * Luma çıkarımı -> Kutu-bulanıklaştırma aydınlatma bölmesi -> 8x8 CLAHE ->
     * (Aydınlatma normalize edilmiş luma üzerinde) Laplace bulanıklık probu + koşullu Unsharp Mask.
     */
    fun enhanceForOcr(
        argbPixels: IntArray,
        width: Int,
        height: Int,
        blurThreshold: Double = DEFAULT_BLUR_THRESHOLD,
        claheClipLimit: Float = DEFAULT_CLAHE_CLIP_LIMIT,
        unsharpAlpha: Float = DEFAULT_UNSHARP_ALPHA
    ): IntArray {
        val luma = extractLuma(argbPixels, width, height)
        if (luma.isEmpty()) return IntArray(0)

        val normalized = normalizeIlluminationBoxBlur(luma, width, height)
        val clahe = applyClahe8x8(normalized, width, height, clipLimit = claheClipLimit)
        val sharpness = computeLaplacianVariance(normalized, width, height)
        val finalLuma = if (sharpness < blurThreshold) {
            applyUnsharpMask(clahe, width, height, alpha = unsharpAlpha)
        } else {
            clahe
        }
        return lumaToArgbPixels(finalLuma)
    }

    private const val MAX_DESKEW_DEGREES = 35f
    private const val MAX_ENHANCE_TOTAL_PIXELS = 4_000_000L

    /**
     * Pass-2 deskew rotasyonu için güvenli açıyı belirler (3°..35° dışı ise 0f).
     */
    fun resolveAppliedDeskewDegrees(skewAngleDegrees: Float): Float {
        if (!skewAngleDegrees.isFinite()) return 0f
        val magnitude = abs(skewAngleDegrees)
        return if (magnitude > DEFAULT_DESKEW_MIN_DEGREES && magnitude <= MAX_DESKEW_DEGREES) {
            skewAngleDegrees
        } else {
            0f
        }
    }

    /**
     * Android Bitmap sarmalayıcısı: gerekirse -skewAngleDegrees kadar düzeltir (deskew),
     * bellek sınırını korur, saf-Kotlin DSP çekirdeğini uygular ve ara bitmap'i güvenle recycle eder.
     */
    fun enhanceBitmapForOcr(source: Bitmap, skewAngleDegrees: Float = 0f): Bitmap {
        val appliedDeskew = resolveAppliedDeskewDegrees(skewAngleDegrees)
        var working: Bitmap = if (appliedDeskew != 0f) {
            ImageUtils.rotateBitmap(source, -appliedDeskew)
        } else {
            source
        }

        return try {
            // Rotasyon sonrası toplam piksel sayısı bellek bütçesini aşarsa ölçekle
            val pixelCount = working.width.toLong() * working.height.toLong()
            if (pixelCount > MAX_ENHANCE_TOTAL_PIXELS && working.width > 0 && working.height > 0) {
                val scale = kotlin.math.sqrt(MAX_ENHANCE_TOTAL_PIXELS.toDouble() / pixelCount.toDouble())
                val targetW = (working.width * scale).toInt().coerceAtLeast(1)
                val targetH = (working.height * scale).toInt().coerceAtLeast(1)
                val resized = Bitmap.createScaledBitmap(working, targetW, targetH, true)
                if (working !== source && working !== resized && !working.isRecycled) {
                    working.recycle()
                }
                working = resized
            }

            val w = working.width
            val h = working.height
            if (w <= 0 || h <= 0) {
                return source
            }

            val pixels = IntArray(w * h)
            working.getPixels(pixels, 0, w, 0, 0, w, h)
            // Ara bitmap'i DSP dizileri ayrılmadan önce serbest bırakarak bellek zirvesini düşür
            if (working !== source && !working.isRecycled) {
                working.recycle()
            }
            val enhancedPixels = enhanceForOcr(pixels, w, h)
            if (enhancedPixels.isEmpty()) {
                source
            } else {
                Bitmap.createBitmap(enhancedPixels, w, h, Bitmap.Config.ARGB_8888)
            }
        } finally {
            if (working !== source && !working.isRecycled) {
                working.recycle()
            }
        }
    }
}
