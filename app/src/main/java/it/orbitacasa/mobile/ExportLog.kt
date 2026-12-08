package it.orbitacasa.mobile

import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object ExportLog {
    private const val FILE = "log_esportazioni.txt"
    private const val MAX_RIGHE = 500
    private val FMT_TS = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    private val lock = Any()

    class Riga(val quando: String, val tipo: String, val nome: String, val dettaglio: String)

    private fun file(): File = File(Repo.dirDati(), FILE)

    private fun pulisci(t: String?): String = (t ?: "").replace("|", "/").replace("\n", " ").trim()

    fun scrivi(nome: String, dettaglio: String = "") {
        val tipo = nome.substringAfterLast('.', "").uppercase().ifEmpty { "FILE" }
        val riga = listOf(LocalDateTime.now().format(FMT_TS), tipo, pulisci(nome), pulisci(dettaglio)).joinToString(" | ")
        try {
            synchronized(lock) {
                val f = file()
                f.appendText(riga + "\n", Charsets.UTF_8)
                val tutte = f.readLines(Charsets.UTF_8)
                if (tutte.size > MAX_RIGHE) f.writeText(tutte.takeLast(MAX_RIGHE).joinToString("\n") + "\n", Charsets.UTF_8)
            }
        } catch (_: Exception) {
        }
    }

    fun leggi(): List<Riga> {
        val out = ArrayList<Riga>()
        try {
            synchronized(lock) {
                val f = file()
                if (!f.isFile) return out
                for (r in f.readLines(Charsets.UTF_8)) {
                    if (r.isBlank()) continue
                    val p = r.split("|").map { it.trim() }.toMutableList()
                    while (p.size < 4) p.add("")
                    out.add(Riga(p[0], p[1], p[2], p[3]))
                }
            }
        } catch (_: Exception) {
        }
        return out.reversed()
    }

    fun svuota(): Int {
        synchronized(lock) {
            val f = file()
            if (!f.isFile) return 0
            val n = f.readLines(Charsets.UTF_8).count { it.isNotBlank() }
            f.writeText("", Charsets.UTF_8)
            return n
        }
    }
}
