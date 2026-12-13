package it.orbitacasa.mobile

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import java.util.Locale

object Tutorial {
    class Azioni(
        val nuovoConto: () -> Unit,
        val categorieSuggerite: () -> Unit,
        val chiaveGemini: () -> Unit,
        val importaEstratto: () -> Unit,
        val inserimentoRapido: () -> Unit,
        val nuovaRicorrenza: () -> Unit,
        val suggerisciBudget: () -> Unit,
        val accessoNotifiche: () -> Unit,
        val avviaDemo: () -> Unit,
    )

    private const val CHIAVE_VISTO = "tutorial_visto"

    private fun sp(c: Context) = c.getSharedPreferences("orbita", Context.MODE_PRIVATE)

    fun daProporre(c: Context): Boolean {
        val s = sp(c)
        if (s.getBoolean(CHIAVE_VISTO, false)) return false
        if (Repo.demoAttiva || Repo.voci().isNotEmpty() || Repo.conti().isNotEmpty()) {
            s.edit().putBoolean(CHIAVE_VISTO, true).apply()
            return false
        }
        return true
    }

    fun mostra(a: Activity, azioni: Azioni) {
        sp(a).edit().putBoolean(CHIAVE_VISTO, true).apply()
        Schermata(a, azioni).apri()
    }

    private enum class P(val nome: String) {
        T1(""), T2(""), T3(""),
        BENVENUTO("Benvenuto"), CONTI("Carte e conti"), CATEGORIE("Categorie"),
        IMPORTAZIONE("Importazione"), RICORRENZE("Ricorrenze"), BUDGET("Budget e target"),
        RIEPILOGO("Riepilogo"), DEMO("");

        val passo get() = ordinal - 2
    }

    private class Schermata(private val a: Activity, private val az: Azioni) {
        private val c = ContextThemeWrapper(a, R.style.OcDialog)
        private val densita = a.resources.displayMetrics.density
        private var pag = P.T1
        private val fatti = HashSet<P>()
        private val saltati = HashSet<P>()
        private var silenzia = false
        private val testa = LinearLayout(c)
        private val corpo = LinearLayout(c)
        private val piede = LinearLayout(c)
        private val dlg = object : Dialog(a, R.style.AppTheme) {
            override fun onWindowFocusChanged(hasFocus: Boolean) {
                super.onWindowFocusChanged(hasFocus)
                if (hasFocus) disegna(true)
            }
        }

        private fun px(n: Int) = (n * densita).toInt()

        private fun col(id: Int) = ContextCompat.getColor(c, id)

        fun apri() {
            val radice = LinearLayout(c)
            radice.orientation = LinearLayout.VERTICAL
            radice.setBackgroundColor(col(R.color.oc_bg))
            radice.setPadding(px(20), px(12), px(20), px(16))
            testa.orientation = LinearLayout.VERTICAL
            corpo.orientation = LinearLayout.VERTICAL
            piede.orientation = LinearLayout.HORIZONTAL
            piede.gravity = Gravity.CENTER_VERTICAL
            val scroll = ScrollView(c)
            scroll.isFillViewport = true
            scroll.addView(corpo, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            radice.addView(testa, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            radice.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            radice.addView(piede, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            dlg.setContentView(radice)
            dlg.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            dlg.window?.setBackgroundDrawable(ColorDrawable(col(R.color.oc_bg)))
            dlg.setOnKeyListener { _, k, e ->
                if (k == KeyEvent.KEYCODE_BACK && e.action == KeyEvent.ACTION_UP) {
                    dlg.dismiss()
                    true
                } else false
            }
            disegna(false)
            dlg.setOnDismissListener { fine() }
            dlg.show()
        }

        private fun fine() {
            val s = sp(a)
            if (silenzia || Repo.demoAttiva || s.getBoolean("reg_info_vista", false)) return
            s.edit().putBoolean("reg_info_vista", true).apply()
            if (Registrazione.scadenza(a).startsWith("prova")) Registrazione.mostra(a)
        }

        private fun vai(p: P) {
            pag = p
            disegna(false)
        }

        private fun avantiGuidata(salta: Boolean) {
            if (salta) {
                if (pag !in fatti) saltati.add(pag)
            } else {
                fatti.add(pag)
                saltati.remove(pag)
            }
            vai(P.values()[pag.ordinal + 1])
        }

        private fun indietro() {
            if (pag.ordinal > 0) vai(P.values()[pag.ordinal - 1])
        }

        private fun testo(t: String, size: Float = 15f, colore: Int = col(R.color.oc_text_mid), grassetto: Boolean = false): TextView {
            val v = TextView(c)
            v.text = t
            v.textSize = size
            v.setTextColor(colore)
            if (grassetto) v.setTypeface(null, Typeface.BOLD)
            v.setLineSpacing(0f, 1.15f)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = px(10)
            corpo.addView(v, lp)
            return v
        }

        private fun titolo(t: String) {
            val v = testo(t, 26f, col(R.color.oc_text), true)
            (v.layoutParams as LinearLayout.LayoutParams).topMargin = px(16)
        }

        private fun avviso(t: String) {
            val v = testo(t, 14f, col(R.color.oc_gold_dark))
            val sfondo = GradientDrawable()
            sfondo.setColor(col(R.color.oc_surface2))
            sfondo.cornerRadius = px(14).toFloat()
            v.background = sfondo
            v.setPadding(px(14), px(12), px(14), px(12))
        }

        private fun contatore(t: String) {
            testo(t, 14f, col(R.color.oc_gold_dark), true)
        }

        private fun punto(t: String) {
            testo("•  $t", 15f, col(R.color.oc_text))
        }

        private fun riga(sinistra: String, sotto: String, destra: String) {
            val r = LinearLayout(c)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            val sfondo = GradientDrawable()
            sfondo.setColor(col(R.color.oc_surface))
            sfondo.setStroke(px(1), col(R.color.oc_border))
            sfondo.cornerRadius = px(14).toFloat()
            r.background = sfondo
            r.setPadding(px(16), px(12), px(16), px(12))
            val sx = LinearLayout(c)
            sx.orientation = LinearLayout.VERTICAL
            val t1 = TextView(c)
            t1.text = sinistra
            t1.textSize = 15f
            t1.setTypeface(null, Typeface.BOLD)
            t1.setTextColor(col(R.color.oc_text))
            sx.addView(t1)
            if (sotto.isNotEmpty()) {
                val t2 = TextView(c)
                t2.text = sotto
                t2.textSize = 13f
                t2.setTextColor(col(R.color.oc_text_mid))
                sx.addView(t2)
            }
            r.addView(sx, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val t3 = TextView(c)
            t3.text = destra
            t3.textSize = 15f
            t3.setTypeface(null, Typeface.BOLD)
            t3.setTextColor(col(R.color.oc_text))
            r.addView(t3)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = px(10)
            corpo.addView(r, lp)
        }

        private fun bottone(t: String, stile: Int, click: () -> Unit): MaterialButton {
            val attr = when (stile) {
                0 -> com.google.android.material.R.attr.materialButtonStyle
                1 -> com.google.android.material.R.attr.materialButtonOutlinedStyle
                else -> android.R.attr.borderlessButtonStyle
            }
            val b = MaterialButton(c, null, attr)
            b.text = t
            b.isAllCaps = false
            b.minWidth = 0
            b.setOnClickListener { click() }
            return b
        }

        private fun azione(t: String, primaria: Boolean, click: () -> Unit) {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = px(12)
            corpo.addView(bottone(t, if (primaria) 0 else 1, click), lp)
        }

        private fun testaTutorial() {
            val r = LinearLayout(c)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            val l = TextView(c)
            l.text = (pag.ordinal + 1).toString() + " di 3"
            l.textSize = 13f
            l.setTextColor(col(R.color.oc_text_mid))
            r.addView(l, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(bottone("Salta", 2) { dlg.dismiss() })
            testa.addView(r)
        }

        private fun testaGuidata(etichetta: String, passo: Int, totale: Int) {
            val r = LinearLayout(c)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            val l = TextView(c)
            l.text = etichetta
            l.textSize = 13f
            l.setTextColor(col(R.color.oc_text_mid))
            r.addView(l, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(bottone("Chiudi", 2) { dlg.dismiss() })
            testa.addView(r)
            val barra = ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal)
            barra.max = totale
            barra.progress = passo
            barra.progressTintList = android.content.res.ColorStateList.valueOf(col(R.color.oc_gold))
            testa.addView(barra, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(6)))
        }

        private fun piedeNav(avanti: String, azioneAvanti: () -> Unit, conIndietro: Boolean = true, puoSaltare: Boolean = false) {
            if (conIndietro) {
                piede.addView(bottone("Indietro", 1) { indietro() }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            if (puoSaltare) {
                piede.addView(bottone("Salta", 2) { avantiGuidata(true) })
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f)
            lp.leftMargin = px(8)
            piede.addView(bottone(avanti, 0) { azioneAvanti() }, lp)
        }

        private fun euro(v: Double) = String.format(Locale.ITALY, "%,.2f €", v)

        private fun disegna(mantieniScroll: Boolean) {
            val y = if (mantieniScroll) (corpo.parent as? ScrollView)?.scrollY ?: 0 else 0
            testa.removeAllViews()
            corpo.removeAllViews()
            piede.removeAllViews()
            piede.orientation = LinearLayout.HORIZONTAL
            when (pag) {
                P.T1 -> tutorial1()
                P.T2 -> tutorial2()
                P.T3 -> tutorial3()
                P.BENVENUTO -> benvenuto()
                P.CONTI -> conti()
                P.CATEGORIE -> categorie()
                P.IMPORTAZIONE -> importazione()
                P.RICORRENZE -> ricorrenze()
                P.BUDGET -> budget()
                P.RIEPILOGO -> riepilogo()
                P.DEMO -> demo()
            }
            (corpo.parent as? ScrollView)?.post { (corpo.parent as ScrollView).scrollTo(0, y) }
        }

        private fun tutorial1() {
            testaTutorial()
            titolo("Benvenuto in OrbitaCasa!")
            testo("Il tuo assistente finanziario personale. Intelligente, offline, sempre tuo.")
            punto("Registra spese ed entrate in pochi secondi")
            punto("Grafici e statistiche in tempo reale")
            punto("Dati sul telefono, zero cloud di default")
            punto("Si allinea a OrbitaCasa Desktop quando vuoi")
            if (Registrazione.scadenza(a).startsWith("prova")) {
                avviso("Prova gratuita di 10 giorni dalla prima apertura. Per continuare dopo la prova serve la licenza: puoi richiederla subito, quando vuoi.")
                azione("Richiedi la licenza", false) { Registrazione.mostra(a) }
            }
            piedeNav("Avanti", { vai(P.T2) }, conIndietro = false)
        }

        private fun tutorial2() {
            testaTutorial()
            titolo("Le spese si registrano da sole")
            testo("L'app legge le notifiche di banca e carte e ne ricava la spesa.")
            punto("Da confermare o registrate in automatico")
            punto("Regole di lettura per esercente e categoria")
            punto("Serve il permesso di accesso alle notifiche")
            azione("Attiva accesso notifiche", false) { az.accessoNotifiche() }
            piedeNav("Avanti", { vai(P.T3) })
        }

        private fun tutorial3() {
            testaTutorial()
            titolo("Allineata a OrbitaCasa Desktop")
            testo("Funziona da sola. Quando vuoi, la colleghi al tuo OrbitaCasa sul PC.")
            punto("Movimenti, categorie, archivi e documenti")
            punto("Anche da fuori casa, non solo in rete locale")
            punto("Oppure porti i dati con uno zip")
            punto("Indirizzo e token con un QR")
            piedeNav("Configura ora", { vai(P.BENVENUTO) })
        }

        private fun testaPasso() = testaGuidata("Passo " + pag.passo + " di 7 · " + pag.nome, pag.passo, 8)

        private fun benvenuto() {
            testaPasso()
            titolo("Allaccia le cinture!")
            testo("In pochi istanti passi da un'app vuota a un'app pronta all'uso.")
            avviso("Prima di partire prepara gli estratti conto della banca (CSV o PDF): così importi tutto in un colpo solo.")
            testo("Cosa faremo:", 15f, col(R.color.oc_text), true)
            for (p in P.values()) if (p.ordinal in 4..8) punto(p.nome)
            testo("Ogni passo si può saltare e quello che inserisci si salva subito. Riapri tutto da Impostazioni → Tutorial e configurazione.")
            val n = Repo.voci().size
            if (n > 0) avviso("Hai già $n movimenti: l'assistente non li modifica, aggiunge solo ciò che manca.")
            piedeNav("Iniziamo", { avantiGuidata(false) }, conIndietro = false)
        }

        private fun conti() {
            testaPasso()
            titolo("Dove tieni i soldi?")
            testo("Un conto può essere un conto corrente, un conto deposito o una carta. Puoi saltare il passo, ma con i conti vedi il saldo di ciascuno.")
            avviso("Indica il saldo iniziale del conto: i movimenti che registri o importi si sommano da quel saldo.")
            val lista = Repo.conti()
            for (k in lista) {
                riga(k.nome + (if (k.principale) " ⭐" else ""), k.tipo.replaceFirstChar { it.uppercase() }, euro(Repo.saldoEffettivo(k)))
            }
            azione("Aggiungi conto", lista.isEmpty()) { az.nuovoConto() }
            piedeNav("Avanti", {
                if (Repo.conti().isEmpty()) {
                    Toast.makeText(a, "Aggiungi almeno un conto oppure usa «Salta».", Toast.LENGTH_LONG).show()
                } else avantiGuidata(false)
            }, puoSaltare = true)
        }

        private fun categorie() {
            testaPasso()
            titolo("Quali categorie vuoi usare?")
            avviso("Crea le categorie PRIMA di importare i movimenti: se mancano, tutti finiscono in Generica e dovrai riassegnarli a mano.")
            testo("Si apre l'elenco «Suggerite»: spunta quelle che ti servono e aggiungile. Poi da Categorie modifichi tipo, classe 50/30/20 e budget.")
            contatore("Categorie presenti ora: " + Repo.categorie().size)
            azione("Aggiungi categorie suggerite", true) { az.categorieSuggerite() }
            piedeNav("Avanti", { avantiGuidata(false) }, puoSaltare = true)
        }

        private fun importazione() {
            testaPasso()
            titolo("Importa i tuoi movimenti")
            testo("Importa estratti conto, bollette e altri documenti (CSV, PDF o foto): Gemini legge i movimenti, tu controlli conto e categoria prima di salvare. Puoi anche inserire i movimenti man mano.")
            val ok = Gemini.chiave(a).isNotEmpty()
            avviso(if (ok) "Chiave Gemini impostata." else "Per l'importazione serve la chiave Gemini, gratuita: impostala qui sotto.")
            azione(if (ok) "Cambia chiave Gemini" else "Imposta chiave Gemini", !ok) { az.chiaveGemini() }
            contatore("Movimenti presenti ora: " + Repo.voci().size)
            azione("Importa estratto conto", ok) { az.importaEstratto() }
            azione("Inserimento rapido", false) { az.inserimentoRapido() }
            testo("Hai più estratti? Importali uno dopo l'altro, poi premi Avanti.")
            piedeNav("Avanti", { avantiGuidata(false) }, puoSaltare = true)
        }

        private fun ricorrenze() {
            testaPasso()
            titolo("Entrate e uscite che si ripetono")
            testo("Stipendio, mutuo, bollette, abbonamenti: inseriscili una volta sola e l'app li registra alle date giuste. Apri la finestra, compila e salva; puoi ripetere per ogni voce.")
            contatore("Ricorrenze attive: " + Repo.ricorrenze().size)
            azione("Nuova ricorrenza", true) { az.nuovaRicorrenza() }
            piedeNav("Avanti", { avantiGuidata(false) }, puoSaltare = true)
        }

        private fun budget() {
            testaPasso()
            titolo("Budget e target")
            testo("«Suggerisci budget» propone i budget delle categorie dallo storico dei tuoi movimenti: servono almeno 3 mesi chiusi con spese. Puoi farlo anche più avanti.")
            contatore("Categorie con budget ora: " + Repo.categorie().count { Repo.budgetMensile(it) > 0.0 })
            azione("Suggerisci budget", true) { az.suggerisciBudget() }
            piedeNav("Avanti", { avantiGuidata(false) }, puoSaltare = true)
        }

        private fun riepilogo() {
            testaPasso()
            titolo("Tutto pronto")
            val passi = P.values().filter { it.ordinal in 4..8 }
            for (p in passi) {
                val stato = if (p in fatti) "Fatto" else if (p in saltati) "Saltato" else "—"
                riga(p.nome, "", stato)
            }
            val da = passi.filter { it !in fatti }
            if (da.isNotEmpty()) {
                contatore("Passi saltati: " + da.joinToString(", ") { it.nome })
                testo("Puoi completarli quando vuoi da Impostazioni → Tutorial e configurazione.")
            } else {
                testo("Hai completato tutti i passi.", 15f, col(R.color.oc_green), true)
            }
            val sc = Registrazione.scadenza(a)
            if (sc.startsWith("prova")) {
                contatore(sc.replaceFirstChar { it.uppercase() })
                testo("Per continuare dopo la prova serve la licenza: richiedila ora con la tua email.")
                azione("Richiedi la licenza", false) { Registrazione.mostra(a) }
            }
            piedeNav("Avanti", {
                if (Repo.demoAttiva) dlg.dismiss() else vai(P.DEMO)
            }, conIndietro = false)
        }

        private fun demo() {
            testaGuidata("Ultimo passo · Facoltativo", 8, 8)
            titolo("Vuoi provarla con dati di esempio?")
            testo("La modalità demo mostra un profilo di esempio al posto dei tuoi dati.")
            punto("Serve internet: il profilo si scarica da GitHub")
            punto("I tuoi dati vengono messi da parte e tornano come prima all'uscita")
            punto("Quello che inserisci durante la demo si perde all'uscita")
            punto("Per uscire: «Esci dalla demo» in Strumenti")
            piede.orientation = LinearLayout.VERTICAL
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            piede.addView(bottone("Avvia demo", 0) {
                silenzia = true
                dlg.dismiss()
                az.avviaDemo()
            }, lp)
            piede.addView(bottone("No, ho finito", 1) { dlg.dismiss() }, lp)
        }
    }
}
