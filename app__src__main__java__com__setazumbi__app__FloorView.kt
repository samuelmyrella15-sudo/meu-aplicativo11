package com.setazumbi.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

// Piso de xadrez em perspectiva: vai ate a borda de baixo da tela (so desenho, sem imagem)
class FloorView(ctx: Context) : View(ctx) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val horizon = 0.24f * h        // linha de fuga do piso
        val rowTop = 0.30f * h         // daqui para baixo o piso comeca a aparecer
        val depthScale = 360f * (h / 1612f)
        val sideScale = 0.20f * w
        val vx = w / 2f

        // Comeca mais perto (0.20) para as primeiras fileiras passarem da borda de baixo e cobrirem a tela toda.
        // r comeca em 1 para manter a mesma cor das fileiras que ja existiam.
        var r = 1
        var zn = 0.20f
        while (zn < 14f) {
            val zf = zn + 0.1f
            val yn = horizon + depthScale / zn   // borda perto (mais embaixo)
            val yf = horizon + depthScale / zf   // borda longe (mais em cima)
            if (yn < rowTop - 20f) break
            if (yf <= h) {
                val ym = (yn + yf) / 2f
                val t = ((ym - rowTop) / (h - rowTop)).coerceIn(0f, 1f)
                val gray = (22f + 24f * Math.pow((1f - t).toDouble(), 1.2).toFloat()).toInt()
                val aIn = ((ym - rowTop) / (0.10f * h)).coerceIn(0f, 1f)
                val alpha = (255f * aIn).toInt()
                if (alpha > 0) {
                    paint.color = Color.argb(alpha, gray, gray, gray)
                    for (ci in -16 until 16) {
                        if (((ci + r) and 1) != 0) continue
                        val u0 = ci.toFloat()
                        val u1 = (ci + 1).toFloat()
                        path.reset()
                        path.moveTo(vx + u0 * sideScale / zf, yf)
                        path.lineTo(vx + u1 * sideScale / zf, yf)
                        path.lineTo(vx + u1 * sideScale / zn, yn)
                        path.lineTo(vx + u0 * sideScale / zn, yn)
                        path.close()
                        canvas.drawPath(path, paint)
                    }
                }
            }
            r++
            zn = zf
        }
    }
}
