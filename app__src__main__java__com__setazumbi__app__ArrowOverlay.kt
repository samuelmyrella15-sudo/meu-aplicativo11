package com.setazumbi.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Etapa 7: formato da seta. E UMA figura so (corpo + ponta), assim a transparencia nao "dobra" onde o corpo encontra a ponta. */
object ArrowShape {
    /** Do centro (x1,y1) ate o centro (x2,y2). cell = tamanho da casa em pixels (a espessura vem dele). */
    fun path(x1: Float, y1: Float, x2: Float, y2: Float, cell: Float): Path {
        val p = Path()
        val dx = x2 - x1
        val dy = y2 - y1
        val len = sqrt(dx * dx + dy * dy)
        if (len < 1f) return p
        val ux = dx / len
        val uy = dy / len
        val nx = -uy
        val ny = ux
        val headLen = min(0.45f * cell, len * 0.6f)
        val headHalf = 0.26f * cell
        val shaftHalf = 0.09f * cell
        val bx = x2 - ux * headLen
        val by = y2 - uy * headLen
        p.moveTo(x1 + nx * shaftHalf, y1 + ny * shaftHalf)
        p.lineTo(bx + nx * shaftHalf, by + ny * shaftHalf)
        p.lineTo(bx + nx * headHalf, by + ny * headHalf)
        p.lineTo(x2, y2)
        p.lineTo(bx - nx * headHalf, by - ny * headHalf)
        p.lineTo(bx - nx * shaftHalf, by - ny * shaftHalf)
        p.lineTo(x1 - nx * shaftHalf, y1 - ny * shaftHalf)
        p.close()
        return p
    }
}

/** Etapa 7: marca (na resolucao da captura) onde estao as setas desenhadas pelo app, para o leitor do tabuleiro ignorar esses pixels. */
object ArrowMask {
    /** arrows: [x1, y1, x2, y2, casa, tipo] em pixels da captura. */
    fun build(arrows: List<FloatArray>, w: Int, h: Int): BooleanArray? {
        if (arrows.isEmpty() || w <= 0 || h <= 0) return null
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        paint.style = Paint.Style.FILL
        for (a in arrows) {
            canvas.drawPath(ArrowShape.path(a[0], a[1], a[2], a[3], a[4]), paint)
        }
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        bmp.recycle()
        val m = BooleanArray(w * h)
        for (i in 0 until w * h) {
            if ((px[i] ushr 24) != 0) m[i] = true
        }
        return m
    }
}

/** Etapa 7: desenha as setas. Cores e transparencia ficam nas constantes abaixo (e so mexer aqui para ajustar a olho). */
class ArrowView(ctx: Context) : View(ctx) {

    companion object {
        // O Android 12+ so deixa o toque passar por baixo de uma camada se a janela tiver transparencia de janela <= 0,8.
        // Por isso a janela fica em 0,78 e a seta e desenhada com 163/255 (0,78 x 0,64 = cerca de 50% no resultado final).
        const val WINDOW_ALPHA = 0.78f
        const val PAINT_ALPHA = 163
        val STRONG = Color.argb(PAINT_ALPHA, 21, 101, 192)   // azul forte  (#1565C0) = melhor lance
        val BABY = Color.argb(PAINT_ALPHA, 144, 202, 249)    // azul bebe   (#90CAF9) = 2o melhor lance
    }

    private val strong = Paint(Paint.ANTI_ALIAS_FLAG)
    private val baby = Paint(Paint.ANTI_ALIAS_FLAG)
    private var arrows: List<FloatArray> = emptyList()
    private var refW = 1
    private var refH = 1

    init {
        strong.color = STRONG
        strong.style = Paint.Style.FILL
        baby.color = BABY
        baby.style = Paint.Style.FILL
    }

    /** arrows: [x1, y1, x2, y2, casa, tipo] em pixels da captura (tipo 0 = melhor, 1 = 2o melhor); w/h = tamanho da captura. */
    fun setArrows(list: List<FloatArray>, w: Int, h: Int) {
        arrows = list
        refW = max(1, w)
        refH = max(1, h)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val list = arrows
        if (list.isEmpty() || width <= 0 || height <= 0) return
        canvas.save()
        canvas.scale(width.toFloat() / refW, height.toFloat() / refH)
        // a 2a seta vai por baixo, a melhor por cima
        for (k in list.indices.reversed()) {
            val a = list[k]
            canvas.drawPath(ArrowShape.path(a[0], a[1], a[2], a[3], a[4]), if (a[5] < 0.5f) strong else baby)
        }
        canvas.restore()
    }
}

/** Etapa 7: a camada por cima do jogo. Nao pega toques (o usuario joga por baixo). Usar so na linha principal. */
class ArrowOverlay(private val ctx: Context) {
    private var wm: WindowManager? = null
    private var view: ArrowView? = null

    fun show(list: List<FloatArray>, w: Int, h: Int) {
        var v = view
        if (v == null) {
            v = create()
            if (v == null) return
        }
        v.setArrows(list, w, h)
    }

    private fun create(): ArrowView? {
        return try {
            val manager = wm ?: (ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            wm = manager
            val v = ArrowView(ctx)
            val fl = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                fl,
                PixelFormat.TRANSLUCENT
            )
            lp.gravity = Gravity.TOP or Gravity.START
            lp.alpha = ArrowView.WINDOW_ALPHA
            if (Build.VERSION.SDK_INT >= 28) {
                lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            manager.addView(v, lp)
            view = v
            v
        } catch (e: Exception) {
            null
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        try {
            wm?.removeView(v)
        } catch (e: Exception) {
        }
    }
}
