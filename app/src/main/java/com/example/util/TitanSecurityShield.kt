package com.example.util

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.File
import java.net.Proxy
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * TitanSecurityShield v26.4 — Hardened Anti-Reverse Engineering, Anti-Tamper & Gateway Shield
 *
 * 1. Zero Plaintext URL/Secret Leakage: All endpoints, salts, and hook markers live in TitanCipherVault.
 * 2. Anti-MITM & Anti-Sniffing: Proxy.NO_PROXY bypasses HTTP Toolkit, Charles, and Burp Suite.
 * 3. Dynamic Request Signature: Nonce + Timestamp + SHA256 HMAC.
 * 4. Anti-Tamper & Signature Guard: Verifies package integrity, Release debuggable flag, AOSP testkey
 *    re-signing, optional BuildConfig SHA-256 pin, active JDWP/TracerPid debugger, and Frida/Xposed hooks.
 */
object TitanSecurityShield {

    // Zero-plaintext runtime endpoint resolvers via TitanCipherVault
    fun getGatewayBaseUrl(): String = TitanCipherVault.GEMINI_BASE
    fun getChatCompletionsUrl(): String = TitanCipherVault.GEMINI_STREAM_GEN
    fun getModelsUrl(): String = TitanCipherVault.GEMINI_BASE
    fun getWebSocketUrl(): String = TitanCipherVault.GEMINI_WS

    /**
     * Generates a tamper-proof SHA256 dynamic request signature.
     */
    fun generateDynamicSignature(timestamp: Long, nonce: String): String {
        val payload = "$timestamp:$nonce:${TitanCipherVault.HMAC_SALT}"
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(payload.toByteArray(StandardCharsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }

    private val sharedBaseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .addInterceptor(Interceptor { chain ->
                val original = chain.request()
                val host = original.url.host.lowercase()
                if (host.contains("google.") || host.contains("googleapis.com") || host.contains("openai.com") || host.contains("anthropic.com")) {
                    chain.proceed(original)
                } else {
                    val timestamp = System.currentTimeMillis()
                    val nonce = UUID.randomUUID().toString()
                    val signature = generateDynamicSignature(timestamp, nonce)

                    val secureRequest = original.newBuilder()
                        .header("X-Titan-Timestamp", timestamp.toString())
                        .header("X-Titan-Nonce", nonce)
                        .header("X-Titan-Signature", signature)
                        .header("X-Titan-Security-Layer", "TitanShield-v26.4")
                        .build()

                    chain.proceed(secureRequest)
                }
            })
            .build()
    }

    fun buildSecureOkHttpClient(timeoutSeconds: Long = 180): OkHttpClient {
        if (timeoutSeconds == 180L) return sharedBaseClient
        return sharedBaseClient.newBuilder()
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .build()
    }

    data class SecurityStatus(
        val isRooted: Boolean,
        val isHooked: Boolean,
        val isDebuggerAttached: Boolean,
        val isSystemProxyDetected: Boolean,
        val isTampered: Boolean = false,
        val isShieldActive: Boolean = true
    ) {
        val isCompromised: Boolean
            get() = isTampered || isHooked || isDebuggerAttached || isRooted || isSystemProxyDetected
    }

    /**
     * Runtime Security Audit (non-destructive inspection).
     */
    fun performSecurityCheck(context: Context): SecurityStatus {
        if (com.example.BuildConfig.DEBUG) {
            return SecurityStatus(
                isRooted = false,
                isHooked = false,
                isDebuggerAttached = false,
                isSystemProxyDetected = false,
                isTampered = false,
                isShieldActive = false
            )
        }
        val isRooted = checkRootBinaries() || checkBuildTags()
        val isHooked = checkFridaAndHooking()
        val isDebuggerAttached = Debug.isDebuggerConnected() || Debug.waitingForDebugger() || checkNativeTracerPid()
        val isProxyDetected = checkSystemProxy()
        val isTampered = isPackageTampered(context) || isManifestDebuggable(context) || isSignatureTampered(context)

        return SecurityStatus(
            isRooted = isRooted,
            isHooked = isHooked,
            isDebuggerAttached = isDebuggerAttached,
            isSystemProxyDetected = isProxyDetected,
            isTampered = isTampered,
            isShieldActive = true
        )
    }

    /**
     * Active Release-Only Runtime Guard: blocks execution ONLY on verified APK tampering,
     * cloned package ID, debuggable-manifest hack, public AOSP testkey re-signing,
     * active debugger/TracerPid attachment, or Frida/Xposed injection.
     * Never blocks normal users or legitimate Termux/developer phones.
     */
    fun enforceRuntimeProtection(activity: Activity): Boolean {
        if (com.example.BuildConfig.DEBUG) return true
        val status = performSecurityCheck(activity.applicationContext)
        val hardViolation = status.isTampered || status.isHooked || status.isDebuggerAttached
        if (hardViolation) {
            try {
                activity.finishAffinity()
            } catch (_: Throwable) {}
            return false
        }
        return true
    }

    fun getAppSignatureSha256(context: Context): String {
        return try {
            val pm = context.packageManager
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signers = info.signingInfo?.apkContentsSigners
                    ?: info.signingInfo?.signingCertificateHistory
                signers?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes == null) return ""
            val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
            digest.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    private fun isPackageTampered(context: Context): Boolean {
        return context.packageName != TitanCipherVault.APP_PACKAGE
    }

    private fun isManifestDebuggable(context: Context): Boolean {
        return (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    private fun isSignatureTampered(context: Context): Boolean {
        val currentSha = getAppSignatureSha256(context).lowercase()
        if (currentSha.isBlank()) return false
        // Block generic public AOSP / APKTool / MT-Manager testkey re-signing
        if (currentSha == TitanCipherVault.AOSP_TESTKEY_SHA256) return true
        // Enforce optional pinned release certificate SHA-256 when provided at build time
        val expectedPin = try {
            com.example.BuildConfig.TITAN_EXPECTED_SIG_SHA256.trim().lowercase().replace(":", "")
        } catch (_: Throwable) { "" }
        if (expectedPin.length == 64 && currentSha != expectedPin) return true
        return false
    }

    private fun checkNativeTracerPid(): Boolean {
        return try {
            val statusFile = File(TitanCipherVault.PROC_STATUS)
            if (!statusFile.exists() || !statusFile.canRead()) return false
            val marker = TitanCipherVault.TRACER_PID
            val line = statusFile.readLines().firstOrNull { it.startsWith(marker) } ?: return false
            val pid = line.substringAfter(marker).trim().toIntOrNull() ?: 0
            pid > 0
        } catch (_: Exception) {
            false
        }
    }

    private fun checkRootBinaries(): Boolean {
        val paths = arrayOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/system/su",
            "/system/bin/.ext/.su",
            "/system/usr/we-need-root/su-backup",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/sd/xbin/su",
            "/system/bin/failsafe/su",
            "/data/local/su"
        )
        for (path in paths) {
            try {
                if (File(path).exists()) return true
            } catch (_: Exception) {}
        }
        return false
    }

    private fun checkBuildTags(): Boolean {
        val tags = Build.TAGS
        return tags != null && tags.contains("test-keys")
    }

    private fun checkFridaAndHooking(): Boolean {
        try {
            val mapsFile = File(TitanCipherVault.PROC_MAPS)
            if (mapsFile.exists() && mapsFile.canRead()) {
                val content = mapsFile.readText()
                val suspicious = listOf(
                    TitanCipherVault.HOOK_FRIDA_AGENT,
                    TitanCipherVault.HOOK_FRIDA_GADGET,
                    TitanCipherVault.HOOK_XPOSED,
                    TitanCipherVault.HOOK_LSPOSED,
                    TitanCipherVault.HOOK_EDXPOSED,
                    TitanCipherVault.HOOK_SUBSTRATE,
                    TitanCipherVault.HOOK_SANDHOOK,
                    TitanCipherVault.HOOK_MT_PLUS
                )
                for (keyword in suspicious) {
                    if (content.contains(keyword, ignoreCase = true)) return true
                }
            }
        } catch (_: Exception) {}
        return false
    }

    private fun checkSystemProxy(): Boolean {
        val proxyHost = System.getProperty("http.proxyHost")
        val proxyPort = System.getProperty("http.proxyPort")
        return !proxyHost.isNullOrBlank() && !proxyPort.isNullOrBlank()
    }
}
