package it.orbitacasa.mobile

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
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

class OrbitaWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Wid.aggiornaOra(context)
    }
}

class OrbitaWidgetCruscotto : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Wid.aggiornaOra(context)
    }
}

class OrbitaWidgetHeatmap : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Wid.aggiornaOra(context)
    }
}

class OrbitaWidgetAndamento : AppWidgetProvider() {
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

    private fun ids(ctx: Context, cl: Class<*> = OrbitaWidget::class.java): IntArray =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, cl))

    private fun nessuno(ctx: Context): Boolean =
        listOf(
            OrbitaWidget::class.java, OrbitaWidgetCruscotto::class.java,
            OrbitaWidgetHeatmap::class.java, OrbitaWidgetAndamento::class.java
        ).all { ids(ctx, it).isEmpty() }

    fun aggiorna() {
        val c = appCtx ?: return
        if (nessuno(c)) return
        handler.removeCallbacks(rimanda)
        handler.postDelayed(rimanda, 1000L)
    }

    fun aggiornaOra(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val principali = ids(ctx)
        if (principali.isNotEmpty()) {
            runCatching { costruisci(ctx) }.getOrNull()?.let { mgr.updateAppWidget(principali, it) }
        }
        aggiornaImg(ctx, mgr, OrbitaWidgetCruscotto::class.java, 3) { bmpCruscotto(ctx) }
        aggiornaImg(ctx, mgr, OrbitaWidgetHeatmap::class.java, 4) { bmpHeatmap(ctx) }
        aggiornaImg(ctx, mgr, OrbitaWidgetAndamento::class.java, 5) { bmpAndamento(ctx) }
    }

    private fun aggiornaImg(ctx: Context, mgr: AppWidgetManager, cl: Class<*>, codice: Int, disegna: () -> Bitmap) {
        val a = ids(ctx, cl)
        if (a.isEmpty()) return
        val bmp = runCatching {
            Repo.init(ctx)
            disegna()
        }.getOrNull() ?: return
        val rv = RemoteViews(ctx.packageName, R.layout.widget_img)
        rv.setImageViewBitmap(R.id.wImg, bmp)
        rv.setOnClickPendingIntent(R.id.wRootI, apri(ctx, codice, null))
        mgr.updateAppWidget(a, rv)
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

        val n = Notif.nAttesa()
        rv.setTextViewText(
            R.id.wConfVal,
            when (n) {
                0 -> "Nessuna spesa"
                1 -> "1 spesa"
                else -> "$n spese"
            }
        )

        val es = Previsione.calcola(voci, oggi) { Repo.budgetMensile(it) }
        val conBudget = es.totBudget > 0.0
        val sotto = es.previstoConBudget <= es.totBudget
        val testoFine = when {
            !conBudget -> "Nessun budget"
            sotto -> "Sotto budget"
            else -> "Sopra budget"
        }
        val prevista = if (conBudget) es.previstoConBudget else es.totPrevisione
        rv.setTextViewText(R.id.wFineLbl, if (mostra && prevista > 0.0) "Fine mese · " + eur0(prevista) else "Fine mese")
        rv.setTextViewText(R.id.wFineVal, testoFine)
        if (conBudget) {
            rv.setTextColor(R.id.wFineVal, ContextCompat.getColor(ctx, if (sotto) R.color.oc_green else R.color.oc_red))
        }

        rv.setTextViewText(R.id.wPromVal, prossimoPromemoria(oggi) ?: "Nessun promemoria")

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

    private fun apri(ctx: Context, codice: Int, pagina: String?): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (pagina != null) i.putExtra("apri", pagina)
        return PendingIntent.getActivity(
            ctx, 100 + codice, i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private class ArcoW(val titolo: String, val pct: Double, val colore: Int, val testo: String)

    private fun meseTitolo(ym: YearMonth): String =
        ym.month.getDisplayName(TextStyle.FULL, Locale.ITALY).replaceFirstChar { it.titlecase(Locale.ITALY) } + " " + ym.year

    private fun bmpCruscotto(ctx: Context): Bitmap {
        val mostra = Repo.widgetImporti && !Repo.privacy
        val verde = ContextCompat.getColor(ctx, R.color.oc_green)
        val rosso = ContextCompat.getColor(ctx, R.color.oc_red)
        val arancio = ContextCompat.getColor(ctx, R.color.oc_orange)
        val pista = ContextCompat.getColor(ctx, R.color.oc_surface3)
        val testo = ContextCompat.getColor(ctx, R.color.oc_text)
        val ym = YearMonth.now()
        val del = Repo.voci().filter { YearMonth.from(it.data) == ym }
        val entrate = del.filter { it.tipo == "Entrata" }.sumOf { it.importo }
        val uscite = del.filter { it.tipo == "Uscita" }.sumOf { it.importo }
        val saldo = entrate - uscite
        val massimo = maxOf(entrate, uscite, 1.0)
        val target = Repo.targetMese
        val bud = if (target > 0) uscite / target else 0.0
        val colB = when {
            bud < 0.8 -> verde
            bud < 1.0 -> arancio
            else -> rosso
        }
        val lista = listOf(
            ArcoW("Entrate", entrate / massimo, verde, if (mostra) euro(entrate) else NASCOSTO),
            ArcoW("Uscite", uscite / massimo, rosso, if (mostra) euro(uscite) else NASCOSTO),
            ArcoW(
                "Saldo", abs(saldo) / massimo, if (saldo >= 0) verde else rosso,
                if (mostra) (if (saldo >= 0) "+" else "−") + euro(abs(saldo)) else NASCOSTO
            ),
            ArcoW("Budget %", bud, colB, if (target > 0) String.format(Locale.ITALY, "%.0f%%", bud * 100) else "n.d."),
        )
        val w = 640
        val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        p.color = testo
        p.textSize = 34f
        c.drawText(meseTitolo(ym), w / 2f, 40f, p)
        val top0 = 60f
        val cw = w / 2f
        val ch = (h - top0) / 2f
        for ((i, g) in lista.withIndex()) {
            val cx = cw * (i % 2) + cw / 2
            val top = top0 + ch * (i / 2)
            val r = minOf(cw / 2 - 28f, ch - 130f).coerceAtLeast(40f)
            val cy = top + 52f + r
            val rect = RectF(cx - r, cy - r, cx + r, cy + r)
            val arco = Paint(Paint.ANTI_ALIAS_FLAG)
            arco.style = Paint.Style.STROKE
            arco.strokeWidth = 22f
            arco.color = pista
            c.drawArc(rect, 180f, 180f, false, arco)
            val pct = g.pct.coerceIn(0.0, 1.0)
            if (pct > 0) {
                arco.color = g.colore
                c.drawArc(rect, 180f, (pct * 180).toFloat(), false, arco)
            }
            val ang = Math.PI * pct
            val lung = r - 26f
            val lx = cx - (lung * Math.cos(ang)).toFloat()
            val ly = cy - (lung * Math.sin(ang)).toFloat()
            val ago = Paint(Paint.ANTI_ALIAS_FLAG)
            ago.color = g.colore
            ago.strokeWidth = 6f
            c.drawLine(cx, cy, lx, ly, ago)
            c.drawCircle(cx, cy, 11f, ago)
            p.color = testo
            p.textSize = 28f
            c.drawText(g.titolo, cx, top + 30f, p)
            p.color = g.colore
            p.textSize = 30f
            c.drawText(g.testo, cx, cy + 56f, p)
        }
        return bmp
    }

    private fun bmpHeatmap(ctx: Context): Bitmap {
        val rosso = ContextCompat.getColor(ctx, R.color.oc_red)
        val oro = ContextCompat.getColor(ctx, R.color.oc_gold)
        val pista = ContextCompat.getColor(ctx, R.color.oc_surface3)
        val testo = ContextCompat.getColor(ctx, R.color.oc_text)
        val grigio = ContextCompat.getColor(ctx, R.color.oc_text_mid)
        val oggi = LocalDate.now()
        val ym = YearMonth.from(oggi)
        val giorni = ym.lengthOfMonth()
        val tot = DoubleArray(giorni + 1)
        Repo.voci().filter { YearMonth.from(it.data) == ym && it.tipo == "Uscita" }.forEach { tot[it.data.dayOfMonth] += it.importo }
        val mx = tot.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val w = 640
        val h = 640
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        p.color = testo
        p.textSize = 34f
        c.drawText(meseTitolo(ym), w / 2f, 40f, p)
        val colW = (w - 32f) / 7f
        p.typeface = Typeface.DEFAULT
        p.color = grigio
        p.textSize = 26f
        listOf("L", "M", "M", "G", "V", "S", "D").forEachIndexed { k, g ->
            c.drawText(g, 16f + colW * k + colW / 2, 90f, p)
        }
        val off = ym.atDay(1).dayOfWeek.value - 1
        val righe = (off + giorni + 6) / 7
        val rowH = minOf(colW, (h - 108f - 12f) / righe)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        for (d in 1..giorni) {
            val pos = off + d - 1
            val x = 16f + (pos % 7) * colW
            val y = 108f + (pos / 7) * rowH
            val rect = RectF(x + 3f, y + 3f, x + colW - 3f, y + rowH - 3f)
            if (tot[d] > 0) {
                val a = (60 + tot[d] / mx * 170).toInt().coerceIn(0, 255)
                fill.color = (a shl 24) or (rosso and 0xFFFFFF)
            } else {
                fill.color = pista
                fill.alpha = 90
            }
            c.drawRoundRect(rect, 10f, 10f, fill)
            val oggiCella = d == oggi.dayOfMonth
            if (oggiCella) {
                val bordo = Paint(Paint.ANTI_ALIAS_FLAG)
                bordo.style = Paint.Style.STROKE
                bordo.strokeWidth = 5f
                bordo.color = oro
                c.drawRoundRect(rect, 10f, 10f, bordo)
            }
            p.typeface = if (oggiCella) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            p.color = testo
            p.textSize = 26f
            c.drawText(d.toString(), rect.centerX(), rect.centerY() + 9f, p)
        }
        return bmp
    }

    private fun bmpAndamento(ctx: Context): Bitmap {
        val mostra = Repo.widgetImporti && !Repo.privacy
        val oro = ContextCompat.getColor(ctx, R.color.oc_gold)
        val testo = ContextCompat.getColor(ctx, R.color.oc_text)
        val grigio = ContextCompat.getColor(ctx, R.color.oc_text_mid)
        val oggi = LocalDate.now()
        val ym = YearMonth.from(oggi)
        val giorni = ym.lengthOfMonth()
        val ultimo = oggi.dayOfMonth
        val tot = DoubleArray(giorni + 1)
        Repo.voci().filter { YearMonth.from(it.data) == ym && it.tipo == "Uscita" }.forEach { tot[it.data.dayOfMonth] += it.importo }
        val mx = (1..ultimo).maxOfOrNull { tot[it] }?.takeIf { it > 0 } ?: 1.0
        val w = 1000
        val h = 250
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.typeface = Typeface.DEFAULT_BOLD
        p.color = testo
        p.textSize = 32f
        p.textAlign = Paint.Align.LEFT
        c.drawText("Andamento · " + meseTitolo(ym), 24f, 42f, p)
        val picco = (1..ultimo).maxByOrNull { tot[it] }
        p.typeface = Typeface.DEFAULT
        p.color = grigio
        p.textSize = 28f
        p.textAlign = Paint.Align.RIGHT
        val tp = if (picco != null && tot[picco] > 0) {
            "Picco: giorno $picco" + if (mostra) " · " + euro(tot[picco]) else ""
        } else {
            "Nessuna spesa"
        }
        c.drawText(tp, w - 24f, 42f, p)
        val pad = 24f
        val alto = 72f
        val basso = h - 24f
        val base = Paint(Paint.ANTI_ALIAS_FLAG)
        base.color = grigio
        base.strokeWidth = 2f
        c.drawLine(pad, basso, w - pad, basso, base)
        val linea = Paint(Paint.ANTI_ALIAS_FLAG)
        linea.color = oro
        linea.strokeWidth = 7f
        linea.style = Paint.Style.STROKE
        linea.strokeJoin = Paint.Join.ROUND
        linea.strokeCap = Paint.Cap.ROUND
        val path = Path()
        var ultX = pad
        var ultY = basso
        for (d in 1..ultimo) {
            val x = pad + (d - 1).toFloat() / (giorni - 1).coerceAtLeast(1) * (w - 2 * pad)
            val y = basso - (tot[d] / mx).toFloat() * (basso - alto)
            if (d == 1) path.moveTo(x, y) else path.lineTo(x, y)
            ultX = x
            ultY = y
        }
        c.drawPath(path, linea)
        val punto = Paint(Paint.ANTI_ALIAS_FLAG)
        punto.color = oro
        c.drawCircle(ultX, ultY, 10f, punto)
        return bmp
    }

    private fun eur0(v: Double): String = String.format(Locale.ITALY, "%,.0f €", v)
}
