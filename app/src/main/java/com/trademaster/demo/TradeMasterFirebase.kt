package com.trademaster.demo

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Initializes Firebase App Check before any AI gateway request.
 * Firebase options mirror the non-secret app/project identifiers in google-services.json.
 */
object TradeMasterFirebase {
    @Volatile
    private var initialized = false

    fun initialize(context: Context): Boolean {
        if (initialized) return true
        return try {
            synchronized(this) {
                if (initialized) return true

                val appContext = context.applicationContext
                val options = FirebaseOptions.Builder()
                    .setApplicationId("1:681651230655:android:9f38321172ad2601aa330a")
                    .setApiKey("AIzaSyBVf7JMxgEzjNShNWvOd-t1XlbCqgHQKwM")
                    .setProjectId("trademaster-ai-70308")
                    .setGcmSenderId("681651230655")
                    .build()

                val firebaseApp = FirebaseApp.getApps(appContext)
                    .firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                    ?: FirebaseApp.initializeApp(appContext, options)
                    ?: throw IllegalStateException("Firebase initialization returned no app.")

                val appCheck = FirebaseAppCheck.getInstance(firebaseApp)
                if (BuildConfig.APP_CHECK_DEBUG_PROVIDER) {
                    // Isolated feature-branch APK only; production builds retain Play Integrity.
                    appCheck.installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                } else {
                    appCheck.installAppCheckProviderFactory(
                        PlayIntegrityAppCheckProviderFactory.getInstance()
                    )
                }

                initialized = true
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    val tokenProvider = AiAppCheckTokenProvider { callback ->
        if (!initialized) {
            callback(null, "Firebase App Check هنوز راه‌اندازی نشده است.")
        } else {
            try {
                FirebaseAppCheck.getInstance().getAppCheckToken(false)
                    .addOnSuccessListener { result ->
                        callback(result.token, null)
                    }
                    .addOnFailureListener { error ->
                        callback(
                            null,
                            error.localizedMessage
                                ?: "دریافت توکن Play Integrity ناموفق بود."
                        )
                    }
            } catch (error: Exception) {
                callback(
                    null,
                    error.localizedMessage ?: "خطا در دریافت توکن امنیتی."
                )
            }
        }
    }
}
