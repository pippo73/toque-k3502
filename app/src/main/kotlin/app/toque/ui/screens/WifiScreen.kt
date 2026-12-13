package app.toque.ui.screens

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import android.net.wifi.SupplicantState
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.toque.core.i18n.tr
import app.toque.ui.Icon
import app.toque.ui.MainActivity
import app.toque.ui.Screen
import app.toque.ui.Ui

/**
 * Settings › Advanced › Wi-Fi: the current network, the networks around, and joining one with its password,
 * typed on Toque's keyboard. For robots whose only screen is Toque (K3502, stock app disabled).
 *
 * Android 6/7 limits, without root: scanning needs the location permission and location turned on (both
 * granted once over adb); networks saved by Android or another app cannot be changed or forgotten, only
 * selected; Toque can forget the ones it saved itself.
 */
class WifiScreen(a: MainActivity) : Screen(a) {
    override val title = tr("Wi-Fi")
    private val wifi = a.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val main = Handler(Looper.getMainLooper())

    private lateinit var scroll: ScrollView
    private lateinit var current: TextView
    private lateinit var currentDetail: TextView
    private lateinit var notice: TextView
    private lateinit var joinCard: LinearLayout
    private lateinit var joinTitle: TextView
    private lateinit var password: EditText
    private lateinit var joinBtn: View
    private lateinit var forgetBtn: View
    private lateinit var joinMsg: TextView
    private lateinit var list: LinearLayout

    /** The network picked in the list, null when the join panel is closed. */
    private var picked: Net? = null
    /** SSID being joined and when the attempt gives up. */
    private var joining: String? = null
    private var joinDeadline = 0L
    /** Network in use before the attempt, put back if it fails (-1: none). */
    private var previousId = -1
    private var receiver: BroadcastReceiver? = null

    /** One network around, strongest access point of its name. */
    private data class Net(val ssid: String, val level: Int, val security: Security)

    private enum class Security { OPEN, WEP, PSK, EAP }

    override fun build(): View {
        val col = Ui.vertical(c)
        col.setPadding(Ui.u(24), Ui.u(6), Ui.u(24), Ui.u(24))

        val now = Ui.card(c, 24f)
        now.addView(Ui.text(c, tr("Réseau actuel"), 16f, Ui.TEXT2))
        current = Ui.text(c, "", 22f, Ui.TEXT, Ui.MEDIUM)
        now.addView(current, Ui.lp(t = 4))
        currentDetail = Ui.text(c, "", 16f, Ui.TEXT2)
        now.addView(currentDetail, Ui.lp(t = 2))
        col.addView(now, Ui.lp())

        joinCard = Ui.card(c, 24f).apply { visibility = View.GONE }
        joinTitle = Ui.text(c, "", 21f, Ui.TEXT, Ui.MEDIUM)
        joinCard.addView(joinTitle)
        password = EditText(c).apply {
            hint = tr("Mot de passe du Wi-Fi")
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.uf(19f))
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.TEXT3)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            typeface = Ui.REGULAR
            background = Ui.round(Ui.SURFACE2, 16f, Ui.STROKE, 1f)
            setPadding(Ui.u(14), 0, Ui.u(14), 0)
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ -> join(); true }
            setOnFocusChangeListener { _, has -> if (has && a.keyboardHeight > 0) Ui.revealInScroll(scroll, joinTitle, joinBtn) }
        }
        joinCard.addView(password, Ui.lp(Ui.MATCH, Ui.u(54), t = 10))
        val buttons = Ui.horizontal(c)
        joinBtn = Ui.button(c, tr("Se connecter"), Ui.Style.PRIMARY, Icon.Kind.LINK, height = 54) { join() }
        buttons.addView(joinBtn)
        forgetBtn = Ui.button(c, tr("Oublier"), Ui.Style.SECONDARY, Icon.Kind.TRASH, height = 54) { forget() }
        buttons.addView(forgetBtn, Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(10) })
        buttons.addView(Ui.button(c, tr("Annuler"), Ui.Style.SECONDARY, Icon.Kind.CLOSE, height = 54) { closeJoin() },
            Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(10) })
        joinCard.addView(buttons, Ui.lp(t = 10))
        joinMsg = Ui.text(c, "", 16f, Ui.WARN).apply { visibility = View.GONE; setLineSpacing(0f, 1.15f) }
        joinCard.addView(joinMsg, Ui.lp(t = 8))
        col.addView(joinCard, Ui.lp(t = 12))

        val head = Ui.horizontal(c)
        head.addView(Ui.text(c, tr("Réseaux à proximité"), 20f, Ui.TEXT, Ui.MEDIUM), android.widget.LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        head.addView(Ui.button(c, tr("Rechercher"), Ui.Style.SECONDARY, Icon.Kind.SYNC, height = 48, textSize = 17f) { scan() })
        col.addView(head, Ui.lp(t = 16))
        notice = Ui.text(c, "", 16f, Ui.WARN).apply { visibility = View.GONE; setLineSpacing(0f, 1.15f) }
        col.addView(notice, Ui.lp(t = 6))
        list = Ui.vertical(c)
        col.addView(list, Ui.lp(t = 8))

        scroll = Ui.scroll(c, col).apply { isVerticalScrollBarEnabled = true }
        return scroll
    }

    override fun onShow() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                when (i.action) {
                    WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> renderList()
                    else -> renderCurrent()
                }
            }
        }
        receiver = r
        a.registerReceiver(r, IntentFilter().apply {
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
        })
        renderCurrent()
        renderList()
        scan()
    }

    override fun onHide() {
        receiver?.let { try { a.unregisterReceiver(it) } catch (_: Exception) {} }
        receiver = null
        main.removeCallbacksAndMessages(null)
        // Leaving during an attempt: never leave the robot without its previous network.
        if (joining != null && currentSsid() != joining) restorePrevious()
        joining = null
        // The password does not stay in the screen once left.
        if (::password.isInitialized) password.setText("")
    }

    override fun onKeyboard(visible: Boolean) {
        if (visible && password.hasFocus()) Ui.revealInScroll(scroll, joinTitle, joinBtn)
    }

    // ------------------------------------------------------------------ state

    private fun quoted(ssid: String) = "\"" + ssid.replace("\"", "\\\"") + "\""
    private fun unquoted(s: String?): String = s.orEmpty().removeSurrounding("\"")

    private fun currentSsid(): String? {
        val info = wifi.connectionInfo ?: return null
        if (info.networkId == -1 || info.supplicantState != SupplicantState.COMPLETED) return null
        return unquoted(info.ssid).takeIf { it.isNotEmpty() && it != "<unknown ssid>" }
    }

    private fun canScan(): String? {
        if (!wifi.isWifiEnabled) return tr("Le Wi-Fi est éteint.")
        if (a.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return tr("Recherche impossible : Toque n'a pas l'autorisation de localisation (à accorder une fois par ADB).")
        val mode = try { Settings.Secure.getInt(a.contentResolver, Settings.Secure.LOCATION_MODE) } catch (_: Exception) { 0 }
        if (mode == Settings.Secure.LOCATION_MODE_OFF)
            return tr("Recherche impossible : la localisation d'Android est désactivée.")
        return null
    }

    private fun security(r: ScanResult): Security = r.capabilities.let {
        when {
            it.contains("EAP") -> Security.EAP
            it.contains("PSK") -> Security.PSK
            it.contains("WEP") -> Security.WEP
            else -> Security.OPEN
        }
    }

    /** Networks around, one per name, strongest first. */
    private fun networks(): List<Net> {
        val results = try { wifi.scanResults } catch (_: SecurityException) { null } ?: return emptyList()
        return results.filter { it.SSID.isNotBlank() }
            .groupBy { it.SSID }
            .map { (ssid, rs) -> val best = rs.maxByOrNull { it.level }!!; Net(ssid, best.level, security(best)) }
            .sortedByDescending { it.level }
    }

    /** Saved configuration of [ssid], whoever saved it; null if none is visible to Toque. */
    private fun saved(ssid: String): WifiConfiguration? =
        try { wifi.configuredNetworks?.firstOrNull { unquoted(it.SSID) == ssid } } catch (_: SecurityException) { null }

    private fun signal(level: Int): Int = WifiManager.calculateSignalLevel(level, 101)

    // ------------------------------------------------------------------ rendering

    private fun renderCurrent() {
        if (!::current.isInitialized) return
        val ssid = currentSsid()
        if (ssid == null) {
            current.text = if (wifi.isWifiEnabled) tr("Non connecté") else tr("Wi-Fi éteint")
            currentDetail.text = ""
        } else {
            val info = wifi.connectionInfo
            val ip = info.ipAddress.let { if (it == 0) "—" else "${it and 255}.${it shr 8 and 255}.${it shr 16 and 255}.${it shr 24 and 255}" }
            current.text = ssid
            currentDetail.text = tr("Adresse %s · signal %d %%", ip, signal(info.rssi))
        }
        val j = joining ?: return
        if (ssid == j) {
            joining = null
            a.toast(tr("Connecté à %s", j), Ui.OK)
            closeJoin()
            renderList()
        }
    }

    private fun renderList() {
        if (!::list.isInitialized) return
        list.removeAllViews()
        val why = canScan()
        notice.text = why.orEmpty()
        notice.visibility = if (why == null) View.GONE else View.VISIBLE
        val here = currentSsid()
        val nets = networks()
        if (nets.isEmpty() && why == null) {
            list.addView(Ui.text(c, tr("Aucun réseau trouvé pour l'instant."), 17f, Ui.TEXT2))
            return
        }
        for (n in nets) list.addView(row(n, n.ssid == here), Ui.lp(b = 8))
    }

    private fun row(n: Net, connected: Boolean): View {
        val r = Ui.horizontal(c)
        r.minimumHeight = Ui.u(58)
        r.setPadding(Ui.u(18), Ui.u(6), Ui.u(18), Ui.u(6))
        r.background = Ui.round(if (connected) Ui.SURFACE2 else Ui.SURFACE, 16f, Ui.STROKE, 1f)
        val names = Ui.vertical(c)
        names.addView(Ui.text(c, n.ssid, 19f, Ui.TEXT, Ui.MEDIUM))
        val kind = when (n.security) {
            Security.OPEN -> tr("Ouvert")
            Security.EAP -> tr("Entreprise (non pris en charge)")
            else -> tr("Protégé")
        }
        val state = if (connected) tr("Connecté") else if (saved(n.ssid) != null) tr("Enregistré") else ""
        names.addView(Ui.text(c, listOf(kind, state).filter { it.isNotEmpty() }.joinToString(" · "), 15f,
            if (connected) Ui.OK else Ui.TEXT2), Ui.lp(t = 2))
        r.addView(names, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        r.addView(Ui.text(c, "${signal(n.level)} %", 17f, Ui.TEXT2))
        if (n.security != Security.EAP) r.setOnClickListener { openJoin(n) }
        return r
    }

    // ------------------------------------------------------------------ actions

    private fun scan() {
        if (canScan() != null) { renderList(); return }
        @Suppress("DEPRECATION")
        wifi.startScan()
    }

    private fun openJoin(n: Net) {
        picked = n
        joinTitle.text = tr("Se connecter à %s", n.ssid)
        val known = saved(n.ssid)
        password.setText("")
        password.visibility = if (n.security == Security.OPEN) View.GONE else View.VISIBLE
        password.hint = if (known != null) tr("Mot de passe (vide : celui enregistré)") else tr("Mot de passe du Wi-Fi")
        forgetBtn.visibility = if (known != null) View.VISIBLE else View.GONE
        joinMsg.visibility = View.GONE
        joinCard.visibility = View.VISIBLE
        scroll.post { scroll.smoothScrollTo(0, 0) }
        if (password.visibility == View.VISIBLE && known == null) a.showKeyboard(password) { Ui.revealInScroll(scroll, joinTitle, joinBtn) }
    }

    private fun closeJoin() {
        picked = null
        a.hideKeyboard()
        password.setText("")
        joinCard.visibility = View.GONE
    }

    private fun showJoinMsg(s: String) {
        joinMsg.text = s
        joinMsg.visibility = View.VISIBLE
        // The message sits under the buttons: with the keyboard open it would be hidden, so close it and scroll to it.
        a.hideKeyboard()
        scroll.post { Ui.revealInScroll(scroll, joinTitle, joinMsg) }
    }

    private fun join() {
        val n = picked ?: return
        val pw = password.text.toString()
        val known = saved(n.ssid)
        val id: Int = if (pw.isEmpty() && (known != null || n.security == Security.OPEN)) {
            // Saved network (by Android or by Toque), or an open one: select it.
            known?.networkId ?: wifi.addNetwork(config(n, ""))
        } else {
            if (n.security == Security.PSK && pw.length !in 8..63) { showJoinMsg(tr("Le mot de passe doit faire de 8 à 63 caractères.")); return }
            if (pw.isEmpty()) { showJoinMsg(tr("Tapez le mot de passe du Wi-Fi.")); return }
            val conf = config(n, pw)
            if (known != null) {
                conf.networkId = known.networkId
                // Refused for a network saved by Android or another app: Toque cannot change its password.
                val u = wifi.updateNetwork(conf)
                if (u == -1) { showJoinMsg(tr("Ce réseau a été enregistré par Android : Toque ne peut pas changer son mot de passe. Laissez le champ vide pour l'utiliser.")); return }
                u
            } else wifi.addNetwork(conf)
        }
        if (id == -1) { showJoinMsg(tr("Android a refusé ce réseau.")); return }
        a.hideKeyboard()
        previousId = wifi.connectionInfo?.networkId ?: -1
        @Suppress("DEPRECATION")
        wifi.saveConfiguration()
        if (!wifi.enableNetwork(id, true)) { showJoinMsg(tr("Android a refusé ce réseau.")); return }
        wifi.reconnect()
        joining = n.ssid
        joinDeadline = System.currentTimeMillis() + JOIN_TIMEOUT_MS
        showJoinMsg(tr("Connexion à %s…", n.ssid))
        main.postDelayed(::checkJoin, 2_000)
    }

    private fun checkJoin() {
        val j = joining ?: return
        renderCurrent()
        if (joining == null) return
        if (System.currentTimeMillis() < joinDeadline) { main.postDelayed(::checkJoin, 2_000); return }
        joining = null
        restorePrevious()
        showJoinMsg(tr("Pas de connexion à %s : mot de passe erroné ou réseau trop loin. Retour au réseau précédent.", j))
    }

    /**
     * A failed attempt must not leave the robot offline (no other way in on a robot without USB): every saved
     * network is enabled again and the previous one selected.
     */
    private fun restorePrevious() {
        try { wifi.configuredNetworks?.forEach { wifi.enableNetwork(it.networkId, false) } } catch (_: SecurityException) {}
        if (previousId != -1) wifi.enableNetwork(previousId, true)
        wifi.reconnect()
    }

    private fun config(n: Net, pw: String) = WifiConfiguration().apply {
        SSID = quoted(n.ssid)
        when (n.security) {
            Security.PSK -> preSharedKey = quoted(pw)
            Security.WEP -> {
                allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                wepKeys[0] = if (pw.matches(Regex("[0-9A-Fa-f]{10}|[0-9A-Fa-f]{26}"))) pw else quoted(pw)
                wepTxKeyIndex = 0
            }
            else -> allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
        }
    }

    private fun forget() {
        val n = picked ?: return
        val known = saved(n.ssid) ?: return
        if (n.ssid == currentSsid()) { showJoinMsg(tr("C'est le réseau utilisé en ce moment : connectez-vous d'abord à un autre.")); return }
        if (!wifi.removeNetwork(known.networkId)) {
            showJoinMsg(tr("Ce réseau a été enregistré par Android : Toque ne peut pas l'oublier."))
            return
        }
        @Suppress("DEPRECATION")
        wifi.saveConfiguration()
        a.toast(tr("%s oublié", n.ssid))
        closeJoin()
        renderList()
    }

    private companion object {
        const val JOIN_TIMEOUT_MS = 30_000L
    }
}
