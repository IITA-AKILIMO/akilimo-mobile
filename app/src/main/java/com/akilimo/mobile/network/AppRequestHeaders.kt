package com.akilimo.mobile.network

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import com.akilimo.mobile.BuildConfig
import okhttp3.Interceptor
import okhttp3.Response
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

/**
 * Identifies the app on every HTTP request: package name (providers can restrict keys by it), version,
 * platform, language, signing-certificate hash, request id and User-Agent. The request id is set before
 * RetryInterceptor, so all retries share one id.
 */
class AppRequestHeadersInterceptor(context: Context) : Interceptor {

    private val packageName: String = context.packageName
    private val signingCertSha256: String? by lazy { signingCertHash(context) }
    private val userAgent =
        "AKILIMO/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE}; ${Build.MODEL})"

    override fun intercept(chain: Interceptor.Chain): Response {
        val builder = chain.request().newBuilder()
            .header("X-Android-Package", packageName)
            .header("X-App-Version", BuildConfig.VERSION_NAME)
            .header("X-App-Build", BuildConfig.VERSION_CODE.toString())
            .header("X-Platform", "android")
            .header("X-Request-Id", UUID.randomUUID().toString())
            .header("Accept-Language", currentLanguageTag())
            .header("User-Agent", userAgent)
        signingCertSha256?.let { builder.header("X-Android-Cert", it) }
        return chain.proceed(builder.build())
    }

    private fun currentLanguageTag(): String {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        val locale = if (appLocales.isEmpty) Locale.getDefault() else appLocales[0] ?: Locale.getDefault()
        return locale.toLanguageTag()
    }

    @Suppress("DEPRECATION")
    private fun signingCertHash(context: Context): String? = runCatching {
        val pm = context.packageManager
        val signature = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        }
        signature?.let {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
                .joinToString("") { b -> "%02X".format(b) }
        }
    }.getOrNull()
}
