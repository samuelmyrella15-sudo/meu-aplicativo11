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

    // ---------------- Etapa 2: pecas das telas organizadas (Configuracoes, Historico, Analise) ----------------

    // Barras do sistema escuras, iguais ao fundo do jogo
    @Suppress("DEPRECATION")
    private fun darkBars(a: Activity) {
        a.window.statusBarColor = gameBg
        a.window.navigationBarColor = gameBg
        a.window.decorView.systemUiVisibility = a.window.decorView.systemUiVisibility and
            (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()
    }

    // Tela no estilo dourado: fundo escuro, seta de voltar, titulo em serifa e subtitulo. Devolve a coluna para o conteudo.
    fun screenGold(a: Activity, title: String, subtitle: String): LinearLayout {
        darkBars(a)
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val root = FrameLayout(a)
        root.setBackgroundColor(gameBg)

        val col = LinearLayout(a)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(a, 20), dp(a, 8), dp(a, 20), dp(a, 28))

        val back = ImageView(a)
        back.setImageResource(R.drawable.ic_b_voltar)
        back.setColorFilter(Gold.gold)
        back.setPadding(dp(a, 10), dp(a, 10), dp(a, 10), dp(a, 10))
        back.contentDescription = "Voltar"
        back.setOnClickListener { a.finish() }
        col.addView(back, LinearLayout.LayoutParams(dp(a, 48), dp(a, 48)))

        val t = TextView(a)
        t.text = title
        Gold.serif(t, 28f, Gold.gold, true)
        t.setPadding(dp(a, 4), dp(a, 12), dp(a, 4), 0)
        col.addView(t, LinearLayout.LayoutParams(match, wrap))
        if (subtitle.isNotEmpty()) {
            val s = TextView(a)
            s.text = subtitle
            Gold.serif(s, 15f, Gold.textSoft, false)
            s.setPadding(dp(a, 4), dp(a, 4), dp(a, 4), 0)
            col.addView(s, LinearLayout.LayoutParams(match, wrap))
        }
        col.addView(View(a), LinearLayout.LayoutParams(match, dp(a, 14)))

        val scroll = ScrollView(a)
        scroll.isFillViewport = true
        scroll.addView(col, ViewGroup.LayoutParams(match, wrap))
        root.addView(scroll, FrameLayout.LayoutParams(match, match))
        a.setContentView(root)
        return col
    }

    // Grupo de configuracoes: titulo pequeno dourado + cartao. Devolve o cartao para colocar as linhas dentro.
    fun section(a: Activity, col: LinearLayout, title: String): LinearLayout {
        val h = TextView(a)
        h.text = title
        Gold.serif(h, 13f, Gold.gold, true)
        h.letterSpacing = 0.1f
        h.setPadding(dp(a, 6), dp(a, 18), dp(a, 6), dp(a, 8))
        col.addView(h, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val card = LinearLayout(a)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(a, 16), dp(a, 16), dp(a, 16), dp(a, 16))
        card.background = Gold.cardBg(a, 20f)
        col.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return card
    }

    // Opcoes lado a lado (a escolhida fica dourada cheia). Mostra todas as opcoes de uma vez, sem precisar tocar para trocar.
    fun chips(a: Activity, parent: LinearLayout, labels: List<String>, selected: Int, perRow: Int, onPick: (Int) -> Unit) {
        val views = ArrayList<TextView>()
        var cur = selected
        fun paint() {
            for (i in views.indices) {
                val v = views[i]
                if (i == cur) {
                    v.background = Gold.fillBg(a, 14f)
                    v.setTextColor(Gold.textDark)
                } else {
                    v.background = Gold.outlineBg(a, 14f)
                    v.setTextColor(Gold.gold)
                }
            }
        }
        var rowLayout: LinearLayout? = null
        for (i in labels.indices) {
            if (i % perRow == 0) {
                val r = LinearLayout(a)
                r.orientation = LinearLayout.HORIZONTAL
                val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                if (i > 0) rlp.topMargin = dp(a, 8)
                parent.addView(r, rlp)
                rowLayout = r
            }
            val tv = TextView(a)
            tv.text = labels[i]
            Gold.serif(tv, 14f, Gold.gold, true)
            tv.gravity = Gravity.CENTER
            tv.isClickable = true
            tv.maxLines = 1
            tv.setPadding(dp(a, 4), 0, dp(a, 4), 0)
            val lp = LinearLayout.LayoutParams(0, dp(a, 44), 1f)
            if (i % perRow != 0) lp.leftMargin = dp(a, 8)
            rowLayout!!.addView(tv, lp)
            views.add(tv)
            val idx = i
            tv.setOnClickListener {
                cur = idx
                paint()
                onPick(idx)
            }
        }
        // completa a ultima linha com espacos vazios para os botoes ficarem do mesmo tamanho
        val rest = (perRow - labels.size % perRow) % perRow
        for (k in 0 until rest) {
            val lp = LinearLayout.LayoutParams(0, dp(a, 44), 1f)
            lp.leftMargin = dp(a, 8)
            rowLayout!!.addView(View(a), lp)
        }
        paint()
    }

    // Etiqueta arredondada colorida (ex.: "Permitido", "5 erros"). Pode ser chamada de novo para atualizar o texto.
    fun pill(a: Activity, tv: TextView, text: String, color: Int) {
        tv.text = text
        Gold.serif(tv, 12f, color, true)
        tv.gravity = Gravity.CENTER
        tv.setPadding(dp(a, 10), dp(a, 4), dp(a, 10), dp(a, 4))
        val g = GradientDrawable()
        g.shape = GradientDrawable.RECTANGLE
        g.cornerRadius = dp(a, 14).toFloat()
        g.setColor((color and 0x00FFFFFF) or 0x26000000)
        g.setStroke(dp(a, 1), color)
        tv.background = g
    }
}
