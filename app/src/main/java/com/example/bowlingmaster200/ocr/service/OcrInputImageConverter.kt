package com.example.bowlingmaster200.ocr.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.bowlingmaster200.BuildConfig
import com.example.bowlingmaster200.ocr.detection.OpenCvInitializer
import com.example.bowlingmaster200.ocr.detection.ScoreFrameDetector
import com.example.bowlingmaster200.ocr.image.BitmapRotationUtils
import com.example.bowlingmaster200.ocr.image.OcrInputBitmapPipeline
import com.example.bowlingmaster200.ocr.pipeline.OcrImageSource
import com.example.bowlingmaster200.ocr.pipeline.OcrInput
import com.example.bowlingmaster200.ocr.preprocess.WarpedBitmapSplitter
import com.example.bowlingmaster200.ocr.preprocess.WarpedOcrPreprocess
import com.example.bowlingmaster200.ocr.preprocess.WarpedThresholdBitmapConverter
import com.google.mlkit.vision.common.InputImage
import java.io.File

/**
 * [OcrInput] を ML Kit [InputImage] に変換する。
 * Step1: 物理回転 / Step2: crop・trim・1280px 正規化（SpareMaster 移植）。
 */
internal object OcrInputImageConverter {

    fun toInputImage(context: Context, input: OcrInput): InputImage {
        return try {
            when (val source = input.source) {
                is OcrImageSource.Camera -> fromBytes(
                    context = context,
                    bytes = source.frame.imageBytes,
                    rotationDegrees = source.frame.rotationDegrees,
                )
                is OcrImageSource.Bytes -> fromBytes(
                    context = context,
                    bytes = source.data,
                    rotationDegrees = input.metadata.rotationDegrees,
                )
                is OcrImageSource.FilePath -> {
                    val file = File(source.path)
                    if (!file.exists() || file.length() == 0L) {
                        error("Image file missing or empty: ${source.path}")
                    }
                    InputImage.fromFilePath(context, Uri.fromFile(file))
                }
            }
        } catch (error: Exception) {
            OcrLogger.e("OcrInputImageConverter failed", error)
            throw error
        }
    }

    private fun fromBytes(
        context: Context,
        bytes: ByteArray,
        rotationDegrees: Int,
    ): InputImage {
        if (bytes.isEmpty()) {
            error("Empty image bytes")
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: error("Corrupt image bytes")
        val oriented = BitmapRotationUtils.rotate(decoded, rotationDegrees)
        try {
            val prepared = OcrInputBitmapPipeline.prepareFromOrientedBitmap(oriented)
                ?: error("OCR bitmap preparation failed")
            val forOcr = resolveMlKitBitmap(context, prepared.bitmap)
            if (forOcr !== prepared.bitmap && !prepared.bitmap.isRecycled) {
                prepared.bitmap.recycle()
            }
            OcrLogger.logOcrInputImageBitmapStages(
                decodedWidth = decoded.width,
                decodedHeight = decoded.height,
                rotationDegrees = rotationDegrees,
                debugInfo = prepared.debugInfo,
                mlKitBitmapWidth = forOcr.width,
                mlKitBitmapHeight = forOcr.height,
            )
            OcrLogger.logOcrRegionDetail(
                debugInfo = prepared.debugInfo,
                outputWidth = forOcr.width,
                outputHeight = forOcr.height,
            )
            OcrMlKitInputDebugSnapshot.save(context, forOcr, rotationDegrees = 0)
            OcrLogger.logSnapshotSaved(context, forOcr)
            OcrLogger.logSnapshotBitmapCorrelation(
                context = context,
                phase = "ocr_mlkit_input",
                bitmap = forOcr,
            )
            return InputImage.fromBitmap(forOcr, 0)
        } finally {
            if (oriented !== decoded) {
                oriented.recycle()
            }
            decoded.recycle()
        }
    }

    /**
     * スコア枠検出 → 透視変換 → 上段 threshold を ML Kit 入力に使う。
     * 失敗時は [croppedBitmap] をそのまま返す。
     */
    private fun resolveMlKitBitmap(context: Context, croppedBitmap: Bitmap): Bitmap {
        if (!OpenCvInitializer.isReady()) {
            OcrLogger.d("OcrInputImageConverter: OpenCV not ready, using cropped bitmap")
            return croppedBitmap
        }

        val detection = ScoreFrameDetector.detect(croppedBitmap, context)
        detection.contour?.release()
        detection.polygon?.release()
        detection.debugBitmap?.recycle()

        val warped = detection.warpedBitmap
        if (warped == null) {
            OcrLogger.d(
                "OcrInputImageConverter: score frame not detected " +
                    "reason=${detection.diagnostics.failureReason}, using cropped bitmap",
            )
            return croppedBitmap
        }

        if (BuildConfig.DEBUG) {
            OcrDebugSnapshot.saveWarp(context, warped)
        }

        val upper = WarpedBitmapSplitter.splitVertically(warped)?.first
        warped.recycle()
        if (upper == null) {
            OcrLogger.d("OcrInputImageConverter: warped split failed, using cropped bitmap")
            return croppedBitmap
        }

        val preprocess = WarpedOcrPreprocess.fromBitmap(upper)
        upper.recycle()
        if (preprocess == null) {
            OcrLogger.d("OcrInputImageConverter: warped preprocess failed, using cropped bitmap")
            return croppedBitmap
        }

        return try {
            val thresholdBitmap = WarpedThresholdBitmapConverter.fromMat(preprocess.threshold)
            if (thresholdBitmap == null) {
                OcrLogger.d("OcrInputImageConverter: threshold conversion failed, using cropped bitmap")
                croppedBitmap
            } else {
                if (BuildConfig.DEBUG) {
                    OcrDebugSnapshot.saveThreshold(context, thresholdBitmap)
                }
                OcrLogger.d(
                    "OcrInputImageConverter: using warped upper threshold bitmap " +
                        "${thresholdBitmap.width}x${thresholdBitmap.height}",
                )
                thresholdBitmap
            }
        } finally {
            preprocess.release()
        }
    }
}
