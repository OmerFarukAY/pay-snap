package com.omerfarukay.paysnap.features.receipts.lab

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.util.ImageUtils
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.exp

internal const val ROLE_HEIGHT39 = 640
internal const val ROLE_WIDTH39 = 416
internal data class RoleRaster39(val values: FloatArray, val scaledW: Int, val scaledH: Int)
internal data class RelationInference39(val roles: List<DoubleArray>, val pairs: DoubleArray)

internal fun detectorSize39(width: Int, height: Int): Pair<Int,Int> {
    require(width>0 && height>0)
    val ratio=minOf(ROLE_HEIGHT39/height.toDouble(),ROLE_WIDTH39/width.toDouble())
    return maxOf(1,(width*ratio).toInt()) to maxOf(1,(height*ratio).toInt())
}

internal fun preprocess39(bitmap: Bitmap, check: () -> Unit): RoleRaster39 {
    val (w,h)=detectorSize39(bitmap.width,bitmap.height)
    val scaled=Bitmap.createScaledBitmap(bitmap,w,h,true)
    val pixels=IntArray(w*h)
    try {
        scaled.getPixels(pixels,0,w,0,0,w,h)
    } finally {
        if (scaled!==bitmap) scaled.recycle()
    }
    val plane=ROLE_HEIGHT39*ROLE_WIDTH39
    val values=FloatArray(3*plane){114f}
    for (y in 0 until h) {
        check()
        for (x in 0 until w) {
            val pixel=pixels[y*w+x]
            val index=y*ROLE_WIDTH39+x
            values[index]=(pixel and 255).toFloat()
            values[plane+index]=(pixel ushr 8 and 255).toFloat()
            values[2*plane+index]=(pixel ushr 16 and 255).toFloat()
        }
    }
    return RoleRaster39(values,w,h)
}

internal fun postprocess39(raw: Array<FloatArray>, raster: RoleRaster39, width: Int, height: Int): List<VisualRole> {
    val sx=raster.scaledW/width.toDouble()
    val sy=raster.scaledH/height.toDouble()
    val boxes=raw.mapNotNull { x ->
        check(x.size==10)
        val role=(0..4).maxBy { x[5+it] }
        val prob=x[4]*x[5+role]
        if (!prob.isFinite() || prob<.002f || (0..3).any { !x[it].isFinite() }) null else {
            val a=x[2]*.5f
            val b=x[3]*.5f
            VisualRole(role,EvidenceBox((x[0]-a).toDouble(),(x[1]-b).toDouble(),
                (x[0]+a).toDouble(),(x[1]+b).toDouble()),prob.toDouble())
        }
    }.sortedByDescending { it.score }
    val kept=mutableListOf<VisualRole>()
    val result=mutableListOf<VisualRole>()
    for (d in boxes) {
        if (kept.any { k ->
            if (k.role!=d.role) false else {
                val joint=k.box.overlap(d.box)
                joint/maxOf(.00001,k.box.area+d.box.area-joint)>.50
            }
        }) continue
        kept.add(d)
        val b=d.box
        val clipped=EvidenceBox(maxOf(0.0,b.l/sx),maxOf(0.0,b.t/sy),
            minOf(width.toDouble(),b.r/sx),minOf(height.toDouble(),b.b/sy))
        if (clipped.area>0) result.add(d.copy(box=clipped))
        if (result.size==100) break
    }
    return result
}

internal class ModelWork39 {
    private var cancelled=false
    private var current: OrtSession.RunOptions?=null
    @Synchronized fun check()=check(!cancelled) { "Cancelled receipt inference" }
    @Synchronized fun cancel(){
        cancelled=true
        runCatching { current?.setTerminate(true) }
    }
    @Synchronized fun begin(): OrtSession.RunOptions {
        check()
        return OrtSession.RunOptions().also { current=it }
    }
    @Synchronized fun end() {
        val old=current
        current=null
        old?.close()
    }
}

internal class ReceiptModels39(context: Context) : Closeable {
    private val env=OrtEnvironment.getEnvironment()
    private val assets=context.applicationContext.assets
    private val visual=verified("roles.onnx","f842151265ae619b6f383a95c1c0903a54aba4cdd8be5c32b167fadeca7ad0c8",3706795)
    private val links: OrtSession

    init {
        try {
            links=verified("relations.onnx","4fd55e16ea519427b0f55bc0accce7b4950035f513b2c625955b2803d7bbea0a",27762)
        } catch (error: Throwable) {
            visual.close()
            throw error
        }
    }
    private fun verified(file: String, expected: String, size: Int): OrtSession {
        val data=ByteArray(size)
        assets.open("denk39/$file").use { stream ->
            var offset=0
            while (offset<data.size) {
                val n=stream.read(data,offset,data.size-offset)
                check(n>0) { "Incomplete receipt model" }
                offset+=n
            }
            check(stream.read()==-1) { "Receipt model size differs" }
        }
        val digest=MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it.toInt() and 255) }
        check(digest==expected) { "Unexpected receipt model" }
        return OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            options.setCPUArenaAllocator(false)
            options.setMemoryPatternOptimization(false)
            env.createSession(data,options)
        }
    }

    fun detect(raster: RoleRaster39,width: Int,height: Int,work: ModelWork39): List<VisualRole> {
        work.check()
        val shape=longArrayOf(1,3,ROLE_HEIGHT39.toLong(),ROLE_WIDTH39.toLong())
        return OnnxTensor.createTensor(env,FloatBuffer.wrap(raster.values),shape).use { image ->
            val options=work.begin()
            try {
                visual.run(mapOf("images" to image),options).use { result ->
                    @Suppress("UNCHECKED_CAST")
                    val matrix=(result[0].value as Array<Array<FloatArray>>).single()
                    check(matrix.size==5460)
                    postprocess39(matrix,raster,width,height)
                }
            } finally { work.end() }
        }
    }

    fun infer(graph: RelationGraph39,work: ModelWork39): RelationInference39 {
        work.check()
        if(graph.nodes.isEmpty()) return RelationInference39(emptyList(),doubleArrayOf())
        fun tensor(array: FloatArray,n: Int,c: Int)=OnnxTensor.createTensor(env,FloatBuffer.wrap(array),longArrayOf(n.toLong(),c.toLong()))
        val rows=graph.features
        val n=rows.size
        val m=graph.edges.size
        val roles=FloatArray(n*FEATURE_COUNT39)
        rows.forEachIndexed { i,r -> r.copyInto(roles,i*FEATURE_COUNT39) }
        val names=FloatArray(m*FEATURE_COUNT39)
        val amounts=FloatArray(m*FEATURE_COUNT39)
        val edges=FloatArray(m*LINK_COUNT39)
        graph.edges.forEachIndexed { i,e ->
            rows[e.from].copyInto(names,i*FEATURE_COUNT39)
            rows[e.to].copyInto(amounts,i*FEATURE_COUNT39)
            e.features.copyInto(edges,i*LINK_COUNT39)
        }
        return tensor(roles,n,FEATURE_COUNT39).use { all ->
            tensor(names,m,FEATURE_COUNT39).use { src ->
                tensor(amounts,m,FEATURE_COUNT39).use { dst ->
                    tensor(edges,m,LINK_COUNT39).use { edge ->
                        val options=work.begin()
                        try {
                            links.run(mapOf("nodes" to all,"names" to src,"prices" to dst,"links" to edge),options).use { ans ->
                                @Suppress("UNCHECKED_CAST")
                                val roleScores=ans.get("roles").orElseThrow().value as Array<FloatArray>
                                val linkScores=ans.get("pairs").orElseThrow().value as FloatArray
                                check(roleScores.size==n && linkScores.size==m)
                                RelationInference39(roleScores.map { row ->
                                    check(row.size==7 && row.all(Float::isFinite))
                                    val max=row.max()
                                    val powers=DoubleArray(7) { exp((row[it]-max).toDouble()) }
                                    val sum=powers.sum()
                                    DoubleArray(7) { (powers[it]/sum).toFloat().toDouble() }
                                },DoubleArray(m) { idx ->
                                    val a=linkScores[idx]
                                    check(a.isFinite())
                                    (1/(1+exp(-a.toDouble()))).toFloat().toDouble()
                                })
                            }
                        } finally { work.end() }
                    }
                }
            }
        }
    }

    override fun close() {
        try { links.close() } finally { visual.close() }
    }
}

internal class AdvancedReceipt39(context: Context): Closeable {
    private val app=context.applicationContext
    private val dispatcher=Executors.newSingleThreadExecutor()
    private val lock=Any()
    private var closed=false
    private var sessions: ReceiptModels39?=null

    suspend fun detect(uri: Uri, raw: OcrResult, frame: ReceiptInk): EvidenceDraft? =
        withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                val work=ModelWork39()
                cont.invokeOnCancellation { work.cancel() }
                synchronized(lock) {
                    if (closed) {
                        cont.resume(null)
                    } else dispatcher.execute {
                        val result=try {
                            work.check()
                            val engine=sessions ?: ReceiptModels39(app).also { sessions=it }
                            val bitmap=ImageUtils.prepareNaturalOcrBitmap(app,uri)
                            if (bitmap==null) null else try {
                                check(bitmap.width==raw.imageWidth && bitmap.height==raw.imageHeight)
                                val boxes=engine.detect(preprocess39(bitmap,work::check),bitmap.width,bitmap.height,work)
                                val graph=relationGraph39(frame,boxes,work::check)
                                if (boxes.none { it.score>=.3 } || graph.nodes.isEmpty()) null else
                                    ReceiptDecoder39.apply(frame,boxes,graph,engine.infer(graph,work),work::check)
                            } finally { bitmap.recycle() }
                        } catch (_: Exception) {
                            null
                        } catch (_: LinkageError) {
                            null
                        } catch (_: OutOfMemoryError) {
                            release()
                            null
                        }
                        if (cont.isActive) cont.resume(result)
                    }
                }
            }
        }

    private fun release() {
        val old=sessions
        sessions=null
        runCatching { old?.close() }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed=true
            dispatcher.execute(::release)
            dispatcher.shutdown()
        }
    }
}
