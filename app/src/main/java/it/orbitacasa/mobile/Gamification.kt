package it.orbitacasa.mobile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth

object Gamification {
    private val SOGLIE_BASE = intArrayOf(0, 25, 75, 150, 300, 500, 900)
    private val NOMI_BASE = listOf("Novizio", "Abitudinario", "Costante", "Affezionato", "Esperto", "Maestro", "Leggenda")
    private val ICONE = listOf("🌱", "🌿", "🌳", "🥉", "🥈", "🥇", "👑")
    private const val INCREMENTO_OLTRE = 1000
    private val SOGLIE_MESE = intArrayOf(0, 10, 25, 50, 100, 200, 400)
    private val SOGLIE_ANNO = intArrayOf(0, 50, 150, 400, 800, 1500, 3000)
    const val BONUS_LIVELLO_GIORNI = 30

    @Volatile
    var osservatore: ((String) -> Unit)? = null

    class Livello(val idx: Int, val nome: String, val prossima: Int?)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("gamification", Context.MODE_PRIVATE)

    private fun numeroRomano(n: Int): String {
        val valori = listOf(
            1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC",
            50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
        )
        var r = ""
        var x = n
        for ((v, s) in valori) {
            while (x >= v) {
                r += s
                x -= v
            }
        }
        return r
    }

    fun icona(idx: Int) = ICONE[idx.coerceIn(0, ICONE.size - 1)]

    fun punteggio(d: JSONObject): Int =
        d.optInt("azioni_totali", 0) + minOf(d.optInt("streak_record", 0), 90) * 5

    fun livelloDaPunti(p: Int): Livello {
        val ultima = SOGLIE_BASE.last()
        if (p < ultima) {
            var idx = 0
            for (i in SOGLIE_BASE.indices) if (p >= SOGLIE_BASE[i]) idx = i
            return Livello(idx, NOMI_BASE[idx], SOGLIE_BASE[idx + 1])
        }
        val extra = (p - ultima) / INCREMENTO_OLTRE
        val prossima = ultima + (extra + 1) * INCREMENTO_OLTRE
        if (extra == 0) return Livello(SOGLIE_BASE.size - 1, NOMI_BASE.last(), prossima)
        return Livello(SOGLIE_BASE.size - 1 + extra, NOMI_BASE.last() + " " + numeroRomano(extra), prossima)
    }

    private fun livelloPeriodo(p: Int, soglie: IntArray): Livello {
        var idx = 0
        for (i in soglie.indices) if (p >= soglie[i]) idx = i
        return Livello(idx, NOMI_BASE[idx], if (idx + 1 < soglie.size) soglie[idx + 1] else null)
    }

    private fun chiaveMese() = YearMonth.now().toString()

    private fun chiaveAnno() = LocalDate.now().year.toString()

    private fun contiene(a: JSONArray, v: String): Boolean {
        for (i in 0 until a.length()) if (a.optString(i) == v) return true
        return false
    }

    private fun calcolaStreak(giorni: JSONArray): Int {
        val set = HashSet<String>()
        for (i in 0 until giorni.length()) set.add(giorni.optString(i))
        var streak = 0
        var cursore = LocalDate.now()
        while (cursore.toString() in set) {
            streak++
            cursore = cursore.minusDays(1)
        }
        return streak
    }

    private fun def(d: JSONObject, k: String, v: Any) {
        if (!d.has(k)) d.put(k, v)
    }

    fun carica(c: Context): JSONObject {
        val d = try {
            JSONObject(prefs(c).getString("dati", "") ?: "")
        } catch (_: Exception) {
            JSONObject()
        }
        def(d, "primo_avvio", LocalDate.now().toString())
        def(d, "giorni_utilizzo", JSONArray())
        def(d, "streak_corrente", 0)
        def(d, "streak_record", 0)
        def(d, "azioni_totali", 0)
        def(d, "azioni_per_tipo", JSONObject())
        def(d, "livello_corrente", 0)
        def(d, "livello_massimo_raggiunto", 0)
        def(d, "mese_chiave", chiaveMese())
        def(d, "mese_giorni", JSONArray())
        def(d, "mese_azioni", 0)
        def(d, "mese_livello", 0)
        def(d, "anno_chiave", chiaveAnno())
        def(d, "anno_giorni", JSONArray())
        def(d, "anno_azioni", 0)
        def(d, "anno_livello", 0)
        d.put("livello_massimo_raggiunto", maxOf(d.optInt("livello_massimo_raggiunto", 0), d.optInt("livello_corrente", 0)))
        return d
    }

    private fun salva(c: Context, d: JSONObject) {
        prefs(c).edit().putString("dati", d.toString()).apply()
    }

    private fun aggiornaPeriodoGiorno(d: JSONObject, chiaveCampo: String, giorniCampo: String, azioniCampo: String, chiaveAttuale: String, oggi: String) {
        if (d.optString(chiaveCampo) != chiaveAttuale) {
            d.put(chiaveCampo, chiaveAttuale)
            d.put(giorniCampo, JSONArray())
            d.put(azioniCampo, 0)
        }
        val g = d.getJSONArray(giorniCampo)
        if (!contiene(g, oggi)) g.put(oggi)
    }

    fun puntiPeriodo(d: JSONObject): Pair<Int, Int> {
        val mese = d.optInt("mese_azioni", 0) + (d.optJSONArray("mese_giorni")?.length() ?: 0) * 5
        val anno = d.optInt("anno_azioni", 0) + (d.optJSONArray("anno_giorni")?.length() ?: 0) * 5
        return mese to anno
    }

    private fun livelliPeriodoCorrenti(d: JSONObject): Pair<Int, Int> {
        val (pm, pa) = puntiPeriodo(d)
        return livelloPeriodo(pm, SOGLIE_MESE).idx to livelloPeriodo(pa, SOGLIE_ANNO).idx
    }

    @Synchronized
    fun aggiornaStreak(c: Context) {
        val d = carica(c)
        val oggi = LocalDate.now().toString()
        var g = d.getJSONArray("giorni_utilizzo")
        if (!contiene(g, oggi)) {
            g.put(oggi)
            if (g.length() > 730) {
                val taglio = JSONArray()
                for (i in g.length() - 730 until g.length()) taglio.put(g.get(i))
                g = taglio
                d.put("giorni_utilizzo", g)
            }
        }
        d.put("streak_corrente", calcolaStreak(g))
        d.put("streak_record", maxOf(d.optInt("streak_record", 0), d.optInt("streak_corrente", 0)))
        d.put("livello_corrente", livelloDaPunti(punteggio(d)).idx)
        aggiornaPeriodoGiorno(d, "mese_chiave", "mese_giorni", "mese_azioni", chiaveMese(), oggi)
        aggiornaPeriodoGiorno(d, "anno_chiave", "anno_giorni", "anno_azioni", chiaveAnno(), oggi)
        val (lm, la) = livelliPeriodoCorrenti(d)
        d.put("mese_livello", lm)
        d.put("anno_livello", la)
        salva(c, d)
    }

    @Synchronized
    fun registra(c: Context, tipo: String = "generico") {
        val d = carica(c)
        val oggi = LocalDate.now().toString()
        d.put("azioni_totali", d.optInt("azioni_totali", 0) + 1)
        val per = d.getJSONObject("azioni_per_tipo")
        per.put(tipo, per.optInt(tipo, 0) + 1)
        val massimoPrima = d.optInt("livello_massimo_raggiunto", 0)
        val livelloOra = livelloDaPunti(punteggio(d)).idx
        d.put("livello_corrente", livelloOra)
        if (livelloOra > massimoPrima) d.put("livello_massimo_raggiunto", livelloOra)

        aggiornaPeriodoGiorno(d, "mese_chiave", "mese_giorni", "mese_azioni", chiaveMese(), oggi)
        aggiornaPeriodoGiorno(d, "anno_chiave", "anno_giorni", "anno_azioni", chiaveAnno(), oggi)
        d.put("mese_azioni", d.optInt("mese_azioni", 0) + 1)
        d.put("anno_azioni", d.optInt("anno_azioni", 0) + 1)
        val mesePrima = d.optInt("mese_livello", 0)
        val annoPrima = d.optInt("anno_livello", 0)
        val (lm, la) = livelliPeriodoCorrenti(d)
        d.put("mese_livello", lm)
        d.put("anno_livello", la)
        salva(c, d)

        val righe = ArrayList<String>()
        val vita = livelloOra > massimoPrima
        if (vita) righe.add("Nuovo livello A VITA: " + livelloDaPunti(punteggio(d)).nome)
        if (lm > mesePrima) righe.add("Nuovo livello DEL MESE: " + NOMI_BASE[lm.coerceIn(0, NOMI_BASE.size - 1)])
        if (la > annoPrima) righe.add("Nuovo livello DELL'ANNO: " + NOMI_BASE[la.coerceIn(0, NOMI_BASE.size - 1)])
        if (vita && Registrazione.estendi(c, BONUS_LIVELLO_GIORNI)) righe.add("Licenza estesa di $BONUS_LIVELLO_GIORNI giorni!")
        if (righe.isNotEmpty()) comunica(c, righe.joinToString("\n"))
    }

    @Synchronized
    fun annulla(c: Context, tipo: String = "generico") {
        val d = carica(c)
        d.put("azioni_totali", maxOf(0, d.optInt("azioni_totali", 0) - 1))
        val per = d.getJSONObject("azioni_per_tipo")
        if (per.has(tipo)) per.put(tipo, maxOf(0, per.optInt(tipo, 0) - 1))
        d.put("livello_corrente", livelloDaPunti(punteggio(d)).idx)
        if (d.optString("mese_chiave") == chiaveMese()) d.put("mese_azioni", maxOf(0, d.optInt("mese_azioni", 0) - 1))
        if (d.optString("anno_chiave") == chiaveAnno()) d.put("anno_azioni", maxOf(0, d.optInt("anno_azioni", 0) - 1))
        val (lm, la) = livelliPeriodoCorrenti(d)
        d.put("mese_livello", lm)
        d.put("anno_livello", la)
        salva(c, d)
    }

    private fun comunica(c: Context, testo: String) {
        val o = osservatore
        if (o != null) {
            o(testo)
        } else {
            prefs(c).edit().putString("pendente", testo).apply()
        }
    }

    fun consumaPendente(c: Context): String? {
        val p = prefs(c)
        val t = p.getString("pendente", "") ?: ""
        if (t.isBlank()) return null
        p.edit().remove("pendente").apply()
        return t
    }

    fun etichettaHome(c: Context): String {
        val d = carica(c)
        val l = livelloDaPunti(punteggio(d))
        return icona(l.idx) + " " + l.nome
    }

    class Scheda(
        val icona: String,
        val nome: String,
        val punti: Int,
        val soglia: Int,
        val prossima: Int?,
        val legenda: List<Triple<String, Int, String>>,
        val righe: List<String>,
    )

    private fun stato(i: Int, attuale: Int) = when {
        i < attuale -> "✓ Raggiunto"
        i == attuale -> "● Livello attuale"
        else -> ""
    }

    private fun legendaPeriodo(soglie: IntArray, attuale: Int) =
        soglie.indices.map { Triple(NOMI_BASE[it], soglie[it], stato(it, attuale)) }

    fun scheda(c: Context, scope: Int): Scheda {
        val d = carica(c)
        val (pm, pa) = puntiPeriodo(d)
        return when (scope) {
            0 -> schedaVita(d)
            1 -> {
                val l = livelloPeriodo(pm, SOGLIE_MESE)
                Scheda(
                    icona(l.idx), l.nome, pm, SOGLIE_MESE[l.idx], l.prossima, legendaPeriodo(SOGLIE_MESE, l.idx),
                    listOf(
                        "Come si fanno i punti del mese: 1 punto per ogni azione del mese + 5 punti per ogni giorno attivo nel mese.",
                        "Cosa conta come azione? Ogni movimento (spesa o entrata) che registri nell'app.",
                        "Azioni questo mese: " + d.optInt("mese_azioni", 0),
                        "Giorni attivi questo mese: " + (d.optJSONArray("mese_giorni")?.length() ?: 0),
                        "Si azzera automaticamente all'inizio di ogni mese.",
                    )
                )
            }
            else -> {
                val l = livelloPeriodo(pa, SOGLIE_ANNO)
                Scheda(
                    icona(l.idx), l.nome, pa, SOGLIE_ANNO[l.idx], l.prossima, legendaPeriodo(SOGLIE_ANNO, l.idx),
                    listOf(
                        "Come si fanno i punti dell'anno: 1 punto per ogni azione dell'anno + 5 punti per ogni giorno attivo nell'anno.",
                        "Cosa conta come azione? Ogni movimento (spesa o entrata) che registri nell'app.",
                        "Azioni quest'anno: " + d.optInt("anno_azioni", 0),
                        "Giorni attivi quest'anno: " + (d.optJSONArray("anno_giorni")?.length() ?: 0),
                        "Si azzera automaticamente ogni 1° gennaio.",
                    )
                )
            }
        }
    }

    private fun schedaVita(d: JSONObject): Scheda {
        val punti = punteggio(d)
        val l = livelloDaPunti(punti)
        val soglia = if (l.idx < SOGLIE_BASE.size) SOGLIE_BASE[l.idx]
        else SOGLIE_BASE.last() + (l.idx - (SOGLIE_BASE.size - 1)) * INCREMENTO_OLTRE
        val legenda = ArrayList<Triple<String, Int, String>>()
        for (i in SOGLIE_BASE.indices) legenda.add(Triple(NOMI_BASE[i], SOGLIE_BASE[i], stato(i, l.idx)))
        if (l.idx >= SOGLIE_BASE.size) legenda.add(Triple(l.nome, soglia, stato(l.idx, l.idx)))
        val record = d.optInt("streak_record", 0)
        val conteggiati = minOf(record, 90)
        val azioni = d.optInt("azioni_totali", 0)
        return Scheda(
            icona(l.idx), l.nome, punti, soglia, l.prossima, legenda,
            listOf(
                "Come si fanno i punti: 1 punto per ogni azione registrata + 5 punti per ogni giorno del tuo streak (fino a 90 giorni).",
                "Cosa conta come azione? Ogni movimento (spesa o entrata) che registri nell'app.",
                "Se un giorno non apri l'app lo streak riparte da zero, ma il tuo record migliore resta.",
                "Azioni totali: $azioni → $azioni punti",
                "Streak record: $record giorni ($conteggiati conteggiati) → " + conteggiati * 5 + " punti",
                "Streak attuale: " + d.optInt("streak_corrente", 0) + " giorni",
                "Ogni nuovo livello a vita regala +$BONUS_LIVELLO_GIORNI giorni di licenza!",
            )
        )
    }
}
