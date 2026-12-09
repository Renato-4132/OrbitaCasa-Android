package it.orbitacasa.mobile

import android.app.Activity
import android.content.Context
import android.os.Build
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlin.concurrent.thread

object Registrazione {
    private const val FORM = "https://docs.google.com/forms/d/e/1FAIpQLScXIRKw6xk_P6E4sfI2N_CBRCBvjFBeawvdSnyaFAcyqrdmOQ/formResponse"
    private const val CAMPO = "entry.225924462"
    private const val PUBKEY = "sxJIY8B7DV4LCyInHnQjZC3ZFVv8ufJKwfs03MLo1yE"
    private const val GIORNI_PROVA = 10L
    private const val BONUS_GIORNI_MAX = 3650
    private val EMAIL = Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")

    private fun sp(c: Context) = c.getSharedPreferences("orbita", Context.MODE_PRIVATE)

    private var dlgAttivo: AlertDialog? = null

    private fun versione(c: Context): String =
        c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"

    private fun idApp(c: Context): String {
        val s = sp(c)
        var id = s.getString("reg_id", null)
        if (id == null) {
            id = UUID.randomUUID().toString().replace("-", "").take(16)
            s.edit().putString("reg_id", id).apply()
        }
        return id
    }

    fun idDispositivo(c: Context) = "ID_" + idApp(c)

    private fun giorniProva(c: Context): Long {
        val s = sp(c)
        val oggi = java.time.LocalDate.now().toEpochDay()
        var inizio = s.getLong("reg_inizio", 0L)
        if (inizio == 0L) {
            inizio = oggi
            s.edit().putLong("reg_inizio", inizio).apply()
        }
        return GIORNI_PROVA - (oggi - inizio)
    }

    fun azzera(c: Context) {
        sp(c).edit()
            .remove("reg_key")
            .remove("reg_mail")
            .remove("reg_ver")
            .remove("reg_rich")
            .remove("reg_prova")
            .putLong("reg_inizio", java.time.LocalDate.now().toEpochDay())
            .apply()
    }

    fun mostra(a: Activity) {
        val libera = sp(a).getString("reg_key", "").isNullOrBlank()
        dialogo(a, if (libera) maxOf(giorniProva(a), 0L) else 0L)
    }

    fun email(c: Context): String = sp(c).getString("reg_mail", "") ?: ""

    private fun riga(c: Context, tipo: String, mail: String): String {
        val ver = versione(c)
        val vs = if (tipo.contains(ver)) "" else " v$ver"
        val mov = try { Repo.voci().size } catch (e: Exception) { 0 }
        val r = StringBuilder("ID_${idApp(c)} - $tipo$vs - OS=Android ${Build.VERSION.RELEASE} - MOV=$mov - DEV=${Build.MANUFACTURER} ${Build.MODEL}")
        if (mail.isNotBlank()) r.append(" - MAIL=").append(mail.take(80))
        return r.toString()
    }

    private fun invia(testo: String): Boolean = try {
        val corpo = URLEncoder.encode(CAMPO, "UTF-8") + "=" + URLEncoder.encode(testo, "UTF-8") +
            "&draftResponse=%5B%5D&pageHistory=0"
        val h = URL(FORM).openConnection() as HttpURLConnection
        h.requestMethod = "POST"
        h.connectTimeout = 7000
        h.readTimeout = 7000
        h.doOutput = true
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        h.outputStream.use { it.write(corpo.toByteArray()) }
        val ok = h.responseCode in 200..399
        h.disconnect()
        ok
    } catch (e: Exception) {
        false
    }

    private fun bonus(c: Context): Int = sp(c).getInt("reg_bonus", 0).coerceIn(0, BONUS_GIORNI_MAX)

    private fun conBonus(c: Context, scadenza: String): String {
        val b = bonus(c)
        if (b == 0 || scadenza == "9999-12-31") return scadenza
        return try {
            java.time.LocalDate.parse(scadenza).plusDays(b.toLong()).toString()
        } catch (e: Exception) {
            scadenza
        }
    }

    fun estendi(c: Context, giorni: Int): Boolean {
        val k = sp(c).getString("reg_key", "") ?: ""
        if (k.isBlank() || !licenzaValida(c, k)) return false
        return try {
            val s = String(java.util.Base64.getUrlDecoder().decode(k.split(".")[1])).split("|")[1]
            if (s == "9999-12-31") {
                false
            } else {
                sp(c).edit().putInt("reg_bonus", (bonus(c) + giorni).coerceIn(0, BONUS_GIORNI_MAX)).apply()
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun licenzaValida(c: Context, chiave: String): Boolean = try {
        val parti = chiave.filter { !it.isWhitespace() }.split(".")
        if (parti.size != 3 || parti[0] != "OC2") {
            false
        } else {
            val dec = java.util.Base64.getUrlDecoder()
            val payload = dec.decode(parti[1])
            val firma = dec.decode(parti[2])
            val pub = dec.decode(PUBKEY)
            val campi = String(payload).split("|")
            org.bouncycastle.math.ec.rfc8032.Ed25519.verify(firma, 0, pub, 0, payload, 0, payload.size) &&
                campi.size == 2 &&
                campi[0] == idApp(c) &&
                conBonus(c, campi[1]) >= java.time.LocalDate.now().toString()
        }
    } catch (e: Exception) {
        false
    }

    private fun appunti(c: Context): String {
        val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString() ?: ""
    }

    private fun dataScadenza(c: Context): String = try {
        val k = sp(c).getString("reg_key", "") ?: ""
        val s = conBonus(c, String(java.util.Base64.getUrlDecoder().decode(k.split(".")[1])).split("|")[1])
        "${s.substring(8, 10)}/${s.substring(5, 7)}/${s.substring(0, 4)}"
    } catch (e: Exception) {
        ""
    }

    fun scadenza(c: Context): String {
        val d = dataScadenza(c)
        if (d.isNotEmpty()) return if (d.endsWith("/9999")) "illimitata" else "fino al $d"
        val resto = giorniProva(c)
        return if (sp(c).getString("reg_key", "").isNullOrBlank() && resto > 0) "prova gratuita: restano $resto giorni" else ""
    }

    private fun ping(c: Context) {
        val s = sp(c)
        val ver = versione(c)
        val salvata = s.getString("reg_ver", "") ?: ""
        val tipo = when {
            salvata.isBlank() -> "ANDROID LICENSED_${dataScadenza(c)}"
            salvata != ver -> "ANDROID UPGRADE_${salvata}_to_$ver"
            else -> return
        }
        val testo = riga(c, tipo, s.getString("reg_mail", "") ?: "")
        thread { if (invia(testo)) s.edit().putString("reg_ver", ver).apply() }
    }

    fun nuovaChiave(c: Context): Boolean {
        val k = appunti(c).filter { !it.isWhitespace() }
        if (!licenzaValida(c, k)) return false
        sp(c).edit().putString("reg_key", k).putString("reg_ver", "").apply()
        ping(c)
        return true
    }

    fun daAppunti(c: Context): Boolean {
        val s = sp(c)
        val k = s.getString("reg_key", "") ?: ""
        if (licenzaValida(c, k)) return false
        val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val desc = cm.primaryClipDescription ?: return false
        if (!desc.hasMimeType("text/*")) return false
        val ts = desc.timestamp
        if (ts <= s.getLong("reg_clip", 0L)) return false
        s.edit().putLong("reg_clip", ts).apply()
        if (!appunti(c).filter { !it.isWhitespace() }.startsWith("OC2.")) return false
        if (!nuovaChiave(c)) return false
        dlgAttivo?.dismiss()
        android.widget.Toast.makeText(c, "Licenza attivata (" + scadenza(c) + ")", android.widget.Toast.LENGTH_LONG).show()
        return true
    }

    fun controlla(a: Activity) {
        val s = sp(a)
        val k = s.getString("reg_key", "") ?: ""
        if (licenzaValida(a, k)) return ping(a.applicationContext)
        if (k.isBlank()) {
            val resto = giorniProva(a)
            if (resto > 0) {
                val giorno = java.time.LocalDate.now().toString()
                if (s.getString("reg_prova", "") != giorno) {
                    s.edit().putString("reg_prova", giorno).apply()
                    dialogo(a, resto)
                }
                return
            }
        }
        val oggi = java.time.LocalDate.now().toString()
        if (k.isNotBlank() && s.getString("reg_rich", "") != oggi) {
            val testo = riga(a.applicationContext, "ANDROID RICHIESTA_LICENZA", s.getString("reg_mail", "") ?: "")
            thread { if (invia(testo)) s.edit().putString("reg_rich", oggi).apply() }
        }
        dialogo(a)
    }

    private fun dialogo(a: Activity, prova: Long = 0L) {
        val ctx = a.applicationContext
        val p = (20 * a.resources.displayMetrics.density).toInt()
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(p, p, p, 0)
        }
        val info = TextView(a).apply {
            text = (
                if (prova > 0) "Prova gratuita: restano $prova giorni. Puoi chiudere questa finestra e usare l'app. " +
                    "Per continuare dopo la prova, inserisci la tua email: riceverai la chiave di attivazione. "
                else if (sp(ctx).getString("reg_key", "").isNullOrBlank()) "La prova gratuita è terminata. Per continuare a usare l'app inserisci la tua email: riceverai la chiave di attivazione. "
                else "La licenza è scaduta. Per continuare a usare l'app inserisci la nuova chiave di attivazione che ti arriverà via email. "
                ) +
                "Verranno registrati l'email, un codice anonimo dell'installazione, la versione dell'app, " +
                "la versione di Android, il modello del telefono e il contatore di utilizzo, " +
                "solo per statistiche d'uso e per contattarti."
        }
        val campo = EditText(a).apply {
            hint = "La tua email"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setSingleLine()
            setText(sp(ctx).getString("reg_mail", "") ?: "")
        }
        val codice = EditText(a).apply {
            hint = "Incolla qui la chiave (o copiala e premi Attiva)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine()
        }
        val stato = TextView(a)
        fun msg(t: String, err: Boolean) {
            stato.text = t
            stato.setTextColor(if (err) 0xFFE53935.toInt() else info.currentTextColor)
        }
        col.addView(info)
        col.addView(campo)
        col.addView(codice)
        col.addView(stato)
        val costruttore = AlertDialog.Builder(a)
            .setTitle("Registrazione")
            .setView(col)
            .setPositiveButton("Invia richiesta", null)
            .setNeutralButton("Cambia email", null)
        if (prova > 0) costruttore.setNegativeButton("Dopo", null).setCancelable(true) else costruttore.setCancelable(false)
        val d = costruttore.create()
        dlgAttivo = d
        d.setOnDismissListener { if (dlgAttivo === d) dlgAttivo = null }
        d.setOnShowListener {
            d.window?.decorView?.viewTreeObserver?.addOnWindowFocusChangeListener { f -> if (f) daAppunti(ctx) }
            val ok = d.getButton(AlertDialog.BUTTON_POSITIVE)
            val cambia = d.getButton(AlertDialog.BUTTON_NEUTRAL)
            var fase = if (campo.text.isBlank()) 1 else 2
            fun aggiorna() {
                val f2 = fase == 2
                campo.isEnabled = !f2
                codice.visibility = if (f2) View.VISIBLE else View.GONE
                cambia.visibility = if (f2) View.VISIBLE else View.GONE
                ok.text = if (f2) "Attiva" else "Invia richiesta"
                if (f2) msg("Riceverai la chiave all'email indicata: copiala (o incollala qui) e premi Attiva.", false)
                else msg("", false)
            }
            aggiorna()
            cambia.setOnClickListener {
                sp(ctx).edit().remove("reg_mail").apply()
                campo.setText("")
                codice.setText("")
                fase = 1
                aggiorna()
            }
            ok.setOnClickListener {
                if (fase == 1) {
                    val m = campo.text.toString().trim().lowercase()
                    if (!EMAIL.matches(m)) {
                        msg("L'indirizzo email non sembra valido.", true)
                        return@setOnClickListener
                    }
                    ok.isEnabled = false
                    msg("Un attimo...", false)
                    val testo = riga(ctx, "ANDROID RICHIESTA_LICENZA", m)
                    thread {
                        val r = invia(testo)
                        a.runOnUiThread {
                            ok.isEnabled = true
                            if (r) {
                                sp(ctx).edit().putString("reg_mail", m).apply()
                                fase = 2
                                aggiorna()
                            } else {
                                msg("Richiesta non inviata: controlla la connessione e riprova.", true)
                            }
                        }
                    }
                } else {
                    var k = codice.text.toString().filter { !it.isWhitespace() }
                    if (k.isEmpty()) k = appunti(ctx)
                    if (licenzaValida(ctx, k)) {
                        sp(ctx).edit().putString("reg_key", k).putString("reg_ver", "").apply()
                        d.dismiss()
                        ping(ctx)
                    } else {
                        msg("Chiave non valida o scaduta. Copia la chiave ricevuta via email e premi Attiva.", true)
                    }
                }
            }
        }
        d.show()
    }
}
