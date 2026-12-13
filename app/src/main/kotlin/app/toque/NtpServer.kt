package app.toque

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Android's network time server (`ntp_server`, a global setting) and the switch that makes it ask again.
 * Writing global settings needs WRITE_SECURE_SETTINGS, granted once over adb
 * (`pm grant app.toque android.permission.WRITE_SECURE_SETTINGS`): no root, so it works on the K3502.
 */
object NtpServer {
    const val KEY = "ntp_server"
    const val GRANT = "pm grant app.toque android.permission.WRITE_SECURE_SETTINGS"
    private val HOST = Regex("^[A-Za-z0-9]([A-Za-z0-9-]{0,62}[A-Za-z0-9])?(\\.[A-Za-z0-9]([A-Za-z0-9-]{0,62}[A-Za-z0-9])?)*$")

    /** The server set on the robot, or null when Android uses its built-in one. */
    fun get(c: Context): String? = Settings.Global.getString(c.contentResolver, KEY)?.trim()?.takeIf { it.isNotEmpty() }

    fun canWrite(c: Context): Boolean =
        c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** A host name or IPv4 address, nothing else (the value goes straight into a system setting). */
    fun valid(host: String): Boolean = host.length in 1..253 && HOST.matches(host)

    /** Sets [host] (empty: back to Android's own) and asks for the time again; false without the permission. */
    fun set(c: Context, host: String): Boolean = try {
        val cr = c.contentResolver
        if (host.isEmpty()) Settings.Global.putString(cr, KEY, null) else Settings.Global.putString(cr, KEY, host)
        resync(c)
    } catch (_: SecurityException) { false }

    /** Turning network time off and on makes Android query the server right away. */
    fun resync(c: Context): Boolean = try {
        val cr = c.contentResolver
        Settings.Global.putInt(cr, Settings.Global.AUTO_TIME, 0)
        Settings.Global.putInt(cr, Settings.Global.AUTO_TIME, 1)
    } catch (_: SecurityException) { false }
}
