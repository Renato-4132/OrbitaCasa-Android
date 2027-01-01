package it.orbitacasa.mobile

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object RicorrenzeReport {
    class Report(val testo: String, val titolo: List<String>, val tabella: List<List<String>>, val coda: String)

    private val DF = DateTimeFormatter.ofPattern("dd-MM-yyyy")
    private val COLONNE = listOf(
        "Stato", "Categoria", "Conto", "Metodo", "Tag", "Tipo", "Importo", "Frequenza", "Durata",
        "Saldate", "Data Inizio", "Data Fine", "Importo Totale", "Contabilizzato", "Residuo",
    )
    private val LARGHEZZE = intArrayOf(11, 18, 12, 12, 12, 7, 11, 11, 6, 7, 11, 10, 14, 14, 11)
    val A_DESTRA = setOf(6, 8, 9, 12, 13, 14)

    private fun num(v: Double) = String.format(Locale.ITALY, "%,.2f", v) + " €"

    private fun pulisci(v: String) = v.filterNot {
        it.isSurrogate() || Character.getType(it) == Character.OTHER_SYMBOL.toInt() ||
            Character.getType(it) == Character.NON_SPACING_MARK.toInt() || Character.getType(it) == Character.FORMAT.toInt()
    }.replace(Regex("\\s+"), " ").trim()

    class Conti(val saldate: Int, val pagato: Double, val residuo: Double)

    fun conti(r: Ric, sue: List<Voce>, oggi: LocalDate): Conti {
        val (future, passate) = sue.partition { it.data.isAfter(oggi) }
        return Conti(
            if (r.n > 0) minOf(passate.size, r.n) else passate.size,
            passate.sumOf { it.importo },
            future.sumOf { it.importo } + r.imp * maxOf(r.n - passate.size - future.size, 0),
        )
    }

    fun mensile(ricorrenze: List<Ric>, oggi: LocalDate): Double = ricorrenze.sumOf { r ->
        val fine = r.fine
        val fattore = when (r.tipo.lowercase(Locale.ITALY).trim()) {
            "ogni giorno" -> 365.0 / 12
            "ogni mese" -> 1.0
            "ogni anno" -> 1.0 / 12
            else -> 0.0
        }
        if (fine != null && fine.isBefore(oggi)) 0.0
        else (if (r.tipoVoce == "Entrata") r.imp else -r.imp) * fattore
    }

    fun crea(ricorrenze: List<Ric>, voci: List<Voce>, oggi: LocalDate): Report {
        val perRic = voci.filter { it.idRic.isNotEmpty() }.groupBy { it.idRic }
        val righe = ricorrenze.map { r ->
            val sue = perRic[r.id].orEmpty()
            val c = conti(r, sue, oggi)
            val fine = r.fine
            val stato = when {
                fine != null && fine.isBefore(oggi) -> "Scaduta"
                fine != null && !fine.isAfter(oggi.plusDays(30)) -> "In scadenza"
                else -> "In essere"
            }
            val periodo = r.tipo.lowercase(Locale.ITALY).trim()
            listOf(
                stato,
                r.cat,
                r.conto.ifEmpty { sue.firstOrNull { it.conto.isNotEmpty() }?.conto.orEmpty() },
                r.metodo,
                r.hashtag.joinToString(" "),
                r.tipoVoce,
                num(r.imp),
                when (periodo) {
                    "ogni giorno" -> "Giornaliera"
                    "ogni mese" -> "Mensile"
                    "ogni anno" -> "Annuale"
                    else -> r.tipo
                },
                r.n.toString(),
                c.saldate.toString(),
                r.inizio?.format(DF) ?: "N/D",
                fine?.format(DF) ?: "N/D",
                num(c.pagato + c.residuo),
                num(c.pagato),
                num(c.residuo),
            )
        }

        fun rigaTxt(valori: List<String>) =
            LARGHEZZE.indices.joinToString(" ") {
                val v = pulisci(valori[it]).take(LARGHEZZE[it])
                if (it in A_DESTRA) v.padStart(LARGHEZZE[it]) else v.padEnd(LARGHEZZE[it])
            }.trimEnd()

        val separatore = "-".repeat(LARGHEZZE.sum() + LARGHEZZE.size - 1)
        val titolo = listOf(
            "LISTA RICORRENZE PROGRAMMATE - " + oggi.format(DF),
            "Ricorrenze esportate: " + righe.size,
        )
        val coda = "Impatto mensile stimato (tutte le ricorrenze): " + num(mensile(ricorrenze, oggi))
        val testo = (titolo + "" + rigaTxt(COLONNE) + separatore + righe.map { rigaTxt(it) } + separatore + coda)
            .joinToString("\n")

        return Report(testo, titolo, listOf(COLONNE) + righe.map { riga -> riga.map { pulisci(it) } }, coda)
    }
}
