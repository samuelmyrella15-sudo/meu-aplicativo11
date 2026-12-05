package com.setazumbi.app

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// Visual preto e dourado compartilhado pelas telas de Configuracoes e Ferramentas
object ZUi {
    // Fundo escuro do jogo (o mesmo do tabuleiro). Telas fora do menu inicial usam este fundo.
    val gameBg = Color.parseColor("#121212")
    val goldText = Color.parseColor("#C8A951")
    val goldBorder = Color.parseColor("#9C7C2A")
    val btnFill = Color.parseColor("#E6101010")
    val btnPressed = Color.parseColor("#E63A2E10")

    fun dp(a: Activity, v: Int): Int = (v * a.resources.displayMetrics.density).toInt()

    fun background(a: Activity): StateListDrawable {
        fun shape(fill: Int): GradientDrawable {
            val g = GradientDrawable()
            g.shape = GradientDrawable.RECTANGLE
            g.cornerRadius = dp(a, 12).toFloat()
            g.setColor(fill)
            g.setStroke(dp(a, 1), goldBorder)
            return g
        }
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_pressed), shape(btnPressed))
        s.addState(intArrayOf(), shape(btnFill))
        return s
    }

    fun button(a: Activity, col: LinearLayout, icon: Int, text: String, height: Int, onClick: () -> Unit): Button {
        val b = Button(a)
        b.isAllCaps = false
        b.textSize = 16f
        b.text = text
        b.setTextColor(goldText)
        b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        b.setPadding(dp(a, 18), 0, dp(a, 18), 0)
        b.stateListAnimator = null
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
        b.compoundDrawablePadding = dp(a, 14)
        b.background = background(a)
        b.setOnClickListener { onClick() }
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, height))
        p.bottomMargin = dp(a, 14)
        col.addView(b, p)
        return b
    }

    // Botao grande do menu (icone, titulo em serifa, subtitulo e seta). Desenhado no app, sem imagem pronta.
    val menuTitle = Color.parseColor("#D8B25A")
    val menuSub = Color.parseColor("#CFC6AE")
    val menuBorder = Color.parseColor("#B8923A")
    val menuFill = Color.parseColor("#D9060606")
    val menuPressed = Color.parseColor("#E63A2E10")

    fun menuBackground(a: Activity): StateListDrawable {
        fun shape(fill: Int): GradientDrawable {
            val g = GradientDrawable()
            g.shape = GradientDrawable.RECTANGLE
            g.cornerRadius = dp(a, 28).toFloat()
            g.setColor(fill)
            g.setStroke((1.5f * a.resources.displayMetrics.density).toInt(), menuBorder)
            return g
        }
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_pressed), shape(menuPressed))
        s.addState(intArrayOf(), shape(menuFill))
        return s
    }

    fun menuButton(a: Activity, col: LinearLayout, icon: Int, title: String, subtitle: String, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(a)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(a, 22), 0, dp(a, 18), 0)
        row.isClickable = true
        row.contentDescription = title
        row.background = menuBackground(a)
        row.setOnClickListener { onClick() }

        val ic = ImageView(a)
        ic.setImageResource(icon)
        row.addView(ic, LinearLayout.LayoutParams(dp(a, 30), dp(a, 30)))

        val texts = LinearLayout(a)
        texts.orientation = LinearLayout.VERTICAL
        val t = TextView(a)
        t.text = title
        t.textSize = 19f
        t.setTypeface(Typeface.SERIF, Typeface.BOLD)
        t.setTextColor(menuTitle)
        val s = TextView(a)
        s.text = subtitle
        s.textSize = 13f
        s.setTypeface(Typeface.SERIF, Typeface.NORMAL)
        s.setTextColor(menuSub)
        texts.addView(t)
        texts.addView(s)
        val tp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        tp.leftMargin = dp(a, 18)
        row.addView(texts, tp)

        val chev = ImageView(a)
        chev.setImageResource(R.drawable.ic_chevron)
        row.addView(chev, LinearLayout.LayoutParams(dp(a, 24), dp(a, 24)))

        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 72))
        p.bottomMargin = dp(a, 12)
        col.addView(row, p)
        return row
    }

    fun label(a: Activity, col: LinearLayout, text: String, size: Float): TextView {
        val tv = TextView(a)
        tv.text = text
        tv.textSize = size
        tv.setTextColor(goldText)
        tv.setPadding(dp(a, 4), dp(a, 6), dp(a, 4), dp(a, 10))
        col.addView(tv)
        return tv
    }

    // Monta a tela (fundo escuro do jogo, botao Voltar e titulo) e devolve a coluna para colocar o conteudo
    @Suppress("DEPRECATION")
    fun screen(a: Activity, title: String): LinearLayout {
        // Barras do sistema escuras, iguais ao fundo
        a.window.statusBarColor = gameBg
        a.window.navigationBarColor = gameBg
        a.window.decorView.systemUiVisibility = a.window.decorView.systemUiVisibility and
            (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()

        val root = FrameLayout(a)
        root.setBackgroundColor(gameBg)

        val col = LinearLayout(a)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(a, 24), dp(a, 40), dp(a, 24), dp(a, 32))

        button(a, col, R.drawable.ic_voltar, "Voltar", 52) { a.finish() }

        val t = TextView(a)
        t.text = title
        t.textSize = 24f
        t.setTypeface(null, Typeface.BOLD)
        t.setTextColor(goldText)
        t.setPadding(dp(a, 4), dp(a, 10), dp(a, 4), dp(a, 16))
        col.addView(t)

        val scroll = ScrollView(a)
        scroll.isFillViewport = true
        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        a.setContentView(root)
        return col
    }
}
