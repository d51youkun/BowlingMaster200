package com.example.bowlingmaster200

import android.app.Application
import android.util.Log
import com.example.bowlingmaster200.ocr.detection.OpenCvInitMarkers
import com.example.bowlingmaster200.ocr.detection.OpenCvInitializer

class BowlingApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, OpenCvInitMarkers.ON_CREATE_CALLED)
        OpenCvInitializer.markApplicationOnCreateCalled()
        val initState = OpenCvInitializer.initialize(applicationContext)
        Log.i(
            TAG,
            "${OpenCvInitMarkers.initResult(initState.isReady)} phase=${initState.displayStatus()}",
        )
    }

    companion object {
        private const val TAG = "BowlingApplication"
    }
}
