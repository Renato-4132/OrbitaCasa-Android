package it.orbitacasa.mobile

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

class Griglia(private val act: Activity) {

    private val TUTTI = 0
    private var anno = LocalDate.now().year
    private var mese = LocalDate.now().monthValue
    private var tipo = "Uscita"
    private var vista = 0
    private var ricorrenze = false
    private var pianificate = false
    private var conto = ""
    private var metodo = ""
    private var testo = ""
    private var cont: LinearLayout? = null

    private val VISTE = listOf("Categorie", "Più alti", "Confronto mesi", "Confronto anni", "Saldo mensile")
    private val MESI = listOf("Gennaio", "Febbraio", "Marzo", "Aprile", "Maggio", "Giugno", "Luglio", "Agosto", "Settembre", "Ottobre", "Novembre", "Dicembre")

    private class Tab(val titolo: String, val intest: List<String>, val righe: List<List<Any>>, val totale: Boolean)
    private var tabella = Tab("", emptyList(), emptyList(), false)

    private fun dp(x: Int) = (x * act.resources.displayMetrics.density).toInt()
    private fun colore(id: Int) = ContextCompat.getColor(act, id)
    private val verde get() = colore(R.color.oc_green)
    private val rosso get() = colore(R.color.oc_red)
    private val medio get() = colore(R.color.oc_text_mid)

    private fun num(x: Double) = String.format(Locale.ITALY, "%,.2f", x)
    private fun segno(x: Double) = (if (x > 0.005) "+" else if (x < -0.005) "−" else "") + euro(abs(x))
    private fun buono(diff: Double) = if (tipo == "Entrata") diff > 0.005 else diff <= 0.005

    fun mostra(contenitore: LinearLayout) {
        cont = contenitore
        disegna()
    }

    private fun fino(): LocalDate {
        val oggi = LocalDate.now()
        if (!ricorrenze && !pianificate) return oggi
        return LocalDate.of(maxOf(oggi.year, anno), 12, 31)
    }

    private fun movimenti(): List<Voce> {
        val oggi = LocalDate.now()
        val reali = Repo.voci()
        var out = reali.filter { ricorrenze || !it.data.isAfter(oggi) }
        if (pianificate) {
            val piani = Repo.piani()
            val collegate = piani.map { it.idSpesa }.filter { it.isNotEmpty() }.toSet()
            out = out.filter { it.tipo == "Entrata" || it.id !in collegate }
            val extra = ArrayList<Voce>()
            for (p in piani) {
                for (ym in Repo.mesiCoperti(p)) {
                    val q = Repo.quotaMese(p, ym) ?: continue
                    if (q != 0.0) extra.add(Voce("", ym.atEndOfMonth(), p.categoria, "Pianificata: " + p.nome, q, "Uscita", "", "", emptyList(), false))
                }
            }
            out = out + extra
        }
        return out.filter {
            (conto.isEmpty() || it.conto == conto) && (metodo.isEmpty() || it.metodo == metodo) &&
                (testo.isEmpty() || it.descrizione.contains(testo, true) || it.categoria.contains(testo, true))
        }
    }

    private fun pulsante(t: String, pieno: Boolean = false, click: () -> Unit): MaterialButton {
        val attr = if (pieno) com.google.android.material.R.attr.materialButtonStyle
        else com.google.android.material.R.attr.materialButtonOutlinedStyle
        val b = MaterialButton(act, null, attr)
        b.text = t
        b.minWidth = 0
        b.isAllCaps = false
        b.setOnClickListener { click() }
        return b
    }

    private fun scegli(titolo: String, voci: List<String>, fatto: (Int) -> Unit) {
        OcBuilder(act)
            .setTitle(titolo)
            .setItems(voci.toTypedArray()) { _, i ->
                fatto(i)
                disegna()
            }
            .setNegativeButton("Chiudi", null)
            .show()
    }

    private fun fila(c: LinearLayout, vararg viste: View) {
        val r = LinearLayout(act)
        r.orientation = LinearLayout.HORIZONTAL
        for (v in viste) {
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            lp.setMargins(dp(2), dp(2), dp(2), dp(2))
            r.addView(v, lp)
        }
        c.addView(r)
    }

    private fun scritta(t: String, size: Float = 12f, col: Int? = null, grassetto: Boolean = false): TextView {
        val v = TextView(act)
        v.text = t
        v.textSize = size
        if (col != null) v.setTextColor(col)
        if (grassetto) v.setTypeface(null, Typeface.BOLD)
        return v
    }

    private fun riquadro(titolo: String, valore: String, nota: String = "", col: Int? = null, click: (() -> Unit)? = null): LinearLayout {
        val b = LinearLayout(act)
        b.orientation = LinearLayout.VERTICAL
        b.setBackgroundResource(R.drawable.bg_tile)
        b.setPadding(dp(8), dp(6), dp(8), dp(6))
        b.addView(scritta(titolo, 11f, medio))
        b.addView(scritta(valore, 15f, col, true))
        if (nota.isNotEmpty()) b.addView(scritta(nota, 10f, medio))
        if (click != null) b.setOnClickListener { click() }
        return b
    }

    private fun linea(frazione: Double, tacca: Double?, col: Int): View {
        val f = object : View(act) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: android.graphics.Canvas) {
                val w = width.toFloat()
                val h = height.toFloat()
                p.color = Color.argb(60, 128, 128, 128)
                c.drawRect(0f, h * 0.25f, w, h * 0.75f, p)
                p.color = col
                c.drawRect(0f, h * 0.25f, w * frazione.coerceIn(0.0, 1.0).toFloat(), h * 0.75f, p)
                if (tacca != null) {
                    val x = w * tacca.coerceIn(0.0, 1.0).toFloat()
                    p.color = medio
                    c.drawRect(x - dp(1), 0f, x + dp(2), h, p)
                }
            }
        }
        f.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14))
        return f
    }

    private fun disegna() {
        val c = cont ?: return
        c.removeAllViews()
        val oggi = LocalDate.now()
        val al = fino()
        val tutti = movimenti()
        val movs = tutti.filter { it.tipo == tipo && !it.data.isAfter(al) }
        val anni = (Repo.voci().map { it.data.year } + oggi.year).distinct().sortedDescending()
        val nomeTipo = if (tipo == "Uscita") "Uscite" else "Entrate"

        fila(c,
            pulsante(if (mese == TUTTI) "Tutti i mesi ▾" else MESI[mese - 1] + " ▾") {
                scegli("Mese", listOf("Tutti") + MESI) { mese = it }
            },
            pulsante(if (anno == TUTTI) "Tutti gli anni ▾" else "$anno ▾") {
                scegli("Anno", listOf("Tutti") + anni.map { it.toString() }) { anno = if (it == 0) TUTTI else anni[it - 1] }
            })
        fila(c,
            pulsante(if (conto.isEmpty()) "Conto: tutti ▾" else "$conto ▾") {
                val l = Repo.conti().map { it.nome }
                scegli("Conto", listOf("Tutti") + l) { conto = if (it == 0) "" else l[it - 1] }
            },
            pulsante(if (metodo.isEmpty()) "Metodo: tutti ▾" else "$metodo ▾") {
                val l = Repo.voci().map { it.metodo }.filter { it.isNotBlank() }.distinct().sorted()
                scegli("Metodo", listOf("Tutti") + l) { metodo = if (it == 0) "" else l[it - 1] }
            })
        c.addView(pulsante(if (testo.isEmpty()) "🔎 Cerca testo" else "🔎 $testo") {
            val e = EditText(act)
            e.setText(testo)
            OcBuilder(act).setTitle("Cerca in categoria e descrizione").setView(e)
                .setPositiveButton("Applica") { _, _ -> testo = e.text.toString().trim(); disegna() }
                .setNegativeButton("Annulla", null).show()
        })
        fun spunta(t: String, v: Boolean, set: (Boolean) -> Unit): CheckBox {
            val k = CheckBox(act)
            k.text = t
            k.isChecked = v
            k.setOnCheckedChangeListener { _, x -> set(x); c.post { disegna() } }
            return k
        }
        fila(c, spunta("Ricorrenze future", ricorrenze) { ricorrenze = it }, spunta("Pianificate", pianificate) { pianificate = it })

        val periodo = tutti.filter {
            !it.data.isAfter(al) && (anno == TUTTI || it.data.year == anno) && (mese == TUTTI || it.data.monthValue == mese)
        }
        val entrate = periodo.filter { it.tipo == "Entrata" }.sumOf { it.importo }
        val uscite = periodo.filter { it.tipo == "Uscita" }.sumOf { it.importo }
        fila(c,
            riquadro(if (tipo == "Entrata") "Entrate ✓" else "Entrate ›", euro(entrate), "", verde) { tipo = "Entrata"; disegna() },
            riquadro(if (tipo == "Uscita") "Uscite ✓" else "Uscite ›", euro(uscite), "", rosso) { tipo = "Uscita"; disegna() },
            riquadro("Saldo", segno(entrate - uscite), "", if (entrate >= uscite) verde else rosso))

        val filtrato = conto.isNotEmpty() || metodo.isNotEmpty() || testo.isNotEmpty()
        if (anno != TUTTI && !filtrato) {
            val m = if (mese != TUTTI) mese else if (anno == oggi.year) oggi.monthValue else 0
            fun target(nome: String, t: Double, mm: Int) {
                if (t <= 0) return
                val resto = t - tutti.filter {
                    it.tipo == "Uscita" && !it.data.isAfter(al) && it.data.year == anno && (mm == 0 || it.data.monthValue == mm)
                }.sumOf { it.importo }
                c.addView(scritta(nome + " " + euro(t) + " · " + (if (resto >= 0) "resta " else "sforato ") + euro(abs(resto)), 13f, if (resto >= 0) verde else rosso, true))
            }
            if (m != 0) target("Target mese", Repo.targetMese, m)
            target("Target anno", Repo.targetAnno, 0)
        }

        val primo = movs.minOfOrNull { it.data }
        if (anno != TUTTI && mese != TUTTI) singoloMese(c, movs, al, primo, nomeTipo) else piuMesi(c, movs, al, nomeTipo)

        cinquanta(c, periodo)

        c.addView(pulsante("Vista:  " + VISTE[vista] + "  ▾", true) {
            scegli("Scegli la vista", VISTE) { vista = it }
        })
        val scelti = movs.filter { (anno == TUTTI || it.data.year == anno) && (mese == TUTTI || it.data.monthValue == mese) }
        when (vista) {
            0 -> vistaCategorie(c, movs, scelti, al)
            1 -> vistaAlti(c, scelti)
            2 -> vistaMesi(c, movs)
            3 -> vistaAnni(c, movs)
            else -> vistaSaldo(c, tutti.filter { !it.data.isAfter(al) })
        }
        c.addView(pulsante("Esporta: TXT · PDF · Excel · Stampa") { esporta() })
    }

    private fun mesiPrecedenti(primo: LocalDate?): List<YearMonth> {
        if (primo == null) return emptyList()
        val ym = YearMonth.of(anno, mese)
        return (1..12).map { ym.minusMonths(it.toLong()) }.filter { !it.isBefore(YearMonth.from(primo)) }
    }

    private fun parziale(al: LocalDate) = YearMonth.of(anno, mese) == YearMonth.from(al) && al.dayOfMonth < al.lengthOfMonth()

    private fun somme(movs: List<Voce>, al: LocalDate): Map<YearMonth, Map<String, Double>> {
        val limite = if (parziale(al)) al.dayOfMonth else 31
        return movs.filter { it.data.dayOfMonth <= limite }.groupBy { YearMonth.from(it.data) }
            .mapValues { e -> e.value.groupBy { it.categoria }.mapValues { g -> g.value.sumOf { abs(it.importo) } } }
    }

    private fun singoloMese(c: LinearLayout, movs: List<Voce>, al: LocalDate, primo: LocalDate?, nomeTipo: String) {
        val oggi = LocalDate.now()
        val ym = YearMonth.of(anno, mese)
        val futuro = ym.isAfter(YearMonth.from(al))
        val del = movs.filter { YearMonth.from(it.data) == ym }
        val speso = del.sumOf { abs(it.importo) }
        val prec = mesiPrecedenti(primo)
        val valido = !futuro && prec.size >= 3
        val s = somme(movs, al)
        val media = if (valido) prec.sumOf { s[it]?.values?.sum() ?: 0.0 } / prec.size else 0.0
        val diff = (s[ym]?.values?.sum() ?: 0.0) - media
        val corrente = ym == YearMonth.from(oggi) && al == oggi
        val quarto = if (corrente && valido) {
            val resto = prec.sumOf { p -> movs.filter { YearMonth.from(it.data) == p && it.data.dayOfMonth > oggi.dayOfMonth }.sumOf { abs(it.importo) } }
            riquadro("Stima fine mese", euro(speso + resto / prec.size), "in base ai mesi precedenti")
        } else {
            val a = del.maxByOrNull { abs(it.importo) }
            riquadro("Importo più alto", if (a != null) euro(abs(a.importo)) else "—", a?.categoria ?: "")
        }
        fila(c, riquadro("$nomeTipo del mese", euro(speso), "${del.size} movimenti"),
            riquadro("La tua media", if (valido) euro(media) else "—",
                if (!valido) "servono 3 mesi di dati" else "${prec.size} mesi" + (if (parziale(al)) ", primi ${al.dayOfMonth} giorni" else "")))
        val diffBox = if (valido) riquadro("Differenza", segno(diff), if (media > 0) String.format(Locale.ITALY, "%+.0f%%", diff / media * 100) else "", if (buono(diff)) verde else rosso)
        else riquadro("Differenza", "—")
        fila(c, diffBox, quarto)

        val fine = if (ym == YearMonth.from(al)) al else ym.atEndOfMonth()
        val taglio = if (ym == YearMonth.from(al)) fine.minusYears(1) else ym.minusYears(1).atEndOfMonth()
        val ora = movs.filter { it.data.year == anno && !it.data.isAfter(fine) }.sumOf { abs(it.importo) }
        val prima = movs.filter { it.data.year == anno - 1 && !it.data.isAfter(taglio) }.sumOf { abs(it.importo) }
        if (!futuro) c.addView(riquadro("Totale $anno", euro(ora), if (prima > 0) segno(ora - prima) + " sul " + (anno - 1) else "nessun dato dell'anno prima"))
    }

    private fun piuMesi(c: LinearLayout, movs: List<Voce>, al: LocalDate, nomeTipo: String) {
        val scelti = movs.filter { (anno == TUTTI || it.data.year == anno) && (mese == TUTTI || it.data.monthValue == mese) }
        val tot = scelti.sumOf { abs(it.importo) }
        val mesi = maxOf(1, scelti.map { YearMonth.from(it.data) }.distinct().size)
        var confronto = riquadro("Differenza", "—")
        if (anno != TUTTI && mese == TUTTI) {
            val taglio = if (anno == al.year) al.minusYears(1) else LocalDate.of(anno - 1, 12, 31)
            val prima = movs.filter { it.data.year == anno - 1 && !it.data.isAfter(taglio) }.sumOf { abs(it.importo) }
            if (prima > 0) confronto = riquadro("Sul ${anno - 1}", segno(tot - prima), String.format(Locale.ITALY, "%+.0f%%", (tot - prima) / prima * 100), if (buono(tot - prima)) verde else rosso)
        }
        val a = scelti.maxByOrNull { abs(it.importo) }
        fila(c, riquadro("$nomeTipo totali", euro(tot), "${scelti.size} movimenti"), riquadro("Media al mese", euro(tot / mesi), "$mesi mesi"))
        fila(c, confronto, riquadro("Importo più alto", if (a != null) euro(abs(a.importo)) else "—", a?.categoria ?: ""))
    }

    private fun cinquanta(c: LinearLayout, periodo: List<Voce>) {
        val q = Repo.calcola503020(periodo)
        if (q.entrate <= 0) return
        val qt = Repo.quoteTarget()
        fun voce(nome: String, v: Double, quota: Int, minimo: Boolean) {
            val pct = maxOf(0.0, v) / q.entrate * 100
            val ok = if (minimo) pct >= quota else pct <= quota
            c.addView(scritta(nome + " " + String.format(Locale.ITALY, "%.0f%%", pct) + " (" + (if (minimo) "min" else "max") + " $quota%)  " + euro(v), 12f, if (ok) null else rosso))
            c.addView(linea(pct / 100, quota / 100.0, if (ok) verde else rosso))
        }
        voce("Bisogni", q.bisogni, qt.bisogni, false)
        voce("Desideri", q.desideri, qt.desideri, false)
        voce("Risparmio", q.risparmio, qt.risparmio, true)
    }

    private fun dettaglio(titolo: String, voci: List<Voce>) {
        val l = voci.sortedByDescending { it.data }
        OcBuilder(act).setTitle(titolo)
            .setItems(l.map { String.format(Locale.ITALY, "%td/%<tm/%<tY  ", java.sql.Date.valueOf(it.data.toString())) + euro(abs(it.importo)) + "\n" + it.categoria + " " + it.descrizione }.toTypedArray(), null)
            .setPositiveButton("Chiudi", null).show()
    }

    private fun vistaCategorie(c: LinearLayout, movs: List<Voce>, scelti: List<Voce>, al: LocalDate) {
        val singolo = anno != TUTTI && mese != TUTTI
        val primo = movs.minOfOrNull { it.data }
        val ym = if (singolo) YearMonth.of(anno, mese) else null
        val prec = if (singolo) mesiPrecedenti(primo) else emptyList()
        val valido = ym != null && prec.size >= 3 && !ym.isAfter(YearMonth.from(al))
        val s = if (singolo) somme(movs, al) else emptyMap()
        val attuali = scelti.groupBy { it.categoria }
        val cats = LinkedHashSet<String>(attuali.keys)
        if (valido) prec.forEach { p -> s[p]?.keys?.let { cats.addAll(it) } }
        val tot = scelti.sumOf { abs(it.importo) }
        val mesi = maxOf(1, scelti.map { YearMonth.from(it.data) }.distinct().size)

        class Riga(val cat: String, val ora: Double, val media: Double, val diff: Double, val prima: Double, val n: Int)
        val righe = cats.map { k ->
            val ora = attuali[k]?.sumOf { abs(it.importo) } ?: 0.0
            val media = if (valido) prec.sumOf { s[it]?.get(k) ?: 0.0 } / prec.size else ora / mesi
            val diff = if (valido) (s[ym]?.get(k) ?: 0.0) - media else 0.0
            val prima = if (singolo) movs.filter { it.categoria == k && YearMonth.from(it.data) == ym!!.minusYears(1) }.sumOf { abs(it.importo) } else 0.0
            Riga(k, ora, media, diff, prima, attuali[k]?.size ?: 0)
        }.sortedByDescending { if (valido) it.diff else it.ora }
        val massimo = righe.maxOfOrNull { maxOf(it.ora, if (valido) it.media else 0.0) } ?: 0.0

        for (r in righe) {
            val b = LinearLayout(act)
            b.orientation = LinearLayout.VERTICAL
            b.setBackgroundResource(R.drawable.bg_tile)
            b.setPadding(dp(8), dp(6), dp(8), dp(6))
            b.addView(scritta(r.cat + "   " + euro(r.ora), 14f, null, true))
            val col = if (!valido) colore(R.color.oc_blue) else if (buono(r.diff)) verde else rosso
            if (massimo > 0) b.addView(linea(r.ora / massimo, if (valido) r.media / massimo else null, col))
            if (valido) {
                val perc = if (r.media > 0) String.format(Locale.ITALY, " · %+.0f%%", r.diff / r.media * 100) else " · nuova"
                b.addView(scritta("media " + euro(r.media) + " · " + segno(r.diff) + perc, 11f, col))
            } else {
                val quota = if (tot > 0) r.ora / tot * 100 else 0.0
                b.addView(scritta("media al mese " + euro(r.media) + " · " + String.format(Locale.ITALY, "%.0f%%", quota) + " del totale", 11f, medio))
            }
            val budget = Repo.budgetMensile(r.cat)
            b.addView(scritta((if (singolo) MESI[mese - 1] + " " + (anno - 1) + ": " + euro(r.prima) + " · " else "") + "${r.n} movimenti" +
                (if (singolo && tipo == "Uscita" && budget > 0) " · budget " + euro(budget) else ""), 11f, medio))
            b.setOnClickListener { dettaglio(r.cat, scelti.filter { it.categoria == r.cat }) }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(6)
            c.addView(b, lp)
        }
        if (righe.isEmpty()) c.addView(scritta("Nessun movimento nel periodo", 13f, medio))

        tabella = Tab("Categorie", listOf("Categoria", "Importo", "Media", "Differenza", "Anno prima", "Movimenti"),
            righe.map { listOf<Any>(it.cat, it.ora, it.media, if (valido) it.diff else "", if (singolo) it.prima else "", it.n) }, true)
    }

    private fun griglia(c: LinearLayout, t: Tab, click: ((Int) -> Unit)? = null) {
        tabella = t
        val largo = IntArray(t.intest.size) { if (it == 0) 130 else 92 }
        val box = LinearLayout(act)
        box.orientation = LinearLayout.VERTICAL
        fun riga(celle: List<Any>, grassetto: Boolean, i: Int) {
            val r = LinearLayout(act)
            celle.forEachIndexed { k, v ->
                val tv = scritta(if (v is Double) num(v) else v.toString(), 12f, null, grassetto)
                tv.gravity = if (k == 0) Gravity.START else Gravity.END
                tv.setPadding(dp(4), dp(6), dp(4), dp(6))
                r.addView(tv, LinearLayout.LayoutParams(dp(largo[k]), ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            if (i >= 0 && click != null) r.setOnClickListener { click(i) }
            box.addView(r)
        }
        riga(t.intest, true, -1)
        t.righe.forEachIndexed { i, r -> riga(r, false, i) }
        if (t.totale && t.righe.isNotEmpty()) riga(totali(t), true, -1)
        val h = HorizontalScrollView(act)
        h.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        c.addView(h)
    }

    private fun totali(t: Tab): List<Any> = t.intest.indices.map { k ->
        if (k == 0) "TOTALE"
        else if (t.intest[k] in listOf("Progressivo", "Risparmio %", "Data", "Categoria", "Descrizione")) ""
        else {
            val n = t.righe.mapNotNull { it[k] as? Number }
            if (n.isEmpty()) "" else if (n.first() is Int) n.sumOf { it.toInt() } else n.sumOf { it.toDouble() }
        }
    }

    private fun vistaAlti(c: LinearLayout, scelti: List<Voce>) {
        val l = scelti.sortedByDescending { abs(it.importo) }.take(100)
        griglia(c, Tab("Più alti", listOf("Voce", "Importo", "Data", "Categoria"),
            l.map { listOf<Any>(it.descrizione.ifBlank { it.categoria }, abs(it.importo), it.data.toString(), it.categoria) }, false)) { dettaglio(l[it].categoria, listOf(l[it])) }
    }

    private fun vistaMesi(c: LinearLayout, movs: List<Voce>) {
        val l = movs.filter { anno == TUTTI || it.data.year == anno }
        val cats = l.groupBy { it.categoria }.entries.sortedByDescending { e -> e.value.sumOf { abs(it.importo) } }
        griglia(c, Tab("Confronto mesi", listOf("Categoria") + MESI.map { it.take(3) } + "Totale",
            cats.map { e ->
                listOf<Any>(e.key) + (1..12).map { m -> e.value.filter { it.data.monthValue == m }.sumOf { abs(it.importo) } } + e.value.sumOf { abs(it.importo) }
            }, true))
    }

    private fun vistaAnni(c: LinearLayout, movs: List<Voce>) {
        val tutti = movs.map { it.data.year }.distinct().sorted()
        val anni = if (anno == TUTTI) tutti.takeLast(6) else tutti.filter { it <= anno }.takeLast(3)
        griglia(c, Tab("Confronto anni", listOf("Mese") + anni.map { it.toString() },
            (1..12).map { m ->
                listOf<Any>(MESI[m - 1]) + anni.map { a -> movs.filter { it.data.year == a && it.data.monthValue == m }.sumOf { abs(it.importo) } }
            }, true))
    }

    private fun vistaSaldo(c: LinearLayout, voci: List<Voce>) {
        val l = voci.filter { anno == TUTTI || it.data.year == anno }
        val chiavi = if (anno == TUTTI) l.map { it.data.year }.distinct().sorted() else (1..12).toList()
        var prog = 0.0
        val righe = chiavi.map { k ->
            val g = l.filter { if (anno == TUTTI) it.data.year == k else it.data.monthValue == k }
            val e = g.filter { it.tipo == "Entrata" }.sumOf { it.importo }
            val u = g.filter { it.tipo == "Uscita" }.sumOf { it.importo }
            prog += e - u
            listOf<Any>(if (anno == TUTTI) k.toString() else MESI[k - 1], e, u, e - u, prog, if (e > 0) (e - u) / e * 100 else "")
        }
        griglia(c, Tab("Saldo mensile", listOf(if (anno == TUTTI) "Anno" else "Mese", "Entrate", "Uscite", "Saldo", "Progressivo", "Risparmio %"), righe, true)) {
            if (anno != TUTTI) {
                mese = chiavi[it]
                disegna()
            }
        }
    }

    private fun periodoTesto() = (if (mese == TUTTI) "Tutti i mesi" else MESI[mese - 1]) + " " + (if (anno == TUTTI) "tutti gli anni" else "$anno")

    private fun esporta() {
        val t = tabella
        if (t.righe.isEmpty()) return
        val formati = listOf("TXT", "PDF", "Excel", "Stampa")
        OcBuilder(act).setTitle("Esporta " + t.titolo)
            .setItems(formati.toTypedArray()) { _, i ->
                val dir = File(act.cacheDir, "pdf")
                dir.mkdirs()
                val base = "griglia_" + t.titolo.lowercase().replace(' ', '_').replace("ù", "u") + "_" + LocalDate.now()
                val tit = "Griglia Statistiche · " + t.titolo + " · " + (if (tipo == "Uscita") "Uscite" else "Entrate") + " · " + periodoTesto()
                when (i) {
                    0 -> condividi(File(dir, "$base.txt").also { it.writeText(comeTesto(t, tit)) }, "text/plain", tit)
                    1 -> condividi(comePdf(File(dir, "$base.pdf"), t, tit), "application/pdf", tit)
                    2 -> condividi(comeExcel(File(dir, "$base.xlsx"), t), "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", tit)
                    else -> stampa(comePdf(File(dir, "$base.pdf"), t, tit), tit)
                }
            }
            .setNegativeButton("Chiudi", null)
            .show()
    }

    private fun condividi(f: File, mime: String, oggetto: String) {
        val uri = FileProvider.getUriForFile(act, act.packageName + ".fileprovider", f)
        val i = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, oggetto)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ExportLog.scrivi(f.name, oggetto)
        act.startActivity(Intent.createChooser(i, "Condividi griglia"))
    }

    private fun celle(t: Tab): List<List<String>> =
        (listOf<List<Any>>(t.intest) + t.righe + (if (t.totale) listOf(totali(t)) else emptyList()))
            .map { r -> r.map { if (it is Double) num(it) else it.toString() } }

    private fun comeTesto(t: Tab, titolo: String): String {
        val c = celle(t)
        val w = t.intest.indices.map { k -> c.maxOf { it[k].length } }
        return titolo + "\n\n" + c.joinToString("\n") { r ->
            r.indices.joinToString("  ") { k -> if (k == 0) r[k].padEnd(w[k]) else r[k].padStart(w[k]) }
        } + "\n"
    }

    private fun comePdf(f: File, t: Tab, titolo: String): File {
        val doc = PdfDocument()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val largo = 842
        val alto = 595
        val c = celle(t)
        val passo = (largo - 60f - 110f) / maxOf(1, t.intest.size - 1)
        var n = 0
        var pag: PdfDocument.Page? = null
        var y = 0f
        fun nuova() {
            pag?.let { doc.finishPage(it) }
            n++
            pag = doc.startPage(PdfDocument.PageInfo.Builder(largo, alto, n).create())
            p.textSize = 13f
            p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = Paint.Align.LEFT
            p.color = Color.BLACK
            pag!!.canvas.drawText(titolo, 30f, 36f, p)
            y = 62f
        }
        fun riga(r: List<String>, grassetto: Boolean) {
            p.textSize = if (t.intest.size > 8) 7f else 9f
            p.typeface = if (grassetto) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            r.forEachIndexed { k, s ->
                p.textAlign = if (k == 0) Paint.Align.LEFT else Paint.Align.RIGHT
                val max = if (k == 0) 106f else passo - 4f
                val quanti = p.breakText(s, true, max, null)
                pag!!.canvas.drawText(s.take(quanti), if (k == 0) 30f else 140f + passo * k, y, p)
            }
            y += 14f
        }
        nuova()
        riga(c[0], true)
        for (i in 1 until c.size) {
            if (y > alto - 30) {
                nuova()
                riga(c[0], true)
            }
            riga(c[i], t.totale && i == c.size - 1)
        }
        val k = if (t.titolo == "Saldo mensile") 3 else 1
        val barre = t.righe.take(25).map { it[0].toString() to ((it.getOrNull(k) as? Double) ?: 0.0) }
        val massimo = barre.maxOfOrNull { abs(it.second) } ?: 0.0
        if (t.titolo != "Più alti" && massimo > 0) {
            nuova()
            p.textSize = 9f
            p.typeface = Typeface.DEFAULT
            for ((nome, v) in barre) {
                p.textAlign = Paint.Align.LEFT
                p.color = Color.BLACK
                pag!!.canvas.drawText(nome.take(22), 30f, y + 8f, p)
                p.color = if (v < 0) Color.rgb(198, 40, 40) else Color.rgb(46, 110, 190)
                val x = 160f + (abs(v) / massimo * 560).toFloat()
                pag!!.canvas.drawRect(160f, y, x, y + 10f, p)
                p.color = Color.BLACK
                pag!!.canvas.drawText(num(v), x + 6f, y + 8f, p)
                y += 17f
            }
        }
        pag?.let { doc.finishPage(it) }
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        return f
    }

    private fun comeExcel(f: File, t: Tab): File {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .filter { it >= ' ' || it == '\t' || it == '\n' }
        fun col(k: Int): String = if (k < 26) ('A' + k).toString() else col(k / 26 - 1) + ('A' + k % 26)
        fun cella(k: Int, r: Int, v: Any, formula: String? = null): String {
            val rif = col(k) + r
            return when {
                formula != null -> "<c r=\"$rif\" s=\"1\"><f>$formula</f></c>"
                v is Double -> "<c r=\"$rif\" s=\"1\"><v>$v</v></c>"
                v is Int -> "<c r=\"$rif\"><v>$v</v></c>"
                else -> "<c r=\"$rif\" t=\"inlineStr\"><is><t>${esc(v.toString())}</t></is></c>"
            }
        }
        val xml = StringBuilder()
        xml.append("<row r=\"1\">").append(t.intest.mapIndexed { k, v -> cella(k, 1, v) }.joinToString("")).append("</row>")
        t.righe.forEachIndexed { i, riga ->
            val r = i + 2
            xml.append("<row r=\"$r\">")
            riga.forEachIndexed { k, v ->
                val formula = if (t.titolo != "Saldo mensile") null else when (k) {
                    3 -> "B$r-C$r"
                    4 -> if (r == 2) "D2" else "E${r - 1}+D$r"
                    5 -> "IF(B$r>0,D$r/B$r*100,\"\")"
                    else -> null
                }
                xml.append(cella(k, r, v, formula))
            }
            xml.append("</row>")
        }
        if (t.totale) {
            val ultima = t.righe.size + 1
            val r = ultima + 1
            val tot = totali(t)
            xml.append("<row r=\"$r\">")
            tot.forEachIndexed { k, v ->
                xml.append(cella(k, r, v, if (k > 0 && v is Number) "SUM(${col(k)}2:${col(k)}$ultima)" else null))
            }
            xml.append("</row>")
        }
        val testa = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val pkg = "http://schemas.openxmlformats.org/package/2006"
        val ct = "application/vnd.openxmlformats-officedocument.spreadsheetml"
        val parti = linkedMapOf(
            "[Content_Types].xml" to "<Types xmlns=\"$pkg/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$ct.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$ct.worksheet+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"$ct.styles+xml\"/></Types>",
            "_rels/.rels" to "<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
            "xl/workbook.xml" to "<workbook xmlns=\"$main\" xmlns:r=\"$rel\"><sheets><sheet name=\"Griglia\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"$pkg/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"$rel/styles\" Target=\"styles.xml\"/></Relationships>",
            "xl/styles.xml" to "<styleSheet xmlns=\"$main\"><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills><borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"2\"><xf/><xf numFmtId=\"4\" applyNumberFormat=\"1\"/></cellXfs></styleSheet>",
            "xl/worksheets/sheet1.xml" to "<worksheet xmlns=\"$main\"><cols><col min=\"1\" max=\"1\" width=\"28\" customWidth=\"1\"/><col min=\"2\" max=\"${maxOf(2, t.intest.size)}\" width=\"14\" customWidth=\"1\"/></cols><sheetData>$xml</sheetData></worksheet>",
        )
        ZipOutputStream(f.outputStream()).use { z ->
            for ((nome, corpo) in parti) {
                z.putNextEntry(ZipEntry(nome))
                z.write((testa + corpo).toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
        }
        return f
    }

    private fun stampa(f: File, nome: String) {
        val pm = act.getSystemService(Context.PRINT_SERVICE) as PrintManager
        pm.print(nome, object : PrintDocumentAdapter() {
            override fun onLayout(
                old: PrintAttributes?, nuovo: PrintAttributes?, stop: CancellationSignal?,
                esito: LayoutResultCallback, extras: Bundle?,
            ) {
                esito.onLayoutFinished(PrintDocumentInfo.Builder(f.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
            }

            override fun onWrite(
                pagine: Array<out PageRange>?, dest: ParcelFileDescriptor, stop: CancellationSignal?,
                esito: WriteResultCallback,
            ) {
                try {
                    f.inputStream().use { i -> ParcelFileDescriptor.AutoCloseOutputStream(dest).use { o -> i.copyTo(o) } }
                    esito.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    esito.onWriteFailed(e.message)
                }
            }
        }, null)
    }
}
