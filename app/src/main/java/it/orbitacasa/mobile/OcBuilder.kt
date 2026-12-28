package it.orbitacasa.mobile

import android.content.Context
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListAdapter
import android.widget.ListView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class OcBuilder(private val ctx: Context) : MaterialAlertDialogBuilder(ctx) {
    private var msg: CharSequence? = null
    private var vista: View? = null

    override fun setMessage(message: CharSequence?): MaterialAlertDialogBuilder {
        msg = message
        return this
    }

    override fun setMessage(messageId: Int): MaterialAlertDialogBuilder {
        msg = ctx.getString(messageId)
        return this
    }

    override fun setView(view: View?): MaterialAlertDialogBuilder {
        vista = view
        return super.setView(view)
    }

    override fun create(): AlertDialog {
        val m = msg
        if (m != null) {
            val corpo = vista?.findViewById<LinearLayout>(R.id.corpoDialogo)
            if (corpo != null) {
                val dp = ctx.resources.displayMetrics.density
                val tv = TextView(ctx)
                tv.text = m
                tv.textSize = 16f
                tv.setTextColor(ContextCompat.getColor(ctx, R.color.oc_text_mid))
                tv.setPadding(0, (8 * dp).toInt(), 0, (16 * dp).toInt())
                corpo.addView(tv, 0)
            } else {
                super.setMessage(m)
            }
        }
        val dlg = super.create()
        dlg.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dlg.setOnShowListener { tasti(dlg) }
        return dlg
    }

    private fun compattaLista(dlg: AlertDialog) {
        try {
            val lv = dlg.listView ?: return
            val dp = ctx.resources.displayMetrics.density
            val v = (11.5 * dp).toInt()
            val adatta = { c: View ->
                c.minimumHeight = 0
                if (c is TextView) c.minHeight = 0
                c.setPadding(c.paddingLeft, v, c.paddingRight, v)
            }
            val base = lv.adapter ?: return
            val scelto = lv.checkedItemPosition
            lv.adapter = object : ListAdapter by base {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View =
                    base.getView(position, convertView, parent).also(adatta)
            }
            if (lv.choiceMode == ListView.CHOICE_MODE_SINGLE && scelto >= 0) {
                lv.setItemChecked(scelto, true)
                lv.setSelection(scelto)
            }
        } catch (_: Exception) {
        }
    }

    private fun rilayoutTastiera(dlg: AlertDialog) {
        try {
            val d = dlg.window?.decorView ?: return
            ViewCompat.setWindowInsetsAnimationCallback(
                d,
                object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                    override fun onProgress(
                        insets: WindowInsetsCompat,
                        runningAnimations: List<WindowInsetsAnimationCompat>
                    ) = insets

                    override fun onEnd(animation: WindowInsetsAnimationCompat) {
                        d.requestLayout()
                        d.post { d.requestLayout() }
                    }
                }
            )
        } catch (_: Exception) {
        }
    }

    private fun tasti(dlg: AlertDialog) {
        compattaLista(dlg)
        rilayoutTastiera(dlg)
        try {
            val primo: View = listOf(
                AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL
            ).firstNotNullOfOrNull { dlg.getButton(it) } ?: return
            var p = primo.parent
            while (p != null && p.javaClass.simpleName != "ButtonBarLayout") p = p.parent
            if (p !is LinearLayout) return
            try {
                p.javaClass.getMethod("setAllowStacking", Boolean::class.javaPrimitiveType).invoke(p, false)
            } catch (_: Exception) {
            }
            val dp = ctx.resources.displayMetrics.density
            val h = (6 * dp).toInt()
            val m = (3 * dp).toInt()
            val quanti = (0 until p.childCount).count { val c = p.getChildAt(it); c is Button && c.visibility != View.GONE }
            for (i in 0 until p.childCount) {
                val c = p.getChildAt(i)
                if (c is Button) {
                    if (c.visibility == View.GONE) continue
                    val lp = (c.layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT)
                    if (quanti == 1) {
                        lp.width = LinearLayout.LayoutParams.WRAP_CONTENT
                        lp.weight = 0f
                        p.gravity = android.view.Gravity.END
                    } else {
                        lp.width = 0
                        lp.weight = 1f
                    }
                    lp.marginStart = m
                    lp.marginEnd = m
                    c.layoutParams = lp
                    c.setPadding(h, 0, h, 0)
                    c.minWidth = 0
                    c.minimumWidth = 0
                    c.maxLines = 1
                    c.ellipsize = TextUtils.TruncateAt.END
                    c.textSize = 14f
                } else {
                    c.visibility = View.GONE
                }
            }
            p.requestLayout()
        } catch (_: Exception) {
        }
    }
}
