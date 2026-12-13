package dev.vuppienne

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.util.Log
import java.net.NetworkInterface
import libtailscale.Libtailscale
import org.json.JSONArray
import org.json.JSONObject

/** The Android side the Go engine calls into (adapted from Tailscale's Android app, BSD-3-Clause). */
class App : Application(), libtailscale.AppContext {
    lateinit var engine: libtailscale.Application

    override fun onCreate() {
        super.onCreate()
        instance = this
        engine = Libtailscale.start(filesDir.absolutePath, filesDir.absolutePath, false, this)
        NetworkChangeCallback.monitor(getSystemService(ConnectivityManager::class.java))
        Vpn.init(this)
    }

    // shortcut: Tailscale's state (node key included) lives in app-private prefs, not the Keystore;
    // allowBackup is off. Move to EncryptedSharedPreferences/Keystore if the threat model needs it.
    private val store by lazy { getSharedPreferences("tailscale_state", Context.MODE_PRIVATE) }

    override fun encryptToPref(key: String, value: String) { store.edit().putString(key, value).commit() }
    override fun decryptFromPref(key: String): String? = store.getString(key, null)
    override fun getStateStoreKeysJSON(): String =
        JSONArray(store.all.keys.filter { it.startsWith("statestore-") }.map { it.removePrefix("statestore-") }).toString()

    override fun log(tag: String, line: String) { Log.d(tag, line) }
    override fun getOSVersion(): String = Build.VERSION.RELEASE
    override fun getSDKInt(): Long = Build.VERSION.SDK_INT.toLong()
    override fun getInstallSource(): String = "vuppienne"
    override fun shouldUseGoogleDNSFallback() = true
    override fun isChromeOS() = packageManager.hasSystemFeature("android.hardware.type.pc")
    override fun isClientLoggingEnabled() = false // no diagnostic logs uploaded to Tailscale

    override fun getDeviceName(): String =
        android.provider.Settings.Global.getString(contentResolver, android.provider.Settings.Global.DEVICE_NAME)
            ?: "${Build.MANUFACTURER} ${Build.MODEL}"

    override fun getInterfacesAsJson(): String {
        val out = JSONArray()
        for (nif in NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()) {
            runCatching {
                val addrs = JSONArray()
                for (ia in nif.interfaceAddresses) {
                    val host = ia.address?.hostAddress ?: continue
                    addrs.put(JSONObject().put("ip", host).put("prefixLen", ia.networkPrefixLength.toInt()))
                }
                out.put(
                    JSONObject()
                        .put("name", nif.name).put("index", nif.index).put("mtu", nif.mtu)
                        .put("up", nif.isUp).put("broadcast", nif.supportsMulticast())
                        .put("loopback", nif.isLoopback).put("pointToPoint", nif.isPointToPoint)
                        .put("multicast", nif.supportsMulticast()).put("addrs", addrs)
                )
            }
        }
        return out.toString()
    }

    // no MDM policies: Go reads this exact message as "not configured"
    override fun getSyspolicyStringValue(key: String): String = throw Exception("no such key")
    override fun getSyspolicyBooleanValue(key: String): Boolean = throw Exception("no such key")
    override fun getSyspolicyStringArrayJSONValue(key: String): String = throw Exception("no such key")

    override fun hardwareAttestationKeySupported() = false
    override fun hardwareAttestationKeyCreate(): String = throw UnsupportedOperationException()
    override fun hardwareAttestationKeyLoad(id: String) = throw UnsupportedOperationException()
    override fun hardwareAttestationKeyPublic(id: String): ByteArray = throw UnsupportedOperationException()
    override fun hardwareAttestationKeyRelease(id: String) = throw UnsupportedOperationException()
    override fun hardwareAttestationKeySign(id: String, data: ByteArray): ByteArray = throw UnsupportedOperationException()

    override fun bindSocketToNetwork(fd: Int): Boolean {
        val net = NetworkChangeCallback.defaultNetwork ?: return false
        return runCatching {
            android.os.ParcelFileDescriptor.fromFd(fd).use { net.bindSocket(it.fileDescriptor) }
        }.isSuccess
    }

    override fun getUserCACertsPEM(): ByteArray = ByteArray(0)

    companion object {
        lateinit var instance: App
    }
}
