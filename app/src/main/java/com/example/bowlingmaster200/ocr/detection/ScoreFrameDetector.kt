package com.example.bowlingmaster200.ocr.detection

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.core.Core
import org.opencv.imgproc.Imgproc
import com.example.bowlingmaster200.ocr.preprocess.WarpedOcrPreprocessDebug
import com.example.bowlingmaster200.ocr.service.OcrDebugSnapshot
import kotlin.math.hypot

/**
 * Bitmap から OpenCV のみで 1 ゲーム分のスコア枠候補を検出する。
 * OCR や UI オーバーレイには接続しない。
 */
object ScoreFrameDetector {

    private const val TAG = "ScoreFrameDetector"
    private const val SWEEP_TAG = "ScoreFrameParameterSweep"

    private const val GAUSSIAN_KERNEL_SIZE = 5
    private const val MIN_AREA_RATIO = 0.01
    private const val APPROX_EPSILON_RATIO = 0.02
    private const val DEBUG_AREA_LOG_THRESHOLD = 100.0

    fun detect(bitmap: Bitmap, context: Context? = null): ScoreFrameDetectionResult {
        val openCvInitState = OpenCvInitializer.currentState()
        val startMessage =
            "bitmap=${bitmap.width}x${bitmap.height} recycled=${bitmap.isRecycled} config=${bitmap.config}"
        if (openCvInitState.phase != OpenCvInitPhase.READY) {
            val failureReason = when {
                !OpenCvInitializer.wasApplicationOnCreateCalled() ->
                    "APPLICATION_NOT_RUNNING: BowlingApplication.onCreate was not executed"
                openCvInitState.phase == OpenCvInitPhase.FAILED ->
                    openCvInitState.exceptionSummary?.takeIf { it.isNotBlank() }
                        ?: OpenCvInitializer.failureExceptionSummary()
                else -> {
                    val diagnosis = openCvInitState.diagnose(OpenCvInitializer.wasInitializeInvoked())
                    when (diagnosis) {
                        OpenCvInitializeDiagnosis.INITIALIZE_NOT_CALLED ->
                            "${OpenCvInitializeDiagnosis.INITIALIZE_NOT_CALLED.name}: OpenCV initialize() was never invoked"
                        OpenCvInitializeDiagnosis.INITIALIZE_FAILED ->
                            openCvInitState.exceptionSummary?.takeIf { it.isNotBlank() }
                                ?: OpenCvInitializer.failureExceptionSummary()
                        OpenCvInitializeDiagnosis.INITIALIZE_SUCCESS -> error("unreachable")
                    }
                }
            }
            return emptyResult(
                startMessage = startMessage,
                endMessage = "detect rejected: phase=${openCvInitState.displayStatus()}",
                failureReason = failureReason,
                openCvInitState = openCvInitState,
            )
        }
        if (bitmap.width <= 0 || bitmap.height <= 0 || bitmap.isRecycled) {
            Log.d(TAG, "detect end early: invalid bitmap")
            return emptyResult(
                startMessage = startMessage,
                endMessage = "detect end early",
                failureReason = "invalid bitmap",
                openCvInitState = openCvInitState,
            )
        }

        ScoreFrameFindContoursDebugConfig.snapshotContext?.let { ctx ->
            OcrDebugSnapshot.saveOriginal(ctx, bitmap)
        }

        val srcMat = Mat()
        val gray = Mat()
        val blurred = Mat()
        val threshold = Mat()
        val morphed = Mat()
        val findContoursInput = Mat()
        val hierarchy = Mat()
        val contours = ArrayList<MatOfPoint>()

        try {
            Utils.bitmapToMat(bitmap, srcMat)
            toGray(srcMat, gray)
            ScoreFrameFindContoursDebugLog.logPipelineNonZero("gray", gray)

            Imgproc.GaussianBlur(
                gray,
                blurred,
                Size(GAUSSIAN_KERNEL_SIZE.toDouble(), GAUSSIAN_KERNEL_SIZE.toDouble()),
                0.0,
            )

            runAutoParameterSweepIfEnabled(
                blurred = blurred,
                threshold = threshold,
                morphed = morphed,
                findContoursInput = findContoursInput,
                hierarchy = hierarchy,
                contours = contours,
            )

            preprocessForFindContours(
                blurred = blurred,
                threshold = threshold,
                morphed = morphed,
                findContoursInput = findContoursInput,
                adaptiveBlockSize = ScoreFrameFindContoursDebugConfig.adaptiveBlockSize,
                adaptiveC = ScoreFrameFindContoursDebugConfig.adaptiveC,
            )
            ScoreFrameFindContoursDebugLog.logPipelineNonZero("threshold", threshold)
            ScoreFrameFindContoursDebugLog.logPipelineNonZero("morph", morphed)
            val findContoursInputName = "findContours_input"
            ScoreFrameFindContoursDebugLog.logPipelineNonZero(findContoursInputName, findContoursInput)
            ScoreFrameFindContoursDebugSnapshot.savePipelineMats(
                gray = gray,
                blur = blurred,
                threshold = threshold,
                morph = morphed,
                findContoursInput = findContoursInput,
            )
            ScoreFrameFindContoursDebugLog.logPreFindContours(
                mat = findContoursInput,
                matName = findContoursInputName,
            )

            Imgproc.findContours(
                findContoursInput,
                contours,
                hierarchy,
                ScoreFrameFindContoursDebugConfig.retrievalMode.imgprocConstant,
                Imgproc.CHAIN_APPROX_SIMPLE,
            )

            val contourCount = contours.size
            Log.d(TAG, "contourCount=$contourCount")
            ScoreFrameFindContoursDebugLog.logPostFindContours(contours)
            logPostFindContoursStats(contours)

            val minArea = bitmap.width * bitmap.height * MIN_AREA_RATIO
            Log.d(TAG, "findContours minArea=$minArea")
            val selection = evaluateQuadContours(
                contours = contours,
                minArea = minArea,
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
            )
            Log.d(TAG, "candidateCount=${selection.candidateCount}")
            val candidateSummary = ScoreFrameQuadCandidateTrace.toDiagnosticText(selection.traces)

            if (selection.best == null) {
                val debugBitmap = renderDebugBitmap(
                    src = srcMat,
                    visualizationEntries = selection.visualizationEntries,
                    adoptedQuad = null,
                )
                Log.d(
                    TAG,
                    "detect end: no quad contour debugBitmap=${debugBitmap.describe()} warpedBitmap=null",
                )
                return ScoreFrameDetectionResult(
                    contour = null,
                    polygon = null,
                    warpedBitmap = null,
                    debugBitmap = debugBitmap,
                    diagnostics = diagnostics(
                        startMessage = startMessage,
                        endMessage = "detect end: no quad contour",
                        failureReason = "no quad contour",
                        openCvInitState = openCvInitState,
                        contourCount = contourCount,
                        debugBitmapGenerated = debugBitmap != null,
                        warpedBitmapGenerated = false,
                        quadCandidateSummary = candidateSummary,
                    ),
                )
            }

            val best = selection.best
            Log.d(
                TAG,
                "selectedCandidateIndex=${selection.bestIndex} " +
                    "selectedArea=${best.area} " +
                    "normalizedArea=${best.normalizedArea} " +
                    "selectedScore=${best.score}",
            )

            val contourCopy = MatOfPoint(*best.contour.toArray())
            val polygonCopy = MatOfPoint2f(*best.polygon.toArray())
            val selectedQuad = best.polygon.toArray()
            Log.d(TAG, formatQuadDiagnosticLog("selectedQuad", selectedQuad))
            val ordered = ScoreFrameDetectorGeometry.orderQuadPoints(selectedQuad)
            if (!quadsMatchByIndex(selectedQuad, ordered)) {
                Log.w(TAG, "WARNING: quad changed")
            }
            val warpedBitmap = warpPerspective(srcMat, ordered)
            ScoreFrameFindContoursDebugConfig.snapshotContext?.let { ctx ->
                warpedBitmap?.let { OcrDebugSnapshot.saveWarp(ctx, it) }
            }
            if (context != null) {
                warpedBitmap?.let { WarpedOcrPreprocessDebug.run(context, it) }
            }
            val debugBitmap = renderDebugBitmap(
                src = srcMat,
                visualizationEntries = selection.visualizationEntries,
                adoptedQuad = ordered,
            )
            val warpVerification = ScoreFrameWarpVerification.analyze(
                inputWidth = bitmap.width,
                inputHeight = bitmap.height,
                adoptedQuad = ordered,
                warpedBitmap = warpedBitmap,
                inputBitmap = bitmap,
            )
            Log.d(TAG, warpVerification.toLogString())
            Log.d(
                TAG,
                "detect end: quad found debugBitmap=${debugBitmap.describe()} " +
                    "warpedBitmap=${warpedBitmap.describe()}",
            )

            return ScoreFrameDetectionResult(
                contour = contourCopy,
                polygon = polygonCopy,
                warpedBitmap = warpedBitmap,
                debugBitmap = debugBitmap,
                diagnostics = diagnostics(
                    startMessage = startMessage,
                    endMessage = "detect end: quad found",
                    failureReason = null,
                    openCvInitState = openCvInitState,
                    contourCount = contourCount,
                    debugBitmapGenerated = debugBitmap != null,
                    warpedBitmapGenerated = warpedBitmap != null,
                    warpVerificationSummary = warpVerification.toDisplayText(),
                    quadCandidateSummary = candidateSummary,
                ),
            )
        } catch (error: Throwable) {
            Log.e(TAG, "detect failed after pre-findContours pipeline", error)
            return emptyResult(
                startMessage = startMessage,
                endMessage = "detect failed with exception",
                failureReason = "${error.javaClass.name}: ${error.message ?: error.javaClass.simpleName}",
                openCvInitState = openCvInitState,
            )
        } finally {
            srcMat.release()
            gray.release()
            blurred.release()
            threshold.release()
            morphed.release()
            findContoursInput.release()
            hierarchy.release()
            releaseContours(contours)
        }
    }

    private data class QuadCandidate(
        val contour: MatOfPoint,
        val polygon: MatOfPoint2f,
        val area: Double,
        val normalizedArea: Double,
        val score: Double,
    )

    private data class QuadSelectionResult(
        val best: QuadCandidate?,
        val bestIndex: Int?,
        val traces: List<ScoreFrameQuadCandidateTrace>,
        val visualizationEntries: List<ContourVisualizationEntry>,
    ) {
        val candidateCount: Int
            get() = traces.count { it.rejectionReason == null }
    }

    private data class ParameterSweepEntry(
        val adaptiveBlockSize: AdaptiveBlockSize,
        val adaptiveC: AdaptiveC,
        val nonZero: String,
        val contourCount: Int,
    )

    private fun runAutoParameterSweepIfEnabled(
        blurred: Mat,
        threshold: Mat,
        morphed: Mat,
        findContoursInput: Mat,
        hierarchy: Mat,
        contours: MutableList<MatOfPoint>,
    ) {
        if (!ScoreFrameFindContoursDebugConfig.autoParameterSweep) return

        val entries = mutableListOf<ParameterSweepEntry>()
        for (adaptiveBlockSize in ScoreFrameFindContoursDebugConfig.adaptiveBlockSizeCandidates) {
            for (adaptiveC in ScoreFrameFindContoursDebugConfig.adaptiveCCandidates) {
                val contourCount = runFindContoursOnce(
                    blurred = blurred,
                    threshold = threshold,
                    morphed = morphed,
                    findContoursInput = findContoursInput,
                    hierarchy = hierarchy,
                    contours = contours,
                    adaptiveBlockSize = adaptiveBlockSize,
                    adaptiveC = adaptiveC,
                )
                entries.add(
                    ParameterSweepEntry(
                        adaptiveBlockSize = adaptiveBlockSize,
                        adaptiveC = adaptiveC,
                        nonZero = countNonZeroSafe(findContoursInput),
                        contourCount = contourCount,
                    ),
                )
            }
        }

        Log.d(
            SWEEP_TAG,
            buildString {
                appendLine(
                    "autoParameterSweep results " +
                        "selectedBlockSize=${ScoreFrameFindContoursDebugConfig.adaptiveBlockSize.label} " +
                        "selectedC=${ScoreFrameFindContoursDebugConfig.adaptiveC.label}",
                )
                entries.forEach { entry ->
                    appendLine(
                        "blockSize=${entry.adaptiveBlockSize.label} " +
                            "C=${entry.adaptiveC.label} " +
                            "nonZero=${entry.nonZero} " +
                            "contourCount=${entry.contourCount}",
                    )
                }
            }.trimEnd(),
        )

        releaseContours(contours)
        contours.clear()
        hierarchy.release()
    }

    private fun runFindContoursOnce(
        blurred: Mat,
        threshold: Mat,
        morphed: Mat,
        findContoursInput: Mat,
        hierarchy: Mat,
        contours: MutableList<MatOfPoint>,
        adaptiveBlockSize: AdaptiveBlockSize,
        adaptiveC: AdaptiveC,
    ): Int {
        preprocessForFindContours(
            blurred = blurred,
            threshold = threshold,
            morphed = morphed,
            findContoursInput = findContoursInput,
            adaptiveBlockSize = adaptiveBlockSize,
            adaptiveC = adaptiveC,
        )
        hierarchy.release()
        releaseContours(contours)
        contours.clear()
        Imgproc.findContours(
            findContoursInput,
            contours,
            hierarchy,
            ScoreFrameFindContoursDebugConfig.retrievalMode.imgprocConstant,
            Imgproc.CHAIN_APPROX_SIMPLE,
        )
        return contours.size
    }

    private fun preprocessForFindContours(
        blurred: Mat,
        threshold: Mat,
        morphed: Mat,
        findContoursInput: Mat,
        adaptiveBlockSize: AdaptiveBlockSize,
        adaptiveC: AdaptiveC,
    ) {
        Imgproc.adaptiveThreshold(
            blurred,
            threshold,
            255.0,
            Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
            Imgproc.THRESH_BINARY,
            adaptiveBlockSize.value,
            adaptiveC.value,
        )

        if (ScoreFrameFindContoursDebugConfig.morphCloseEnabled) {
            val morphKernelSize = ScoreFrameFindContoursDebugConfig.morphCloseKernelSize.size
            val kernel = Imgproc.getStructuringElement(
                Imgproc.MORPH_RECT,
                Size(morphKernelSize.toDouble(), morphKernelSize.toDouble()),
            )
            try {
                Imgproc.morphologyEx(
                    threshold,
                    morphed,
                    Imgproc.MORPH_CLOSE,
                    kernel,
                    Point(-1.0, -1.0),
                    ScoreFrameFindContoursDebugConfig.morphCloseIterations.value,
                    Core.BORDER_CONSTANT,
                )
            } finally {
                kernel.release()
            }
        } else {
            threshold.copyTo(morphed)
        }

        Core.bitwise_not(
            if (ScoreFrameFindContoursDebugConfig.morphCloseEnabled) morphed else threshold,
            findContoursInput,
        )
    }

    private fun countNonZeroSafe(mat: Mat): String =
        try {
            if (mat.empty()) {
                "empty_mat"
            } else if (mat.channels() == 1) {
                Core.countNonZero(mat).toString()
            } else {
                "unsupported_channels=${mat.channels()}"
            }
        } catch (error: Exception) {
            "error=${error.javaClass.simpleName}:${error.message}"
        }

    private fun releaseContours(contours: List<MatOfPoint>) {
        contours.forEach(MatOfPoint::release)
    }

    private fun logPostFindContoursStats(contours: List<MatOfPoint>) {
        val total = contours.size
        var areaGeThreshold = 0
        var approx4Count = 0
        var convexQuadCount = 0

        for (contour in contours) {
            val area = Imgproc.contourArea(contour)
            if (area >= DEBUG_AREA_LOG_THRESHOLD) {
                areaGeThreshold++
            }

            val contour2f = MatOfPoint2f(*contour.toArray())
            val approx = MatOfPoint2f()
            val perimeter = Imgproc.arcLength(contour2f, true)
            Imgproc.approxPolyDP(contour2f, approx, APPROX_EPSILON_RATIO * perimeter, true)
            contour2f.release()

            if (approx.total() == 4L) {
                approx4Count++
                val approxContour = MatOfPoint(*approx.toArray())
                if (Imgproc.isContourConvex(approxContour)) {
                    convexQuadCount++
                }
                approxContour.release()
            }
            approx.release()
        }

        Log.d(
            TAG,
            "post-findContours: total=$total " +
                "area>=${DEBUG_AREA_LOG_THRESHOLD.toInt()}=$areaGeThreshold " +
                "approx4=$approx4Count convexQuad=$convexQuadCount",
        )
    }

    private fun evaluateQuadContours(
        contours: List<MatOfPoint>,
        minArea: Double,
        imageWidth: Int,
        imageHeight: Int,
    ): QuadSelectionResult {
        val eligible = mutableListOf<Pair<QuadCandidate, Int>>()
        val traces = mutableListOf<ScoreFrameQuadCandidateTrace>()
        val visualizationEntries = mutableListOf<ContourVisualizationEntry>()
        var rejectedCount = 0
        var candidateIndex = 0

        for (contour in contours) {
            val area = Imgproc.contourArea(contour)
            if (area < minArea) {
                visualizationEntries.add(
                    ContourVisualizationEntry(
                        contour = contour,
                        orderedQuad = null,
                        stage = ContourVisualizationEntry.Stage.FOUND,
                    ),
                )
                continue
            }

            val contour2f = MatOfPoint2f(*contour.toArray())
            val approx = MatOfPoint2f()
            val perimeter = Imgproc.arcLength(contour2f, true)
            Imgproc.approxPolyDP(contour2f, approx, APPROX_EPSILON_RATIO * perimeter, true)
            contour2f.release()

            if (approx.total() != 4L) {
                visualizationEntries.add(
                    ContourVisualizationEntry(
                        contour = contour,
                        orderedQuad = null,
                        stage = ContourVisualizationEntry.Stage.FOUND,
                    ),
                )
                approx.release()
                continue
            }

            val ordered = ScoreFrameDetectorGeometry.orderQuadPoints(approx.toArray())
            val orderedCopy = ordered.copyPoints()
            val areaCoverageRatio = ScoreFrameQuadSelector.areaCoverageRatio(
                ordered = ordered,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
            )
            val aspectRatio = ScoreFrameQuadSelector.aspectRatio(ordered)
            val rejection = ScoreFrameQuadSelector.rejectionReason(
                ordered = ordered,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
            )
            val traceIndex = candidateIndex++

            if (rejection != null) {
                rejectedCount++
                ScoreFrameQuadSelector.logCandidateEvaluation(
                    candidateIndex = traceIndex,
                    contourArea = area,
                    contour = contour,
                    ordered = ordered,
                    imageWidth = imageWidth,
                    imageHeight = imageHeight,
                    rejection = rejection,
                    normalizedArea = null,
                    finalScore = null,
                )
                visualizationEntries.add(
                    ContourVisualizationEntry(
                        contour = contour,
                        orderedQuad = orderedCopy,
                        stage = ContourVisualizationEntry.Stage.QUAD_APPROX,
                    ),
                )
                traces.add(
                    ScoreFrameQuadCandidateTrace(
                        index = traceIndex,
                        ordered = orderedCopy,
                        areaCoverageRatio = areaCoverageRatio,
                        aspectRatio = aspectRatio,
                        rejectionReason = rejection,
                        isAdopted = false,
                        score = null,
                    ),
                )
                approx.release()
                continue
            }

            visualizationEntries.add(
                ContourVisualizationEntry(
                    contour = contour,
                    orderedQuad = orderedCopy,
                    stage = ContourVisualizationEntry.Stage.SELECTOR_PASSED,
                ),
            )
            traces.add(
                ScoreFrameQuadCandidateTrace(
                    index = traceIndex,
                    ordered = orderedCopy,
                    areaCoverageRatio = areaCoverageRatio,
                    aspectRatio = aspectRatio,
                    rejectionReason = null,
                    isAdopted = false,
                    score = null,
                ),
            )
            eligible.add(
                QuadCandidate(
                    contour = contour,
                    polygon = approx,
                    area = area,
                    normalizedArea = 0.0,
                    score = 0.0,
                ) to traceIndex,
            )
        }

        Log.d(TAG, "candidateCount=${eligible.size}")
        Log.d(TAG, "quad candidates eligible=${eligible.size} rejected=$rejectedCount")
        if (eligible.isEmpty()) {
            return QuadSelectionResult(
                best = null,
                bestIndex = null,
                traces = traces,
                visualizationEntries = visualizationEntries,
            )
        }

        val maxCandidateArea = eligible.maxOf { it.first.area }.coerceAtLeast(1.0)
        val rescoredEligible = eligible.map { (candidate, traceIndex) ->
            val ordered = ScoreFrameDetectorGeometry.orderQuadPoints(candidate.polygon.toArray())
            val normalizedArea = candidate.area / maxCandidateArea
            val finalScore = ScoreFrameQuadSelector.score(
                ordered = ordered,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
                normalizedArea = normalizedArea,
            )
            ScoreFrameQuadSelector.logCandidateEvaluation(
                candidateIndex = traceIndex,
                contourArea = candidate.area,
                contour = candidate.contour,
                ordered = ordered,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
                rejection = null,
                normalizedArea = normalizedArea,
                finalScore = finalScore,
            )
            candidate.copy(
                normalizedArea = normalizedArea,
                score = finalScore,
            ) to traceIndex
        }

        val (best, adoptedTraceIndex) = rescoredEligible.maxByOrNull { it.first.score }!!
        rescoredEligible.forEach { (candidate, _) ->
            if (candidate !== best) {
                candidate.polygon.release()
            }
        }

        val updatedTraces = traces.mapIndexed { index, trace ->
            val rescored = rescoredEligible.firstOrNull { it.second == index }?.first
            when {
                rescored != null && index == adoptedTraceIndex ->
                    trace.copy(isAdopted = true, score = rescored.score)
                rescored != null ->
                    trace.copy(score = rescored.score)
                else -> trace
            }
        }

        return QuadSelectionResult(
            best = best,
            bestIndex = adoptedTraceIndex,
            traces = updatedTraces,
            visualizationEntries = visualizationEntries,
        )
    }

    private fun warpPerspective(src: Mat, ordered: Array<Point>): Bitmap? {
        val topWidth = hypot(ordered[0].x - ordered[1].x, ordered[0].y - ordered[1].y)
        val bottomWidth = hypot(ordered[3].x - ordered[2].x, ordered[3].y - ordered[2].y)
        val leftHeight = hypot(ordered[0].x - ordered[3].x, ordered[0].y - ordered[3].y)
        val rightHeight = hypot(ordered[1].x - ordered[2].x, ordered[1].y - ordered[2].y)
        val (width, height) = ScoreFrameDetectorGeometry.outputSize(ordered)
        val srcPoints = MatOfPoint2f(*ordered)
        val dstPoints = MatOfPoint2f(
            Point(0.0, 0.0),
            Point(width - 1.0, 0.0),
            Point(width - 1.0, height - 1.0),
            Point(0.0, height - 1.0),
        )
        val transform = Imgproc.getPerspectiveTransform(srcPoints, dstPoints)
        val warped = Mat()

        return try {
            Log.d(TAG, formatQuadDiagnosticLog("warpInputQuad", ordered))
            Log.d(
                TAG,
                buildString {
                    appendLine("topWidth=${"%.1f".format(topWidth)}")
                    appendLine("bottomWidth=${"%.1f".format(bottomWidth)}")
                    appendLine("leftHeight=${"%.1f".format(leftHeight)}")
                    appendLine("rightHeight=${"%.1f".format(rightHeight)}")
                    appendLine("outputWidth=$width")
                    append("outputHeight=$height")
                },
            )
            Imgproc.warpPerspective(src, warped, transform, Size(width.toDouble(), height.toDouble()))
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(warped, bitmap)
            bitmap
        } finally {
            srcPoints.release()
            dstPoints.release()
            transform.release()
            warped.release()
        }
    }

    private fun renderDebugBitmap(
        src: Mat,
        visualizationEntries: List<ContourVisualizationEntry>,
        adoptedQuad: Array<Point>?,
    ): Bitmap? {
        val debugMat = Mat()
        return try {
            if (src.channels() == 1) {
                Imgproc.cvtColor(src, debugMat, Imgproc.COLOR_GRAY2BGR)
            } else if (src.channels() == 4) {
                Imgproc.cvtColor(src, debugMat, Imgproc.COLOR_RGBA2BGR)
            } else {
                src.copyTo(debugMat)
            }

            val colorFound = Scalar(0.0, 0.0, 255.0)
            val colorQuadApprox = Scalar(0.0, 255.0, 255.0)
            val colorSelectorPassed = Scalar(0.0, 255.0, 0.0)

            visualizationEntries.forEach { entry ->
                Imgproc.drawContours(
                    debugMat,
                    listOf(entry.contour),
                    -1,
                    colorFound,
                    1,
                )
                when (entry.stage) {
                    ContourVisualizationEntry.Stage.FOUND -> Unit
                    ContourVisualizationEntry.Stage.QUAD_APPROX -> {
                        drawQuadOutline(debugMat, entry.orderedQuad!!, colorQuadApprox, 2)
                    }
                    ContourVisualizationEntry.Stage.SELECTOR_PASSED -> {
                        drawQuadOutline(debugMat, entry.orderedQuad!!, colorSelectorPassed, 2)
                    }
                }
            }

            adoptedQuad?.forEach { point ->
                Imgproc.circle(debugMat, point, 10, Scalar(0.0, 0.0, 255.0), -1)
            }

            val bitmap = Bitmap.createBitmap(debugMat.cols(), debugMat.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(debugMat, bitmap)
            bitmap
        } finally {
            debugMat.release()
        }
    }

    private fun drawQuadOutline(
        mat: Mat,
        ordered: Array<Point>,
        color: Scalar,
        thickness: Int,
    ) {
        for (index in ordered.indices) {
            val next = ordered[(index + 1) % ordered.size]
            Imgproc.line(mat, ordered[index], next, color, thickness)
        }
    }

    private fun toGray(src: Mat, gray: Mat) {
        when (src.channels()) {
            4 -> Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
            3 -> Imgproc.cvtColor(src, gray, Imgproc.COLOR_BGR2GRAY)
            1 -> src.copyTo(gray)
            else -> {
                val converted = Mat()
                try {
                    Imgproc.cvtColor(src, converted, Imgproc.COLOR_BGR2GRAY)
                    converted.copyTo(gray)
                } finally {
                    converted.release()
                }
            }
        }
    }

    private fun emptyResult(
        startMessage: String,
        endMessage: String,
        failureReason: String,
        openCvInitState: OpenCvInitState = OpenCvInitializer.currentState(),
        contourCount: Int? = null,
    ): ScoreFrameDetectionResult =
        ScoreFrameDetectionResult(
            contour = null,
            polygon = null,
            warpedBitmap = null,
            debugBitmap = null,
            diagnostics = diagnostics(
                startMessage = startMessage,
                endMessage = endMessage,
                failureReason = failureReason,
                openCvInitState = openCvInitState,
                contourCount = contourCount,
                debugBitmapGenerated = false,
                warpedBitmapGenerated = false,
            ),
        )

    private fun diagnostics(
        startMessage: String,
        endMessage: String,
        failureReason: String?,
        openCvInitState: OpenCvInitState,
        contourCount: Int?,
        debugBitmapGenerated: Boolean,
        warpedBitmapGenerated: Boolean,
        warpVerificationSummary: String? = null,
        quadCandidateSummary: String? = null,
    ): ScoreFrameDetectionDiagnostics =
        ScoreFrameDetectionDiagnostics.fromInitState(
            startMessage = startMessage,
            endMessage = endMessage,
            failureReason = failureReason,
            initState = openCvInitState,
            contourCount = contourCount,
            debugBitmapGenerated = debugBitmapGenerated,
            warpedBitmapGenerated = warpedBitmapGenerated,
            warpVerificationSummary = warpVerificationSummary,
            quadCandidateSummary = quadCandidateSummary,
            forDetectExecution = true,
        )

    private fun Bitmap?.describe(): String =
        if (this == null) {
            "null"
        } else {
            "${width}x${height} recycled=$isRecycled config=$config"
        }

    private fun Array<Point>.describe(): String =
        joinToString(prefix = "[", postfix = "]") { "(${it.x.toInt()},${it.y.toInt()})" }

    private fun Array<Point>.copyPoints(): Array<Point> =
        Array(size) { index -> Point(this[index].x, this[index].y) }

    private fun formatQuadDiagnosticLog(label: String, points: Array<Point>): String =
        buildString {
            append("$label=[\n")
            points.forEach { point ->
                append("(${point.x.toInt()},${point.y.toInt()}),\n")
            }
            append("]")
        }

    private fun quadsMatchByIndex(a: Array<Point>, b: Array<Point>): Boolean {
        if (a.size != b.size) return false
        return a.indices.all { index -> a[index].x == b[index].x && a[index].y == b[index].y }
    }
}
