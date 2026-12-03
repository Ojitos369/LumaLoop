package com.ojitos369.lumaloop.actualizar

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Autoactualización de la APK personal desde el servicio de botlery (GET /v1/apps/<paquete>/ultima y /apk).
 * Archivo autocontenido (solo Android y org.json): LumaLoop usa una copia con su propio `package`.
 * Si la app vino de Google Play no hace nada (Play no permite actualizarse por fuera).
 */
object Actualizador {
    private const val TAG = "Actualizador"
    private const val ACCION = "actualizar.RESULTADO"
    private const val PREFS = "actualizador"
    private const val KEY_VERSION_FALLIDA = "version_fallida"
    private const val EXTRA_VERSION_CODE = "version_code"
    private const val MAX_ULTIMA_BYTES = 64 * 1024
    private const val MAX_APK_BYTES = 200L * 1024L * 1024L
    private val enCurso = AtomicBoolean(false)

    fun revisar(ctx: Context, base: String) {
        val app = ctx.applicationContext
        if (vinoDePlay(app)) return
        if (!enCurso.compareAndSet(false, true)) return
        File(app.cacheDir, "actualizacion.apk").delete()
        thread(name = "actualizador") {
            try {
                runCatching { revisarYa(app, base.trimEnd('/')) }.onFailure { Log.w(TAG, "sin actualizar: ${it.message}") }
            } finally {
                enCurso.set(false)
            }
        }
    }

    private fun vinoDePlay(ctx: Context): Boolean = runCatching {
        val pm = ctx.packageManager
        val origen = if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(ctx.packageName).installingPackageName
        else @Suppress("DEPRECATION") pm.getInstallerPackageName(ctx.packageName)
        origen == "com.android.vending"
    }.getOrDefault(false)

    private fun versionActual(ctx: Context): Long {
        val i = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) i.longVersionCode else @Suppress("DEPRECATION") i.versionCode.toLong()
    }

    private fun abrir(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 60_000 }

    private fun leerTextoLimitado(c: HttpURLConnection, maxBytes: Int): String? {
        val out = ByteArrayOutputStream()
        c.inputStream.use { ent ->
            val buf = ByteArray(4096)
            var total = 0
            while (true) {
                val n = ent.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun registrarFallo(ctx: Context, version: Long) {
        if (version <= 0L) return
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_VERSION_FALLIDA, version).apply()
    }

    private fun revisarYa(ctx: Context, base: String) {
        val pkg = ctx.packageName
        val c = abrir("$base/v1/apps/$pkg/ultima")
        val j = try {
            if (c.responseCode != 200) return
            val texto = leerTextoLimitado(c, MAX_ULTIMA_BYTES) ?: return
            JSONObject(texto)
        } finally { c.disconnect() }
        val nueva = j.getLong("version_code")
        if (nueva <= versionActual(ctx)) return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_VERSION_FALLIDA, -1L) == nueva) return
        if (j.optLong("bytes", -1L) > MAX_APK_BYTES) { Log.w(TAG, "apk supera tope"); return }
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            pedirPermisoUnaVez(ctx, nueva)
            return
        }
        val apk = File(ctx.cacheDir, "actualizacion.apk")
        val d = abrir("$base/v1/apps/$pkg/apk")
        val md = MessageDigest.getInstance("SHA-256")
        try {
            if (d.responseCode != 200) return
            if (d.contentLengthLong > MAX_APK_BYTES) { Log.w(TAG, "contentLength supera tope"); return }
            d.inputStream.use { ent ->
                apk.outputStream().use { sal ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = ent.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_APK_BYTES) {
                            apk.delete()
                            Log.w(TAG, "descarga supera tope")
                            return
                        }
                        md.update(buf, 0, n)
                        sal.write(buf, 0, n)
                    }
                }
            }
        } finally { d.disconnect() }
        val sha = md.digest().joinToString("") { "%02x".format(it) }
        // Integridad: una descarga cortada o alterada no se instala.
        if (sha != j.optString("sha256")) { apk.delete(); Log.w(TAG, "sha256 distinto"); return }
        val info = ctx.packageManager.getPackageArchiveInfo(apk.path, 0)
        val apkVersion = info?.let {
            if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
        }
        if (info == null || info.packageName != pkg || apkVersion != nueva) {
            apk.delete()
            registrarFallo(ctx, nueva)
            Log.w(TAG, "apk no coincide con paquete o version")
            return
        }
        instalar(ctx, apk, nueva)
    }

    private fun pedirPermisoUnaVez(ctx: Context, version: Long) {
        val prefs = ctx.getSharedPreferences("actualizador", Context.MODE_PRIVATE)
        if (prefs.getLong("permiso_pedido", -1) == version) return
        prefs.edit().putLong("permiso_pedido", version).apply()
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            Toast.makeText(ctx, "Hay una versión nueva: permite instalar apps de esta fuente para actualizar solo.", Toast.LENGTH_LONG).show()
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun instalar(ctx: Context, apk: File, version: Long) {
        val pi = ctx.packageManager.packageInstaller
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            // Android 12+: si esta app ya es quien la instaló, la actualización no pide confirmación.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(p)
        pi.openSession(id).use { s ->
            apk.inputStream().use { ent -> s.openWrite("base.apk", 0, apk.length()).use { sal -> ent.copyTo(sal); s.fsync(sal) } }
            val aviso = Intent(ctx, Receptor::class.java).setAction(ACCION).putExtra(EXTRA_VERSION_CODE, version)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, 0, aviso, flags).intentSender)
        }
    }

    /** Resultado de la sesión: si el sistema pide confirmar, se abre su pantalla. */
    class Receptor : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val estado = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            when (estado) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION") val confirmar = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                    ctx.startActivity(confirmar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                PackageInstaller.STATUS_SUCCESS -> File(ctx.cacheDir, "actualizacion.apk").delete()
                else -> {
                    File(ctx.cacheDir, "actualizacion.apk").delete()
                    // Cancelar la confirmación no marca la versión: se vuelve a ofrecer en el siguiente arranque.
                    if (estado != PackageInstaller.STATUS_FAILURE_ABORTED) registrarFallo(ctx, intent.getLongExtra(EXTRA_VERSION_CODE, -1L))
                    Log.w(TAG, "instalación falló: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                }
            }
        }
    }
}
