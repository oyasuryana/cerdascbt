package com.example.data.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

sealed interface AppCheckInitStatus {
    data object NotInitialized : AppCheckInitStatus
    data object DebugInstalled : AppCheckInitStatus
    data class ReleaseRecaptchaInstalled(val siteKeyPrefix: String) : AppCheckInitStatus
    data object ReleaseMissingSiteKey : AppCheckInitStatus
    data object ReleaseBlankSiteKey : AppCheckInitStatus
    data class InitFailed(val reason: String) : AppCheckInitStatus
}

@Volatile
var lastAppCheckInitStatus: AppCheckInitStatus = AppCheckInitStatus.NotInitialized
    private set

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures the debug secret is persisted before provider factory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            lastAppCheckInitStatus = AppCheckInitStatus.DebugInstalled
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName
            )
            if (resId != 0) {
                val siteKey = context.getString(resId).trim()
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    lastAppCheckInitStatus = AppCheckInitStatus.ReleaseRecaptchaInstalled(
                        siteKeyPrefix = siteKey.take(10)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    lastAppCheckInitStatus = AppCheckInitStatus.ReleaseBlankSiteKey
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                lastAppCheckInitStatus = AppCheckInitStatus.ReleaseMissingSiteKey
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        lastAppCheckInitStatus = AppCheckInitStatus.InitFailed(
            e.localizedMessage ?: e.javaClass.simpleName
        )
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

fun getDebugAppCheckTokenForDiagnostics(context: Context): String? {
    if (!BuildConfig.DEBUG) return null
    return try {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        prefs.getString(DEBUG_SECRET_KEY, null)?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}

suspend fun buildAppCheckDiagnosticMessage(context: Context, rawMessage: String): String {
    if (BuildConfig.DEBUG) {
        val debugToken = getDebugAppCheckTokenForDiagnostics(context)
        return if (!debugToken.isNullOrBlank()) {
            "$rawMessage\n\nMode: Debug APK\nDebug Token perangkat ini:\n$debugToken\n\nDaftarkan token di Firebase Console → App Check → Apps → Manage debug tokens, atau gunakan Release APK yang memiliki RECAPTCHA_SITE_KEY."
        } else {
            "$rawMessage\n\nMode: Debug APK (Debug Token belum terbaca; coba jalankan ulang sekali atau gunakan Release APK dengan RECAPTCHA_SITE_KEY)."
        }
    }

    val projectId = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull().orEmpty()
    return when (val status = lastAppCheckInitStatus) {
        AppCheckInitStatus.ReleaseMissingSiteKey,
        AppCheckInitStatus.ReleaseBlankSiteKey -> {
            "$rawMessage\n\nPenyebab: Release APK ini tidak memuat konfigurasi recaptcha_site_key (file firebase_applet_config.xml / GitHub Secret RECAPTCHA_SITE_KEY kosong saat build).\n\nSolusi: Tambahkan secret RECAPTCHA_SITE_KEY di GitHub Repository Settings → Secrets → Actions, lalu build ulang Release APK."
        }

        is AppCheckInitStatus.InitFailed -> {
            "$rawMessage\n\nInisialisasi App Check gagal: ${status.reason}"
        }

        is AppCheckInitStatus.ReleaseRecaptchaInstalled -> {
            val tokenProbe = probeAppCheckTokenError()
            if (tokenProbe != null) {
                "$rawMessage\n\nDetail reCAPTCHA (${status.siteKeyPrefix}..., project $projectId): $tokenProbe"
            } else {
                "$rawMessage\n\nreCAPTCHA terpasang (${status.siteKeyPrefix}..., project $projectId), namun token ditolak backend Firebase App Check. Pastikan aplikasi memakai Google Play Services terbaru, koneksi internet stabil (tidak memblokir Google/reCAPTCHA), dan reCAPTCHA Enterprise aktif di Firebase Console → App Check."
            }
        }

        AppCheckInitStatus.NotInitialized,
        AppCheckInitStatus.DebugInstalled -> {
            "$rawMessage\n\nStatus App Check tidak sesuai untuk Release build ($status)."
        }
    }
}

private suspend fun probeAppCheckTokenError(): String? = withTimeoutOrNull(6_000L) {
    suspendCancellableCoroutine { cont ->
        try {
            FirebaseAppCheck.getInstance()
                .getAppCheckToken(true)
                .addOnSuccessListener {
                    if (cont.isActive) cont.resume(null)
                }
                .addOnFailureListener { error ->
                    if (cont.isActive) {
                        cont.resume(error.localizedMessage ?: error.javaClass.simpleName)
                    }
                }
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(e.localizedMessage ?: e.javaClass.simpleName)
        }
    }
}
