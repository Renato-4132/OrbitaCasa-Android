package it.orbitacasa.mobile

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

object Allarmi {
    private const val PREFS = "allarmi"
    private const val CANALE = "allarmi_finanza"
    private const val K_BUDGET = "budget"
    private const val K_ANTICIPO = "budget80"
    private const val K_SALDO = "saldo"
    private const val K_RIC = "ricorrenze"
    private const val K_SYNC = "sync"
    private const val K_INVIATI = "inviati"
    private const val K_NEGATIVI = "negativi"
    private const val K_SYNC_NOTIFICATA = "sync_notificata"
    private const val ID_BUDGET = 7401
    private const val ID_SALDO = 7402
    private const val ID_RIC = 7403
    private const val ID_SYNC = 7404
    private val FMT = DateTimeFormatter.ofPattern("dd/MM")

    @Volatile
    private var inCorso = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun budgetAttivo(ctx: Context): Boolean = prefs(ctx).getBoolean(K_BUDGET, true)
    fun anticipoAttivo(ctx: Context): Boolean = prefs(ctx).getBoolean(K_ANTICIPO, true)
    fun saldoAttivo(ctx: Context): Boolean = prefs(ctx).getBoolean(K_SALDO, true)
    fun ricorrenzeAttive(ctx: Context): Boolean = prefs(ctx).getBoolean(K_RIC, true)
    fun syncAttivo(ctx: Context): Boolean = prefs(ctx).getBoolean(K_SYNC, true)

    fun imposta(ctx: Context, budget: Boolean, anticipo: Boolean, saldo: Boolean, ricorrenze: Boolean, sync: Boolean) {
        prefs(ctx).edit()
            .putBoolean(K_BUDGET, budget)
            .putBoolean(K_ANTICIPO, anticipo)
            .putBoolean(K_SALDO, saldo)
            .putBoolean(K_RIC, ricorrenze)
            .putBoolean(K_SYNC, sync)
            .remove(K_INVIATI)
            .remove(K_NEGATIVI)
            .putBoolean(K_SYNC_NOTIFICATA, false)
            .apply()
        controlla(ctx)
    }

    fun controlla(ctx: Context) {
        if (inCorso) return
        inCorso = true
        try {
            val app = ctx.applicationContext
            Repo.init(app)
            if (Repo.demoAttiva) return
            if (!Avvisi.permessoNotifiche(app)) return
            creaCanale(app)
            val oggi = LocalDate.now()
            val voci = Repo.voci()
            if (saldoAttivo(app)) try { controllaSaldo(app, voci, oggi) } catch (_: Exception) { }
            if (budgetAttivo(app)) try { controllaBudget(app, voci, oggi) } catch (_: Exception) { }
            if (ricorrenzeAttive(app)) try { controllaRicorrenze(app, voci, oggi) } catch (_: Exception) { }
        } catch (_: Exception) {
        } finally {
            inCorso = false
        }
    }

    fun esitoSync(ctx: Context, esito: Sync.Esito) {
        try {
            val app = ctx.applicationContext
            if (!syncAttivo(app)) return
            val p = prefs(app)
            if (esito.ok) {
                p.edit().putBoolean(K_SYNC_NOTIFICATA, false).apply()
                return
            }
            val msg = esito.errore ?: return
            if (msg.startsWith("Sincronizzazione già in corso")) return
            if (p.getBoolean(K_SYNC_NOTIFICATA, false)) return
            p.edit().putBoolean(K_SYNC_NOTIFICATA, true).apply()
            creaCanale(app)
            mostra(app, ID_SYNC, "Sincronizzazione non riuscita", msg, "")
        } catch (_: Exception) {
        }
    }

    private fun creaCanale(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CANALE, "Budget, saldo e scadenze di spesa", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Budget superato, conto in rosso, ricorrenze in arrivo, sincronizzazione non riuscita"
            }
        )
    }

    private fun inviati(ctx: Context): MutableSet<String> =
        (prefs(ctx).getStringSet(K_INVIATI, null) ?: emptySet<String>()).toMutableSet()

    private fun salvaInviati(ctx: Context, s: MutableSet<String>, anno: Int) {
        val tenuti = s.filter {
            val p = it.split("|").getOrNull(1) ?: ""
            p.startsWith(anno.toString()) || p.startsWith((anno + 1).toString())
        }.toSet()
        prefs(ctx).edit().putStringSet(K_INVIATI, tenuti).apply()
    }

    private fun mostra(ctx: Context, id: Int, titolo: String, testo: String, apriPag: String) {
        try {
            if (!Avvisi.permessoNotifiche(ctx)) return
            val intent = Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (apriPag.isNotEmpty()) intent.putExtra("apri", apriPag)
            val apri = PendingIntent.getActivity(ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, CANALE)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle(titolo)
                .setContentText(testo.lines().firstOrNull().orEmpty())
                .setStyle(NotificationCompat.BigTextStyle().bigText(testo))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(apri)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    private fun controllaBudget(ctx: Context, voci: List<Voce>, oggi: LocalDate) {
        val anticipo = anticipoAttivo(ctx)
        val spesoMese = HashMap<String, Double>()
        val spesoAnno = HashMap<String, Double>()
        for (v in voci) {
            if (v.tipo != "Uscita" || v.data.isAfter(oggi) || v.data.year != oggi.year) continue
            val k = v.categoria.trim().lowercase()
            spesoAnno[k] = (spesoAnno[k] ?: 0.0) + v.importo
            if (v.data.monthValue == oggi.monthValue) spesoMese[k] = (spesoMese[k] ?: 0.0) + v.importo
        }
        val fatti = inviati(ctx)
        val righe = ArrayList<String>()
        val periodoM = oggi.year.toString() + "-" + String.format("%02d", oggi.monthValue)
        val periodoA = oggi.year.toString()
        for (c in Repo.categorie()) {
            val k = c.trim().lowercase()
            valuta(righe, fatti, anticipo, "m", periodoM, c, spesoMese[k] ?: 0.0, Repo.budgetMensile(c), "del mese")
            valuta(righe, fatti, anticipo, "a", periodoA, c, spesoAnno[k] ?: 0.0, Repo.budgetAnnuo(c), "dell'anno")
        }
        salvaInviati(ctx, fatti, oggi.year)
        if (righe.isEmpty()) return
        val titolo = if (righe.size == 1) "Budget" else "Budget: " + righe.size + " avvisi"
        mostra(ctx, ID_BUDGET, titolo, righe.joinToString("\n"), "previsione")
    }

    private fun valuta(
        righe: MutableList<String>, fatti: MutableSet<String>, anticipo: Boolean,
        tipo: String, periodo: String, nome: String, speso: Double, budget: Double, etichetta: String,
    ) {
        if (budget <= 0.0) return
        val chiave100 = "b|$periodo|$tipo|$nome|100"
        val chiave80 = "b|$periodo|$tipo|$nome|80"
        if (speso > budget) {
            if (chiave100 in fatti) return
            fatti.add(chiave100)
            fatti.add(chiave80)
            righe.add("🔴 $nome: budget $etichetta superato (" + euro(speso) + " su " + euro(budget) + ")")
        } else if (anticipo && speso >= budget * 0.8) {
            if (chiave80 in fatti) return
            fatti.add(chiave80)
            righe.add("🟠 $nome: all'" + Math.round(speso / budget * 100) + "% del budget $etichetta (" + euro(speso) + " su " + euro(budget) + ")")
        }
    }

    private fun controllaSaldo(ctx: Context, voci: List<Voce>, oggi: LocalDate) {
        val negativi = (prefs(ctx).getStringSet(K_NEGATIVI, null) ?: emptySet<String>()).toMutableSet()
        val nuovi = ArrayList<String>()
        for (c in Repo.conti()) {
            val s = Math.round(Repo.saldoEffettivo(c) * 100.0) / 100.0
            if (s < 0.0) {
                if (negativi.add(c.id)) nuovi.add("🔴 " + c.nome + ": saldo −" + euro(abs(s)))
            } else {
                negativi.remove(c.id)
            }
        }
        val chiaveMese = "mese|" + YearMonth.from(oggi)
        negativi.removeAll { it.startsWith("mese|") && it != chiaveMese }
        var entrate = 0.0
        var uscite = 0.0
        for (v in voci) {
            if (v.data.isAfter(oggi) || v.data.year != oggi.year || v.data.monthValue != oggi.monthValue) continue
            if (v.tipo == "Entrata") entrate += v.importo else if (v.tipo == "Uscita") uscite += v.importo
        }
        val saldoMese = Math.round((entrate - uscite) * 100.0) / 100.0
        if (saldoMese < 0.0) {
            if (negativi.add(chiaveMese)) {
                val mese = oggi.month.getDisplayName(TextStyle.FULL, Locale.ITALY)
                nuovi.add("🔴 Saldo di $mese: −" + euro(abs(saldoMese)) + " (entrate " + euro(entrate) + ", uscite " + euro(uscite) + ")")
            }
        } else {
            negativi.remove(chiaveMese)
        }
        prefs(ctx).edit().putStringSet(K_NEGATIVI, negativi).apply()
        if (nuovi.isEmpty()) return
        val titolo = if (nuovi.size == 1) "Saldo negativo" else "Saldo negativo: " + nuovi.size + " avvisi"
        mostra(ctx, ID_SALDO, titolo, nuovi.joinToString("\n"), "conti")
    }

    private fun nomeRicorrente(v: Voce): String {
        val d = v.descrizione.removePrefix("RIC· ").replace(Regex("\\s*ID:[0-9a-fA-F]{8}\\s*$"), "").trim()
        return d.ifBlank { v.categoria }
    }

    private fun controllaRicorrenze(ctx: Context, voci: List<Voce>, oggi: LocalDate) {
        val soglia = Repo.sogliaGiorniRic
        if (soglia <= 0) return
        val limite = oggi.plusDays(soglia.toLong())
        val fatti = inviati(ctx)
        val imminenti = voci
            .filter { it.ricorrente && (it.tipo == "Uscita" || it.tipo == "Entrata") && it.data.isAfter(oggi) && !it.data.isAfter(limite) }
            .filter { "r|" + it.data + "|" + it.id !in fatti }
            .sortedBy { it.data }
        if (imminenti.isEmpty()) return
        imminenti.forEach { fatti.add("r|" + it.data + "|" + it.id) }
        salvaInviati(ctx, fatti, oggi.year)
        val righe = imminenti.take(5).map { "• " + it.data.format(FMT) + " · " + nomeRicorrente(it) + " " + euro(it.importo) + (if (it.tipo == "Entrata") " (entrata)" else "") }
        val resto = imminenti.size - righe.size
        val testo = righe.joinToString("\n") + (if (resto > 0) "\n… e altre $resto" else "")
        val soloUscite = imminenti.all { it.tipo == "Uscita" }
        val soloEntrate = imminenti.all { it.tipo == "Entrata" }
        val titolo = if (imminenti.size == 1) {
            if (soloEntrate) "Entrata ricorrente in arrivo" else "Spesa ricorrente in arrivo"
        } else {
            imminenti.size.toString() + (if (soloUscite) " spese ricorrenti in arrivo" else if (soloEntrate) " entrate ricorrenti in arrivo" else " ricorrenze in arrivo")
        }
        mostra(ctx, ID_RIC, titolo, testo, "ricorrenze")
    }
}
