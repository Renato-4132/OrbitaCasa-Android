package it.orbitacasa.mobile

import android.content.Context
import android.provider.Settings
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object Licenza {
    private const val PUBKEY = "sxJIY8B7DV4LCyInHnQjZC3ZFVv8ufJKwfs03MLo1yE"
    private const val SYNC_H = "a9d038b985412b44659f74b5c1bcf1c730b9e3f53f4b6b64eccf8e485a3103b1"
    private const val BAN_URL = "https://raw.githubusercontent.com/Renato-4132/OrbitaCasa/main/resources/bn.csv"
    private const val MASTER = "__MASTER__"
    private const val SENZA_SCADENZA = "9999-12-31"
    const val GIORNI_PROVA = 30
    private val FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy")

    enum class Tipo { PROVA, REGISTRATA, MASTER, SCADUTA, BLOCCATA }

    class Stato(val tipo: Tipo, val giorni: Int = 0, val scadenza: String = "")

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("licenza", Context.MODE_PRIVATE)

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private fun sha256(s: String) = hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray()))

    fun idDispositivo(ctx: Context): String {
        val raw = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "0"
        return hex(MessageDigest.getInstance("MD5").digest(raw.toByteArray())).take(12)
    }

    private fun tokenMaster(id: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(SYNC_H.toByteArray(), "HmacSHA256"))
        return hex(mac.doFinal(("master|" + id).toByteArray()))
    }

    private fun oggi(p: android.content.SharedPreferences): LocalDate {
        val now = LocalDate.now()
        val ult = p.getString("ultima", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val o = if (ult != null && ult.isAfter(now)) ult else now
        if (ult == null || o.isAfter(ult)) p.edit().putString("ultima", o.toString()).apply()
        return o
    }

    private fun verificaChiave(key: String, id: String): String? {
        try {
            val parti = key.trim().split(".")
            if (parti.size != 3 || parti[0] != "OC2") return null
            val dec = Base64.getUrlDecoder()
            val payload = dec.decode(parti[1])
            val firma = dec.decode(parti[2])
            val v = Ed25519Signer()
            v.init(false, Ed25519PublicKeyParameters(dec.decode(PUBKEY), 0))
            v.update(payload, 0, payload.size)
            if (!v.verifySignature(firma)) return null
            val campi = String(payload).split("|")
            if (campi.size != 2 || campi[0].lowercase() != id) return null
            LocalDate.parse(campi[1])
            return campi[1]
        } catch (_: Exception) {
            return null
        }
    }

    private fun bannato(p: android.content.SharedPreferences, id: String): Boolean {
        val righe = (p.getString("bn", "") ?: "").split("\n")
        return righe.contains(id) || righe.contains(sha256(id))
    }

    fun aggiornaBan(ctx: Context) {
        val p = prefs(ctx)
        val ora = System.currentTimeMillis()
        if (ora - p.getLong("bn_ts", 0L) < 12L * 3600 * 1000) return
        Thread {
            try {
                val c = URL(BAN_URL).openConnection() as HttpURLConnection
                c.connectTimeout = 5000
                c.readTimeout = 5000
                val righe = c.inputStream.bufferedReader().readLines()
                    .map { it.trim().trimStart('\uFEFF') }
                    .filter { it.isNotEmpty() && !it.equals("uid", true) }
                p.edit().putString("bn", righe.joinToString("\n")).putLong("bn_ts", ora).apply()
            } catch (_: Exception) {
            }
        }.start()
    }

    fun stato(ctx: Context): Stato {
        val p = prefs(ctx)
        val id = idDispositivo(ctx)
        val oggi = oggi(p)
        if (bannato(p, id)) return Stato(Tipo.BLOCCATA)
        val key = p.getString("key", "") ?: ""
        if (key == MASTER) {
            if (p.getString("tok", "") == tokenMaster(id)) return Stato(Tipo.MASTER)
        } else if (key.isNotEmpty()) {
            val sc = verificaChiave(key, id)
            if (sc != null) {
                if (sc == SENZA_SCADENZA) return Stato(Tipo.REGISTRATA, -1, sc)
                val g = ChronoUnit.DAYS.between(oggi, LocalDate.parse(sc)).toInt()
                return if (g >= 0) Stato(Tipo.REGISTRATA, g, sc) else Stato(Tipo.SCADUTA, g, sc)
            }
        }
        val primo = p.getString("primo", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: oggi.also { p.edit().putString("primo", it.toString()).apply() }
        val resta = GIORNI_PROVA - ChronoUnit.DAYS.between(primo, oggi).toInt()
        return if (resta > 0) Stato(Tipo.PROVA, resta) else Stato(Tipo.SCADUTA, 0)
    }

    fun operativa(ctx: Context): Boolean {
        val t = stato(ctx).tipo
        return t == Tipo.PROVA || t == Tipo.REGISTRATA || t == Tipo.MASTER
    }

    fun attiva(ctx: Context, input: String): String? {
        val t = input.trim()
        if (t.isEmpty()) return "Inserisci la key"
        val p = prefs(ctx)
        val id = idDispositivo(ctx)
        if (sha256(t) == SYNC_H) {
            p.edit().putString("key", MASTER).putString("tok", tokenMaster(id)).apply()
            return null
        }
        val sc = verificaChiave(t, id) ?: return "Key non valida per questo telefono"
        if (sc != SENZA_SCADENZA && LocalDate.parse(sc).isBefore(oggi(p))) return "Key scaduta"
        p.edit().putString("key", t).apply()
        return null
    }

    fun breve(s: Stato): String = when (s.tipo) {
        Tipo.PROVA -> "prova " + s.giorni + " gg"
        Tipo.REGISTRATA -> if (s.giorni in 0..7) "scade tra " + s.giorni + " gg" else "ok"
        Tipo.MASTER -> "illimitata"
        Tipo.SCADUTA -> "scaduta"
        Tipo.BLOCCATA -> "bloccata"
    }

    fun descrizione(s: Stato): String = when (s.tipo) {
        Tipo.PROVA -> "Prova gratuita: " + s.giorni + " giorni rimasti"
        Tipo.REGISTRATA -> {
            val d = if (s.giorni >= 0) LocalDate.parse(s.scadenza).format(FMT) else ""
            when {
                s.giorni < 0 -> "Licenza attiva — illimitata"
                s.giorni == 0 -> "Licenza attiva — scade oggi ($d)"
                s.giorni <= 7 -> "Licenza attiva — scadenza tra " + s.giorni + " giorni ($d)"
                else -> "Licenza attiva — scade il $d"
            }
        }
        Tipo.MASTER -> "Licenza attiva — illimitata"
        Tipo.SCADUTA -> "Prova o licenza scaduta: inserimento e sync bloccati, dati visibili ed esportabili"
        Tipo.BLOCCATA -> "Licenza bloccata. Contatta l'assistenza."
    }

    fun livello(s: Stato): Int = when {
        s.tipo == Tipo.SCADUTA || s.tipo == Tipo.BLOCCATA -> 2
        s.tipo == Tipo.REGISTRATA && s.giorni in 0..3 -> 2
        s.tipo == Tipo.REGISTRATA && s.giorni in 4..7 -> 1
        s.tipo == Tipo.PROVA && s.giorni <= 7 -> 1
        else -> 0
    }
}
