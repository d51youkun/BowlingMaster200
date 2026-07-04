package com.example.bowlingmaster200.ocr.detection

import android.content.Context
import android.os.Build
import android.util.Log
import java.util.zip.ZipFile

/**
 * 端末 ABI と APK 同梱 libopencv_java4.so の一致を診断する。
 */
internal object OpenCvAbiChecker {

    private const val TAG = "OpenCvAbiChecker"
    private const val OPENCV_NATIVE_LIB = "libopencv_java4.so"

    private val focusAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")

    fun diagnose(context: Context): String {
        val deviceAbis = Build.SUPPORTED_ABIS.toList()
        val packagedAbis = listPackagedOpenCvAbis(context)
        val apkNativeLibCheck = buildApkNativeLibCheck(packagedAbis)
        logApkNativeLibPresence(packagedAbis, apkNativeLibCheck)
        val primaryAbi = deviceAbis.firstOrNull() ?: "UNKNOWN"
        val matchingAbis = deviceAbis.filter { packagedAbis.contains(it) }
        val focusDeviceAbis = deviceAbis.filter { it in focusAbis }
        val focusPackagedAbis = packagedAbis.filter { it in focusAbis }
        val focusMatch = focusDeviceAbis.any { it in focusPackagedAbis }

        return buildString {
            append(apkNativeLibCheck)
            append(" devicePrimary=$primaryAbi")
            append(" deviceAbis=${deviceAbis.joinToString(",")}")
            append(" packagedAbis=${if (packagedAbis.isEmpty()) "EMPTY_PACKAGED_ABIS" else packagedAbis.joinToString(",")}")
            append(" focusDevice=${focusDeviceAbis.joinToString(",")}")
            append(" focusPackaged=${focusPackagedAbis.joinToString(",")}")
            when {
                packagedAbis.isEmpty() ->
                    append(" verdict=ABI_MISMATCH packaged libopencv_java4.so missing")
                matchingAbis.isEmpty() ->
                    append(" verdict=ABI_MISMATCH no packaged ABI matches device")
                !focusMatch && focusDeviceAbis.isNotEmpty() ->
                    append(" verdict=ABI_MISMATCH focus ABI mismatch (arm64-v8a/armeabi-v7a)")
                else ->
                    append(" verdict=ABI_COMPATIBLE matching=${matchingAbis.joinToString(",")}")
            }
        }
    }

    fun apkNativeLibCheckSummary(context: Context): String {
        val packagedAbis = listPackagedOpenCvAbis(context)
        return buildApkNativeLibCheck(packagedAbis)
    }

    private fun buildApkNativeLibCheck(packagedAbis: List<String>): String {
        val arm64Present = packagedAbis.contains("arm64-v8a")
        val arm32Present = packagedAbis.contains("armeabi-v7a")
        return buildString {
            append("$OPENCV_NATIVE_LIB present=${packagedAbis.isNotEmpty()}")
            append(" arm64-v8a=$arm64Present")
            append(" armeabi-v7a=$arm32Present")
        }
    }

    private fun logApkNativeLibPresence(packagedAbis: List<String>, apkNativeLibCheck: String) {
        if (packagedAbis.isEmpty()) {
            Log.e(TAG, "APK_CHECK $apkNativeLibCheck packagedAbis=EMPTY_PACKAGED_ABIS")
        } else {
            Log.i(
                TAG,
                "APK_CHECK $apkNativeLibCheck packagedAbis=${packagedAbis.joinToString(",")}",
            )
        }
        Log.i(TAG, "APK_ABI arm64-v8a present=${packagedAbis.contains("arm64-v8a")}")
        Log.i(TAG, "APK_ABI armeabi-v7a present=${packagedAbis.contains("armeabi-v7a")}")
    }

    private fun listPackagedOpenCvAbis(context: Context): List<String> {
        val sourceDir = context.applicationInfo.sourceDir
        if (sourceDir.isNullOrBlank()) {
            Log.e(TAG, "APK_CHECK $OPENCV_NATIVE_LIB scan failed: applicationInfo.sourceDir is null")
            return emptyList()
        }
        return try {
            ZipFile(sourceDir).use { zip ->
                zip.entries().asSequence()
                    .mapNotNull { entry ->
                        val prefix = "lib/"
                        val suffix = "/$OPENCV_NATIVE_LIB"
                        val name = entry.name
                        if (name.startsWith(prefix) && name.endsWith(suffix)) {
                            name.removePrefix(prefix).removeSuffix(suffix)
                        } else {
                            null
                        }
                    }
                    .distinct()
                    .sorted()
                    .toList()
            }
        } catch (error: Throwable) {
            Log.e(TAG, "APK_CHECK $OPENCV_NATIVE_LIB scan failed", error)
            emptyList()
        }
    }
}
