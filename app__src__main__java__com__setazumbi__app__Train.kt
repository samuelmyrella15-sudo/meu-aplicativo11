package com.setazumbi.app

import android.app.Activity
import android.app.AlertDialog
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/**
 * Treino de aberturas (visual preto e dourado). Recebe o lado ("B" ou "P") e a abertura escolhida em TrainPickActivity.
 * Voce joga do seu lado; o app joga o outro lado dentro da teoria (OpeningBook) e avisa quando voce sai da teoria.
 * Seta dourada no tabuleiro mostra o(s) lance(s) da teoria. Com "Mostrar seta" desligado, a seta so aparece depois de um erro.
 */
class TrainActivity : Activity() {

    private class Line(val name: String, val moves: List<String>)

    private lateinit var board: BoardView
    private lateinit var nameTv: TextView
    private lateinit var ideaTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var prefs: SharedPreferences
    private lateinit var col: LinearLayout
    private val lines = ArrayList<Line>()
    private val played = ArrayList<String>()
    private val handler = Handler(Looper.getMainLooper())
    private var internal = false
    private var done = false
    private var posBefore: ChessPos = BoardStyle.startPosition()
    private var me = 1                       // 1 = voce de brancas, -1 = voce de pretas
    private var openingName = ""
    private var mineName = "brancas"
    private var oppName = "pretas"
    private var showArrow = true
    private var errored = false              // errou nesta posicao: a seta aparece mesmo com "Mostrar seta" desligado
    private var statusMsg = ""
    private var insetTop = 0
    private var insetBottom = 0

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

    // Para as pretas, o que era "Abertura X" aparece como "Defesa X"
    private fun shown(name: String): String =
        if (me == -1 && name.startsWith("Abertura ")) "Defesa " + name.removePrefix("Abertura ") else name

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdge()
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        val sideCode = intent.getStringExtra("side") ?: "B"
        val opening = intent.getStringExtra("opening") ?: "Abertura Italiana"
        openingName = intent.getStringExtra("title") ?: opening
        me = if (sideCode == "P") -1 else 1
        mineName = if (me == 1) "brancas" else "pretas"
        oppName = if (me == 1) "pretas" else "brancas"

        for (l in OpeningBook.trainLines(sideCode, opening)) {
            var p = BoardStyle.startPosition()
            val ok = ArrayList<String>()
            for (tok in l[1].split(" ")) {
                if (tok.isEmpty()) continue
                val m = GameStore.findMove(p, tok)
                if (m == 0) break
                ok.add(tok)
                p = Chess.make(p, m)
            }
            if (ok.isNotEmpty()) lines.add(Line(l[0], ok))
        }

        prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        showArrow = prefs.getBoolean("treino_seta", true)

        // Fundo escuro do jogo; conteudo numa rolagem
        val root = FrameLayout(this)
        root.setBackgroundColor(ZUi.gameBg)

        col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.addView(col, ViewGroup.LayoutParams(match, wrap))
        root.addView(scroll, FrameLayout.LayoutParams(match, match))
        setContentView(root)

        // topo: seta de voltar (dourada) e o nome da abertura na mesma linha
        val topRow = LinearLayout(this)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.gravity = Gravity.CENTER_VERTICAL
        val back = ImageView(this)
        back.setImageResource(R.drawable.ic_b_voltar)
        back.setColorFilter(Gold.gold)
        back.setPadding(dp(10), dp(10), dp(10), dp(10))
        back.contentDescription = "Voltar"
        back.setOnClickListener { finish() }
        topRow.addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))
        val topTitle = TextView(this)
        topTitle.text = shown(openingName)
        Gold.serif(topTitle, 20f, Gold.gold, true)
        topTitle.maxLines = 1
        topTitle.ellipsize = android.text.TextUtils.TruncateAt.END
        val ttlp = LinearLayout.LayoutParams(0, wrap, 1f)
        ttlp.leftMargin = dp(4)
        topRow.addView(topTitle, ttlp)
        col.addView(topRow, LinearLayout.LayoutParams(match, wrap))

        // cartao: nome da linha, frase da ideia e situacao
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(16), dp(12), dp(16), dp(12))
        card.background = Gold.cardBg(this, 20f)
        nameTv = TextView(this)
        Gold.serif(nameTv, 19f, Gold.gold, true)
        nameTv.gravity = Gravity.CENTER
        card.addView(nameTv, LinearLayout.LayoutParams(match, wrap))
        ideaTv = TextView(this)
        Gold.serif(ideaTv, 15f, Gold.textSoft, false)
        ideaTv.gravity = Gravity.CENTER
        val ilp = LinearLayout.LayoutParams(match, wrap)
        ilp.topMargin = dp(6)
        card.addView(ideaTv, ilp)
        statusTv = TextView(this)
        Gold.serif(statusTv, 14f, Gold.goldLight, true)
        statusTv.gravity = Gravity.CENTER
        val slp = LinearLayout.LayoutParams(match, wrap)
        slp.topMargin = dp(8)
        card.addView(statusTv, slp)
        val clp = LinearLayout.LayoutParams(match, wrap)
        clp.topMargin = dp(8)
        col.addView(card, clp)

        // tabuleiro com moldura dourada
        val boardFrame = FrameLayout(this)
        boardFrame.setPadding(dp(2), dp(2), dp(2), dp(2))
        boardFrame.background = Gold.cardBg(this, 4f)
        board = BoardView(this)
        board.pieceStyle = BoardStyle.pieceStyles.getOrElse(prefs.getInt("pecas", 0)) { "dourado" }
        board.boardStyle = prefs.getInt("tabuleiro", BoardStyle.DEFAULT_BOARD)
        board.whiteAtBottom = (me == 1)
        board.onMoved = { m -> if (!internal) onUserMove(m) }
        board.onPromotion = { list -> board.play(list[0]) }
        boardFrame.addView(board, FrameLayout.LayoutParams(match, wrap))
        val blp = LinearLayout.LayoutParams(match, wrap)
        blp.topMargin = dp(12)
        col.addView(boardFrame, blp)

        // barra de baixo: "Mostrar seta" (liga/desliga) e "Recomeçar", lado a lado e do mesmo tamanho
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        val swRow = LinearLayout(this)
        swRow.orientation = LinearLayout.HORIZONTAL
        swRow.gravity = Gravity.CENTER_VERTICAL
        swRow.setPadding(dp(14), 0, dp(10), 0)
        swRow.isClickable = true
        swRow.background = Gold.outlineBg(this, 18f)
        val swTv = TextView(this)
        swTv.text = "Mostrar seta"
        Gold.serif(swTv, 15f, Gold.gold, true)
        swRow.addView(swTv, LinearLayout.LayoutParams(0, wrap, 1f))
        val sw = Switch(this)
        Gold.tintSwitch(sw)
        sw.isChecked = showArrow
        sw.setOnCheckedChangeListener { _, on ->
            showArrow = on
            prefs.edit().putBoolean("treino_seta", on).apply()
            refresh()
        }
        swRow.addView(sw, LinearLayout.LayoutParams(wrap, wrap))
        swRow.setOnClickListener { sw.toggle() }
        val wlp = LinearLayout.LayoutParams(0, dp(56), 1.2f)
        wlp.rightMargin = dp(6)
        bar.addView(swRow, wlp)

        // botao "Recomecar"
        val rb = LinearLayout(this)
        rb.orientation = LinearLayout.HORIZONTAL
        rb.gravity = Gravity.CENTER
        rb.isClickable = true
        rb.contentDescription = "Recomeçar treino"
        rb.background = Gold.outlineBg(this, 18f)
        val ric = ImageView(this)
        ric.setImageResource(R.drawable.ic_g_reload)
        rb.addView(ric, LinearLayout.LayoutParams(dp(24), dp(24)))
        val rtv = TextView(this)
        rtv.text = "Recomeçar"
        Gold.serif(rtv, 15f, Gold.gold, true)
        rtv.setPadding(dp(8), 0, 0, 0)
        rb.addView(rtv, LinearLayout.LayoutParams(wrap, wrap))
        rb.setOnClickListener { restart() }
        val rlp = LinearLayout.LayoutParams(0, dp(56), 1f)
        rlp.leftMargin = dp(6)
        bar.addView(rb, rlp)
        val barLp = LinearLayout.LayoutParams(match, wrap)
        barLp.topMargin = dp(14)
        col.addView(bar, barLp)

        @Suppress("DEPRECATION")
        root.setOnApplyWindowInsetsListener { _, ins ->
            insetTop = ins.systemWindowInsetTop
            insetBottom = ins.systemWindowInsetBottom
            applyPadding()
            ins
        }
        applyPadding()
        root.requestApplyInsets()

        restart()
    }

    private fun applyPadding() {
        col.setPadding(dp(20), insetTop + dp(8), dp(20), insetBottom + dp(28))
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun matching(): List<Line> = lines.filter { it.moves.size >= played.size && it.moves.subList(0, played.size) == played }

    private fun nextMoves(): List<String> {
        val out = ArrayList<String>()
        for (l in matching()) {
            if (l.moves.size > played.size && !out.contains(l.moves[played.size])) out.add(l.moves[played.size])
        }
        return out
    }

    private fun userTurn(): Boolean = !done && board.pos.side == me

    // Seta dourada: mostra todos os lances da teoria para esta posicao (um ou mais de um)
    private fun refreshArrows() {
        if (!userTurn() || !(showArrow || errored)) {
            board.setArrows(emptyList())
            return
        }
        val arr = ArrayList<IntArray>()
        for (tok in nextMoves()) {
            val m = GameStore.findMove(board.pos, tok)
            if (m != 0) arr.add(intArrayOf(Chess.mFrom(m), Chess.mTo(m), 2))
        }
        board.setArrows(arr)
    }

    // Frase curta: se a seta esta aparecendo, explica o lance da seta; senao, explica o ultimo lance jogado
    private fun ideaText(): String {
        if (done) return "Você jogou toda a teoria desta linha."
        val ms = matching()
        if (ms.isEmpty()) return ""
        val arrowVisible = userTurn() && (showArrow || errored)
        if (arrowVisible && nextMoves().size > 1) return "Aqui a teoria tem mais de um lance possível."
        val ply = if (arrowVisible) played.size + 1 else played.size
        if (ply == 0) return OpeningBook.lineIdea(ms[0].name)
        for (l in ms) {
            if (l.moves.size >= ply) {
                val t = OpeningBook.ideaFor(l.moves.subList(0, ply).joinToString(" "))
                if (t != null) return t
            }
        }
        return OpeningBook.lineIdea(ms[0].name)
    }

    private fun updateTexts() {
        val names = ArrayList<String>()
        for (l in matching()) if (!names.contains(l.name)) names.add(l.name)
        nameTv.text = if (names.size == 1) shown(names[0]) else openingName
        ideaTv.text = ideaText()
        statusTv.text = statusMsg
    }

    private fun refresh() {
        refreshArrows()
        updateTexts()
    }

    private fun setStatus(msg: String) {
        statusMsg = msg
        refresh()
    }

    private fun restart() {
        handler.removeCallbacksAndMessages(null)
        played.clear()
        done = false
        errored = false
        internal = true
        board.reset()
        internal = false
        posBefore = board.pos
        if (me == 1) {
            board.locked = false
            setStatus("Sua vez (brancas)")
        } else {
            board.locked = true
            setStatus("As brancas estão jogando…")
            handler.postDelayed({ opponentMove() }, 700L)
        }
    }

    // Refaz o tabuleiro com os lances ja aceitos
    private fun replay() {
        internal = true
        board.reset()
        for (tok in played) {
            val m = GameStore.findMove(board.pos, tok)
            if (m == 0) break
            board.play(m, false)
        }
        internal = false
        posBefore = board.pos
    }

    private fun onUserMove(m: Int) {
        val u = GameStore.uciOf(m)
        val next = nextMoves()
        if (next.contains(u)) {
            played.add(u)
            errored = false
            posBefore = board.pos
            afterMove()
        } else {
            board.locked = true
            errored = true
            setStatus("Você saiu da teoria")
            offTheory(m, next)
        }
    }

    private fun afterMove() {
        if (nextMoves().isEmpty()) {
            complete()
            return
        }
        if (board.pos.side == me) {
            board.locked = false
            setStatus("Sua vez (" + mineName + ")")
        } else {
            board.locked = true
            setStatus("Certo! As " + oppName + " estão jogando…")
            handler.postDelayed({ opponentMove() }, 700L)
        }
    }

    private fun opponentMove() {
        val next = nextMoves()
        if (next.isEmpty() || done) return
        val tok = next[(Math.random() * next.size).toInt().coerceIn(0, next.size - 1)]
        val m = GameStore.findMove(board.pos, tok)
        if (m == 0) return
        internal = true
        board.play(m)
        internal = false
        played.add(tok)
        posBefore = board.pos
        afterMove()
    }

    private fun theoryLabels(next: List<String>): String {
        val sb = ArrayList<String>()
        for (tok in next) {
            val m = GameStore.findMove(posBefore, tok)
            if (m != 0) sb.add(Analyzer.moveLabel(posBefore, m))
        }
        return sb.joinToString("  ou  ")
    }

    private fun offTheory(m: Int, next: List<String>) {
        val mine = Analyzer.moveLabel(posBefore, m)
        val theory = theoryLabels(next)
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Você saiu da teoria!")
            .setMessage("Você jogou: " + mine + "\nNa teoria (" + openingName + ") aqui é: " + theory)
            .setCancelable(false)
            .setPositiveButton("Desfazer e tentar de novo") { _, _ ->
                replay()
                board.locked = false
                setStatus("Sua vez (" + mineName + "). Tente o lance da seta.")
            }
            .setNegativeButton("Recomeçar treino") { _, _ -> restart() }
            .show()
    }

    private fun complete() {
        done = true
        board.locked = true
        setStatus("Linha concluída!")
        val names = ArrayList<String>()
        for (l in matching()) if (l.moves.size == played.size && !names.contains(shown(l.name))) names.add(shown(l.name))
        val txt = "Linha concluída! Você jogou toda a teoria: " + (if (names.isEmpty()) openingName else names.joinToString("; "))
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Parabéns!")
            .setMessage(txt)
            .setPositiveButton("Treinar de novo") { _, _ -> restart() }
            .setNegativeButton("Fechar", null)
            .show()
    }
}
