package com.example.bowlingmaster200.ocr.detection

import android.util.Log

/**
 * OpenCV 初期化の状態遷移を記録し、抜けがあれば原因ログを出す。
 */
internal object OpenCvInitTransitionLog {

    private const val TAG = "OpenCvInitTransition"

    private val entries = mutableListOf<String>()

    @Volatile
    private var sawInitializingTransition = false

    @Volatile
    private var sawTerminalTransition = false

    fun record(from: OpenCvInitPhase, to: OpenCvInitPhase, cause: String) {
        if (from == to) {
            return
        }
        val entry =
            "${System.currentTimeMillis()} $from -> $to ($cause) thread=${Thread.currentThread().name}"
        synchronized(entries) {
            entries.add(entry)
        }
        Log.d(TAG, "STATE_TRANSITION $entry")
        when (to) {
            OpenCvInitPhase.INITIALIZING -> sawInitializingTransition = true
            OpenCvInitPhase.READY, OpenCvInitPhase.FAILED -> sawTerminalTransition = true
            OpenCvInitPhase.NOT_INITIALIZED -> Unit
        }
        if (!isValidTransition(from, to)) {
            Log.e(
                TAG,
                "STATE_TRANSITION_INVALID unexpected from=$from to=$to cause=$cause " +
                    "expected=${expectedNextPhases(from)}",
            )
        }
        validateChainOnTerminal(to)
    }

    fun logInitializeInvoked(currentPhase: OpenCvInitPhase, caller: String) {
        Log.d(
            TAG,
            "initialize() invoked caller=$caller currentPhase=$currentPhase " +
                "thread=${Thread.currentThread().name}",
        )
    }

    fun logCachedReturn(phase: OpenCvInitPhase, caller: String) {
        Log.d(
            TAG,
            "initialize() cached return phase=$phase caller=$caller " +
                "thread=${Thread.currentThread().name}",
        )
    }

    fun formatTrace(): String =
        synchronized(entries) {
            if (entries.isEmpty()) {
                OpenCvInitializeDiagnosis.INITIALIZE_NOT_CALLED.name
            } else {
                entries.joinToString(separator = "\n")
            }
        }

    fun validateCompletedInit(finalPhase: OpenCvInitPhase, startedFromCache: Boolean) {
        if (startedFromCache) {
            return
        }
        when (finalPhase) {
            OpenCvInitPhase.READY, OpenCvInitPhase.FAILED -> {
                if (!sawInitializingTransition) {
                    Log.e(
                        TAG,
                        "STATE_TRANSITION_MISSING NOT_INITIALIZED -> INITIALIZING never recorded; " +
                            "finalPhase=$finalPhase trace=${formatTrace()}",
                    )
                }
                if (!sawTerminalTransition) {
                    Log.e(
                        TAG,
                        "STATE_TRANSITION_MISSING INITIALIZING -> $finalPhase never recorded; " +
                            "trace=${formatTrace()}",
                    )
                }
            }
            OpenCvInitPhase.NOT_INITIALIZED, OpenCvInitPhase.INITIALIZING -> {
                Log.e(
                    TAG,
                    "STATE_TRANSITION_INCOMPLETE initialize() finished in phase=$finalPhase " +
                        "trace=${formatTrace()}",
                )
            }
        }
    }

    private fun validateChainOnTerminal(to: OpenCvInitPhase) {
        if (to != OpenCvInitPhase.READY && to != OpenCvInitPhase.FAILED) {
            return
        }
        if (!sawInitializingTransition) {
            Log.e(
                TAG,
                "STATE_TRANSITION_MISSING reached $to without INITIALIZING transition; " +
                    "trace=${formatTrace()}",
            )
        }
    }

    private fun isValidTransition(from: OpenCvInitPhase, to: OpenCvInitPhase): Boolean =
        when (from) {
            OpenCvInitPhase.NOT_INITIALIZED -> to == OpenCvInitPhase.INITIALIZING
            OpenCvInitPhase.INITIALIZING -> to == OpenCvInitPhase.READY || to == OpenCvInitPhase.FAILED
            OpenCvInitPhase.READY -> false
            OpenCvInitPhase.FAILED -> false
        }

    private fun expectedNextPhases(from: OpenCvInitPhase): String =
        when (from) {
            OpenCvInitPhase.NOT_INITIALIZED -> "INITIALIZING"
            OpenCvInitPhase.INITIALIZING -> "READY or FAILED"
            OpenCvInitPhase.READY -> "none (terminal)"
            OpenCvInitPhase.FAILED -> "none (terminal)"
        }
}
