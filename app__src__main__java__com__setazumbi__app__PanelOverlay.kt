package com.setazumbi.app

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Janelinha por cima do jogo: aberta (painel com a seta, a vez e os botoes) ou fechada (a bolinha do cavalo).
 * Arrasta com o dedo; toque na bolinha abre, o botao "—" fecha. Tudo roda na linha principal.
 * Fica longe do tabuleiro: se voce arrastar por cima dele, o app le a janelinha como parte da imagem.
 */
class PanelOverlay(private val ctx: Context, private val onAction: (String) -> Unit) {

    companion object {
        const val A_SIDE = "side"
        const val A_ARROWS = "arrows"
        const val A_RELEARN = "relearn"
        const val A_BOOK = "book"
        const val A_LIMIT = "limit"
    }

    private val d = ctx.resources.displayMetrics.density
    private val prefs = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    private var wm: WindowManager? = null
    private var root: FrameLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var bubble: ImageView? = null
    private var card: LinearLayout? = null
    private var tHead: TextView? = null
    private var tLine: TextView? = null
    private var tDetail: TextView? = null
    private var bSide: TextView? = null
    private var bArrows: TextView? = null
    private var bBook: TextView? = null
    private var bLimit: TextView? = null
    private var bDetail: TextView? = null
    private var expanded = true
    private var details = false
    private var cardW = 0

    private fun dp(v: Float): Int {
        return (v * d).toInt()
    }

    private fun pill(text: String, key: String?): TextView {
        val t = TextView(ctx)
        t.text = text
        t.setTextColor(Color.WHITE)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        t.typeface = Typeface.DEFAULT_BOLD
        t.gravity = Gravity.CENTER
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
        t.setPadding(dp(4f), dp(6f), dp(4f), dp(6f))
        val bg = GradientDrawable()
        bg.setColor(Color.parseColor("#5B21B6"))
        bg.cornerRadius = dp(10f).toFloat()
        t.background = bg
        if (key != null) {
            t.setOnClickListener { onAction(key) }
        }
        return t
    }

    private fun row(vararg items: TextView): LinearLayout {
        val r = LinearLayout(ctx)
        r.orientation = LinearLayout.HORIZONTAL
        for (i in items.indices) {
            val q = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            q.setMargins(if (i == 0) 0 else dp(4f), dp(4f), 0, 0)
            r.addView(items[i], q)
        }
        return r
    }

    fun show() {
        if (root != null) return
        try {
            val manager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm = manager
            expanded = prefs.getBoolean("pexp", true)
            val dm = ctx.resources.displayMetrics
            cardW = min(dm.widthPixels - dp(16f), dp(340f))

            val c = LinearLayout(ctx)
            c.orientation = LinearLayout.VERTICAL
            c.setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            val cbg = GradientDrawable()
            cbg.setColor(Color.parseColor("#EE120A1E"))
            cbg.cornerRadius = dp(16f).toFloat()
            cbg.setStroke(dp(2f), Color.parseColor("#8E24FF"))
            c.background = cbg

            val top = LinearLayout(ctx)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            val head = TextView(ctx)
            head.setTextColor(Color.WHITE)
            head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            head.typeface = Typeface.DEFAULT_BOLD
            head.maxLines = 2
            head.ellipsize = TextUtils.TruncateAt.END
            head.text = "Zerach Chess"
            tHead = head
            top.addView(head, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val close = pill("\u2014", null)
            close.setOnClickListener { setExpanded(false) }
            val closeLp = LinearLayout.LayoutParams(dp(36f), LinearLayout.LayoutParams.WRAP_CONTENT)
            closeLp.leftMargin = dp(6f)
            top.addView(close, closeLp)
            c.addView(top)

            val line = TextView(ctx)
            line.setTextColor(Color.parseColor("#D1C4E9"))
            line.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            line.maxLines = 3
            tLine = line
            c.addView(line)

            val pSide = pill("Voce: ?", A_SIDE)
            bSide = pSide
            val pArrows = pill("Setas", A_ARROWS)
            bArrows = pArrows
            val pRelearn = pill("Reaprender", A_RELEARN)
            c.addView(row(pSide, pArrows, pRelearn))

            val pBook = pill("Abert", A_BOOK)
            bBook = pBook
            val pLimit = pill("Livro", A_LIMIT)
            bLimit = pLimit
            val pDetail = pill("Detalhes", null)
            bDetail = pDetail
            pDetail.setOnClickListener {
                details = !details
                applyState()
            }
            c.addView(row(pBook, pLimit, pDetail))

            val det = TextView(ctx)
            det.setTextColor(Color.parseColor("#B0A4C8"))
            det.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            det.visibility = View.GONE
            tDetail = det
            c.addView(det)
            card = c

            val iv = ImageView(ctx)
            iv.setImageBitmap(BitmapFactory.decodeResource(ctx.resources, R.drawable.bolinha))
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            bubble = iv

            val fl = FrameLayout(ctx)
            fl.addView(c, FrameLayout.LayoutParams(cardW, FrameLayout.LayoutParams.WRAP_CONTENT))
            fl.addView(iv, FrameLayout.LayoutParams(dp(56f), dp(56f)))
            root = fl

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            params.gravity = Gravity.TOP or Gravity.START
            params.x = prefs.getInt("px", dp(8f))
            params.y = prefs.getInt("py", (dm.heightPixels * 0.07f).toInt())
            if (Build.VERSION.SDK_INT >= 28) {
                params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            lp = params
            clamp()

            iv.setOnTouchListener(DragTouch { setExpanded(true) })
            c.setOnTouchListener(DragTouch { })
            applyState()
            manager.addView(fl, params)
        } catch (e: Exception) {
            root = null
        }
    }

    fun update(head: String, line: String, detail: String, side: String, arrows: String, book: String, limit: String) {
        if (root == null) return
        tHead?.text = head
        tLine?.text = line
        tDetail?.text = detail
        bSide?.text = side
        bArrows?.text = arrows
        bBook?.text = book
        bLimit?.text = limit
    }

    fun hide() {
        val r = root ?: return
        root = null
        try {
            wm?.removeView(r)
        } catch (e: Exception) {
        }
    }

    private fun setExpanded(v: Boolean) {
        expanded = v
        prefs.edit().putBoolean("pexp", v).apply()
        applyState()
    }

    private fun applyState() {
        card?.visibility = if (expanded) View.VISIBLE else View.GONE
        bubble?.visibility = if (expanded) View.GONE else View.VISIBLE
        tDetail?.visibility = if (expanded && details) View.VISIBLE else View.GONE
        bDetail?.text = if (details) "Ocultar" else "Detalhes"
        clamp()
        relayout()
    }

    private fun clamp() {
        val p = lp ?: return
        val dm = ctx.resources.displayMetrics
        val w = if (expanded) cardW else dp(56f)
        p.x = max(0, min(p.x, dm.widthPixels - w))
        p.y = max(0, min(p.y, dm.heightPixels - dp(60f)))
    }

    private fun relayout() {
        val r = root
        val p = lp
        if (r != null && p != null) {
            try {
                wm?.updateViewLayout(r, p)
            } catch (e: Exception) {
            }
        }
    }

    private fun savePos() {
        val p = lp ?: return
        prefs.edit().putInt("px", p.x).putInt("py", p.y).apply()
    }

    private inner class DragTouch(private val onTap: () -> Unit) : View.OnTouchListener {
        private var sx = 0f
        private var sy = 0f
        private var ox = 0
        private var oy = 0
        private var moved = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val p = lp ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    ox = p.x
                    oy = p.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx
                    val dy = e.rawY - sy
                    if (!moved && (abs(dx) > 8f * d || abs(dy) > 8f * d)) moved = true
                    if (moved) {
                        p.x = (ox + dx).toInt()
                        p.y = (oy + dy).toInt()
                        clamp()
                        relayout()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) savePos() else onTap()
                }
            }
            return true
        }
    }
}
