package com.setazumbi.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.widget.Switch
import android.widget.TextView

// Base visual preto e dourado das telas novas (escolher adversario e resultado)
object Gold {
    val gold = Color.parseColor("#D8B25A")
    val goldLight = Color.parseColor("#F0D58A")
    val goldMid = Color.parseColor("#C9A24A")
    val goldDeep = Color.parseColor("#9C7C2A")
    val border = Color.parseColor("#B8923A")
    val cardFill = Color.parseColor("#F2080808")
    val buttonFill = Color.parseColor("#CC0A0A0A")
    val pressedFill = Color.parseColor("#E63A2E10")
    val textSoft = Color.parseColor("#CFC6AE")
    val textDark = Color.parseColor("#1A1405")

    fun dp(ctx: Context, v: Float): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    // Texto em fonte serifada
    fun serif(tv: TextView, size: Float, color: Int, bold: Boolean) {
        tv.textSize = size
        tv.setTextColor(color)
        tv.setTypeface(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun shape(ctx: Context, radiusDp: Float, fill: Int, strokeDp: Float, strokeColor: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.RECTANGLE
        g.cornerRadius = dp(ctx, radiusDp).toFloat()
        g.setColor(fill)
        g.setStroke(dp(ctx, strokeDp), strokeColor)
        return g
    }

    // Cartao escuro com borda dourada
    fun cardBg(ctx: Context, radiusDp: Float = 20f): GradientDrawable {
        return shape(ctx, radiusDp, cardFill, 1.5f, border)
    }

    // Botao escuro com borda dourada (muda de cor ao apertar)
    fun outlineBg(ctx: Context, radiusDp: Float = 16f): StateListDrawable {
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_pressed), shape(ctx, radiusDp, pressedFill, 1.5f, goldLight))
        s.addState(intArrayOf(), shape(ctx, radiusDp, buttonFill, 1.5f, border))
        return s
    }

    // Botao dourado cheio (degrade), para a opcao selecionada
    fun fillBg(ctx: Context, radiusDp: Float = 16f): GradientDrawable {
        val g = shape(ctx, radiusDp, goldMid, 1.5f, goldLight)
        g.orientation = GradientDrawable.Orientation.TOP_BOTTOM
        g.colors = intArrayOf(goldLight, goldMid, goldDeep)
        return g
    }

    // Interruptor dourado
    fun tintSwitch(sw: Switch) {
        val checked = intArrayOf(android.R.attr.state_checked)
        val none = intArrayOf()
        sw.thumbTintList = ColorStateList(arrayOf(checked, none), intArrayOf(goldLight, Color.parseColor("#8A8A8A")))
        sw.trackTintList = ColorStateList(arrayOf(checked, none), intArrayOf(goldDeep, Color.parseColor("#3A3A3A")))
    }
}
