package com.andrerinas.openheadunit.utils

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.andrerinas.openheadunit.App
import com.andrerinas.openheadunit.BuildConfig
import com.andrerinas.openheadunit.connection.CommManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/** Nexus-owned OTA channel. Only an explicitly approved, verified self-update is installed. */
object NexusUpdater {
    private const val ROOT = "https://github.com/bilalgunes4772-max/Nexus-drive/releases"
    private const val MANIFEST = "$ROOT/latest/download/nexus-update.json"
    private const val CERT = "675a110d3ed07fb59a579e7b13b4837238da1535a0bad4de7240de3b17ddbcdf"
    private const val MAX_APK = 150L * 1024L * 1024L
    private var busy = false
    private var lastCheck = 0L
    private data class Release(val code: Int, val version: String, val tag: String, val bytes: Long, val sha: String) {
        val url: String get() = "$ROOT/download/$tag/Nexus-Drive.apk"
    }
    private fun visible(activity: FragmentActivity): Boolean =
        !activity.isFinishing && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && activity.hasWindowFocus()
    private fun idle(activity: FragmentActivity): Boolean =
        App.provide(activity).commManager.connectionState.value is CommManager.ConnectionState.Disconnected
    private fun text(activity: FragmentActivity, tr: String, en: String) =
        if(activity.resources.configuration.locale.language == "tr") tr else en
    private fun toast(activity: FragmentActivity, tr: String, en: String) =
        Toast.makeText(activity,text(activity,tr,en),Toast.LENGTH_LONG).show()
    fun check(activity: FragmentActivity, manual: Boolean) {
        if(busy || !visible(activity)) return
        if(!idle(activity)) {
            if(manual) toast(activity,"Önce Android Auto bağlantısını sonlandır.","End Android Auto first.")
            return
        }
        val now = SystemClock.elapsedRealtime()
        if(!manual && lastCheck != 0L && now - lastCheck < 6 * 60 * 60 * 1000L) return
        busy = true
        activity.lifecycleScope.launch {
            try {
                val release = withContext(Dispatchers.IO) { readRelease() }
                if(!visible(activity) || !idle(activity)) return@launch
                lastCheck = SystemClock.elapsedRealtime()
                if(release.code <= BuildConfig.VERSION_CODE) {
                    if(manual) toast(activity,"Nexus Drive güncel.","Nexus Drive is up to date.")
                } else {
                    MaterialAlertDialogBuilder(activity)
                        .setTitle(text(activity,"Nexus Drive güncellemesi","Nexus Drive update"))
                        .setMessage(text(activity,"Yeni sürüm: "+release.version+"\nBoyut: "+(release.bytes/1024/1024)+" MB\nAracı park ettikten sonra yükle.","New version: "+release.version+"\nSize: "+(release.bytes/1024/1024)+" MB\nInstall while parked."))
                        .setNegativeButton(text(activity,"Daha sonra","Later"),null)
                        .setPositiveButton(text(activity,"İndir ve yükle","Download and install")) { _,_ -> download(activity,release) }
                        .show()
                }
            } catch(e: CancellationException) { throw e }
              catch(e: Exception) {
                if(manual && visible(activity)) toast(activity,"Güncelleme kontrol edilemedi. İnternet bağlantısını kontrol et.","Update check failed. Check internet.")
              } finally { busy = false }
        }
    }
    private fun download(activity: FragmentActivity, release: Release) {
        if(busy || !idle(activity)) return
        if(Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            try {
                activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:"+activity.packageName)))
                toast(activity,"Nexus Drive için kurulum iznini aç, ardından güncellemeyi yeniden seç.","Allow installation for Nexus Drive, then select the update again.")
            } catch(e: Exception) { toast(activity,"Kurulum izni açılamadı.","Installation permission unavailable.") }
            return
        }
        busy = true
        toast(activity,"Güncelleme indiriliyor…","Downloading update…")
        activity.lifecycleScope.launch {
            try {
                val apk = withContext(Dispatchers.IO) { obtain(activity, release) }
                if(!visible(activity) || !idle(activity)) {
                    lastCheck = 0L
                    return@launch
                }
                val uri = FileProvider.getUriForFile(activity,activity.packageName+".fileprovider",apk)
                activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri,"application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            } catch(e: CancellationException) { throw e }
              catch(e: Exception) {
                if(visible(activity)) toast(activity,"Güncelleme kurulamadı. Dosya veya imza doğrulamasını kontrol et.","Update failed. Download or signature verification failed.")
              } finally { busy=false }
        }
    }
    private fun allowed(url: URL): Boolean =
        url.protocol == "https" && url.userInfo == null && url.port in listOf(-1,443) &&
        url.host.lowercase(Locale.ROOT) in setOf("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com","github-releases.githubusercontent.com")
    private fun connect(address: String): HttpURLConnection {
        var url = URL(address)
        repeat(5) {
            require(allowed(url))
            val c = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects=false; connectTimeout=15000; readTimeout=30000
                setRequestProperty("User-Agent","NexusDrive-Updater")
                setRequestProperty("Accept-Encoding","identity")
            }
            try {
                val status=c.responseCode
                if(status==200) return c
                if(status in listOf(301,302,303,307,308)) {
                    url=URL(url,c.getHeaderField("Location") ?: error("Missing redirect"))
                } else error("HTTP $status")
            } catch(e: Exception) { c.disconnect(); throw e }
            c.disconnect()
        }
        error("Too many redirects")
    }
    private fun readRelease(): Release {
        val c=connect(MANIFEST)
        try {
            val raw=c.inputStream.use { input ->
                val out=java.io.ByteArrayOutputStream()
                val buf=ByteArray(4096)
                while(true) { val n=input.read(buf); if(n<0) break; require(out.size()+n<=16384); out.write(buf,0,n) }
                out.toString("UTF-8")
            }
            val j=JSONObject(raw)
            require(j.getInt("schema")==1 && j.getString("package")=="com.nexusdrive.receiver" && j.getString("certificate_sha256")==CERT)
            val r=Release(j.getInt("version_code"),j.getString("version_name"),j.getString("tag"),j.getLong("size"),j.getString("sha256"))
            require(r.code>0 && r.version.matches(Regex("5\\.0\\.[0-9]+")) && r.tag=="v"+r.version && r.bytes in 1..MAX_APK && r.sha.matches(Regex("[0-9a-f]{64}")))
            return r
        } finally { c.disconnect() }
    }
    private fun hex(bytes: ByteArray)=bytes.joinToString("") { "%02x".format(Locale.ROOT,it.toInt() and 255) }
    @Suppress("DEPRECATION")
    private fun verify(activity: FragmentActivity, f: File, r: Release) {
        require(f.length()==r.bytes)
        val md=MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input -> val b=ByteArray(65536); while(true) {val n=input.read(b); if(n<0)break;md.update(b,0,n)} }
        require(hex(md.digest())==r.sha)
        val pm=activity.packageManager
        val incoming=pm.getPackageArchiveInfo(f.absolutePath,PackageManager.GET_SIGNATURES) ?: error("Bad APK")
        val installed=pm.getPackageInfo(activity.packageName,PackageManager.GET_SIGNATURES)
        require(incoming.packageName==activity.packageName && incoming.versionCode==r.code && incoming.versionCode>installed.versionCode)
        fun certs(p: android.content.pm.PackageInfo)=p.signatures.orEmpty().map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
        require(certs(incoming)==setOf(CERT) && certs(installed)==setOf(CERT))
    }
    private fun obtain(activity: FragmentActivity,r: Release): File {
        val dir=File(activity.cacheDir,"nexus-updates").apply { mkdirs() }
        val dest=File(dir,"Nexus-Drive-"+r.code+".apk")
        if(dest.exists()) {
            try { verify(activity,dest,r); return dest } catch(e: Exception) { dest.delete() }
        }
        dir.listFiles()?.forEach { it.delete() }
        val tmp=File(dir,"download.part.apk")
        val c=connect(r.url)
        try {
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf=ByteArray(65536); var total=0L
                    while(true) { val n=input.read(buf); if(n<0)break; total+=n;require(total<=r.bytes);out.write(buf,0,n) }
                }
            }
            verify(activity,tmp,r)
            require(tmp.renameTo(dest))
            return dest
        } finally { c.disconnect(); tmp.delete() }
    }
}
