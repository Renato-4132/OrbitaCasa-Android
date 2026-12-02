package it.orbitacasa.mobile

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Widget 4x2 di sola lettura: saldo del mese, spese da confermare, target di spesa,
 * previsione di fine mese e prossimo promemoria. Non esegue nessuna operazione:
 * un tocco apre al massimo l'app, che chiede lo sblocco come sempre.
 */
class OrbitaWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Wid.aggiornaOra(context)
    }
}

object Wid {
    private const val NASCOSTO = "•••••"

    private var appCtx: Context? = null
    private val handler = Handler(Looper.getMainLooper())
    private val rimanda = Runnable { appCtx?.let { aggiornaOra(it) } }

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
    }

    private fun ids(ctx: Context): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, OrbitaWidget::class.java))

    /**
     * Chiede un aggiornamento. Se non c'è nessun widget sulla Home non fa nulla;
     * più richieste ravvicinate (per esempio durante una sync) diventano una sola.
     */
    fun aggiorna() {
        val c = appCtx ?: return
        if (ids(c).isEmpty()) return
        handler.removeCallbacks(rimanda)
        handler.postDelayed(rimanda, 1000L)
    }

    fun aggiornaOra(ctx: Context) {
        val ids = ids(ctx)
        if (ids.isEmpty()) return
        val rv = runCatching { costruisci(ctx) }.getOrNull() ?: return
        AppWidgetManager.getInstance(ctx).updateAppWidget(ids, rv)
    }

    private fun costruisci(ctx: Context): RemoteViews {
        Repo.init(ctx)
        val oggi = LocalDate.now()
        val ym = YearMonth.from(oggi)
        val voci = Repo.voci()
        val delMese = voci.filter { YearMonth.from(it.data) == ym }
        val entrate = delMese.filter { it.tipo == "Entrata" }.sumOf { it.importo }
        val uscite = delMese.filter { it.tipo == "Uscita" }.sumOf { it.importo }
        val saldo = entrate - uscite

        // Gli importi si vedono solo se l'utente li ha attivati per il widget
        // e non ha acceso il "Blur saldi" dell'app.
        val mostra = Repo.widgetImporti && !Repo.privacy

        val rv = RemoteViews(ctx.packageName, R.layout.widget_orbita)

        rv.setTextViewText(R.id.wMese, "Saldo di " + ym.month.getDisplayName(TextStyle.FULL, Locale.ITALY))
        if (mostra) {
            rv.setTextViewText(R.id.wSaldo, (if (saldo >= 0) "+" else "−") + euro(abs(saldo)))
            rv.setTextColor(R.id.wSaldo, ContextCompat.getColor(ctx, if (saldo >= 0) R.color.oc_green else R.color.oc_red))
            rv.setTextViewText(R.id.wEntrate, euro(entrate))
            rv.setTextViewText(R.id.wUscite, euro(uscite))
        } else {
            rv.setTextViewText(R.id.wSaldo, NASCOSTO)
            rv.setTextViewText(R.id.wEntrate, NASCOSTO)
            rv.setTextViewText(R.id.wUscite, NASCOSTO)
        }

        // Target di spesa: la percentuale non rivela cifre, quindi resta sempre visibile.
        val target = Repo.targetMese
        if (target > 0.0) {
            val pct = (uscite / target * 100.0).roundToInt()
            rv.setTextViewText(R.id.wTargetLbl, "Target di spesa")
            rv.setTextViewText(R.id.wTargetPct, "$pct%")
            if (pct > 100) rv.setTextColor(R.id.wTargetPct, ContextCompat.getColor(ctx, R.color.oc_red))
            rv.setProgressBar(R.id.wTargetBar, 100, pct.coerceIn(0, 100), false)
        } else {
            rv.setTextViewText(R.id.wTargetLbl, "Target non impostato")
            rv.setTextViewText(R.id.wTargetPct, "")
            rv.setProgressBar(R.id.wTargetBar, 100, 0, false)
        }

        rv.setViewVisibility(R.id.wTgt, if (target > 0.0) View.VISIBLE else View.GONE)

        // Previsione dell'anno, come nella Home
        val pr = Fondo.analizza(voci, 0.0, emptyList())
        if (pr.attendibile && (pr.eProj > 0 || pr.uProj > 0)) {
            val pctPr = if (pr.uProj > 0) (pr.eProj / pr.uProj).coerceIn(0.0, 1.0) else 1.0
            rv.setViewVisibility(R.id.wPrev, View.VISIBLE)
            rv.setTextViewText(R.id.wPrevLbl, "Previsione " + oggi.year)
            if (mostra) {
                rv.setTextViewText(R.id.wPrevVal, (if (pr.rProj >= 0) "+" else "−") + euro(abs(pr.rProj)))
                rv.setTextColor(R.id.wPrevVal, ContextCompat.getColor(ctx, if (pr.rProj >= 0) R.color.oc_green else R.color.oc_red))
            } else {
                rv.setTextViewText(R.id.wPrevVal, NASCOSTO)
                rv.setTextColor(R.id.wPrevVal, ContextCompat.getColor(ctx, R.color.oc_text_mid))
            }
            val liv = when {
                pctPr >= 1.0 -> R.id.wPrevBarG
                pctPr >= 0.5 -> R.id.wPrevBarO
                else -> R.id.wPrevBarR
            }
            for (b in intArrayOf(R.id.wPrevBarG, R.id.wPrevBarO, R.id.wPrevBarR)) {
                rv.setViewVisibility(b, if (b == liv) View.VISIBLE else View.GONE)
            }
            rv.setProgressBar(liv, 100, (pctPr * 100).roundToInt(), false)
        } else {
            rv.setViewVisibility(R.id.wPrev, View.GONE)
        }

        // Da confermare
        val n = Notif.nAttesa()
        rv.setTextViewText(
            R.id.wConfVal,
            when (n) {
                0 -> "Nessuna spesa"
                1 -> "1 spesa"
                else -> "$n spese"
            }
        )

        // Fine mese
        val es = Previsione.calcola(voci, oggi) { Repo.budgetMensile(it) }
        val conBudget = es.totBudget > 0.0
        val sotto = es.previstoConBudget <= es.totBudget
        val testoFine = when {
            !conBudget -> "Nessun budget"
            sotto -> "Sotto budget"
            else -> "Sopra budget"
        }
        val prevista = if (conBudget) es.previstoConBudget else es.totPrevisione
        // L'importo previsto va nell'etichetta, così il testo sotto non viene tagliato
        rv.setTextViewText(R.id.wFineLbl, if (mostra && prevista > 0.0) "Fine mese · " + eur0(prevista) else "Fine mese")
        rv.setTextViewText(R.id.wFineVal, testoFine)
        if (conBudget) {
            rv.setTextColor(R.id.wFineVal, ContextCompat.getColor(ctx, if (sotto) R.color.oc_green else R.color.oc_red))
        }

        // Prossimo promemoria
        rv.setTextViewText(R.id.wPromVal, prossimoPromemoria(oggi) ?: "Nessun promemoria")

        // Tocchi: aprono solo l'app (nessuna operazione dal widget).
        rv.setOnClickPendingIntent(R.id.wRoot, apri(ctx, 0, null))
        rv.setOnClickPendingIntent(R.id.wSx, apri(ctx, 0, null))
        rv.setOnClickPendingIntent(R.id.wFine, apri(ctx, 0, null))
        rv.setOnClickPendingIntent(R.id.wConf, apri(ctx, 1, "notifiche"))
        rv.setOnClickPendingIntent(R.id.wProm, apri(ctx, 2, "promemoria"))
        return rv
    }

    private fun prossimoPromemoria(oggi: LocalDate): String? {
        val adesso = LocalTime.now()
        val occ = Prom.occorrenze(Prom.tutte(), oggi, oggi.plusDays(30))
        for (o in occ) {
            if (Prom.fatta(o.voce, o.data)) continue
            val ora = o.voce.optString("ora", "").trim()
            if (o.data == oggi && ora.isNotEmpty()) {
                val t = runCatching { LocalTime.parse(ora) }.getOrNull()
                if (t != null && t.isBefore(adesso)) continue
            }
            val titolo = o.voce.optString("titolo", "").trim().ifEmpty { "Promemoria" }
            val quando = when (o.data) {
                oggi -> ora.ifEmpty { "Oggi" }
                oggi.plusDays(1) -> "Domani" + if (ora.isNotEmpty()) " $ora" else ""
                else -> o.data.format(DateTimeFormatter.ofPattern("dd/MM", Locale.ITALY))
            }
            return "$quando · $titolo"
        }
        return null
    }

    // Codici distinti da quelli di Avvisi (0 e 1): i PendingIntent con lo stesso
    // intent e lo stesso codice si sovrascriverebbero a vicenda.
    private fun apri(ctx: Context, codice: Int, pagina: String?): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (pagina != null) i.putExtra("apri", pagina)
        return PendingIntent.getActivity(
            ctx, 100 + codice, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun eur0(v: Double): String = String.format(Locale.ITALY, "%,.0f €", v)
}
