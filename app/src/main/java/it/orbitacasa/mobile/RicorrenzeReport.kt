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

    fun crea(ricorrenze: List<Ric>, voci: List<Voce>, oggi: LocalDate): Report {
        val perRic = voci.filter { it.idRic.isNotEmpty() }.groupBy { it.idRic }
        var mensile = 0.0
        val righe = ricorrenze.map { r ->
            val sue = perRic[r.id].orEmpty()
            val (future, passate) = sue.partition { it.data.isAfter(oggi) }
            val saldate = if (r.n > 0) minOf(passate.size, r.n) else passate.size
            val pagato = passate.sumOf { it.importo }
            val residuo = future.sumOf { it.importo } + r.imp * maxOf(r.n - passate.size - future.size, 0)
            val fine = r.fine
            val stato = when {
                fine != null && fine.isBefore(oggi) -> "Scaduta"
                fine != null && !fine.isAfter(oggi.plusDays(30)) -> "In scadenza"
                else -> "In essere"
            }
            val periodo = r.tipo.lowercase(Locale.ITALY).trim()
            if (stato != "Scaduta") {
                val fattore = when (periodo) {
                    "ogni giorno" -> 365.0 / 12
                    "ogni mese" -> 1.0
                    "ogni anno" -> 1.0 / 12
                    else -> 0.0
                }
                mensile += (if (r.tipoVoce == "Entrata") r.imp else -r.imp) * fattore
            }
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
                saldate.toString(),
                r.inizio?.format(DF) ?: "N/D",
                fine?.format(DF) ?: "N/D",
                num(pagato + residuo),
                num(pagato),
                num(residuo),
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
        val coda = "Impatto mensile stimato (tutte le ricorrenze): " + num(mensile)
        val testo = (titolo + "" + rigaTxt(COLONNE) + separatore + righe.map { rigaTxt(it) } + separatore + coda)
            .joinToString("\n")

        return Report(testo, titolo, listOf(COLONNE) + righe.map { riga -> riga.map { pulisci(it) } }, coda)
    }
}
