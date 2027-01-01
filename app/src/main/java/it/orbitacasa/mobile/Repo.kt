package it.orbitacasa.mobile

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.abs

data class Voce(
    val id: String,
    val data: LocalDate,
    val categoria: String,
    val descrizione: String,
    val importo: Double,
    val tipo: String,
    val ora: String,
    val metodo: String,
    val hashtag: List<String>,
    val ricorrente: Boolean,
    val conto: String = "",
    val fs: JSONObject? = null,
    val idRic: String = "",
)

data class Conto(
    val id: String,
    val nome: String,
    val tipo: String,
    val saldoIniziale: Double,
    val principale: Boolean,
    val iban: String,
    val note: String,
)

data class Trasf(
    val id: String,
    val data: LocalDate,
    val da: String,
    val a: String,
    val importo: Double,
    val note: String,
    val idRicorrenza: String,
    val auto: Boolean = false,
)

data class Ric(
    val id: String,
    val tipo: String,
    val n: Int,
    val inizio: LocalDate?,
    val fine: LocalDate?,
    val cat: String,
    val desc: String,
    val imp: Double,
    val tipoVoce: String,
    val metodo: String,
    val fatte: Int,
    val conto: String = "",
    val hashtag: List<String> = emptyList(),
)

data class Piano(
    val id: String,
    val nome: String,
    val categoria: String,
    val importoTotale: Double,
    val inizio: LocalDate,
    val scadenza: LocalDate,
    val idSpesa: String,
    val descrizione: String = "",
)

object Repo {
    val FILES = listOf(
        "spese_db.json",
        "portafoglio_db.json",
        "veicoli.json",
        "animali.json",
        "immobil.json",
        "finanziamenti.json",
        "fondo_risparmio.json",
        "rubrica.json",
        "utenze_db.json",
        "documenti_archiviati.json",
        "supermercati.json",
        "memoria_categorie.json",
        "promemoria.json",
        "portafoglio.json",
        "fondo_pensione.json",
        "spese_pianificate.json",
        "dieta_piano.json",
        "alimenti_custom.json",
        "peso_storico.json",
        "fabbisogno_dati.json",
        "pedometro.json",
        "manutenzione_casa.json",
        "magazzino.json",
        "studio_clienti.json",
        "studio_appuntamenti.json",
        "studio_prestazioni.json",
        "studio_fatture.json",
        "studio_emittente.json",
        "studio_cassa.json",
        "studio_magazzino.json",
    )

    private const val MAIN = "spese_db.json"
    private const val SETT = "android_impostazioni.json"
    private const val PF = "portafoglio_db.json"

    val TIPI_CONTO = listOf("personale", "comune", "figli", "risparmio", "altro")
    const val MAX_CONTI = 10
    val CLASSI = listOf("Bisogni", "Desideri", "Risparmio")

    val METODI: List<Pair<String, String>> = listOf(
        "Contanti" to "💰", "RID/SDD" to "🔄", "Bonifico" to "🏦", "C.Credito 1" to "💎",
        "C.Credito 2" to "💜", "C.Debito" to "💳", "Contactless" to "📶", "PayPal" to "📯",
        "Bollettino" to "📮", "Prepagata" to "🏪", "Assegno" to "🪙", "Revolut" to "🔘",
        "Apple Pay" to "🍎", "Google Pay" to "🎯", "Postepay" to "🏣", "Satispay" to "📲",
        "Scalapay" to "🔀", "Amazon Pay" to "🛒", "Altro" to "",
    )

    fun metodoConEmoji(m: String): String {
        val sim = METODI.firstOrNull { it.first == m }?.second ?: ""
        return if (sim.isEmpty()) m else "$sim $m"
    }
    private val DF = DateTimeFormatter.ofPattern("dd-MM-yyyy")

    private lateinit var dir: File
    private lateinit var prefs: SharedPreferences
    private var db = JSONObject()
    private var pf = nuovoPf()

    var rev = 0
        private set
    var lockOn = false
        private set
    var lockSec = 30
        private set
    var privacy = false
        private set
    var widgetImporti = false
        private set
    var annoHome = true
        private set
    var tema = 0
        private set
    var targetMese = 0.0
        private set
    var targetAnno = 0.0
        private set
    var smartCatOn = true
        private set
    var checkDoppi = false
        private set
    var smartCatToll = 15.0
        private set
    var nomeGestore = ""
        private set
    var checkMese = true
        private set
    var sogliaGiorniRic = 5
        private set
    var fmDismiss: LocalDate? = null
        private set
    var retentionOn = false
        private set
    var retentionAnni = 10
        private set
    private val retIds = LinkedHashSet<String>()
    private lateinit var appCtx: Context
    val BARRA_DEFAULT = listOf("MOVIMENTI", "CALENDARIO", "GRAFICI", "CONTI")
    var barra: List<String> = BARRA_DEFAULT
        private set

    fun setBarra(l: List<String>) {
        if (l.size != 4) return
        barra = l
        salvaImpostazioni()
    }

    fun init(ctx: Context) {
        if (::dir.isInitialized) return
        appCtx = ctx.applicationContext
        dir = File(ctx.filesDir, "db").also { it.mkdirs() }
        Fin.init(dir)
        Park.init(dir)
        Immo.init(dir)
        Pet.init(dir)
        Fondo.init(dir)
        Casa.init(dir)
        Pensione.init(dir)
        Invest.init(dir)
        Studio.init(dir)
        Market.init(dir)
        Stock.init(dir)
        Dieta.init(dir) { ctx.assets.open("alimenti.json").bufferedReader(Charsets.UTF_8).use { it.readText() } }
        Doc.init(dir)
        Utenze.init(dir)
        Prom.init(dir)
        Notif.init(dir)
        prefs = ctx.getSharedPreferences("orbita", Context.MODE_PRIVATE)
        lockOn = prefs.getBoolean("lock", false)
        lockSec = prefs.getInt("lock_sec", 30)
        privacy = prefs.getBoolean("privacy", false)
        widgetImporti = prefs.getBoolean("widget_importi", false)
        annoHome = prefs.getBoolean("anno_home", true)
        tema = prefs.getInt("tema", 0)
        Wid.init(appCtx)
        load()
        caricaImpostazioni()
    }

    private fun caricaImpostazioni() {
        try {
            val f = File(dir, SETT)
            if (f.exists()) {
                val o = JSONObject(f.readText(Charsets.UTF_8))
                targetMese = o.optDouble("target_mese", 0.0).coerceAtLeast(0.0)
                targetAnno = o.optDouble("target_anno", 0.0).coerceAtLeast(0.0)
                smartCatOn = o.optBoolean("smartcat_enabled", true)
                checkDoppi = o.optBoolean("check_double", false)
                smartCatToll = o.optDouble("smartcat_toll", 15.0).coerceAtLeast(0.0)
                nomeGestore = o.optString("fairshare_gestore", "")
                checkMese = o.optBoolean("check_mese", true)
                sogliaGiorniRic = o.optInt("soglia_giorni_ricorrenti", 5).coerceIn(0, 28)
                fmDismiss = runCatching { LocalDate.parse(o.optString("fm_dismiss", "")) }.getOrNull()
                retentionOn = o.optBoolean("retention_on", false)
                retentionAnni = o.optInt("retention_anni", 10).coerceIn(1, 10)
                o.optJSONArray("retention_ids")?.let { a ->
                    retIds.clear()
                    for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let { retIds.add(it) }
                }
                o.optJSONArray("barra")?.let { a ->
                    val l = (0 until a.length()).map { a.optString(it) }
                    if (l.size == 4) barra = l
                }
            }
        } catch (_: Exception) {
        }
    }

    fun setTarget(mese: Double, anno: Double) {
        targetMese = mese.coerceAtLeast(0.0)
        targetAnno = anno.coerceAtLeast(0.0)
        salvaImpostazioni()
    }

    fun setNomeGestore(n: String) {
        nomeGestore = n.trim()
        salvaImpostazioni()
    }

    fun setCheckMese(on: Boolean) {
        checkMese = on
        salvaImpostazioni()
    }

    fun setSogliaGiorniRic(g: Int) {
        sogliaGiorniRic = g.coerceIn(0, 28)
        salvaImpostazioni()
    }

    fun setFmDismiss(d: LocalDate) {
        fmDismiss = d
        salvaImpostazioni()
    }

    fun setSmartCat(on: Boolean) {
        smartCatOn = on
        salvaImpostazioni()
    }

    fun setCheckDoppi(on: Boolean) {
        checkDoppi = on
        salvaImpostazioni()
    }

    fun setRetention(on: Boolean, anni: Int) {
        retentionOn = on
        retentionAnni = anni.coerceIn(1, 10)
        salvaImpostazioni()
    }

    private fun limiteRetention(anni: Int): LocalDate = LocalDate.now().minusDays(365L * anni)

    fun retentionDaRimuovere(anni: Int): Int {
        val sp = db.optJSONArray("spese") ?: return 0
        val limite = limiteRetention(anni)
        var n = 0
        for (i in 0 until sp.length()) {
            val day = sp.optJSONObject(i) ?: continue
            val d = parseData(day.optString("date")) ?: continue
            if (d.isBefore(limite)) n += day.optJSONArray("entries")?.length() ?: 0
        }
        return n
    }

    fun retentionApplicaOra(): Int {
        val n = retentionDaRimuovere(retentionAnni)
        if (n > 0) save()
        return n
    }

    fun retentionEsclude(id: String, data: String): Boolean {
        if (id in retIds) return true
        if (!retentionOn) return false
        val d = parseData(data) ?: return false
        return d.isBefore(limiteRetention(retentionAnni))
    }

    private fun applicaRetention() {
        if (!retentionOn || !::appCtx.isInitialized || demoAttiva) return
        val sp = db.optJSONArray("spese") ?: return
        val limite = limiteRetention(retentionAnni)
        var vecchi = false
        for (i in 0 until sp.length()) {
            val d = parseData(sp.optJSONObject(i)?.optString("date") ?: "") ?: continue
            if (d.isBefore(limite)) { vecchi = true; break }
        }
        if (!vecchi) return
        val copia = try {
            Backup.esegui(appCtx, dir, FILES + SETT, false)
        } catch (_: Exception) {
            null
        }
        if (copia == null) return
        val nuovo = JSONArray()
        for (i in 0 until sp.length()) {
            val day = sp.optJSONObject(i) ?: continue
            val d = parseData(day.optString("date"))
            if (d != null && d.isBefore(limite)) {
                val en = day.optJSONArray("entries") ?: continue
                for (j in 0 until en.length()) {
                    val id = en.optJSONObject(j)?.let { str(it, "id_spesa") } ?: ""
                    if (id.isNotBlank()) retIds.add(id)
                }
            } else nuovo.put(day)
        }
        db.put("spese", nuovo)
        salvaImpostazioni()
    }

    private fun salvaImpostazioni() {
        try {
            File(dir, SETT).writeText(
                JSONObject()
                    .put("target_mese", targetMese)
                    .put("target_anno", targetAnno)
                    .put("smartcat_enabled", smartCatOn)
                    .put("check_double", checkDoppi)
                    .put("smartcat_toll", smartCatToll)
                    .put("fairshare_gestore", nomeGestore)
                    .put("check_mese", checkMese)
                    .put("soglia_giorni_ricorrenti", sogliaGiorniRic)
                    .put("fm_dismiss", fmDismiss?.toString() ?: "")
                    .put("retention_on", retentionOn)
                    .put("retention_anni", retentionAnni)
                    .put("retention_ids", JSONArray(retIds.toList()))
                    .put("barra", JSONArray(barra))
                    .toString(2),
                Charsets.UTF_8
            )
        } catch (_: Exception) {
        }
    }

    fun setLock(on: Boolean) {
        lockOn = on
        prefs.edit().putBoolean("lock", on).apply()
    }

    fun setPrivacy(on: Boolean) {
        privacy = on
        prefs.edit().putBoolean("privacy", on).apply()
        Wid.aggiorna()
    }

    fun setAnnoHome(on: Boolean) {
        annoHome = on
        prefs.edit().putBoolean("anno_home", on).apply()
    }

    fun setWidgetImporti(on: Boolean) {
        widgetImporti = on
        prefs.edit().putBoolean("widget_importi", on).apply()
        Wid.aggiorna()
    }

    fun setTema(t: Int) {
        tema = t
        prefs.edit().putInt("tema", t).apply()
    }

    fun setLockSec(sec: Int) {
        lockSec = sec
        prefs.edit().putInt("lock_sec", sec).apply()
    }

    fun ricarica() {
        load()
        rev++
    }

    private fun nuovoDb(): JSONObject = JSONObject()
        .put("categorie", JSONArray().put("Generica"))
        .put("categorie_tipi", JSONObject().put("Generica", "Uscita"))
        .put("spese", JSONArray())
        .put("ricorrenze", JSONObject())
        .put("budget_categorie", JSONObject())
        .put("budget_annuale_categorie", JSONObject())
        .put("pianificate", JSONObject().put("piani", JSONArray()))
        .put(
            "fairshare",
            JSONObject().put("gestore_partecipa", true).put("partecipanti", JSONArray())
        )

    private fun nuovoPf(): JSONObject = JSONObject()
        .put("saldo_fisico", 0.0)
        .put("saldo_data", LocalDate.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy")))
        .put("storico_saldo", JSONArray())
        .put("conti", JSONArray())
        .put("trasferimenti", JSONArray())

    private fun loadPf() {
        val f = File(dir, PF)
        var o: JSONObject? = null
        for (c in listOf(f, File(dir, "$PF.bak"))) {
            if (!c.exists()) continue
            try {
                o = JSONObject(c.readText(Charsets.UTF_8))
                break
            } catch (_: Exception) {
            }
        }
        pf = o ?: nuovoPf()
        if (pf.optJSONArray("conti") == null) pf.put("conti", JSONArray())
        if (pf.optJSONArray("trasferimenti") == null) pf.put("trasferimenti", JSONArray())
    }

    private fun savePf() {
        val es = risparmioAuto()
        scriviPf()
        if (es.db) scriviDb()
    }

    private fun scriviPf() {
        val f = File(dir, PF)
        val tmp = File(dir, "$PF.tmp")
        tmp.writeText(pf.toString(2), Charsets.UTF_8)
        if (f.exists()) {
            try {
                f.copyTo(File(dir, "$PF.bak"), overwrite = true)
            } catch (_: Exception) {
            }
        }
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
        rev++
    }

    private fun load() {
        loadPf()
        val f = File(dir, MAIN)
        var loaded: JSONObject? = null
        for (c in listOf(f, File(dir, "$MAIN.bak"))) {
            if (!c.exists()) continue
            try {
                loaded = JSONObject(c.readText(Charsets.UTF_8))
                break
            } catch (_: Exception) {
            }
        }
        if (loaded == null && f.exists()) {
            try {
                f.copyTo(File(dir, "$MAIN.corrotto"), overwrite = true)
            } catch (_: Exception) {
            }
        }
        db = loaded ?: nuovoDb()
        var dirty = loaded == null && !f.exists()

        if (db.optJSONArray("categorie") == null) {
            db.put("categorie", JSONArray().put("Generica")); dirty = true
        }
        if (db.optJSONObject("categorie_tipi") == null) {
            db.put("categorie_tipi", JSONObject()); dirty = true
        }
        if (db.optJSONArray("spese") == null) {
            db.put("spese", JSONArray()); dirty = true
        }
        if (db.optJSONObject("ricorrenze") == null) {
            db.put("ricorrenze", JSONObject()); dirty = true
        }
        if (pulisciPiani()) dirty = true
        val sp = db.getJSONArray("spese")
        for (i in 0 until sp.length()) {
            val en = sp.optJSONObject(i)?.optJSONArray("entries") ?: continue
            for (j in 0 until en.length()) {
                val e = en.optJSONObject(j) ?: continue
                if (str(e, "id_spesa").isBlank()) {
                    e.put("id_spesa", nuovoId()); dirty = true
                }
            }
        }
        if (dirty) save() else {
            val es = risparmioAuto()
            if (es.db) scriviDb()
            if (es.pf) scriviPf()
        }
    }

    private fun save() {
        applicaRetention()
        val es = risparmioAuto()
        scriviDb()
        if (es.pf) scriviPf()
        Wid.aggiorna()
        if (::appCtx.isInitialized) Allarmi.controlla(appCtx)
    }

    private fun scriviDb() {
        val f = File(dir, MAIN)
        val tmp = File(dir, "$MAIN.tmp")
        tmp.writeText(db.toString(2), Charsets.UTF_8)
        if (f.exists()) {
            try {
                f.copyTo(File(dir, "$MAIN.bak"), overwrite = true)
            } catch (_: Exception) {
            }
        }
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
        rev++
    }

    private fun str(o: JSONObject, k: String): String =
        if (o.isNull(k)) "" else o.optString(k, "")

    private fun nuovoId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    private fun parseData(s: String): LocalDate? =
        try {
            LocalDate.parse(s, DF)
        } catch (_: Exception) {
            null
        }

    private fun toVoce(d: LocalDate, e: JSONObject): Voce {
        val tags = ArrayList<String>()
        e.optJSONArray("hashtag")?.let { a ->
            for (i in 0 until a.length()) tags.add(a.optString(i))
        }
        return Voce(
            id = str(e, "id_spesa"),
            data = d,
            categoria = str(e, "categoria"),
            descrizione = str(e, "descrizione"),
            importo = e.optDouble("importo", 0.0),
            tipo = str(e, "tipo").ifBlank { "Uscita" },
            ora = str(e, "ora"),
            metodo = str(e, "metodo_pagamento"),
            hashtag = tags,
            ricorrente = e.has("id_ricorrenza") && !e.isNull("id_ricorrenza"),
            conto = str(e, "conto"),
            fs = e.optJSONObject("fairshare"),
            idRic = str(e, "id_ricorrenza"),
        )
    }

    fun voci(): List<Voce> {
        val out = ArrayList<Voce>()
        val sp = db.optJSONArray("spese") ?: return out
        for (i in 0 until sp.length()) {
            val day = sp.optJSONObject(i) ?: continue
            val d = parseData(day.optString("date")) ?: continue
            val en = day.optJSONArray("entries") ?: continue
            for (j in 0 until en.length()) {
                val e = en.optJSONObject(j) ?: continue
                out.add(toVoce(d, e))
            }
        }
        return out
    }

    fun fsBlocco(): JSONObject {
        var b = db.optJSONObject("fairshare")
        if (b == null) {
            b = JSONObject().put("gestore_partecipa", true).put("partecipanti", JSONArray())
            db.put("fairshare", b)
        }
        if (b.optJSONArray("partecipanti") == null) b.put("partecipanti", JSONArray())
        return b
    }

    fun fsSalva() = save()

    fun fsImposta(modifiche: List<Pair<String, JSONObject?>>) {
        var m = false
        for ((id, payload) in modifiche) {
            val e = ricercaEntry(id) ?: continue
            if (payload == null) e.remove("fairshare") else e.put("fairshare", payload)
            m = true
        }
        if (m) save()
    }

    fun fsRinomina(vecchio: String, nuovo: String, nomiAlt: List<String>): Int {
        val alt = nomiAlt.filter { it.isNotEmpty() }.toSet().sortedByDescending { it.length }
        val rx = Regex("(PER|CNT|CTP)·(" + alt.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\p{N}_])")
        fun sost(t: String): String = rx.replace(t) { m ->
            if (m.groupValues[2] == vecchio) m.groupValues[1] + "·" + nuovo else m.value
        }
        var n = 0
        val sp = db.optJSONArray("spese") ?: JSONArray()
        for (i in 0 until sp.length()) {
            val en = sp.optJSONObject(i)?.optJSONArray("entries") ?: continue
            for (j in 0 until en.length()) {
                val e = en.optJSONObject(j) ?: continue
                var mod = false
                val d = str(e, "descrizione")
                val d2 = sost(d)
                if (d2 != d) { e.put("descrizione", d2); mod = true }
                val pag = e.optJSONObject("fairshare")?.optJSONObject("pagamenti")
                if (pag != null && pag.has(vecchio)) {
                    val x = pag.get(vecchio)
                    pag.remove(vecchio)
                    pag.put(nuovo, x)
                    mod = true
                }
                if (mod) n++
            }
        }
        val ric = db.optJSONObject("ricorrenze")
        if (ric != null) {
            for (k in ric.keys()) {
                val r = ric.optJSONObject(k) ?: continue
                if (r.has("desc") && !r.isNull("desc")) r.put("desc", sost(r.optString("desc")))
            }
        }
        val piani = db.optJSONObject("pianificate")?.optJSONArray("piani")
        if (piani != null) {
            for (i in 0 until piani.length()) {
                val p = piani.optJSONObject(i) ?: continue
                for (k in listOf("descrizione", "nome")) {
                    if (p.has(k) && !p.isNull(k)) p.put(k, sost(p.optString(k)))
                }
            }
        }
        val parts = fsBlocco().getJSONArray("partecipanti")
        for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optString("nome") == vecchio) p.put("nome", nuovo)
            val soci = p.optJSONArray("soci") ?: continue
            for (j in 0 until soci.length()) if (soci.optString(j) == vecchio) soci.put(j, nuovo)
        }
        save()
        return n
    }

    private fun rimuoviEntry(id: String): JSONObject? {
        val sp = db.getJSONArray("spese")
        for (i in 0 until sp.length()) {
            val day = sp.optJSONObject(i) ?: continue
            val en = day.optJSONArray("entries") ?: continue
            for (j in 0 until en.length()) {
                val e = en.optJSONObject(j) ?: continue
                if (str(e, "id_spesa") == id) {
                    en.remove(j)
                    if (en.length() == 0) sp.remove(i)
                    return e
                }
            }
        }
        return null
    }

    private fun ordinaGiorni() {
        val sp = db.getJSONArray("spese")
        val giorni = ArrayList<JSONObject>()
        for (i in 0 until sp.length()) sp.optJSONObject(i)?.let { giorni.add(it) }
        giorni.sortBy { parseData(it.optString("date")) ?: LocalDate.MIN }
        val nuovo = JSONArray()
        giorni.forEach { nuovo.put(it) }
        db.put("spese", nuovo)
    }

    private fun setOpt(o: JSONObject, k: String, v: String) {
        if (v.isBlank()) o.remove(k) else o.put(k, v)
    }

    var ultimoId: String = ""


    fun salvaVoce(
        id: String?,
        data: LocalDate,
        categoria: String,
        descrizione: String,
        importo: Double,
        tipo: String,
        metodo: String,
        hashtag: List<String>,
        conto: String = "",
    ) {
        val entry: JSONObject? = if (id != null) rimuoviEntry(id) else null
        val e = entry ?: JSONObject()
            .put("id_spesa", nuovoId())
            .put("ora", LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))
        e.put("categoria", categoria)
        e.put("descrizione", descrizione)
        e.put("importo", Math.round(importo * 100.0) / 100.0)
        e.put("tipo", tipo)
        setOpt(e, "metodo_pagamento", metodo)
        setOpt(e, "conto", conto)
        if (hashtag.isEmpty()) e.remove("hashtag") else e.put("hashtag", JSONArray(conCancelletto(hashtag)))

        ultimoId = e.optString("id_spesa")
        inserisciEntry(data, e)
        save()
        if (id == null) contaAzioni(1)
    }

    private fun contaAzioni(n: Int) {
        if (n <= 0 || demoAttiva || !::appCtx.isInitialized) return
        repeat(n) { Gamification.registra(appCtx, "movimento") }
    }

    private fun annullaAzioni(n: Int) {
        if (n <= 0 || demoAttiva || !::appCtx.isInitialized) return
        repeat(n) { Gamification.annulla(appCtx, "movimento") }
    }

    private fun conCancelletto(l: List<String>): List<String> =
        l.map { it.trim().trimStart('#') }.filter { it.isNotEmpty() }.map { "#$it" }

    class NuovaVoce(
        val data: LocalDate,
        val categoria: String,
        val descrizione: String,
        val importo: Double,
        val tipo: String,
        val metodo: String,
        val hashtag: List<String>,
        val conto: String,
    )

    fun salvaVociBlocco(l: List<NuovaVoce>, logTipo: String? = null) {
        if (l.isEmpty()) return
        val ora = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        for (n in l) {
            val e = JSONObject().put("id_spesa", nuovoId()).put("ora", ora)
            e.put("categoria", n.categoria)
            e.put("descrizione", n.descrizione)
            e.put("importo", Math.round(n.importo * 100.0) / 100.0)
            e.put("tipo", n.tipo)
            setOpt(e, "metodo_pagamento", n.metodo)
            setOpt(e, "conto", n.conto)
            if (n.hashtag.isNotEmpty()) e.put("hashtag", JSONArray(conCancelletto(n.hashtag)))
            inserisciEntry(n.data, e)
            if (logTipo != null) ImportLog.scrivi(logTipo, n.data, n.descrizione, n.importo, n.tipo, n.categoria, n.conto, n.metodo, conCancelletto(n.hashtag).joinToString(" "), e.optString("id_spesa"))
        }
        save()
        contaAzioni(l.size)
    }

    fun memoriaCategorie(): JSONObject = try {
        JSONObject(File(dir, "memoria_categorie.json").readText(Charsets.UTF_8))
    } catch (_: Exception) {
        JSONObject()
    }

    fun salvaMemoriaCategorie(m: JSONObject) {
        val f = File(dir, "memoria_categorie.json")
        val tmp = File(dir, "memoria_categorie.json.tmp")
        tmp.writeText(m.toString(2), Charsets.UTF_8)
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun inserisciEntry(data: LocalDate, e: JSONObject) {
        val sp = db.getJSONArray("spese")
        val chiave = data.format(DF)
        var giorno: JSONObject? = null
        for (i in 0 until sp.length()) {
            val d = sp.optJSONObject(i)
            if (d != null && d.optString("date") == chiave) {
                giorno = d
                break
            }
        }
        val g = giorno ?: JSONObject().put("date", chiave).put("entries", JSONArray()).also {
            sp.put(it)
            ordinaGiorni()
        }
        g.getJSONArray("entries").put(e)
    }

    fun elimina(id: String) {
        val esisteva = rimuoviEntry(id) != null
        rimuoviPianiPerSpesa(id)
        save()
        if (esisteva) annullaAzioni(1)
    }

    val BLOCCHI_SYNC = listOf(
        "categorie", "categorie_tipi", "categorie_classi", "categorie_conti_risparmio", "quote_503020",
        "ricorrenze", "budget_categorie", "budget_annuale_categorie", "pianificate",
        "fairshare", "memoria_categorie",
    )

    fun dirDati(): File = dir

    fun syncVoci(): LinkedHashMap<String, Pair<String, JSONObject>> {
        val out = LinkedHashMap<String, Pair<String, JSONObject>>()
        val sp = db.optJSONArray("spese") ?: return out
        for (i in 0 until sp.length()) {
            val day = sp.optJSONObject(i) ?: continue
            val d = day.optString("date")
            val en = day.optJSONArray("entries") ?: continue
            for (j in 0 until en.length()) {
                val e = en.optJSONObject(j) ?: continue
                val id = str(e, "id_spesa")
                if (id.isNotBlank()) out[id] = d to JSONObject(e.toString())
            }
        }
        return out
    }

    fun syncImpostaVoce(data: String, entry: JSONObject) {
        val d = parseData(data) ?: return
        val id = str(entry, "id_spesa")
        if (id.isBlank()) return
        rimuoviEntry(id)
        inserisciEntry(d, JSONObject(entry.toString()))
    }

    fun syncRimuoviVoce(id: String) {
        rimuoviEntry(id)
    }

    fun syncSalva() = save()

    fun syncBlocco(nome: String): Any {
        return when (nome) {
            "categorie" -> JSONArray((db.optJSONArray("categorie") ?: JSONArray()).toString())
            "memoria_categorie" -> try {
                JSONObject(File(dir, "memoria_categorie.json").readText(Charsets.UTF_8))
            } catch (_: Exception) {
                JSONObject()
            }
            "pianificate" -> JSONObject().put(
                "piani", JSONArray((db.optJSONObject("pianificate")?.optJSONArray("piani") ?: JSONArray()).toString())
            )
            "fairshare" -> {
                val b = db.optJSONObject("fairshare")
                JSONObject()
                    .put("gestore_partecipa", b?.optBoolean("gestore_partecipa", true) ?: true)
                    .put("partecipanti", JSONArray((b?.optJSONArray("partecipanti") ?: JSONArray()).toString()))
            }
            else -> JSONObject((db.optJSONObject(nome) ?: JSONObject()).toString())
        }
    }

    fun syncImpostaBlocco(nome: String, v: Any) {
        when (nome) {
            "memoria_categorie" -> {
                val f = File(dir, "memoria_categorie.json")
                val tmp = File(dir, "memoria_categorie.json.tmp")
                tmp.writeText((v as JSONObject).toString(2), Charsets.UTF_8)
                Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            "fairshare" -> {
                val b = fsBlocco()
                val src = v as JSONObject
                b.put("gestore_partecipa", src.optBoolean("gestore_partecipa", true))
                b.put("partecipanti", src.optJSONArray("partecipanti") ?: JSONArray())
            }
            "pianificate" ->
                db.put("pianificate", JSONObject().put("piani", (v as JSONObject).optJSONArray("piani") ?: JSONArray()))
            else -> db.put(nome, v)
        }
    }

    private fun dateRicorrenza(tipo: String, inizio: LocalDate, n: Int): List<LocalDate> {
        val out = ArrayList<LocalDate>()
        for (i in 0 until n) {
            when (tipo) {
                "Ogni giorno" -> out.add(inizio.plusDays(i.toLong()))
                "Ogni mese" -> {
                    val ym = YearMonth.from(inizio).plusMonths(i.toLong())
                    out.add(ym.atDay(minOf(inizio.dayOfMonth, ym.lengthOfMonth())))
                }
                "Ogni anno" -> out.add(inizio.plusYears(i.toLong()))
            }
        }
        return out
    }

    fun ricorrenze(): List<Ric> {
        val o = db.optJSONObject("ricorrenze") ?: return emptyList()
        val oggi = LocalDate.now()
        val out = ArrayList<Ric>()
        val chiavi = o.keys()
        while (chiavi.hasNext()) {
            val id = chiavi.next()
            val r = o.optJSONObject(id) ?: continue
            val date = ArrayList<LocalDate>()
            r.optJSONArray("date_list")?.let { a ->
                for (i in 0 until a.length()) parseData(a.optString(i))?.let { d -> date.add(d) }
            }
            out.add(
                Ric(
                    id = id,
                    tipo = str(r, "tipo"),
                    n = r.optInt("n", date.size),
                    inizio = parseData(str(r, "data_inizio")),
                    fine = date.lastOrNull() ?: parseData(str(r, "data_inizio"))?.let { d ->
                        dateRicorrenza(str(r, "tipo"), d, r.optInt("n", 0)).lastOrNull()
                    },
                    cat = str(r, "cat"),
                    desc = str(r, "desc"),
                    imp = r.optDouble("imp", 0.0),
                    tipoVoce = str(r, "tipo_voce").ifBlank { "Uscita" },
                    metodo = str(r, "metodo_pagamento"),
                    fatte = date.count { !it.isAfter(oggi) },
                    conto = str(r, "conto"),
                    hashtag = r.optJSONArray("hashtag")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList(),
                )
            )
        }
        return out.sortedWith(compareBy<Ric> { it.inizio ?: LocalDate.MAX }.thenBy { it.desc })
    }

    fun creaRicorrenza(
        tipo: String,
        n: Int,
        inizio: LocalDate,
        cat: String,
        descr: String,
        imp: Double,
        tipoVoce: String,
        metodo: String,
        hashtag: List<String>,
        conto: String = "",
    ): Int {
        val date = dateRicorrenza(tipo, inizio, n)
        if (date.isEmpty()) return 0
        val id = UUID.randomUUID().toString()
        val desc = if (descr.isNotBlank()) "RIC· $descr ID:${id.take(8)}" else "RIC· ID:${id.take(8)}"
        val importo = Math.round(imp * 100.0) / 100.0
        val ora = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        for (dt in date) {
            val e = JSONObject()
                .put("id_spesa", nuovoId())
                .put("categoria", cat)
                .put("descrizione", desc)
                .put("importo", importo)
                .put("tipo", tipoVoce)
                .put("id_ricorrenza", id)
                .put("ora", ora)
            setOpt(e, "metodo_pagamento", metodo)
            setOpt(e, "conto", conto)
            if (hashtag.isNotEmpty()) e.put("hashtag", JSONArray(conCancelletto(hashtag)))
            inserisciEntry(dt, e)
        }
        val lista = JSONArray()
        date.forEach { lista.put(it.format(DF)) }
        oggetto("ricorrenze").put(
            id,
            JSONObject()
                .put("tipo", tipo)
                .put("n", n)
                .put("data_inizio", inizio.format(DF))
                .put("cat", cat)
                .put("desc", desc)
                .put("imp", importo)
                .put("tipo_voce", tipoVoce)
                .put("conto", conto)
                .put("metodo_pagamento", metodo)
                .put("hashtag", JSONArray(hashtag))
                .put("date_list", lista)
        )
        save()
        return date.size
    }

    fun fineNuovaRicorrenza(tipo: String, inizio: LocalDate, n: Int): LocalDate? =
        dateRicorrenza(tipo, inizio, n).lastOrNull()

    private fun dateModifica(tipo: String, inizio: LocalDate, n: Int): List<LocalDate> =
        List(n) { i ->
            when (tipo) {
                "Ogni giorno" -> inizio.plusDays(i.toLong())
                "Ogni mese" -> inizio.plusMonths(i.toLong())
                else -> inizio.plusYears(i.toLong())
            }
        }

    private fun dateFinali(
        vecchie: List<LocalDate>, generate: List<LocalDate>, soloFuture: Boolean, oggi: LocalDate,
    ): List<LocalDate> {
        val out = ArrayList<LocalDate>()
        for (i in 0 until maxOf(vecchie.size, generate.size)) {
            if (soloFuture && i < vecchie.size && !vecchie[i].isAfter(oggi)) {
                out.add(vecchie[i])
            } else if (i < generate.size) {
                if (soloFuture && !generate[i].isAfter(oggi)) {
                    if (i < vecchie.size) out.add(vecchie[i])
                } else out.add(generate[i])
            }
        }
        return out
    }

    private fun dateSalvate(r: JSONObject): List<LocalDate> =
        r.optJSONArray("date_list")?.let { a -> (0 until a.length()).mapNotNull { parseData(a.optString(it)) } }
            ?.takeIf { it.isNotEmpty() }
            ?: parseData(str(r, "data_inizio"))?.let { dateRicorrenza(str(r, "tipo"), it, r.optInt("n")) }
            ?: emptyList()

    fun dateDiRicorrenza(id: String): List<LocalDate> =
        db.optJSONObject("ricorrenze")?.optJSONObject(id)?.let { dateSalvate(it) } ?: emptyList()

    fun prolungaRicorrenza(id: String, quante: Int, importo: Double): Int {
        val r = db.optJSONObject("ricorrenze")?.optJSONObject(id) ?: return 0
        val inizio = parseData(str(r, "data_inizio")) ?: return 0
        val vecchie = dateSalvate(r)
        val ultima = vecchie.lastOrNull() ?: return 0
        val oggi = LocalDate.now()
        var n = vecchie.size
        var nuove = emptyList<LocalDate>()
        while (nuove.size < quante && n < 20000) {
            n += quante
            nuove = dateRicorrenza(str(r, "tipo"), inizio, n).filter { it.isAfter(ultima) && !it.isBefore(oggi) }
        }
        nuove = nuove.take(quante)
        val imp = Math.round(importo * 100.0) / 100.0
        val conto = str(r, "conto").ifEmpty {
            voci().filter { it.idRic == id }.maxByOrNull { it.data }?.conto.orEmpty()
        }
        for (d in nuove) {
            val e = JSONObject()
                .put("id_spesa", nuovoId())
                .put("categoria", str(r, "cat"))
                .put("descrizione", str(r, "desc"))
                .put("importo", imp)
                .put("tipo", str(r, "tipo_voce").ifBlank { "Uscita" })
                .put("id_ricorrenza", id)
            setOpt(e, "metodo_pagamento", str(r, "metodo_pagamento"))
            setOpt(e, "conto", conto)
            r.optJSONArray("hashtag")?.let { if (it.length() > 0) e.put("hashtag", JSONArray(it.toString())) }
            inserisciEntry(d, e)
        }
        val tutte = vecchie + nuove
        r.put("imp", imp).put("n", tutte.size).put("date_list", JSONArray(tutte.map { it.format(DF) }))
        save()
        return nuove.size
    }

    private fun calendarioCambiato(r: JSONObject, tipo: String, n: Int, inizio: LocalDate): Boolean =
        tipo != str(r, "tipo") || n != r.optInt("n") || inizio.format(DF) != str(r, "data_inizio")

    fun fineModificata(id: String, tipo: String, n: Int, inizio: LocalDate, soloFuture: Boolean): LocalDate? {
        val r = db.optJSONObject("ricorrenze")?.optJSONObject(id) ?: return null
        val vecchie = dateSalvate(r)
        if (!calendarioCambiato(r, tipo, n, inizio)) return vecchie.lastOrNull()
        return dateFinali(vecchie, dateModifica(tipo, inizio, n), soloFuture, LocalDate.now()).lastOrNull()
    }

    fun modificaRicorrenza(
        id: String,
        tipo: String,
        n: Int,
        inizio: LocalDate,
        cat: String,
        descr: String,
        imp: Double,
        tipoVoce: String,
        metodo: String,
        hashtag: List<String>,
        conto: String,
        soloFuture: Boolean,
    ) {
        val r = db.optJSONObject("ricorrenze")?.optJSONObject(id) ?: return
        val oggi = LocalDate.now()
        val vecchie = dateSalvate(r)
        val vecchiaDesc = str(r, "desc")
        val suffisso = "ID:" + id.take(8)
        val vecchioTesto = vecchiaDesc.replace("RIC·", "").replace(suffisso, "").trim()
        val desc = if (descr == vecchioTesto) vecchiaDesc
        else listOf("RIC·", descr, suffisso).filter { it.isNotEmpty() }.joinToString(" ")
        val importo = Math.round(imp * 100.0) / 100.0
        val tag = conCancelletto(hashtag)
        val vecchiTag = conCancelletto(
            r.optJSONArray("hashtag")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList()
        )
        val cambiaCat = cat != str(r, "cat")
        val cambiaDesc = desc != vecchiaDesc
        val cambiaImp = importo != r.optDouble("imp", 0.0)
        val cambiaTipo = tipoVoce != str(r, "tipo_voce")
        val cambiaConto = conto != str(r, "conto")
        val cambiaMetodo = metodo != str(r, "metodo_pagamento")
        val cambiaTag = tag != vecchiTag
        val cambiato = calendarioCambiato(r, tipo, n, inizio)
        val generate = if (cambiato) dateModifica(tipo, inizio, n) else emptyList()
        val finali = if (cambiato) dateFinali(vecchie, generate, soloFuture, oggi) else vecchie
        val indice = vecchie.withIndex().associate { it.value to it.index }

        val sp = db.getJSONArray("spese")
        val voci = ArrayList<Pair<LocalDate, JSONObject>>()
        for (i in 0 until sp.length()) {
            val g = sp.optJSONObject(i) ?: continue
            val d = parseData(g.optString("date")) ?: continue
            val en = g.optJSONArray("entries") ?: continue
            for (j in 0 until en.length()) {
                val e = en.optJSONObject(j) ?: continue
                if (str(e, "id_ricorrenza") == id) voci.add(d to e)
            }
        }

        var tolte = 0
        for ((data, e) in voci) {
            if (soloFuture && !data.isAfter(oggi)) continue
            if (cambiaCat) e.put("categoria", cat)
            if (cambiaDesc) e.put("descrizione", desc)
            if (cambiaImp) e.put("importo", importo)
            if (cambiaTipo) e.put("tipo", tipoVoce)
            if (cambiaConto) setOpt(e, "conto", conto)
            if (cambiaMetodo) setOpt(e, "metodo_pagamento", metodo)
            if (cambiaTag) {
                if (tag.isEmpty()) e.remove("hashtag") else e.put("hashtag", JSONArray(tag))
            }
            val i = indice[data]
            if (!cambiato || i == null) continue
            var nuova = generate.getOrNull(i)
            if (nuova != null && soloFuture && !nuova.isAfter(oggi)) nuova = data
            if (nuova == data) continue
            staccaEntry(data, e)
            if (nuova != null) inserisciEntry(nuova, e)
            else {
                rimuoviPianiPerSpesa(str(e, "id_spesa"))
                tolte++
            }
        }

        if (cambiato) {
            for (d in finali.drop(vecchie.size)) {
                val e = JSONObject()
                    .put("id_spesa", nuovoId())
                    .put("categoria", cat)
                    .put("descrizione", desc)
                    .put("importo", importo)
                    .put("tipo", tipoVoce)
                    .put("id_ricorrenza", id)
                setOpt(e, "metodo_pagamento", metodo)
                setOpt(e, "conto", conto)
                if (tag.isNotEmpty()) e.put("hashtag", JSONArray(tag))
                inserisciEntry(d, e)
            }
        }

        r.put("tipo", tipo)
            .put("n", finali.size)
            .put("data_inizio", inizio.format(DF))
            .put("cat", cat)
            .put("desc", desc)
            .put("imp", importo)
            .put("tipo_voce", tipoVoce)
            .put("conto", conto)
            .put("metodo_pagamento", metodo)
            .put("hashtag", JSONArray(tag))
            .put("date_list", JSONArray(finali.map { it.format(DF) }))
        save()
        annullaAzioni(tolte)
    }

    private fun staccaEntry(data: LocalDate, e: JSONObject) {
        val sp = db.getJSONArray("spese")
        val chiave = data.format(DF)
        for (i in sp.length() - 1 downTo 0) {
            val g = sp.optJSONObject(i) ?: continue
            if (g.optString("date") != chiave) continue
            val en = g.optJSONArray("entries") ?: continue
            for (j in en.length() - 1 downTo 0) {
                if (en.optJSONObject(j) === e) en.remove(j)
            }
            if (en.length() == 0) sp.remove(i)
        }
    }

    fun eliminaRicorrenza(id: String): Int {
        var tolte = 0
        val sp = db.getJSONArray("spese")
        var i = sp.length() - 1
        while (i >= 0) {
            val en = sp.optJSONObject(i)?.optJSONArray("entries")
            if (en != null) {
                var j = en.length() - 1
                while (j >= 0) {
                    val e = en.optJSONObject(j)
                    if (e != null && str(e, "id_ricorrenza") == id) {
                        rimuoviPianiPerSpesa(str(e, "id_spesa"))
                        en.remove(j)
                        tolte++
                    }
                    j--
                }
                if (en.length() == 0) sp.remove(i)
            }
            i--
        }
        db.optJSONObject("ricorrenze")?.remove(id)
        save()
        annullaAzioni(tolte)
        return tolte
    }

    private fun parseIso(s: String): LocalDate? =
        try {
            LocalDate.parse(s)
        } catch (_: Exception) {
            null
        }

    private fun arrayPiani(): JSONArray {
        val blocco = oggetto("pianificate")
        return blocco.optJSONArray("piani") ?: JSONArray().also { blocco.put("piani", it) }
    }

    private fun pulisciPiani(): Boolean {
        val a = db.optJSONObject("pianificate")?.optJSONArray("piani") ?: return false
        val oggi = YearMonth.now()
        var tolti = false
        var i = a.length() - 1
        while (i >= 0) {
            val sc = a.optJSONObject(i)?.let { parseIso(str(it, "data_scadenza")) }
            if (sc != null && !YearMonth.from(sc).isAfter(oggi)) {
                a.remove(i)
                tolti = true
            }
            i--
        }
        return tolti
    }

    private fun rimuoviPianiPerSpesa(idSpesa: String) {
        if (idSpesa.isBlank()) return
        val a = db.optJSONObject("pianificate")?.optJSONArray("piani") ?: return
        var i = a.length() - 1
        while (i >= 0) {
            if (a.optJSONObject(i)?.let { str(it, "id_spesa_collegata") } == idSpesa) a.remove(i)
            i--
        }
    }

    fun piani(): List<Piano> {
        val a = db.optJSONObject("pianificate")?.optJSONArray("piani") ?: return emptyList()
        val out = ArrayList<Piano>()
        for (i in 0 until a.length()) {
            val p = a.optJSONObject(i) ?: continue
            val ini = parseIso(str(p, "inizio")) ?: continue
            val sc = parseIso(str(p, "data_scadenza")) ?: continue
            out.add(
                Piano(
                    id = str(p, "id"),
                    nome = str(p, "nome").ifBlank { str(p, "categoria") },
                    categoria = str(p, "categoria"),
                    importoTotale = p.optDouble("importo_totale", 0.0),
                    inizio = ini,
                    scadenza = sc,
                    idSpesa = str(p, "id_spesa_collegata"),
                    descrizione = str(p, "descrizione"),
                )
            )
        }
        return out.sortedBy { it.scadenza }
    }

    fun mesiCoperti(p: Piano): List<YearMonth> {
        val out = ArrayList<YearMonth>()
        var ym = YearMonth.from(p.inizio)
        val fine = YearMonth.from(p.scadenza)
        while (ym.isBefore(fine)) {
            out.add(ym)
            ym = ym.plusMonths(1)
        }
        return out
    }

    fun quoteMensili(totale: Double, mesi: Int): List<Double> {
        if (mesi <= 0) return emptyList()
        val base = Math.round(totale / mesi * 100.0) / 100.0
        val q = MutableList(mesi) { base }
        val diff = Math.round((totale - base * mesi) * 100.0) / 100.0
        q[mesi - 1] = Math.round((q[mesi - 1] + diff) * 100.0) / 100.0
        return q
    }

    fun quotaMese(p: Piano, ym: YearMonth): Double? {
        val mesi = mesiCoperti(p)
        val idx = mesi.indexOf(ym)
        if (idx < 0) return null
        return quoteMensili(p.importoTotale, mesi.size)[idx]
    }

    fun promemoriaMese(ym: YearMonth): List<Pair<Piano, Double>> =
        piani().mapNotNull { p -> quotaMese(p, ym)?.let { q -> p to q } }

    fun mesiMassimi(d: LocalDate): Int {
        val oggi = LocalDate.now()
        if (!d.isAfter(oggi)) return 0
        val m = (d.year - oggi.year) * 12 + (d.monthValue - oggi.monthValue)
        return minOf(m, 36).coerceAtLeast(0)
    }

    fun pianoPerSpesa(idSpesa: String): Piano? = piani().firstOrNull { it.idSpesa == idSpesa }

    fun creaPiano(idSpesa: String, mesi: Int): Boolean {
        val v = voci().firstOrNull { it.id == idSpesa } ?: return false
        val max = mesiMassimi(v.data)
        if (max < 1 || pianoPerSpesa(idSpesa) != null) return false
        val n = mesi.coerceIn(1, max)
        val inizio = YearMonth.from(v.data).minusMonths(n.toLong()).atDay(1)
        val originale = ricercaEntry(idSpesa)
        val piano = JSONObject()
            .put("id", nuovoId())
            .put("nome", v.descrizione.trim().ifBlank { v.categoria })
            .put("descrizione", v.descrizione.trim())
            .put("categoria", v.categoria)
            .put("conto", originale?.let { str(it, "conto") } ?: "")
            .put("hashtag", JSONArray(v.hashtag))
            .put("metodo_pagamento", v.metodo)
            .put("importo_totale", v.importo)
            .put("data_scadenza", v.data.toString())
            .put("inizio", inizio.toString())
            .put("mesi", n)
            .put("quota", quoteMensili(v.importo, n)[0])
            .put("id_spesa_collegata", idSpesa)
            .put("creato_il", LocalDate.now().toString())
        arrayPiani().put(piano)
        save()
        return true
    }

    private fun ricercaEntry(id: String): JSONObject? {
        val sp = db.optJSONArray("spese") ?: return null
        for (i in 0 until sp.length()) {
            val en = sp.optJSONObject(i)?.optJSONArray("entries") ?: continue
            for (j in 0 until en.length()) {
                val e = en.optJSONObject(j) ?: continue
                if (str(e, "id_spesa") == id) return e
            }
        }
        return null
    }

    fun eliminaPiano(id: String) {
        val a = arrayPiani()
        var i = a.length() - 1
        while (i >= 0) {
            if (a.optJSONObject(i)?.let { str(it, "id") } == id) a.remove(i)
            i--
        }
        save()
    }

    fun ricalcolaPiano(id: String): Boolean {
        val piano = piani().firstOrNull { it.id == id } ?: return false
        val v = voci().firstOrNull { it.id == piano.idSpesa } ?: return false
        val a = arrayPiani()
        for (i in 0 until a.length()) {
            val p = a.optJSONObject(i) ?: continue
            if (str(p, "id") != id) continue
            val n = mesiCoperti(piano).size.coerceAtLeast(1)
            p.put("importo_totale", v.importo)
            p.put("quota", quoteMensili(v.importo, n)[0])
            p.remove("_importo_confermato")
            save()
            return true
        }
        return false
    }

    class Suggerimento(val categoria: String, val tipo: String)

    class SmartCatIdx(val voci: List<Triple<String, Double, Int>>)

    fun smartCatIndice(): SmartCatIdx {
        val unAnnoFa = LocalDate.now().minusDays(365)
        val esistenti = categorie().toSet()
        val mappa = LinkedHashMap<String, Int>()
        for (v in voci()) {
            if (v.data.isBefore(unAnnoFa)) continue
            val cat = v.categoria
            if (cat.isBlank() || cat == "Categoria Rimossa" || cat !in esistenti) continue
            val imp = Math.round(v.importo * 100.0) / 100.0
            val k = cat + "|" + imp
            mappa[k] = (mappa[k] ?: 0) + 1
        }
        val out = ArrayList<Triple<String, Double, Int>>()
        for ((k, f) in mappa) {
            val i = k.lastIndexOf('|')
            val imp = k.substring(i + 1).toDoubleOrNull() ?: continue
            out.add(Triple(k.substring(0, i), imp, f))
        }
        return SmartCatIdx(out)
    }

    fun smartCat(idx: SmartCatIdx, importo: Double): Suggerimento? {
        var migliore = Double.POSITIVE_INFINITY
        var cat: String? = null
        for ((c, imp, freq) in idx.voci) {
            if (abs(imp - importo) < 0.01) {
                val p = -2000.0 - freq
                if (p < migliore) { migliore = p; cat = c }
            }
        }
        if (migliore > -1000.0) {
            for ((c, imp, freq) in idx.voci) {
                val diff = abs(imp - importo)
                val p = when {
                    diff <= 0.05 -> -1000.0 - freq + diff * 10
                    diff <= importo * 0.02 -> diff - freq * 2
                    diff <= smartCatToll -> diff - freq
                    else -> continue
                }
                if (p < migliore) { migliore = p; cat = c }
            }
        }
        val c = cat ?: return null
        return Suggerimento(c, db.optJSONObject("categorie_tipi")?.optString(c, "Uscita")?.ifBlank { "Uscita" } ?: "Uscita")
    }

    fun categorie(): List<String> {
        val a = db.optJSONArray("categorie") ?: return emptyList()
        return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
    }

    fun tipoCategoria(c: String): String =
        db.optJSONObject("categorie_tipi")?.optString(c, "Uscita") ?: "Uscita"

    private fun numMap(k: String, c: String): Double {
        val o = db.optJSONObject(k) ?: return 0.0
        return if (o.isNull(c)) 0.0 else o.optDouble(c, 0.0)
    }

    fun budgetMensile(c: String): Double = numMap("budget_categorie", c)

    fun budgetAnnuo(c: String): Double = numMap("budget_annuale_categorie", c)

    fun classe(c: String): String = db.optJSONObject("categorie_classi")?.optString(c, "") ?: ""

    class QuoteTarget(val bisogni: Int, val desideri: Int, val risparmio: Int) {
        fun testo(): String = "Bisogni ≤ $bisogni% · Desideri ≤ $desideri% · Risparmio ≥ $risparmio%"
    }

    fun quoteTarget(): QuoteTarget {
        val o = db.optJSONObject("quote_503020")
        if (o != null) {
            val b = o.optInt("Bisogni", -1)
            val d = o.optInt("Desideri", -1)
            val r = o.optInt("Risparmio", -1)
            if (b in 0..100 && d in 0..100 && r in 0..100 && b + d + r == 100) return QuoteTarget(b, d, r)
        }
        return QuoteTarget(50, 30, 20)
    }

    private fun oggetto(k: String): JSONObject =
        db.optJSONObject(k) ?: JSONObject().also { db.put(k, it) }

    fun salvaCategoria(c: String, mensile: Double, annuo: Double, classe: String) {
        val m = Math.round(mensile * 100.0) / 100.0
        val a = Math.round(annuo * 100.0) / 100.0
        if (m > 0.0) oggetto("budget_categorie").put(c, m) else db.optJSONObject("budget_categorie")?.remove(c)
        if (a > 0.0) oggetto("budget_annuale_categorie").put(c, a)
        else db.optJSONObject("budget_annuale_categorie")?.remove(c)
        if (classe.isNotBlank()) oggetto("categorie_classi").put(c, classe)
        else db.optJSONObject("categorie_classi")?.remove(c)
        save()
    }

    class Quote(
        val entrate: Double,
        val bisogni: Double,
        val desideri: Double,
        val risparmio: Double,
        val nonAssegnate: Double,
    )

    fun calcola503020(periodo: List<Voce>): Quote {
        val netto = HashMap<String, Double>()
        for (v in periodo) {
            val imp = if (v.tipo.trim().equals("Entrata", ignoreCase = true)) -v.importo else v.importo
            netto[v.categoria] = (netto[v.categoria] ?: 0.0) + imp
        }
        var entrate = 0.0
        var b = 0.0
        var d = 0.0
        var r = 0.0
        var na = 0.0
        for ((cat, tot) in netto) {
            val n = Math.round(tot * 100.0) / 100.0
            when (classe(cat)) {
                "Bisogni" -> b += n
                "Desideri" -> d += n
                "Risparmio" -> r += n
                else -> {
                    if (n < 0) {
                        entrate += -n
                    } else if (n > 0) {
                        na += n
                    }
                }
            }
        }
        return Quote(entrate, b, d, r, na)
    }

    fun salvaQuoteTarget(b: Int, d: Int, r: Int): String? {
        if (b !in 0..100 || d !in 0..100 || r !in 0..100) return "Ogni percentuale deve essere tra 0 e 100"
        if (b + d + r != 100) return "Le tre percentuali devono sommare 100 (ora " + (b + d + r) + ")"
        db.put("quote_503020", JSONObject().put("Bisogni", b).put("Desideri", d).put("Risparmio", r))
        save()
        return null
    }

    class ProstaQuote(val bisogni: Int, val desideri: Int, val risparmio: Int, val nota: String)

    fun proponiQuoteTarget(nMesi: Int = 6, passo: Int = 2): ProstaQuote? {
        val tutte = voci()
        var totE = 0.0
        var totB = 0.0
        var totS = 0.0
        var totNa = 0.0
        var usati = 0
        var ym = YearMonth.now()
        for (i in 0 until nMesi) {
            ym = ym.minusMonths(1)
            val q = calcola503020(tutte.filter { YearMonth.from(it.data) == ym })
            if (q.entrate <= 0) continue
            usati++
            totE += q.entrate
            totB += q.bisogni
            totS += q.desideri + q.nonAssegnate
            totNa += q.nonAssegnate
        }
        if (usati == 0 || totE <= 0) return null
        var b = Math.round(totB / totE * 100).toInt().coerceIn(0, 100)
        val d0 = Math.round(totS / totE * 100).toInt().coerceAtLeast(0)
        val ora = maxOf(0, 100 - b - d0)
        val r = minOf(100, ora + passo)
        b = minOf(b, 100 - r)
        val d = 100 - b - r
        var nota = "Media di $usati mesi: oggi ti restano circa $ora%"
        if (totNa > 0) nota += "\nSpese senza classe contate nei Desideri: " + Math.round(totNa / totE * 100) + "%"
        return ProstaQuote(b, d, r, nota)
    }

    fun aggiungiCategoria(nome: String, tipo: String): Boolean {
        val n = nome.trim()
        if (n.isEmpty() || categorie().any { it.equals(n, ignoreCase = true) }) return false
        db.getJSONArray("categorie").put(n)
        db.getJSONObject("categorie_tipi").put(n, tipo)
        save()
        return true
    }

    fun eliminaCategoria(nome: String): Boolean {
        if (voci().any { it.categoria == nome }) return false
        val a = db.getJSONArray("categorie")
        for (i in 0 until a.length()) {
            if (a.optString(i) == nome) {
                a.remove(i)
                break
            }
        }
        for (k in listOf(
            "categorie_tipi", "categorie_classi", "categorie_conti_risparmio",
            "budget_categorie", "budget_annuale_categorie"
        )) {
            db.optJSONObject(k)?.remove(nome)
        }
        save()
        return true
    }

    fun operazioniPerCategoria(): Map<String, Int> = voci().groupingBy { it.categoria }.eachCount()

    private fun rimuoviCategoria(nome: String) {
        val a = db.getJSONArray("categorie")
        for (i in 0 until a.length()) {
            if (a.optString(i) == nome) {
                a.remove(i)
                break
            }
        }
        for (k in listOf(
            "categorie_tipi", "categorie_classi", "categorie_conti_risparmio",
            "budget_categorie", "budget_annuale_categorie"
        )) {
            db.optJSONObject(k)?.remove(nome)
        }
    }

    fun categorieVuote(): List<String> {
        val usate = HashSet<String>()
        voci().forEach { usate.add(it.categoria) }
        db.optJSONObject("ricorrenze")?.let { r ->
            for (id in r.keys()) r.optJSONObject(id)?.let { usate.add(str(it, "cat")) }
        }
        db.optJSONObject("pianificate")?.optJSONArray("piani")?.let { pa ->
            for (i in 0 until pa.length()) pa.optJSONObject(i)?.let { usate.add(str(it, "categoria")) }
        }
        return categorie().filter { it != "Generica" && it !in usate }
    }

    fun eliminaCategorieVuote(nomi: List<String>): Int {
        val ok = categorieVuote().toSet()
        var n = 0
        for (c in nomi) {
            if (c in ok) {
                rimuoviCategoria(c)
                n++
            }
        }
        if (n > 0) save()
        return n
    }

    fun spostaCategorie(origini: List<String>, dest: String, eliminaOrigini: Boolean): Pair<Int, String?> {
        val da = origini.filter { it != dest }.toSet()
        if (da.isEmpty()) return 0 to "Scegli almeno una categoria di origine diversa dalla destinazione"
        if (categorie().none { it == dest }) return 0 to "Categoria di destinazione non trovata"
        val tipoDest = tipoCategoria(dest)
        var n = 0
        val sp = db.optJSONArray("spese")
        if (sp != null) {
            for (i in 0 until sp.length()) {
                val en = sp.optJSONObject(i)?.optJSONArray("entries") ?: continue
                for (j in 0 until en.length()) {
                    val e = en.optJSONObject(j) ?: continue
                    if (str(e, "categoria") in da) {
                        e.put("categoria", dest)
                        e.put("tipo", tipoDest)
                        n++
                    }
                }
            }
        }
        db.optJSONObject("ricorrenze")?.let { r ->
            for (id in r.keys()) {
                val o = r.optJSONObject(id) ?: continue
                if (str(o, "cat") in da) {
                    o.put("cat", dest)
                    if (o.has("tipo")) o.put("tipo", tipoDest)
                }
            }
        }
        db.optJSONObject("pianificate")?.optJSONArray("piani")?.let { pa ->
            for (i in 0 until pa.length()) {
                val o = pa.optJSONObject(i) ?: continue
                if (str(o, "categoria") in da) o.put("categoria", dest)
            }
        }
        if (eliminaOrigini) for (c in da) if (c != "Generica") rimuoviCategoria(c)
        save()
        return n to null
    }

    fun conti(): List<Conto> {
        val a = pf.optJSONArray("conti") ?: return emptyList()
        val out = ArrayList<Conto>()
        for (i in 0 until a.length()) {
            val c = a.optJSONObject(i) ?: continue
            out.add(
                Conto(
                    id = str(c, "id"),
                    nome = str(c, "nome"),
                    tipo = str(c, "tipo").ifBlank { "altro" },
                    saldoIniziale = c.optDouble("saldo", 0.0),
                    principale = c.optBoolean("principale", false),
                    iban = str(c, "iban"),
                    note = str(c, "note"),
                )
            )
        }
        return out
    }

    fun contoPrincipale(): Conto? = conti().firstOrNull { it.principale }

    private val MARKER_SPESE = setOf("__spese__", "Contabilità")

    private fun trasfOk(t: JSONObject) = !t.optBoolean("virtuale", false) &&
        t.optString("da") !in MARKER_SPESE && t.optString("a") !in MARKER_SPESE

    fun trasferimenti(): List<Trasf> {
        val a = pf.optJSONArray("trasferimenti") ?: return emptyList()
        val out = ArrayList<Trasf>()
        for (i in 0 until a.length()) {
            val t = a.optJSONObject(i) ?: continue
            if (!trasfOk(t)) continue
            val d = parseData(str(t, "data")) ?: continue
            out.add(
                Trasf(
                    id = str(t, "id"), data = d, da = str(t, "da"), a = str(t, "a"),
                    importo = t.optDouble("importo", 0.0), note = str(t, "note"),
                    idRicorrenza = str(t, "id_ricorrenza"),
                    auto = t.optBoolean("auto_risparmio", false),
                )
            )
        }
        return out.sortedByDescending { it.data }
    }

    fun saldoEffettivo(c: Conto): Double {
        val oggi = LocalDate.now()
        var saldo = c.saldoIniziale
        for (v in voci()) {
            if (v.data.isAfter(oggi) || v.conto != c.nome) continue
            saldo += if (v.tipo == "Entrata") v.importo else -v.importo
        }
        for (t in trasferimenti()) {
            if (t.data.isAfter(oggi)) continue
            val imp = Math.round(t.importo * 100.0) / 100.0
            if (t.da == c.id) saldo -= imp else if (t.a == c.id) saldo += imp
        }
        return saldo
    }

    private fun nuovoIdPf(prefisso: String, a: JSONArray): String {
        val usati = HashSet<String>()
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { usati.add(str(it, "id")) }
        var n = 1
        while ("$prefisso$n" in usati) n++
        return "$prefisso$n"
    }

    fun salvaConto(
        id: String?, nome: String, tipo: String, saldo: Double,
        principale: Boolean, iban: String, note: String,
    ): String? {
        val n = nome.trim()
        if (n.isEmpty()) return "Inserisci il nome del conto"
        val a = pf.getJSONArray("conti")
        for (i in 0 until a.length()) {
            val c = a.optJSONObject(i) ?: continue
            if (str(c, "nome").equals(n, ignoreCase = true) && str(c, "id") != id) {
                return "Esiste già un conto con questo nome"
            }
        }
        val t = if (tipo in TIPI_CONTO) tipo else "altro"
        val s = Math.round(saldo * 100.0) / 100.0
        var vecchioNome: String? = null
        if (id == null && a.length() >= MAX_CONTI) return "Non puoi avere più di $MAX_CONTI conti"
        if (principale) {
            for (i in 0 until a.length()) a.optJSONObject(i)?.put("principale", false)
        }
        if (id != null) {
            for (i in 0 until a.length()) {
                val c = a.optJSONObject(i) ?: continue
                if (str(c, "id") != id) continue
                vecchioNome = str(c, "nome")
                c.put("nome", n).put("tipo", t).put("saldo", s).put("principale", principale)
                    .put("iban", iban.trim()).put("note", note.trim().take(20))
            }
        } else {
            a.put(
                JSONObject().put("id", nuovoIdPf("c", a)).put("nome", n).put("tipo", t).put("saldo", s)
                    .put("principale", principale).put("iban", iban.trim()).put("note", note.trim().take(20))
            )
        }
        if (vecchioNome != null && vecchioNome != n) {
            val sp = db.getJSONArray("spese")
            for (i in 0 until sp.length()) {
                val en = sp.optJSONObject(i)?.optJSONArray("entries") ?: continue
                for (j in 0 until en.length()) {
                    val e = en.optJSONObject(j) ?: continue
                    if (str(e, "conto") == vecchioNome) e.put("conto", n)
                }
            }
            save()
        }
        savePf()
        return null
    }

    fun eliminaConto(id: String) {
        val t = pf.getJSONArray("trasferimenti")
        var i = t.length() - 1
        while (i >= 0) {
            val o = t.optJSONObject(i)
            if (o != null && (str(o, "da") == id || str(o, "a") == id)) t.remove(i)
            i--
        }
        val a = pf.getJSONArray("conti")
        i = a.length() - 1
        while (i >= 0) {
            if (a.optJSONObject(i)?.let { str(it, "id") } == id) a.remove(i)
            i--
        }
        savePf()
    }

    fun salvaTrasferimento(
        id: String?, data: LocalDate, da: String, a: String, importo: Double, note: String,
    ): String? {
        if (da.isBlank() || a.isBlank() || da == a) return "Scegli due conti diversi"
        if (importo <= 0.0) return "Importo non valido"
        val imp = Math.round(importo * 100.0) / 100.0
        val lista = pf.getJSONArray("trasferimenti")
        if (id != null) {
            for (i in 0 until lista.length()) {
                val t = lista.optJSONObject(i) ?: continue
                if (str(t, "id") != id) continue
                t.put("data", data.format(DF)).put("da", da).put("a", a)
                    .put("importo", imp).put("note", note.trim().take(20))
            }
        } else {
            lista.put(
                JSONObject().put("id", nuovoIdPf("t", lista)).put("data", data.format(DF))
                    .put("da", da).put("a", a).put("importo", imp).put("note", note.trim().take(20))
            )
        }
        savePf()
        return null
    }

    fun eliminaTrasferimento(id: String, intera: Boolean) {
        val lista = pf.getJSONArray("trasferimenti")
        var ric = ""
        for (i in 0 until lista.length()) {
            val t = lista.optJSONObject(i) ?: continue
            if (str(t, "id") == id) ric = str(t, "id_ricorrenza")
        }
        var i = lista.length() - 1
        while (i >= 0) {
            val t = lista.optJSONObject(i)
            if (t != null && (str(t, "id") == id || (intera && ric.isNotEmpty() && str(t, "id_ricorrenza") == ric))) {
                lista.remove(i)
            }
            i--
        }
        savePf()
    }

    private class EsitoRisp(var db: Boolean = false, var pf: Boolean = false)

    private var inRisparmio = false

    private fun risparmioAuto(): EsitoRisp {
        val es = EsitoRisp()
        if (inRisparmio) return es
        inRisparmio = true
        try {
            sincronizzaRisparmio(es)
        } catch (_: Exception) {
        } finally {
            inRisparmio = false
        }
        return es
    }

    private fun rimuoviOggetto(a: JSONArray, o: JSONObject): Boolean {
        for (i in 0 until a.length()) if (a.opt(i) === o) { a.remove(i); return true }
        return false
    }

    private fun sincronizzaRisparmio(es: EsitoRisp) {
        val conti = pf.optJSONArray("conti") ?: return
        val trasf = pf.optJSONArray("trasferimenti") ?: return
        val sp = db.optJSONArray("spese") ?: return
        val idANome = HashMap<String, String>()
        for (i in 0 until conti.length()) conti.optJSONObject(i)?.let { idANome[str(it, "id")] = str(it, "nome") }
        val nomeAId = HashMap<String, String>()
        for ((k, v) in idANome) nomeAId[v] = k
        val classi = db.optJSONObject("categorie_classi")
        val dest = db.optJSONObject("categorie_conti_risparmio")

        val auto = HashMap<String, JSONObject>()
        for (i in 0 until trasf.length()) {
            val t = trasf.optJSONObject(i) ?: continue
            if (t.optBoolean("auto_risparmio", false) && str(t, "id_spesa").isNotBlank()) auto[str(t, "id_spesa")] = t
        }
        if (auto.isEmpty() && (dest == null || dest.length() == 0)) return

        val idVisti = HashSet<String>()
        for (i in 0 until trasf.length()) {
            val t = trasf.optJSONObject(i) ?: continue
            if (!idVisti.add(str(t, "id"))) {
                t.put("id", nuovoIdPf("t", trasf))
                idVisti.add(str(t, "id"))
                es.pf = true
            }
        }

        val visti = HashSet<String>()
        val esistenti = HashSet<String>()
        for (i in 0 until sp.length()) {
            val day = sp.optJSONObject(i) ?: continue
            val d = parseData(day.optString("date"))
            val en = day.optJSONArray("entries") ?: continue
            for (j in 0 until en.length()) {
                val e = en.optJSONObject(j) ?: continue
                val idsp = str(e, "id_spesa")
                if (idsp.isBlank()) continue
                esistenti.add(idsp)
                if (d == null) continue
                val cat = str(e, "categoria")
                val destId = dest?.optString(cat, "") ?: ""
                val tipo = str(e, "tipo").ifBlank { "Uscita" }.trim().lowercase().replaceFirstChar { it.uppercase() }
                val eleggibile = tipo == "Uscita" && classi?.optString(cat, "") == "Risparmio" &&
                    destId.isNotBlank() && destId in idANome
                val t = auto[idsp]
                if (!eleggibile) {
                    if (t != null) {
                        val da = str(t, "da")
                        if (str(e, "conto").isBlank() && da in idANome) {
                            e.put("conto", idANome[da] ?: "")
                            es.db = true
                        }
                        if (rimuoviOggetto(trasf, t)) es.pf = true
                    }
                    continue
                }
                val conto = str(e, "conto")
                val src = if (conto.isNotBlank()) nomeAId[conto] else t?.let { str(it, "da") }
                if (src.isNullOrBlank() || src == destId || src !in idANome) continue
                val dataS = d.format(DF)
                val imp = Math.round(e.optDouble("importo", 0.0) * 100.0) / 100.0
                val descr = str(e, "descrizione")
                val nota = if (descr.isNotEmpty()) ("Risparmio: $descr").trim().take(60) else "Risparmio"
                if (t == null) {
                    val nuovo = JSONObject().put("id", nuovoIdPf("t", trasf)).put("data", dataS).put("da", src)
                        .put("a", destId).put("importo", imp).put("note", nota)
                        .put("auto_risparmio", true).put("id_spesa", idsp)
                    trasf.put(nuovo)
                    auto[idsp] = nuovo
                    es.pf = true
                } else if (str(t, "data") != dataS || str(t, "da") != src || str(t, "a") != destId ||
                    abs(t.optDouble("importo", 0.0) - imp) > 1e-9 || str(t, "note") != nota
                ) {
                    t.put("data", dataS).put("da", src).put("a", destId).put("importo", imp).put("note", nota)
                    es.pf = true
                }
                visti.add(idsp)
                if (conto.isNotBlank()) {
                    e.put("conto", "")
                    es.db = true
                }
            }
        }

        if (esistenti.isEmpty()) return
        val limite = LocalDate.now().minusDays(365)
        for ((idsp, t) in auto.entries.toList()) {
            if (idsp in visti || idsp in esistenti) continue
            val dt = parseData(str(t, "data"))
            if (dt != null && dt.isBefore(limite)) continue
            if (rimuoviOggetto(trasf, t)) es.pf = true
        }
    }

    fun contoRisparmio(c: String): String =
        db.optJSONObject("categorie_conti_risparmio")?.optString(c, "") ?: ""

    private fun applicaCategoria(
        c: String, tipo: String, mensile: Double, annuo: Double, classe: String, contoId: String,
    ) {
        db.getJSONObject("categorie_tipi").put(c, tipo)
        val m = Math.round(mensile * 100.0) / 100.0
        val a = Math.round(annuo * 100.0) / 100.0
        if (m > 0.0) oggetto("budget_categorie").put(c, m) else db.optJSONObject("budget_categorie")?.remove(c)
        if (a > 0.0) oggetto("budget_annuale_categorie").put(c, a)
        else db.optJSONObject("budget_annuale_categorie")?.remove(c)
        if (classe in CLASSI) oggetto("categorie_classi").put(c, classe)
        else db.optJSONObject("categorie_classi")?.remove(c)
        if (classe == "Risparmio" && contoId.isNotBlank()) oggetto("categorie_conti_risparmio").put(c, contoId)
        else db.optJSONObject("categorie_conti_risparmio")?.remove(c)
    }

    fun creaCategoria(
        nome: String, tipo: String, mensile: Double, annuo: Double, classe: String, contoId: String,
    ): String? {
        val n = nome.trim()
        if (n.isEmpty()) return "Inserisci il nome della categoria"
        if (categorie().any { it.equals(n, ignoreCase = true) }) return "Categoria già esistente"
        db.getJSONArray("categorie").put(n)
        applicaCategoria(n, tipo, mensile, annuo, classe, contoId)
        save()
        return null
    }

    private fun spostaChiave(k: String, vecchio: String, nuovo: String) {
        val o = db.optJSONObject(k) ?: return
        if (o.has(vecchio)) {
            val v = o.get(vecchio)
            o.remove(vecchio)
            o.put(nuovo, v)
        }
    }

    fun modificaCategoria(
        vecchio: String, nuovo: String, tipo: String, mensile: Double, annuo: Double,
        classe: String, contoId: String,
    ): String? {
        val n = nuovo.trim()
        if (n.isEmpty()) return "Inserisci il nome della categoria"
        if (n != vecchio) {
            if (vecchio == "Generica") return "La categoria Generica non si può rinominare"
            if (categorie().any { it.equals(n, ignoreCase = true) && it != vecchio }) {
                return "Categoria già esistente"
            }
            val arr = db.getJSONArray("categorie")
            for (i in 0 until arr.length()) if (arr.optString(i) == vecchio) arr.put(i, n)
            for (k in listOf(
                "categorie_tipi", "categorie_classi", "categorie_conti_risparmio",
                "budget_categorie", "budget_annuale_categorie"
            )) spostaChiave(k, vecchio, n)
            val sp = db.getJSONArray("spese")
            for (i in 0 until sp.length()) {
                val en = sp.optJSONObject(i)?.optJSONArray("entries") ?: continue
                for (j in 0 until en.length()) {
                    val e = en.optJSONObject(j) ?: continue
                    if (str(e, "categoria") == vecchio) e.put("categoria", n)
                }
            }
            db.optJSONObject("ricorrenze")?.let { r ->
                for (id in r.keys()) {
                    val o = r.optJSONObject(id) ?: continue
                    if (str(o, "cat") == vecchio) o.put("cat", n)
                }
            }
            db.optJSONObject("pianificate")?.optJSONArray("piani")?.let { pa ->
                for (i in 0 until pa.length()) {
                    val o = pa.optJSONObject(i) ?: continue
                    if (str(o, "categoria") == vecchio) o.put("categoria", n)
                }
            }
        }
        applicaCategoria(n, tipo, mensile, annuo, classe, contoId)
        save()
        return null
    }

    fun uscite(da: LocalDate, a: LocalDate): List<Voce> =
        voci().filter { it.tipo == "Uscita" && !it.data.isBefore(da) && !it.data.isAfter(a) }

    private const val DEMO = "demo"
    val demoAttiva: Boolean get() = prefs.getBoolean(DEMO, false)

    private fun svuotaDir() {
        dir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun ricaricaDopoScambio() {
        targetMese = 0.0
        targetAnno = 0.0
        smartCatOn = true
        checkDoppi = false
        smartCatToll = 15.0
        nomeGestore = ""
        checkMese = true
        sogliaGiorniRic = 5
        fmDismiss = null
        barra = BARRA_DEFAULT
        caricaImpostazioni()
        Notif.init(dir)
        load()
        rev++
        Wid.aggiorna()
    }

    private fun dirProfiliTel(ctx: Context) = File(ctx.filesDir, "profili_tel")

    private fun dirSnapshot(ctx: Context, nome: String) =
        File(dirProfiliTel(ctx), java.net.URLEncoder.encode(nome.ifBlank { "Principale" }, "UTF-8"))

    fun cambiaDatiProfilo(ctx: Context, da: String, a: String) {
        val snapDa = dirSnapshot(ctx, da)
        snapDa.deleteRecursively()
        if (!dir.copyRecursively(snapDa, overwrite = true)) {
            snapDa.deleteRecursively()
            throw IllegalStateException("Impossibile salvare i dati del profilo «$da»: cambio annullato")
        }
        svuotaDir()
        val snapA = dirSnapshot(ctx, a)
        if (snapA.isDirectory) {
            snapA.copyRecursively(dir, overwrite = true)
        }
        ricaricaDopoScambio()
    }

    fun entraDemo(ctx: Context, zip: File): List<String> {
        if (demoAttiva) throw IllegalStateException("Modalità demo già attiva")
        val reale = File(ctx.filesDir, "db_reale")
        reale.deleteRecursively()
        if (!dir.copyRecursively(reale, overwrite = true)) {
            reale.deleteRecursively()
            throw IllegalStateException("Impossibile salvare i dati attuali: demo annullata")
        }
        try {
            svuotaDir()
            val letti = importa(ctx, Uri.fromFile(zip))
            prefs.edit().putBoolean(DEMO, true).apply()
            ricaricaDopoScambio()
            return letti
        } catch (e: Exception) {
            svuotaDir()
            reale.copyRecursively(dir, overwrite = true)
            reale.deleteRecursively()
            ricaricaDopoScambio()
            throw e
        }
    }

    fun esciDemo(ctx: Context) {
        val reale = File(ctx.filesDir, "db_reale")
        if (!reale.isDirectory) throw IllegalStateException("Copia dei dati veri non trovata: demo non chiusa")
        svuotaDir()
        if (!reale.copyRecursively(dir, overwrite = true)) {
            throw IllegalStateException("Ripristino non riuscito: riprova a uscire dalla demo")
        }
        reale.deleteRecursively()
        prefs.edit().putBoolean(DEMO, false).apply()
        ricaricaDopoScambio()
    }

    fun esporta(ctx: Context, uri: Uri): Int {
        var n = 0
        val os = ctx.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("Impossibile scrivere il file")
        os.use { out ->
            ZipOutputStream(out.buffered()).use { zip ->
                for (name in FILES) {
                    val f = File(dir, name)
                    if (!f.exists()) continue
                    zip.putNextEntry(ZipEntry("db/$name"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    n++
                }
                val sett = File(dir, SETT)
                if (sett.exists()) {
                    zip.putNextEntry(ZipEntry("db/$SETT"))
                    sett.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    n++
                }

                for (cartella in listOf("documenti", "documenti_personali")) {
                    val radice = File(dir, cartella)
                    if (!radice.isDirectory) continue
                    radice.walkTopDown()
                        .filter { it.isFile && !it.name.endsWith(".tmp") && !it.name.endsWith(".corrotto") }
                        .sortedBy { it.path }
                        .forEach { f ->
                            val rel = f.relativeTo(dir).path.replace('\\', '/')
                            zip.putNextEntry(ZipEntry("db/$rel"))
                            f.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                            n++
                        }
                }
            }
        }
        return n
    }

    class Snap(val nome: String, val quando: Long, val motivo: String, val dimensione: Long) {
        val etichetta: String
            get() = when (motivo) {
                "import" -> "prima di un import"
                "sync" -> "prima di una sync"
                "ripristino" -> "prima di un ripristino"
                "azzeramento" -> "prima di un azzeramento"
                "manuale" -> "manuale"
                else -> motivo
            }
    }

    fun creaSnapshot(ctx: Context, motivo: String): String? =
        try {
            Backup.esegui(ctx, dir, FILES + SETT, motivo != "sync")
        } catch (_: Exception) {
            null
        }

    fun elencaSnapshot(ctx: Context): List<Snap> =
        Backup.elenca(ctx)
            .filter { Backup.eSnapshot(it.nome) }
            .sortedByDescending { it.modificato }
            .map { Snap(it.nome, it.modificato, "copia", it.dimensione) }

    fun eliminaSnapshot(ctx: Context, nome: String): Boolean {
        if (nome.contains('/') || nome.contains('\\') || !Backup.eSnapshot(nome)) return false
        return Backup.elimina(ctx, nome)
    }

    fun ripristinaFile(ctx: Context, nomi: List<String>): Int {
        val validi = (FILES + SETT).toSet()
        val letti = LinkedHashMap<String, ByteArray>()
        for (nome in nomi) {
            val originale = Backup.base(nome).split('-', limit = 4).getOrNull(3) ?: throw IllegalStateException("Nome non valido: $nome")
            if (originale !in validi) throw IllegalStateException("«$originale» non è gestito")
            val ingresso = Backup.apri(ctx, nome) ?: throw IllegalStateException("Copia non trovata: $nome")
            val b = ingresso.use { it.readBytes() }
            try {
                JSONTokener(b.toString(Charsets.UTF_8)).nextValue()
            } catch (ex: Exception) {
                throw IllegalStateException("$originale non è valido: ${ex.message}")
            }
            letti[originale] = b
        }
        creaSnapshot(ctx, "ripristino")
        for ((n, b) in letti) File(dir, n).writeBytes(b)
        File(dir, "sync_stato.json").delete()
        return letti.size
    }

    private fun estraiDocumenti(ingresso: java.io.InputStream): Int {
        val radice = dir.canonicalFile
        val permessi = setOf("documenti", "documenti_personali", "documenti_archiviati.json")
        var n = 0
        ZipInputStream(ingresso.buffered()).use { zip ->
            var e: ZipEntry? = zip.nextEntry
            while (e != null) {
                val rel = e.name.replace('\\', '/').removePrefix("db/")
                if (!e.isDirectory && rel.substringBefore('/') in permessi) {
                    val dest = File(radice, rel).canonicalFile
                    if (!dest.path.startsWith(radice.path + File.separator)) throw IllegalStateException("Percorso non valido nello zip")
                    dest.parentFile?.mkdirs()
                    dest.outputStream().use { zip.copyTo(it) }
                    n++
                }
                zip.closeEntry()
                e = zip.nextEntry
            }
        }
        return n
    }

    fun ripristinaZipDocumenti(ctx: Context, nome: String): Int {
        val ingresso = Backup.apri(ctx, nome) ?: throw IllegalStateException("Copia non trovata")
        return estraiDocumenti(ingresso)
    }

    fun ripristinaSnapshot(ctx: Context, nome: String): Int {
        if (nome.contains('/') || nome.contains('\\')) throw IllegalStateException("Copia non trovata")
        val ingresso = Backup.apri(ctx, nome) ?: throw IllegalStateException("Copia non trovata")
        val letti = LinkedHashMap<String, ByteArray>()
        ingresso.buffered().use { raw ->
            ZipInputStream(raw).use { zip ->
                var e: ZipEntry? = zip.nextEntry
                while (e != null) {
                    val base = e.name.substringAfterLast('/').substringAfterLast('\\')
                    if (!e.isDirectory && (base in FILES || base == SETT) && base !in letti) letti[base] = zip.readBytes()
                    zip.closeEntry()
                    e = zip.nextEntry
                }
            }
        }
        if (letti.isEmpty()) throw IllegalStateException("La copia è vuota")
        for ((n, b) in letti) {
            try {
                JSONTokener(b.toString(Charsets.UTF_8)).nextValue()
            } catch (ex: Exception) {
                throw IllegalStateException("$n non è valido: ${ex.message}")
            }
        }
        creaSnapshot(ctx, "ripristino")
        for ((n, b) in letti) File(dir, n).writeBytes(b)
        for (n in FILES + SETT) if (n !in letti) File(dir, n).delete()
        File(dir, "sync_stato.json").delete()
        val nDoc = try {
            Backup.apri(ctx, nome)?.let { estraiDocumenti(it) } ?: 0
        } catch (_: Exception) {
            0
        }
        return letti.size + nDoc
    }

    fun ricaricaDopoRipristino() = ricaricaDopoScambio()

    class Ambito(val id: String, val nome: String, val file: List<String>, val cartelle: List<String> = emptyList())

    val AMBITI = listOf(
        Ambito("mov", "Movimenti, categorie e ricorrenze", listOf(MAIN)),
        Ambito("conti", "Conti e trasferimenti", listOf(PF)),
        Ambito("inv", "Portafoglio investimenti", listOf("portafoglio.json")),
        Ambito("rubrica", "Rubrica contatti", listOf("rubrica.json")),
        Ambito("utenze", "Utenze e bollette", listOf("utenze_db.json")),
        Ambito("docidx", "Archivio documenti (indice)", listOf("documenti_archiviati.json")),
        Ambito("docfile", "Documenti archiviati (file PDF e foto)", emptyList(), listOf("documenti")),
        Ambito("docpers", "Documenti personali (file e schede)", emptyList(), listOf("documenti_personali")),
        Ambito("super", "Prezzi supermercati", listOf("supermercati.json")),
        Ambito("smartcat", "Memoria SmartCat", listOf("memoria_categorie.json")),
        Ambito("prom", "Promemoria", listOf("promemoria.json")),
        Ambito("fondo", "Fondo risparmio", listOf("fondo_risparmio.json")),
        Ambito("pensione", "Fondo pensione", listOf("fondo_pensione.json")),
        Ambito("pian", "Spese pianificate", listOf("spese_pianificate.json")),
        Ambito("fin", "Finanziamenti", listOf("finanziamenti.json")),
        Ambito("immo", "ImmoBil", listOf("immobil.json")),
        Ambito("auto", "AutoPark", listOf("veicoli.json")),
        Ambito("pet", "Pet Care", listOf("animali.json")),
        Ambito("casa", "Casa Care", listOf("manutenzione_casa.json")),
        Ambito("stock", "StockBox", listOf("magazzino.json")),
        Ambito(
            "dieta", "Dieta, peso e passi",
            listOf("dieta_piano.json", "alimenti_custom.json", "peso_storico.json", "fabbisogno_dati.json", "pedometro.json")
        ),
        Ambito(
            "studio", "MyBusiness",
            listOf(
                "studio_clienti.json", "studio_appuntamenti.json", "studio_prestazioni.json",
                "studio_fatture.json", "studio_emittente.json", "studio_cassa.json", "studio_magazzino.json"
            )
        ),
        Ambito("sett", "⚠ Impostazioni dell'app", listOf(SETT)),
    )

    fun azzera(ctx: Context, ids: Set<String>): Int {
        if (demoAttiva) throw IllegalStateException("Non disponibile in modalità demo")
        val scelti = AMBITI.filter { it.id in ids }
        if (scelti.isEmpty()) throw IllegalStateException("Nessun ambito scelto")
        val snap = creaSnapshot(ctx, "azzeramento")
        if (snap == null && (FILES + SETT).any { File(dir, it).isFile }) {
            throw IllegalStateException("Copia di sicurezza non riuscita: azzeramento annullato")
        }
        for (a in scelti) {
            for (nome in a.file) {
                File(dir, nome).delete()
                File(dir, "$nome.bak").delete()
            }
            for (c in a.cartelle) File(dir, c).deleteRecursively()
        }
        File(dir, "sync_stato.json").delete()
        return scelti.size
    }

    fun importa(ctx: Context, uri: Uri): List<String> {
        val trovati = LinkedHashMap<String, ByteArray>()
        val stage = File(ctx.cacheDir, "doc_stage")
        stage.deleteRecursively()
        var nDoc = 0
        try {
            val ins = ctx.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Impossibile leggere il file")
            ins.use { raw ->
                ZipInputStream(raw.buffered()).use { zip ->
                    var e: ZipEntry? = zip.nextEntry
                    while (e != null) {
                        if (!e.isDirectory) {
                            val dest = Doc.destinazione(e.name)
                            val base = e.name.substringAfterLast('/').substringAfterLast('\\')
                            if (dest != null) {
                                val out = File(stage, dest)
                                out.parentFile?.mkdirs()
                                out.outputStream().use { o -> zip.copyTo(o) }
                                nDoc++
                            } else if ((base in FILES || base == "config.json") && base !in trovati) {
                                trovati[base] = zip.readBytes()
                            }
                        }
                        zip.closeEntry()
                        e = zip.nextEntry
                    }
                }
            }
            if (trovati.keys.none { it in FILES } && nDoc == 0) {
                throw IllegalStateException("Nello zip non ci sono file di OrbitaCasa (spese_db.json, documenti...)")
            }
            for ((nome, bytes) in trovati) {
                if (nome == "config.json") continue
                val testo = bytes.toString(Charsets.UTF_8)
                try {
                    JSONTokener(testo).nextValue()
                    if (nome == MAIN) {
                        val o = JSONObject(testo)
                        if (o.optJSONArray("spese") == null) throw IllegalStateException("manca \"spese\"")
                    }
                } catch (ex: Exception) {
                    throw IllegalStateException("$nome non è valido: ${ex.message}")
                }
            }
            creaSnapshot(ctx, "import")
            val prev = File(ctx.filesDir, "db_prev").also { it.mkdirs() }
            for (name in FILES) {
                val f = File(dir, name)
                if (f.exists()) f.copyTo(File(prev, name), overwrite = true)
            }
            val letti = ArrayList<String>()
            for ((nome, bytes) in trovati) {
                if (nome == "config.json") {
                    try {
                        val c = JSONObject(bytes.toString(Charsets.UTF_8))
                        setTarget(c.optDouble("target_mese", 0.0), c.optDouble("target_anno", 0.0))
                        letti.add("target (da config.json)")
                    } catch (_: Exception) {
                    }
                } else {
                    File(dir, nome).writeBytes(bytes)
                    letti.add(nome)
                }
            }
            File(dir, "sync_stato.json").delete()
            if (nDoc > 0) {
                stage.walkTopDown().filter { it.isFile }.forEach { f ->
                    val dst = File(dir, f.relativeTo(stage).path)
                    dst.parentFile?.mkdirs()
                    f.copyTo(dst, overwrite = true)
                }
                letti.add("$nDoc file di documenti")
            }
            return letti
        } finally {
            stage.deleteRecursively()
        }
    }
}
