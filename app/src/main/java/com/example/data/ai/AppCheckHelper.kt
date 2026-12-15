package com.example.data.ai

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import java.security.MessageDigest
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

@Volatile
private var lastTokenError: String? = null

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

            if (lastAppCheckInitStatus !is AppCheckInitStatus.DebugInstalled || !debugToken.isNullOrEmpty()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                lastAppCheckInitStatus = AppCheckInitStatus.DebugInstalled
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            }
        } else {
            if (lastAppCheckInitStatus is AppCheckInitStatus.ReleaseRecaptchaInstalled) {
                return
            }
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
            formatExceptionChain(e)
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

/**
 * Verifies App Check token acquisition BEFORE calling Firebase.ai so we capture the
 * genuine provider/network/attestation exception before Firebase.ai masks it with
 * "Firebase App Check token is invalid" or triggers a duplicate-attempt cooldown.
 *
 * Uses getAppCheckToken(false) to reuse cached valid tokens without hitting rate limits.
 */
suspend fun verifyAppCheckBeforeAiCall(context: Context): String? {
    if (!BuildConfig.DEBUG) {
        when (lastAppCheckInitStatus) {
            AppCheckInitStatus.ReleaseMissingSiteKey,
            AppCheckInitStatus.ReleaseBlankSiteKey,
            is AppCheckInitStatus.InitFailed,
            AppCheckInitStatus.NotInitialized -> {
                return buildAppCheckDiagnosticMessage(
                    context = context,
                    rawMessage = "Firebase App Check belum siap."
                )
            }
            AppCheckInitStatus.DebugInstalled,
            is AppCheckInitStatus.ReleaseRecaptchaInstalled -> Unit
        }
    }

    val tokenFetchError = fetchCachedOrSingleAppCheckError()
    lastTokenError = tokenFetchError
    if (tokenFetchError != null) {
        Log.e(TAG, "App Check preflight token error: $tokenFetchError")
        return buildAppCheckDiagnosticMessage(
            context = context,
            rawMessage = "Gagal memperoleh token Firebase App Check.",
            explicitTokenError = tokenFetchError
        )
    }
    return null
}

fun buildAppCheckDiagnosticMessage(
    context: Context,
    rawMessage: String,
    explicitTokenError: String? = lastTokenError
): String {
    if (BuildConfig.DEBUG) {
        val debugToken = getDebugAppCheckTokenForDiagnostics(context)
        val detailLine = explicitTokenError?.let { "\nDetail error: $it" }.orEmpty()
        return if (!debugToken.isNullOrBlank()) {
            "$rawMessage$detailLine\n\nMode: Debug APK\nDebug Token perangkat ini:\n$debugToken\n\nDaftarkan token di Firebase Console → App Check → Apps → Manage debug tokens, atau gunakan Release APK."
        } else {
            "$rawMessage$detailLine\n\nMode: Debug APK (Debug Token belum terbaca; coba tutup & buka ulang aplikasi atau gunakan Release APK)."
        }
    }

    val projectId = runCatching { FirebaseApp.getInstance().options.projectId }.getOrNull().orEmpty()
    val shaInfo = getAppSigningFingerprints(context)

    return when (val status = lastAppCheckInitStatus) {
        AppCheckInitStatus.ReleaseMissingSiteKey,
        AppCheckInitStatus.ReleaseBlankSiteKey -> {
            "$rawMessage\n\nPenyebab: Release APK ini tidak memuat recaptcha_site_key (GitHub Secret RECAPTCHA_SITE_KEY kosong saat build).\n\nSolusi: Tambahkan secret RECAPTCHA_SITE_KEY di GitHub Actions lalu build ulang Release APK."
        }

        is AppCheckInitStatus.InitFailed -> {
            "$rawMessage\n\nInisialisasi App Check gagal: ${status.reason}"
        }

        is AppCheckInitStatus.ReleaseRecaptchaInstalled -> {
            val detail = explicitTokenError ?: "Token ditolak oleh backend Firebase App Check"
            val isCooldown = "too many attempts" in detail.lowercase()
            val hint = if (isCooldown) {
                "App Check sedang dalam masa jeda (cooldown) setelah percobaan gagal sebelumnya. Hapus Cache/Data aplikasi atau tunggu 1-2 menit lalu coba 1x lagi untuk melihat detail error aslinya."
            } else {
                "Periksa koneksi Google/Play Services, pastikan reCAPTCHA Enterprise aktif di Firebase Console → App Check ($projectId), dan daftarkan SHA-1/SHA-256 APK Release ini di Firebase Console → Project Settings."
            }
            buildString {
                append(rawMessage)
                append("\n\nDetail reCAPTCHA (${status.siteKeyPrefix}..., project $projectId):\n$detail")
                append("\n\n$hint")
                if (shaInfo != null) {
                    append("\n\nPackage: ${context.packageName}")
                    append("\nSHA-1: ${shaInfo.first}")
                    append("\nSHA-256: ${shaInfo.second}")
                }
            }
        }

        AppCheckInitStatus.NotInitialized,
        AppCheckInitStatus.DebugInstalled -> {
            "$rawMessage\n\nStatus App Check tidak sesuai untuk Release build ($status)."
        }
    }
}

private suspend fun fetchCachedOrSingleAppCheckError(): String? = withTimeoutOrNull(10_000L) {
    suspendCancellableCoroutine { cont ->
        try {
            FirebaseAppCheck.getInstance()
                .getAppCheckToken(false)
                .addOnSuccessListener { token ->
                    if (cont.isActive) {
                        val value = token?.token
                        if (value.isNullOrBlank()) {
                            cont.resume("Token App Check kosong.")
                        } else {
                            cont.resume(null)
                        }
                    }
                }
                .addOnFailureListener { error ->
                    if (cont.isActive) {
                        cont.resume(formatExceptionChain(error))
                    }
                }
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(formatExceptionChain(e))
        }
    }
}

private fun formatExceptionChain(throwable: Throwable): String {
    val parts = mutableListOf<String>()
    var current: Throwable? = throwable
    var depth = 0
    while (current != null && depth < 4) {
        val msg = current.localizedMessage?.trim().orEmpty()
        val label = if (msg.isNotEmpty()) "${current.javaClass.simpleName}: $msg" else current.javaClass.simpleName
        if (label !in parts) {
            parts.add(label)
        }
        current = current.cause
        depth++
    }
    return parts.joinToString(" → ")
}

@Suppress("DEPRECATION")
private fun getAppSigningFingerprints(context: Context): Pair<String, String>? {
    return try {
        val pm = context.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo ?: return null
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
        } else {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            info.signatures
        }
        val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return null
        val sha1 = MessageDigest.getInstance("SHA-1").digest(certBytes)
            .joinToString(":") { "%02X".format(it) }
        val sha256 = MessageDigest.getInstance("SHA-256").digest(certBytes)
            .joinToString(":") { "%02X".format(it) }
        sha1 to sha256
    } catch (_: Exception) {
        null
    }
}
