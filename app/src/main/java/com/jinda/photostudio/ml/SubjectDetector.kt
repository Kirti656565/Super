package com.jinda.photostudio.ml

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.jinda.photostudio.engine.SubjectMap
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/** On-device foreground segmentation (Google ML Kit). Works offline once the model is on the device. */
object SubjectDetector {
    suspend fun detect(source: Bitmap): SubjectMap? {
        val m = max(source.width, source.height)
        val input = if (m > 1024) {
            val s = 1024f / m
            Bitmap.createScaledBitmap(source, (source.width * s).roundToInt(), (source.height * s).roundToInt(), true)
        } else source
        return suspendCancellableCoroutine { cont ->
            val options = SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()
            val client = SubjectSegmentation.getClient(options)
            client.process(InputImage.fromBitmap(input, 0))
                .addOnSuccessListener { result ->
                    val buf = result.foregroundConfidenceMask
                    if (buf == null) { cont.resume(null); return@addOnSuccessListener }
                    buf.rewind()
                    val data = FloatArray(input.width * input.height)
                    buf.get(data, 0, minOf(data.size, buf.remaining()))
                    cont.resume(SubjectMap(input.width, input.height, data))
                }
                .addOnFailureListener { cont.resume(null) }
                .addOnCompleteListener { client.close() }
        }
    }
}
