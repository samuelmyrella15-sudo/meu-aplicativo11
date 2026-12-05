package com.setazumbi.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Treinamento, etapa 1: telas de escolha no visual preto e dourado.
 * Tela 1: Brancas ou Pretas. Tela 2: lista (aberturas das brancas / defesas das pretas).
 * Ao escolher, abre o TrainActivity com o lado ("B" ou "P") e o nome da abertura.
 */
class TrainPickActivity : Activity() {

    private var side = ""
    private lateinit var col: LinearLayout
    private var insetTop = 0
    private var insetBottom = 0
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    // Barra de cima e de baixo transparentes: o fundo passa por baixo delas (igual ao menu)
    @Suppress("DEPRECATION")
    private fun edgeToEdge() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 28) {
            val wlp = window.attributes
            wlp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = wlp
        }
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdge()

        // Fundo escuro do jogo
        val root = FrameLayout(this)
        root.setBackgroundColor(ZUi.gameBg)

        col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.addView(col, ViewGroup.LayoutParams(match, wrap))
        root.addView(scroll, FrameLayout.LayoutParams(match, match))
        setContentView(root)

        @Suppress("DEPRECATION")
        root.setOnApplyWindowInsetsListener { _, ins ->
            insetTop = ins.systemWindowInsetTop
            insetBottom = ins.systemWindowInsetBottom
            applyPadding()
            ins
        }
        root.requestApplyInsets()
        render()
    }

    private fun applyPadding() {
        col.setPadding(dp(20), insetTop + dp(8), dp(20), insetBottom + dp(28))
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        goBack()
    }

    private fun goBack() {
        if (side.isNotEmpty()) {
            side = ""
            render()
        } else {
            finish()
        }
    }

    private fun serifText(text: String, size: Float, color: Int, bold: Boolean): TextView {
        val tv = TextView(this)
        tv.text = text
        Gold.serif(tv, size, color, bold)
        tv.gravity = Gravity.CENTER
        return tv
    }

    private fun render() {
        col.removeAllViews()
        applyPadding()

        // seta de voltar (dourada)
        val back = ImageView(this)
        back.setImageResource(R.drawable.ic_b_voltar)
        back.setColorFilter(Gold.gold)
        back.setPadding(dp(10), dp(10), dp(10), dp(10))
        back.setOnClickListener { goBack() }
        col.addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))

        col.addView(View(this), LinearLayout.LayoutParams(match, dp(20)))
        if (side.isEmpty()) renderSides() else renderList()
    }

    private fun renderSides() {
        val title = serifText("Treinamento", 30f, Gold.gold, true)
        col.addView(title, LinearLayout.LayoutParams(match, wrap))
        val sub = serifText("Com qual lado você quer treinar?", 16f, Gold.textSoft, false)
        val slp = LinearLayout.LayoutParams(match, wrap)
        slp.topMargin = dp(4)
        slp.bottomMargin = dp(28)
        col.addView(sub, slp)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(sideTile(R.drawable.ic_g_crown_white, "Brancas", "Aberturas · " + OpeningBook.trainOpenings("B").count(), "B"), tileParams())
        row.addView(sideTile(R.drawable.ic_g_crown_black, "Pretas", "Defesas · " + OpeningBook.trainOpenings("P").count(), "P"), tileParams())
        col.addView(row, LinearLayout.LayoutParams(match, wrap))

        // como funciona (preenche a tela e explica o treino)
        val how = LinearLayout(this)
        how.orientation = LinearLayout.VERTICAL
        how.setPadding(dp(18), dp(16), dp(18), dp(16))
        how.background = Gold.cardBg(this, 20f)
        val ht = serifText("Como funciona", 18f, Gold.gold, true)
        ht.gravity = Gravity.START
        how.addView(ht, LinearLayout.LayoutParams(match, wrap))
        val steps = arrayOf(
            "1. Escolha o lado e a abertura que quer treinar.",
            "2. Jogue os lances da teoria; o app joga o outro lado.",
            "3. Uma seta dourada mostra o lance certo. Se você sair da teoria, o app avisa."
        )
        for (st in steps) {
            val tv = serifText(st, 15f, Gold.textSoft, false)
            tv.gravity = Gravity.START
            val lp = LinearLayout.LayoutParams(match, wrap)
            lp.topMargin = dp(10)
            how.addView(tv, lp)
        }
        val hlp = LinearLayout.LayoutParams(match, wrap)
        hlp.topMargin = dp(28)
        col.addView(how, hlp)
    }

    private fun tileParams(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(0, dp(230), 1f)
        lp.leftMargin = dp(6)
        lp.rightMargin = dp(6)
        return lp
    }

    private fun sideTile(icon: Int, name: String, kind: String, code: String): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.isClickable = true
        box.contentDescription = name
        box.background = Gold.outlineBg(this, 24f)
        val ic = ImageView(this)
        ic.setImageResource(icon)
        box.addView(ic, LinearLayout.LayoutParams(dp(68), dp(68)))
        val t = serifText(name, 22f, Gold.gold, true)
        t.setPadding(0, dp(10), 0, 0)
        box.addView(t, LinearLayout.LayoutParams(wrap, wrap))
        val k = serifText(kind, 14f, Gold.textSoft, false)
        box.addView(k, LinearLayout.LayoutParams(wrap, wrap))
        box.setOnClickListener {
            side = code
            render()
        }
        return box
    }

    private fun renderList() {
        val white = side == "B"
        val title = serifText(if (white) "Aberturas das Brancas" else "Defesas das Pretas", 26f, Gold.gold, true)
        col.addView(title, LinearLayout.LayoutParams(match, wrap))
        val sub = serifText("Escolha uma para treinar", 16f, Gold.textSoft, false)
        val slp = LinearLayout.LayoutParams(match, wrap)
        slp.topMargin = dp(4)
        slp.bottomMargin = dp(24)
        col.addView(sub, slp)

        val icon = if (white) R.drawable.ic_g_crown_white else R.drawable.ic_g_crown_black
        for (name in OpeningBook.trainOpenings(side)) {
            val n = OpeningBook.trainLines(side, name).size
            val subtitle = if (n == 1) "1 linha de teoria" else n.toString() + " linhas de teoria"
            // Para as pretas, o que era "Abertura X" aparece como "Defesa X"
            val shown = if (!white && name.startsWith("Abertura ")) "Defesa " + name.removePrefix("Abertura ") else name
            ZUi.menuButton(this, col, icon, shown, subtitle) {
                val it2 = Intent(this, TrainActivity::class.java)
                it2.putExtra("side", side)
                it2.putExtra("opening", name)
                it2.putExtra("title", shown)
                startActivity(it2)
            }
        }
    }
}
