package it.orbitacasa.mobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

/** Barre impilate di confronto: toccando una barra si apre il dettaglio. */
class BarreView(
    context: Context,
    private val titolo: String,
    private val voci: List<Pair<String, List<Double>>>,
    private val colori: List<Int>,
    private val coloreTesto: Int,
    private val suTocco: (Int) -> Unit,
) : View(context) {
    private val dp = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var toccata = -1

    init {
        isClickable = true
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (voci.isEmpty()) return
        p.textAlign = Paint.Align.CENTER
        p.textSize = 13 * dp
        p.color = coloreTesto
        p.isFakeBoldText = true
        c.drawText(titolo, width / 2f, 16 * dp, p)
        p.isFakeBoldText = false
        p.textSize = 10 * dp
        val alto = 40 * dp
        val basso = height - 20 * dp
        val massimo = voci.maxOf { it.second.sum() }.takeIf { it > 0 } ?: 1.0
        val passo = width.toFloat() / voci.size
        val larg = minOf(passo * 0.55f, 56 * dp)
        voci.forEachIndexed { k, (etichetta, valori) ->
            val x = passo * (k + 0.5f)
            var y = basso
            valori.forEachIndexed { j, v ->
                val h = ((basso - alto) * v / massimo).toFloat()
                if (h > 0) {
                    p.color = colori[j]
                    p.alpha = if (toccata >= 0 && toccata != k) 120 else 255
                    c.drawRect(x - larg / 2, y - h, x + larg / 2, y, p)
                }
                y -= h
            }
            p.color = coloreTesto
            c.drawText(String.format(java.util.Locale.ITALY, "%,.0f", valori.sum()), x, y - 4 * dp, p)
            c.drawText(etichetta, x, height - 6 * dp, p)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (voci.isEmpty()) return false
        if (e.action == MotionEvent.ACTION_UP) {
            toccata = (e.x / (width.toFloat() / voci.size)).toInt().coerceIn(0, voci.size - 1)
            invalidate()
            performClick()
            suTocco(toccata)
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
