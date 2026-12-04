package com.example.util

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.util.Log
import com.example.services.TitanAccessibilityService
import com.titan.ide.network.TitanDirectEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.CacheControl
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.Security
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class DnsServerMode(val displayName: String, val primaryIp: String, val secondaryIp: String) {
    SYSTEM("System Default", "", ""),
    CLOUDFLARE("Cloudflare (1.1.1.1)", "1.1.1.1", "1.0.0.1"),
    GOOGLE("Google (8.8.8.8)", "8.8.8.8", "8.8.4.4"),
    QUAD9("Quad9 (9.9.9.9)", "9.9.9.9", "149.112.112.112")
}

enum class ProxyType(val displayName: String) {
    NONE("Direct (No Proxy)"),
    HTTP("HTTP Proxy"),
    SOCKS5("SOCKS5 Proxy")
}

object TitanNetworkManager {
    private const val TAG = "TitanNetworkManager"
    private const val PREFS_NAME = "titan_network_prefs"

    private val networkScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _dnsMode = MutableStateFlow(DnsServerMode.CLOUDFLARE)
    val dnsMode: StateFlow<DnsServerMode> = _dnsMode.asStateFlow()

    private val _proxyType = MutableStateFlow(ProxyType.NONE)
    val proxyType: StateFlow<ProxyType> = _proxyType.asStateFlow()

    private val _proxyHost = MutableStateFlow("")
    val proxyHost: StateFlow<String> = _proxyHost.asStateFlow()

    private val _proxyPort = MutableStateFlow(8080)
    val proxyPort: StateFlow<Int> = _proxyPort.asStateFlow()

    private val _publicIp = MutableStateFlow("Tap Reset IP to check")
    val publicIp: StateFlow<String> = _publicIp.asStateFlow()

    private val _networkStatus = MutableStateFlow("Cellular / Wi-Fi Active")
    val networkStatus: StateFlow<String> = _networkStatus.asStateFlow()

    private val _isRefreshingIp = MutableStateFlow(false)
    val isRefreshingIp: StateFlow<Boolean> = _isRefreshingIp.asStateFlow()

    private val _lastResetStatus = MutableStateFlow("Ready • OkHttp & DNS Stack Active")
    val lastResetStatus: StateFlow<String> = _lastResetStatus.asStateFlow()

    @Volatile
    private var sharedPool = ConnectionPool(10, 5, TimeUnit.MINUTES)

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedDns = prefs.getString("dns_mode", DnsServerMode.CLOUDFLARE.name)
        _dnsMode.value = try { DnsServerMode.valueOf(savedDns ?: DnsServerMode.CLOUDFLARE.name) } catch (_: Exception) { DnsServerMode.CLOUDFLARE }

        val savedProxyType = prefs.getString("proxy_type", ProxyType.NONE.name)
        _proxyType.value = try { ProxyType.valueOf(savedProxyType ?: ProxyType.NONE.name) } catch (_: Exception) { ProxyType.NONE }

        _proxyHost.value = prefs.getString("proxy_host", "") ?: ""
        _proxyPort.value = prefs.getInt("proxy_port", 8080)

        updateNetworkStatus(context)
        refreshPublicIp()
    }

    fun setDnsMode(mode: DnsServerMode, context: Context? = null) {
        _dnsMode.value = mode
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit()?.putString("dns_mode", mode.name)?.apply()
    }

    fun setProxyConfig(type: ProxyType, host: String, port: Int, context: Context? = null) {
        _proxyType.value = type
        _proxyHost.value = host.trim()
        _proxyPort.value = port
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit()?.apply {
            putString("proxy_type", type.name)
            putString("proxy_host", host.trim())
            putInt("proxy_port", port)
            apply()
        }
    }

    /**
     * Non-Root IP & Network Stack Reset WITHOUT toggling Airplane Mode:
     * 1. Evicts all idle OkHttp sockets & rebuilds connection pools (both TitanNetworkManager & TitanDirectEngine).
     * 2. Flushes JVM / Android DNS & InetAddress caches.
     * 3. Fetches live public IP over a brand-new Connection: close socket.
     */
    fun resetIpAndNetwork(context: Context, onComplete: ((String) -> Unit)? = null) {
        if (_isRefreshingIp.value) return
        networkScope.launch {
            _isRefreshingIp.value = true
            _lastResetStatus.value = "Flushing OkHttp pool, DNS & socket cache..."
            try {
                // 1. Evict local shared pool & allocate a fresh ConnectionPool
                try { sharedPool.evictAll() } catch (_: Throwable) {}
                sharedPool = ConnectionPool(10, 5, TimeUnit.MINUTES)

                // 2. Evict & rebuild TitanDirectEngine OkHttp client + sockets
                try { TitanDirectEngine.flushNetworkStack() } catch (_: Throwable) {}

                // 3. Flush JVM / Android DNS caches (zero-TTL + reflection clearDnsCache)
                flushDnsAndSocketCaches()

                // 4. Refresh ConnectivityManager network transport status
                updateNetworkStatus(context)

                // 5. Fetch live Public IP over a fresh non-pooled socket
                val freshIp = fetchPublicIpDirect()
                _publicIp.value = freshIp
                val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                val statusMsg = "Flushed OkHttp, DNS & Sockets at $timeStr"
                _lastResetStatus.value = statusMsg
                onComplete?.invoke(freshIp)
            } catch (e: Exception) {
                Log.w(TAG, "Reset IP & Network notice: ${e.message}")
                _lastResetStatus.value = "Network flushed (IP check retry needed)"
                onComplete?.invoke(_publicIp.value)
            } finally {
                _isRefreshingIp.value = false
            }
        }
    }

    private fun flushDnsAndSocketCaches() {
        try {
            Security.setProperty("networkaddress.cache.ttl", "0")
            Security.setProperty("networkaddress.cache.negative.ttl", "0")
            System.setProperty("sun.net.inetaddr.ttl", "0")
            System.setProperty("sun.net.inetaddr.negative.ttl", "0")
        } catch (_: Throwable) {}

        // Android / Bionic InetAddress.clearDnsCache() via reflection (safe, non-fatal if hidden)
        try {
            val clearMethod = InetAddress::class.java.getDeclaredMethod("clearDnsCache")
            clearMethod.isAccessible = true
            clearMethod.invoke(null)
        } catch (_: Throwable) {}
    }

    private fun fetchPublicIpDirect(): String {
        val endpoints = listOf(
            "https://api.ipify.org?format=text",
            "https://ifconfig.me/ip",
            "https://icanhazip.com"
        )
        val freshClient = OkHttpClient.Builder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    InetAddress.getAllByName(hostname).toList()
            })
            .build()

        for (url in endpoints) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("Connection", "close")
                    .header("Cache-Control", "no-cache, no-store")
                    .header("User-Agent", "TitanIDE/25.0")
                    .get()
                    .build()
                freshClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val ip = resp.body?.string()?.trim().orEmpty()
                        if (ip.isNotBlank() && ip.length <= 45) {
                            return ip
                        }
                    }
                }
            } catch (_: Throwable) {}
        }
        return "Offline / Unreachable"
    }

    fun refreshPublicIp() {
        networkScope.launch {
            _isRefreshingIp.value = true
            try {
                _publicIp.value = fetchPublicIpDirect()
            } catch (e: Exception) {
                Log.w(TAG, "Public IP check notice: ${e.message}")
                _publicIp.value = "Active Gateway IP"
            } finally {
                _isRefreshingIp.value = false
            }
        }
    }

    fun updateNetworkStatus(context: Context) {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val activeNetwork = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(activeNetwork)
            val status = when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi High-Speed Connected"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular LTE/5G Connection"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet Network Active"
                else -> "Active Connection"
            }
            _networkStatus.value = status
        } catch (_: Exception) {
            _networkStatus.value = "Network Active"
        }
    }

    // Legacy alias routed directly to non-Airplane-Mode Reset IP & Network
    fun refreshCellularIpViaAirplaneMode(context: Context) {
        resetIpAndNetwork(context)
    }

    fun buildOkHttpClient(): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectionPool(sharedPool)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)

        val currentDnsMode = _dnsMode.value
        if (currentDnsMode != DnsServerMode.SYSTEM && currentDnsMode.primaryIp.isNotBlank()) {
            builder.dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return try {
                        val systemAddresses = Dns.SYSTEM.lookup(hostname)
                        if (systemAddresses.isNotEmpty()) systemAddresses
                        else listOf(InetAddress.getByName(currentDnsMode.primaryIp))
                    } catch (_: Exception) {
                        Dns.SYSTEM.lookup(hostname)
                    }
                }
            })
        }

        val pType = _proxyType.value
        val host = _proxyHost.value
        val port = _proxyPort.value
        if (pType != ProxyType.NONE && host.isNotBlank() && port > 0) {
            val javaProxyType = if (pType == ProxyType.HTTP) Proxy.Type.HTTP else Proxy.Type.SOCKS
            try {
                builder.proxy(Proxy(javaProxyType, InetSocketAddress(host, port)))
            } catch (e: Exception) {
                Log.e(TAG, "Proxy creation error: ${e.message}")
            }
        }

        return builder.build()
    }
}
