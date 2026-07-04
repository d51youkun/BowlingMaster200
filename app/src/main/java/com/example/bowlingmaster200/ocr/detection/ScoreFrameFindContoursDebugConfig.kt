package com.example.bowlingmaster200.ocr.detection

import android.content.Context

/**
 * DEBUG: findContours 原因調査用の実行時設定。
 * bitwise_not は変更せず、ログ・スナップショット・
 * adaptiveThreshold / retrieval モード / MORPH_CLOSE パラメータのみ切替える。
 */
object ScoreFrameFindContoursDebugConfig {

    /** adaptiveThreshold の blockSize。既定は [AdaptiveBlockSize.ELEVEN]。 */
    var adaptiveBlockSize: AdaptiveBlockSize = AdaptiveBlockSize.ELEVEN

    /** adaptiveThreshold の blockSize 候補一覧。 */
    var adaptiveBlockSizeCandidates: List<AdaptiveBlockSize> = listOf(
        AdaptiveBlockSize.ELEVEN,
        AdaptiveBlockSize.FIFTEEN,
        AdaptiveBlockSize.TWENTY_ONE,
        AdaptiveBlockSize.THIRTY_ONE,
    )

    /** adaptiveThreshold の C。既定は [AdaptiveC.TEN]。 */
    var adaptiveC: AdaptiveC = AdaptiveC.TEN

    /** adaptiveThreshold の C 候補一覧。 */
    var adaptiveCCandidates: List<AdaptiveC> = listOf(
        AdaptiveC.TWO,
        AdaptiveC.FIVE,
        AdaptiveC.EIGHT,
        AdaptiveC.TEN,
    )

    /** findContours の retrieval モード。既定は [FindContoursRetrievalMode.TREE]。 */
    var retrievalMode: FindContoursRetrievalMode = FindContoursRetrievalMode.TREE

    /** MORPH_CLOSE のカーネル辺長。既定は [MorphCloseKernelSize.FIVE]（5×5）。 */
    var morphCloseKernelSize: MorphCloseKernelSize = MorphCloseKernelSize.FIVE

    /** MORPH_CLOSE の iterations。既定は [MorphCloseIterations.TWO]。 */
    var morphCloseIterations: MorphCloseIterations = MorphCloseIterations.TWO

    /** MORPH_CLOSE を適用するか。既定は ON。 */
    var morphCloseEnabled: Boolean = false

    /** Mat スナップショットを保存するか。 */
    var saveSnapshots: Boolean = true

    /** adaptiveThreshold / findContours の候補総当たりを 1 シャッターごとに実行するか。 */
    var autoParameterSweep: Boolean = false

    /**
     * スナップショット保存先解決用 Context。
     * [com.example.bowlingmaster200.ui.camera.CameraScreen] など detect 呼び出し前に設定する。
     */
    @Volatile
    var snapshotContext: Context? = null
}
