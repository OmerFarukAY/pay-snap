package com.omerfarukay.paysnap.features.receipts.lab

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrBox
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrElement
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrLine
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrPoint
import com.omerfarukay.paysnap.features.receipts.domain.model.OcrResult
import com.omerfarukay.paysnap.features.receipts.domain.model.ReceiptOcrPass
import com.omerfarukay.paysnap.features.receipts.domain.parser.LabAmount
import com.omerfarukay.paysnap.features.receipts.domain.parser.ReceiptHybridLab
import com.omerfarukay.paysnap.features.receipts.domain.parser.PaddlePreviewPolicy
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class Denk39AndroidReplayTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val input = File(app.filesDir,"denk39-input")
    private val output = File(app.filesDir,"denk39-output")
    private fun fixtures(kind: String) = JSONObject(File(input,"manifest.json").readText())
        .getJSONArray("samples").objects().filter { it.getString("kind")==kind }
        .also { check(it.isNotEmpty()) { "No replay fixtures of the requested kind" } }

    private fun write(r: JSONObject) {
        output.mkdirs()
        val id=r.getString("id")
        check(Regex("[A-Za-z0-9-]{1,48}").matches(id))
        File(output,"$id.json").writeText(r.toString())
    }

    private fun asset(name: String, sha: String): File {
        check(Regex("[A-Za-z0-9_.-]{1,90}").matches(name))
        val f=File(input,name)
        val digest=MessageDigest.getInstance("SHA-256")
        f.inputStream().use { read ->
            val b=ByteArray(64*1024)
            while(true){ val n=read.read(b); if(n<0)break; digest.update(b,0,n) }
        }
        check(digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}.equals(sha,true))
        return f
    }

    @Test fun cachedOcrWithRealBothOnnx() {
        ReceiptModels39(app).use { engine ->
            for (s in fixtures("parity")) {
                val work=ModelWork39()
                val frame=JSONObject(asset(s.getString("capture"),s.getString("capture_sha")).readText())
                check(frame.getString("assetSha").equals(s.getString("source_sha"),true))
                val raw=ocr(frame.getJSONObject("selected"))
                val ink=ReceiptInk(raw,ReceiptHybridLab.inspect(raw))
                val bytes=asset(s.getString("pixels"),s.getString("pixels_sha")).readBytes()
                val plane=ROLE_HEIGHT39*ROLE_WIDTH39
                check(bytes.size==plane*3)
                val raster=RoleRaster39(FloatArray(bytes.size) {
                    (bytes[(it%plane)*3+it/plane].toInt() and 255).toFloat()
                },s.getInt("tw"),s.getInt("th"))
                val t1=SystemClock.elapsedRealtimeNanos()
                val ds=engine.detect(raster,raw.imageWidth,raw.imageHeight,work)
                val t2=SystemClock.elapsedRealtimeNanos()
                val graph=relationGraph39(ink,ds,work::check)
                val inferred=engine.infer(graph,work)
                val draft=ReceiptDecoder39.apply(ink,ds,graph,inferred,work::check)
                val frozen=s.getJSONArray("cached_boxes").objects().map {
                    val a=it.getJSONArray("box")
                    VisualRole(it.getInt("class"),EvidenceBox(a.getDouble(0),a.getDouble(1),a.getDouble(2),a.getDouble(3)),it.getDouble("score"))
                }
                val verifyGraph=relationGraph39(ink,frozen,work::check)
                val verifyInference=engine.infer(verifyGraph,work)
                val fixed=ReceiptDecoder39.apply(ink,frozen,verifyGraph,verifyInference,work::check)
                val result=JSONObject().put("id",s.getString("id")).put("source_sha",s.getString("source_sha"))
                    .put("w",raw.imageWidth).put("h",raw.imageHeight)
                    .put("baseline",draft(ink.draft))
                    .put("model",draft(draft ?: ink.draft.copy(review=true)))
                    .put("frozen",draft(fixed ?: ink.draft.copy(review=true)))
                    .put("model_rejected",draft==null).put("frozen_rejected",fixed==null)
                    .put("baseline_safe_total",trySafeTotal(ink.draft))
                    .put("detector_ms",(t2-t1)/1_000_000.0)
                    .put("wall_ms",(SystemClock.elapsedRealtimeNanos()-t1)/1_000_000.0)
                    .put("boxes",JSONArray(ds.map { JSONObject().put("class",it.role).put("box",box(it.box)).put("score",it.score) }))
                    .put("node_n",verifyGraph.nodes.size).put("edge_n",verifyGraph.edges.size)
                if (s.optBoolean("feature_trace")) result.put("features",JSONArray(verifyGraph.features.map { JSONArray(it.toList()) }))
                    .put("role_p",JSONArray(verifyInference.roles.map { JSONArray(it.toList()) }))
                    .put("pair_features",JSONArray(verifyGraph.edges.map { JSONArray(it.features.toList()) }))
                    .put("edge_p",JSONArray(verifyInference.pairs.toList()))
                write(result)
            }
        }
    }

    @Test fun photoPaddleAndAdvanced() = runBlocking {
        LabPaddle(app).use { paddle ->
            AdvancedReceipt39(app).use { advanced ->
                for(s in fixtures("photo")){
                    val image=asset(s.getString("image"),s.getString("source_sha"))
                    val uri=Uri.fromFile(image)
                    val t=SystemClock.elapsedRealtimeNanos()
                    val raw=paddle.read(uri)
                    val id=s.getString("id")
                    if(raw==null || raw.lines.isEmpty()){
                        write(JSONObject().put("id",id).put("status","paddle_unavailable")
                            .put("source_sha",s.getString("source_sha")).put("paddle_ms",(SystemClock.elapsedRealtimeNanos()-t)/1_000_000.0))
                        continue
                    }
                    val frame=ReceiptHybridLab.inspect(raw)
                    val ink=ReceiptInk(raw,frame)
                    val primary=PaddlePreviewPolicy.annotate(frame,frame.receipt)
                    val t2=SystemClock.elapsedRealtimeNanos()
                    val chosen=advanced.detect(uri,raw,ink)
                    val native=chosen?.takeIf { it.items.any { item -> !item.adjustment } }
                    val result=native ?: ink.draft.copy(review=true)
                    val candidate=PaddlePreviewPolicy.annotate(frame,frame.receipt.copy(
                        items=result.items.map { it.item },detectedTotalKurus=result.total,requiresOcrReview=result.review,
                    ))
                    check(!candidate.previewReview!!.canConfirm(candidate.items,candidate.detectedTotalKurus,emptySet(),false))
                    write(JSONObject().put("id",id).put("source_sha",s.getString("source_sha"))
                        .put("status",if(native!=null)"advanced" else "paddle_fallback")
                        .put("w",raw.imageWidth).put("h",raw.imageHeight)
                        .put("paddle_ms",(t2-t)/1_000_000.0)
                        .put("total_ms",(SystemClock.elapsedRealtimeNanos()-t)/1_000_000.0)
                        .put("baseline",draft(ink.draft.copy(review=primary.requiresOcrReview)))
                        .put("model",draft(result.copy(review=candidate.requiresOcrReview))))
                }
            }
        }
    }

    private fun draft(d: EvidenceDraft) = JSONObject()
        .put("total",d.total ?: JSONObject.NULL).put("review",d.review)
        .put("changes",JSONArray(d.changes.toList()))
        .put("total_proof",d.totalProof?.let { (proof,tag) ->
            JSONObject().put("value",proof.value).put("amount_box",box(proof.box))
                .put("label_box",box(tag.box)).put("label_kind",tag.role)
        } ?: JSONObject.NULL)
        .put("items",JSONArray(d.items.map { part -> JSONObject()
            .put("name",part.item.name).put("price",part.item.totalPriceKurus).put("qty",part.item.quantity)
            .put("warning",part.item.confidenceWarning).put("change","original")
            .put("adjustment",part.adjustment).put("row",part.row ?: JSONObject.NULL)
            .put("anchor",part.anchor?.let(::amount) ?: JSONObject.NULL)
        }))

    private fun amount(a: LabAmount) = JSONObject()
        .put("box",box(EvidenceBox.of(a.box))).put("value",a.value).put("corrected",a.corrected)
        .put("first",a.first).put("last",a.last).put("passes",JSONArray(a.passes))

    private fun box(a: EvidenceBox)=JSONArray(listOf(a.l,a.t,a.r,a.b))
    private fun ocr(j: JSONObject) = OcrResult(j.getString("text"),emptyList(),
        j.getJSONArray("lines").objects().map { line ->
            OcrLine(line.getString("t"),rect(line.optJSONArray("r")),line.f("a"),line.f("c"),
                points(line.optJSONArray("q")),line.optJSONArray("e")?.objects().orEmpty().map { e ->
                    OcrElement(e.getString("t"),rect(e.optJSONArray("r")),e.f("a"),e.f("c"),points(e.optJSONArray("q")))
                },ReceiptOcrPass.valueOf(line.optString("p","NATURAL")))
        },
        j.getInt("w"),j.getInt("h"),skewAngleDegrees=j.optDouble("skew",0.0).toFloat(),requiresReview=j.optBoolean("review"))
    private fun rect(a: JSONArray?)=a?.let { OcrBox(it.getInt(0),it.getInt(1),it.getInt(2),it.getInt(3)) }
    private fun points(a: JSONArray?)=a?.let { (0 until it.length()).map { idx ->
        it.getJSONArray(idx).let { p -> OcrPoint(p.getInt(0),p.getInt(1)) }
    } }.orEmpty()
    private fun JSONObject.f(s: String)=optDouble(s).takeIf(Double::isFinite)?.toFloat()
    private fun JSONArray.objects()=(0 until length()).map(::getJSONObject)
}
