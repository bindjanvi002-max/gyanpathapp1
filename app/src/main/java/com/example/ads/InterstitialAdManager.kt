package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import java.util.concurrent.atomic.AtomicBoolean

object AdMobConfig {
    const val APP_ID = "ca-app-pub-2965022894794311~6383124565"
    const val INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-2965022894794311/1298318844"
}

/**
 * Pure-Kotlin frequency & guard policy (safe for JVM unit testing).
 */
object AdDisplayPolicy {
    const val DEFAULT_MIN_INTERVAL_MS = 5_000L

    fun shouldShowInterstitial(
        lastShownAtMs: Long,
        nowMs: Long,
        minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
        isShowing: Boolean,
    ): Boolean {
        if (isShowing) return false
        if (lastShownAtMs <= 0L) return true
        return (nowMs - lastShownAtMs) >= minIntervalMs
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Production AdMob Interstitial Ad controller with:
 * - One-time MobileAds SDK initialization
 * - Automatic preloading and post-dismiss reload
 * - Safe main-thread dispatch + Activity unwrapping
 * - Non-blocking fallback when offline or ad inventory is still loading
 */
object InterstitialAdManager {
    private const val TAG = "InterstitialAdMgr"

    private val initializing = AtomicBoolean(false)
    private val sdkReady = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var interstitialAd: InterstitialAd? = null

    @Volatile
    private var isLoading: Boolean = false

    @Volatile
    private var isShowing: Boolean = false

    @Volatile
    private var lastShownAtMs: Long = 0L

    fun initialize(context: Context) {
        val appContext = context.applicationContext
        if (sdkReady.get()) {
            preloadIfNeeded(appContext)
            return
        }
        if (!initializing.compareAndSet(false, true)) {
            return
        }
        Thread {
            try {
                MobileAds.initialize(appContext) {
                    sdkReady.set(true)
                    initializing.set(false)
                    preloadIfNeeded(appContext)
                }
            } catch (t: Throwable) {
                initializing.set(false)
                Log.w(TAG, "MobileAds initialization skipped or failed", t)
            }
        }.start()
    }

    fun preloadIfNeeded(context: Context) {
        val appContext = context.applicationContext
        if (!sdkReady.get()) {
            initialize(appContext)
            return
        }
        runOnMainThread {
            if (interstitialAd != null || isLoading) return@runOnMainThread
            isLoading = true
            try {
                val request = AdRequest.Builder().build()
                InterstitialAd.load(
                    appContext,
                    AdMobConfig.INTERSTITIAL_AD_UNIT_ID,
                    request,
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            isLoading = false
                            interstitialAd = ad
                            Log.d(TAG, "Interstitial ad preloaded successfully")
                        }

                        override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                            isLoading = false
                            interstitialAd = null
                            Log.w(TAG, "Interstitial failed to load (${loadAdError.code}): ${loadAdError.message}")
                        }
                    }
                )
            } catch (t: Throwable) {
                isLoading = false
                Log.w(TAG, "Interstitial load call threw", t)
            }
        }
    }

    fun showInterstitialIfAvailable(
        context: Context,
        minIntervalMs: Long = AdDisplayPolicy.DEFAULT_MIN_INTERVAL_MS,
        onAdClosedOrSkipped: () -> Unit = {},
    ) {
        val appContext = context.applicationContext
        runOnMainThread {
            val activity = context.findActivity()
            val ad = interstitialAd
            val nowMs = System.currentTimeMillis()
            val allowedByPolicy = AdDisplayPolicy.shouldShowInterstitial(
                lastShownAtMs = lastShownAtMs,
                nowMs = nowMs,
                minIntervalMs = minIntervalMs,
                isShowing = isShowing
            )

            if (ad == null || activity == null || activity.isFinishing || activity.isDestroyed || !allowedByPolicy) {
                if (ad == null) preloadIfNeeded(appContext)
                onAdClosedOrSkipped()
                return@runOnMainThread
            }

            interstitialAd = null
            isShowing = true
            lastShownAtMs = nowMs

            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    isShowing = false
                    preloadIfNeeded(appContext)
                    onAdClosedOrSkipped()
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    Log.w(TAG, "Interstitial failed to show (${adError.code}): ${adError.message}")
                    isShowing = false
                    preloadIfNeeded(appContext)
                    onAdClosedOrSkipped()
                }
            }

            try {
                ad.show(activity)
            } catch (t: Throwable) {
                Log.w(TAG, "Interstitial show threw", t)
                isShowing = false
                preloadIfNeeded(appContext)
                onAdClosedOrSkipped()
            }
        }
    }

    private inline fun runOnMainThread(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }
}
