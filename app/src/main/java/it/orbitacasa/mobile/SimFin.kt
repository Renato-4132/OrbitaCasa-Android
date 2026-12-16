package it.orbitacasa.mobile

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

class DatiSim(
    val capitale: Double, val durata: String, val tasso: Double,
    val spese: Double, val extra: Double, val costi: Double,
)

class Scenario(
    val dati: DatiSim, val mesi: Int, val rataBase: Double, val rata: Double,
    val interessi: Double, val costoTotale: Double, val taeg: Double?,
) {
    val intCap: Double get() = if (dati.capitale > 0) 100.0 * interessi / dati.capitale else 0.0
}

object SimFin {
    const val MAX = 6

    private fun dec(v: Double, n: Int = 2) = String.format(Locale.ITALY, "%,.${n}f", v)
    private fun eur(v: Double) = dec(v) + " €"

    fun durataMesi(testo: String): Int? {
        var t = testo.trim().lowercase().replace(",", ".").replace(" ", "")
        var inMesi = false
        for ((suf, m) in listOf("mesi" to true, "mese" to true, "m" to true, "anni" to false, "anno" to false, "a" to false)) {
            if (t.endsWith(suf)) {
                t = t.dropLast(suf.length)
                inMesi = m
                break
            }
        }
        val v = t.toDoubleOrNull() ?: return null
        val mesi = (if (inMesi) v else v * 12).roundToInt()
        return if (mesi >= 1) mesi else null
    }

    fun durataIt(mesi: Int): String {
        if (mesi < 12) return if (mesi == 1) "1 mese" else "$mesi mesi"
        val a = mesi / 12
        val m = mesi % 12
        val t = if (a == 1) "1 anno" else "$a anni"
        return if (m == 0) t else t + if (m == 1) " e 1 mese" else " e $m mesi"
    }

    private fun taeg(netto: Double, pagamento: Double, mesi: Int): Double? {
        if (netto <= 0 || pagamento <= 0 || mesi <= 0) return null
        if (pagamento * mesi <= netto) return 0.0
        var lo = 0.0
        var hi = 1.0
        repeat(100) {
            val mid = (lo + hi) / 2
            val pv = pagamento * (1 - (1 + mid).pow(-mesi)) / mid
            if (pv > netto) lo = mid else hi = mid
        }
        return ((1 + (lo + hi) / 2).pow(12) - 1) * 100
    }

    /** Restituisce lo scenario oppure il messaggio di errore. */
    fun calcola(d: DatiSim): Pair<Scenario?, String?> {
        val mesi = durataMesi(d.durata) ?: return null to "Durata non valida (anni, anche 7,5, oppure mesi come 90m)."
        if (!(d.capitale > 0 && d.capitale <= 2_000_000)) return null to "Il capitale deve essere tra 1 e 2.000.000 €."
        if (mesi > 600) return null to "La durata deve essere da 1 mese a 50 anni."
        if (d.tasso < 0 || d.tasso > 35) return null to "Il tasso deve essere tra 0 e 35 %."
        if (d.spese < 0 || d.extra < 0 || d.costi < 0) return null to "Spese, extra e costi iniziali non possono essere negativi."
        if (d.extra > d.capitale) return null to "L'ammortamento extra non può essere maggiore del capitale."
        if (d.costi > d.capitale) return null to "I costi iniziali non possono essere maggiori del capitale."
        val debito = d.capitale - d.extra
        if (debito <= 0.005) {
            return Scenario(d, 0, 0.0, 0.0, 0.0, d.extra + d.costi, null) to null
        }
        val tm = d.tasso / 1200
        val base = if (tm > 0) {
            val f = (1 + tm).pow(mesi)
            debito * tm * f / (f - 1)
        } else debito / mesi
        val interessi = base * mesi - debito
        val costo = d.capitale + interessi + d.spese * mesi + d.costi
        return Scenario(d, mesi, base, base + d.spese, interessi, costo, taeg(debito - d.costi, base + d.spese, mesi)) to null
    }

    /** Testo del dettaglio mostrato toccando una barra del confronto. */
    fun dettaglio(s: List<Scenario>, i: Int, perRata: Boolean, oggi: LocalDate = LocalDate.now()): String {
        val r = s[i]
        val d = r.dati
        val sb = StringBuilder()
        fun riga(e: String, v: String) {
            sb.append(e).append(": ").append(v).append('\n')
        }
        fun titolo(t: String) {
            sb.append('\n').append(t).append('\n')
        }
        fun pct(v: Double, tot: Double) = if (tot > 0) dec(v / tot * 100, 1) + " %" else "-"
        fun diff(v: Double) = if (abs(v) < 0.005) "=" else (if (v > 0) "+" else "-") + eur(abs(v))

        val finanziato = (d.capitale - d.extra).coerceAtLeast(0.0)
        riga("Capitale richiesto", eur(d.capitale))
        if (d.extra > 0) {
            riga("Ammortamento extra", eur(d.extra))
            riga("Capitale a rate", eur(finanziato))
        }
        riga("Tasso annuo (TAN)", dec(d.tasso) + " %")
        r.taeg?.let { riga("TAEG indicativo", dec(it) + " %") }
        if (r.mesi > 0) {
            riga("Durata", durataIt(r.mesi))
            riga("Numero di rate", r.mesi.toString())
            val fine = oggi.plusMonths(r.mesi.toLong())
            riga("Ultima rata", String.format(Locale.ITALY, "%02d-%d", fine.monthValue, fine.year))
        } else sb.append("Estinto subito con l'ammortamento extra: nessuna rata\n")

        if (perRata) {
            if (r.mesi > 0) {
                val tm = d.tasso / 1200
                val intPrima = finanziato * tm
                val intUltima = r.rataBase - r.rataBase / (1 + tm)
                titolo("COMPOSIZIONE DELLA RATA")
                riga("Capitale + interessi", eur(r.rataBase))
                riga("Spese di incasso", eur(d.spese))
                riga("Rata totale", eur(r.rata))
                titolo("PRIMA RATA → ULTIMA RATA")
                riga("Quota capitale", eur(r.rataBase - intPrima) + " → " + eur(r.rataBase - intUltima))
                riga("Quota interessi", eur(intPrima) + " → " + eur(intUltima))
                riga("Peso degli interessi", pct(intPrima, r.rataBase) + " → " + pct(intUltima, r.rataBase))
                riga(if (r.mesi >= 12) "Esborso in 12 mesi" else "Esborso totale rate", eur(r.rata * minOf(r.mesi, 12)))
            }
        } else {
            titolo("COMPOSIZIONE DEL COSTO")
            for ((nome, v) in listOf(
                "Capitale" to d.capitale, "Interessi" to r.interessi,
                "Spese di incasso" to d.spese * r.mesi, "Costi iniziali" to d.costi,
            )) riga(nome, eur(v) + "  (" + pct(v, r.costoTotale) + ")")
            riga("Costo totale", eur(r.costoTotale))
            riga("Oltre al capitale", eur(r.costoTotale - d.capitale))
            riga("Per ogni euro ricevuto", dec(r.costoTotale / d.capitale) + " €")
            if (r.mesi > 0) riga("Interessi medi al mese", eur(r.interessi / r.mesi))
        }

        if (s.size > 1) {
            val valore = { x: Scenario -> if (perRata) x.rata else x.costoTotale }
            if (i != 0) {
                val b = s[0]
                titolo("DIFFERENZA RISPETTO ALLA SIMULAZIONE 1")
                riga("Rata mensile", diff(r.rata - b.rata))
                riga("Interessi totali", diff(r.interessi - b.interessi))
                riga("Costo totale", diff(r.costoTotale - b.costoTotale))
                if (r.mesi != b.mesi) riga("Durata", (if (r.mesi > b.mesi) "+" else "-") + abs(r.mesi - b.mesi) + " mesi")
            }
            titolo("CLASSIFICA PER " + if (perRata) "RATA" else "COSTO")
            s.indices.sortedBy { valore(s[it]) }.forEachIndexed { posto, k ->
                sb.append(if (k == i) "► " else "   ").append(posto + 1).append(". Simulazione ").append(k + 1)
                    .append(": ").append(eur(valore(s[k])))
                if (k != i) sb.append("  (").append(diff(valore(s[k]) - valore(r))).append(')')
                sb.append('\n')
            }
            if (abs(valore(r) - s.minOf(valore)) < 0.005) {
                sb.append(if (perRata) "★ È la rata più bassa\n" else "★ È il costo totale più basso\n")
            }
        }
        return sb.toString().trimEnd()
    }
}
