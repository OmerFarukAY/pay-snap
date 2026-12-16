package com.omerfarukay.paysnap.features.receipts.lab

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrElement
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrPoint
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.util.ImageUtils
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Laboratory engine with no network clients or activity references. */
internal class LabPaddle(
    context: Context,
    private val assetsPrefix: String = "denk24",
) : Closeable {
    private val assets = context.applicationContext.assets
    private val app = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()
    private val lifecycle = Any()
    private var closed = false
    private var sessions: Sessions? = null

    suspend fun read(uri: Uri, timeoutMs: Long = 12_000): OcrResult? =
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { continuation ->
                val job = Work()
                continuation.invokeOnCancellation { job.cancel() }
                synchronized(lifecycle) {
                    if (closed) {
                        continuation.resume(null)
                    } else {
                        executor.execute {
                            val result = try {
                                job.check()
                                val engine = sessions ?: openSessions().also { sessions = it }
                                job.check()
                                val bitmap = ImageUtils.prepareNaturalOcrBitmap(app, uri)
                                    ?: throw IllegalArgumentException("Image unavailable")
                                try {
                                    infer(bitmap, engine, job)
                                } finally {
                                    bitmap.recycle()
                                }
                            } catch (_: Exception) {
                                null
                            } catch (_: LinkageError) {
                                null
                            } catch (_: OutOfMemoryError) {
                                releaseSessions()
                                null
                            }
                            if (continuation.isActive) continuation.resume(result)
                        }
                    }
                }
            }
        }

    override fun close() {
        synchronized(lifecycle) {
            if (closed) return
            closed = true
            executor.execute(::releaseSessions)
            executor.shutdown()
        }
    }

    private fun releaseSessions() {
        val previous = sessions
        sessions = null
        previous?.recognizer?.close()
        previous?.detector?.close()
    }

    private class Work {
        private var cancelled = false
        private var options: OrtSession.RunOptions? = null

        @Synchronized fun cancel() {
            cancelled = true
            runCatching { options?.setTerminate(true) }
        }

        @Synchronized fun check() {
            check(!cancelled) { "Inference cancelled" }
        }

        @Synchronized fun start(): OrtSession.RunOptions {
            check()
            return OrtSession.RunOptions().also { options = it }
        }

        @Synchronized fun finish() {
            val active = options
            options = null
            active?.close()
        }
    }

    private data class Sessions(
        val env: OrtEnvironment,
        val detector: OrtSession,
        val recognizer: OrtSession,
        val alphabet: List<String>,
    )

    private fun verified(name: String, expected: String): ByteArray {
        val bytes = assets.open("$assetsPrefix/$name").use { it.readBytes() }
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        check(hash == expected) { "Unexpected OCR asset" }
        return bytes
    }

    private fun openSessions(): Sessions {
        val env = OrtEnvironment.getEnvironment()
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            options.setCPUArenaAllocator(false)
            options.setMemoryPatternOptimization(false)
            val detector = env.createSession(verified("det.onnx",
                "4d97c44a20d30a81aad087d6a396b08f786c4635742afc391f6621f5c6ae78ae"), options)
            try {
                val recognizer = env.createSession(verified("rec.onnx",
                    "b20bd37c168a570f583afbc8cd7925603890efbcdc000a59e22c269d160b5f5a"), options)
                try {
                    val dictionary = recognizer.metadata.customMetadata["character"]
                        ?.trimEnd('\n', '\r')?.lines()?.map { it.trimEnd('\r') }
                        ?: error("Missing CTC dictionary")
                    check(dictionary.size == 502 && dictionary.none(String::isEmpty))
                    return Sessions(env, detector, recognizer, listOf("") + dictionary + " ")
                } catch (error: Throwable) {
                    recognizer.close()
                    throw error
                }
            } catch (error: Throwable) {
                detector.close()
                throw error
            }
        }
    }

    private fun tensorPixels(bitmap: Bitmap, tensorWidth: Int = bitmap.width): FloatArray {
        val w = bitmap.width
        val h = bitmap.height
        val plane = tensorWidth * h
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val values = FloatArray(3 * plane)
        fun scale(value: Int) = (value and 255) / 127.5f - 1f
        for (y in 0 until h) for (x in 0 until w) {
            val argb = pixels[y * w + x]
            val index = y * tensorWidth + x
            values[index] = scale(argb)
            values[plane + index] = scale(argb ushr 8)
            values[plane * 2 + index] = scale(argb ushr 16)
        }
        return values
    }

    private data class Tensor(val values: FloatArray, val shape: LongArray)

    private fun run(
        engine: Sessions, session: OrtSession, pixels: FloatArray, height: Int, width: Int, work: Work,
    ): Tensor {
        val shape = longArrayOf(1L, 3L, height.toLong(), width.toLong())
        return OnnxTensor.createTensor(engine.env, FloatBuffer.wrap(pixels), shape).use { input ->
            val options = work.start()
            try {
                session.run(mapOf(session.inputNames.single() to input), options).use { output ->
                    val tensor = output[0] as OnnxTensor
                    val floats = tensor.floatBuffer
                    val values = FloatArray(floats.remaining()).also(floats::get)
                    Tensor(values, tensor.info.shape)
                }
            } finally {
                work.finish()
            }
        }
    }

    private fun infer(source: Bitmap, engine: Sessions, work: Work): OcrResult? {
        var scale = maxOf(1f, 736f / minOf(source.width, source.height))
        scale = minOf(scale, 2048f / maxOf(source.width, source.height))
        val w = ((source.width * scale / 32).roundToInt() * 32).coerceAtLeast(32)
        val h = ((source.height * scale / 32).roundToInt() * 32).coerceAtLeast(32)
        val reduced = Bitmap.createScaledBitmap(source, w, h, true)
        val probability = try {
            run(engine, engine.detector, tensorPixels(reduced), h, w, work)
        } finally {
            if (reduced !== source) reduced.recycle()
        }
        val mapWidth = probability.shape[3].toInt()
        val mapHeight = probability.shape[2].toInt()
        val sx = source.width.toFloat() / mapWidth
        val sy = source.height.toFloat() / mapHeight
        val detections = components(probability.values, mapWidth, mapHeight, work)
        val lines = detections.asSequence().sortedByDescending(Quad::area).take(200).mapNotNull { detection ->
            work.check()
            val points = detection.points.copyOf()
            for (i in points.indices) {
                val extent = if (i % 2 == 0) source.width else source.height
                points[i] = (points[i] * if (i % 2 == 0) sx else sy).coerceIn(0f, extent.toFloat())
            }
            recognize(source, points, engine, work)
        }.sortedWith(compareBy({ it.box?.top }, { it.box?.left })).toList()
        if (lines.isEmpty()) return null
        val angles = lines.mapNotNull(OcrLine::angleDegrees).sorted()
        return OcrResult(lines.joinToString("\n", transform = OcrLine::text), emptyList(), lines,
            source.width, source.height, skewAngleDegrees = angles.getOrElse(angles.size / 2) { 0f })
    }

    private data class Quad(val points: FloatArray, val area: Float)

    private fun components(values: FloatArray, w: Int, h: Int, work: Work): List<Quad> {
        if (w <= 0 || h <= 0 || values.size != w * h) return emptyList()
        val visited = BooleanArray(values.size)
        val queue = IntArray(values.size)
        val result = mutableListOf<Quad>()
        for (pixel in values.indices) {
            if (pixel % (w * 32) == 0) work.check()
            if (visited[pixel] || values[pixel] < .30f) continue
            var count = 1
            var read = 0
            var sum = 0.0
            var ax = 0.0
            var ay = 0.0
            var xx = 0.0
            var yy = 0.0
            var xy = 0.0
            queue[0] = pixel
            visited[pixel] = true
            while (read < count) {
                val at = queue[read++]
                val x = at % w
                val y = at / w
                sum += values[at]
                ax += x
                ay += y
                xx += x.toDouble() * x
                yy += y.toDouble() * y
                xy += x.toDouble() * y
                for (dy in -1..1) for (dx in -1..1) {
                    if (x + dx !in 0 until w || y + dy !in 0 until h) continue
                    val next = at + dy * w + dx
                    if (!visited[next] && values[next] >= .30f) {
                        visited[next] = true
                        queue[count++] = next
                    }
                }
            }
            if (count < 18 || sum / count < .5 || count > values.size / 5) continue
            val meanX = ax / count
            val meanY = ay / count
            val direction = 0.5 * atan2(2 * (xy / count - meanX * meanY),
                (xx - yy) / count - meanX * meanX + meanY * meanY)
            val theta = direction.coerceIn(-.55, .55)
            val a = cos(theta).toFloat()
            val b = sin(theta).toFloat()
            var x0 = Float.POSITIVE_INFINITY
            var x1 = Float.NEGATIVE_INFINITY
            var y0 = Float.POSITIVE_INFINITY
            var y1 = Float.NEGATIVE_INFINITY
            for (i in 0 until count) {
                val x = queue[i] % w
                val y = queue[i] / w
                val u = a * x + b * y
                val v = -b * x + a * y
                x0 = minOf(x0,u); x1 = maxOf(x1,u)
                y0 = minOf(y0,v); y1 = maxOf(y1,v)
            }
            val width = x1 - x0
            val height = y1 - y0
            if (height < 3 || width < 4 || height > 3 * width) continue
            val extra = width * height * 1.6f / (2 * (width + height))
            val corners = floatArrayOf(x0-extra,y0-extra,x1+extra,y0-extra,x1+extra,y1+extra,x0-extra,y1+extra)
            val original = FloatArray(8)
            for (j in 0 until 4) {
                val x = corners[j*2]
                val y = corners[j*2+1]
                original[j*2] = a*x-b*y
                original[j*2+1] = b*x+a*y
            }
            result += Quad(original, width * height)
        }
        return result
    }

    private data class CharacterRun(val value: String, val start: Int, var end: Int, var score: Float)

    private fun recognize(
        source: Bitmap, p: FloatArray, engine: Sessions, work: Work,
    ): OcrLine? {
        val length = hypot((p[2]-p[0]).toDouble(), (p[3]-p[1]).toDouble())
        val depth = hypot((p[6]-p[0]).toDouble(), (p[7]-p[1]).toDouble())
        if (length < 5 || depth < 4) return null
        val width = ceil(48 * length / depth).toInt().coerceIn(8, 960)
        val height = 48
        val tensorWidth = maxOf(width, 320)
        val target = floatArrayOf(0f,0f,width.toFloat(),0f,width.toFloat(),48f,0f,48f)
        val toCrop = Matrix()
        if (!toCrop.setPolyToPoly(p,0,target,0,4)) return null
        val fromCrop = Matrix()
        if (!toCrop.invert(fromCrop)) return null
        val crop = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        val logits = try {
            Canvas(crop).apply { drawColor(Color.WHITE); drawBitmap(source,toCrop,Paint(Paint.FILTER_BITMAP_FLAG)) }
            run(engine,engine.recognizer,tensorPixels(crop,tensorWidth),height,tensorWidth,work)
        } finally {
            crop.recycle()
        }
        val steps = logits.shape[1].toInt()
        val chars = logits.shape[2].toInt()
        if (steps <= 0 || chars != engine.alphabet.size) return null
        val runs = mutableListOf<CharacterRun>()
        var previous = -1
        for (i in 0 until steps) {
            val offset = i * chars
            var index = 0
            for (j in 1 until chars) if (logits.values[offset+j] > logits.values[offset+index]) index=j
            val score = logits.values[offset+index]
            if (index != 0 && index != previous) {
                runs += CharacterRun(engine.alphabet[index],i,i+1,score)
            } else if (index != 0 && runs.isNotEmpty()) {
                runs.last().end = i+1
                runs.last().score = maxOf(runs.last().score,score)
            }
            previous=index
        }
        if (runs.isEmpty()) return null
        val confidence = runs.map { it.score }.average().toFloat()
        if (confidence < .5f || !confidence.isFinite()) return null
        val angle = Math.toDegrees(atan2((p[3]-p[1]).toDouble(),(p[2]-p[0]).toDouble())).toFloat()
        val result = mutableListOf<OcrElement>()
        val word = mutableListOf<CharacterRun>()
        fun emitWord() {
            if (word.isEmpty()) return
            val x0 = (word.first().start.toFloat() * tensorWidth / steps).coerceIn(0f,width.toFloat())
            val x1 = (word.last().end.toFloat() * tensorWidth / steps).coerceIn(0f,width.toFloat())
            if (x1>x0) {
                val pts=floatArrayOf(x0,0f,x1,0f,x1,48f,x0,48f)
                fromCrop.mapPoints(pts)
                val polygon=points(pts,source)
                bounds(polygon)?.let {
                    result += OcrElement(word.joinToString("") { ch -> ch.value },it,angle,
                        word.map { ch -> ch.score }.average().toFloat(),polygon)
                }
            }
            word.clear()
        }
        for (run in runs) {
            if (run.value.isBlank()) emitWord() else word+=run
        }
        emitWord()
        val polygon = points(p,source)
        val box = bounds(polygon) ?: return null
        val text = runs.joinToString("") { it.value }.trim()
        return if (text.isEmpty()) null else OcrLine(text,box,angle,confidence,polygon,result)
    }

    private fun points(p: FloatArray, source: Bitmap): List<OcrPoint> = (0 until 4).map { index ->
        OcrPoint(p[index*2].roundToInt().coerceIn(0,source.width),p[index*2+1].roundToInt().coerceIn(0,source.height))
    }

    private fun bounds(points: List<OcrPoint>): OcrBox? =
        OcrBox(points.minOf(OcrPoint::x),points.minOf(OcrPoint::y),
            points.maxOf(OcrPoint::x),points.maxOf(OcrPoint::y)).takeIf { it.width>0 && it.height>0 }
}
