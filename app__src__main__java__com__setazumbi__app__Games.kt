package com.setazumbi.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.MotionEvent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Etapa 5: partidas salvas no celular (uma pasta "partidas" com um arquivo .json por partida). */
object GameStore {

    class Saved(
        val id: Long,
        val humanWhite: Boolean,
        val level: String,
        val result: String,
        val moves: List<String>
    )

    private fun dir(ctx: Context): File {
        val d = File(ctx.filesDir, "partidas")
        d.mkdirs()
        return d
    }

    fun save(ctx: Context, s: Saved) {
        try {
            val o = JSONObject()
            o.put("id", s.id)
            o.put("humanWhite", s.humanWhite)
            o.put("level", s.level)
            o.put("result", s.result)
            val arr = JSONArray()
            for (m in s.moves) arr.put(m)
            o.put("moves", arr)
            File(dir(ctx), "g_" + s.id + ".json").writeText(o.toString())
        } catch (e: Exception) {
        }
    }

    private fun parse(f: File): Saved? {
        return try {
            val o = JSONObject(f.readText())
            val arr = o.getJSONArray("moves")
            val list = ArrayList<String>()
            for (i in 0 until arr.length()) list.add(arr.getString(i))
            Saved(o.getLong("id"), o.getBoolean("humanWhite"), o.optString("level", ""), o.optString("result", ""), list)
        } catch (e: Exception) {
            null
        }
    }

    fun list(ctx: Context): List<Saved> {
        val out = ArrayList<Saved>()
        val files = dir(ctx).listFiles() ?: return out
        for (f in files) {
            if (!f.name.startsWith("g_") || !f.name.endsWith(".json")) continue
            val s = parse(f)
            if (s != null) out.add(s)
        }
        out.sortByDescending { it.id }
        return out
    }

    fun load(ctx: Context, id: Long): Saved? {
        val f = File(dir(ctx), "g_" + id + ".json")
        return if (f.exists()) parse(f) else null
    }

    // Etapa 5: second/score/score2 guardam o 2o melhor lance e as notas (analises antigas nao tem: listas vazias)
    class Analysis(
        val best: List<String>,
        val loss: List<Int>,
        val second: List<String> = emptyList(),
        val score: List<Int> = emptyList(),
        val score2: List<Int> = emptyList()
    ) {
        val hasExtra: Boolean get() = second.size == best.size && score.size == best.size + 1 && score2.size == best.size
    }

    fun saveAnalysis(ctx: Context, id: Long, a: Analysis) {
        try {
            val o = JSONObject()
            val b = JSONArray()
            for (s in a.best) b.put(s)
            val l = JSONArray()
            for (v in a.loss) l.put(v)
            o.put("best", b)
            o.put("loss", l)
            if (a.hasExtra) {
                val js = JSONArray()
                for (s in a.second) js.put(s)
                val jc = JSONArray()
                for (s in a.score) jc.put(s)
                val jc2 = JSONArray()
                for (s in a.score2) jc2.put(s)
                o.put("second", js)
                o.put("score", jc)
                o.put("score2", jc2)
            }
            File(dir(ctx), "a_" + id + ".json").writeText(o.toString())
        } catch (e: Exception) {
        }
    }

    fun loadAnalysis(ctx: Context, id: Long): Analysis? {
        return try {
            val f = File(dir(ctx), "a_" + id + ".json")
            if (!f.exists()) return null
            val o = JSONObject(f.readText())
            val b = o.getJSONArray("best")
            val l = o.getJSONArray("loss")
            val best = ArrayList<String>()
            val loss = ArrayList<Int>()
            for (i in 0 until b.length()) best.add(b.getString(i))
            for (i in 0 until l.length()) loss.add(l.getInt(i))
            val sec = ArrayList<String>()
            val sc = ArrayList<Int>()
            val sc2 = ArrayList<Int>()
            val js = o.optJSONArray("second")
            val jc = o.optJSONArray("score")
            val jc2 = o.optJSONArray("score2")
            if (js != null && jc != null && jc2 != null) {
                for (i in 0 until js.length()) sec.add(js.getString(i))
                for (i in 0 until jc.length()) sc.add(jc.getInt(i))
                for (i in 0 until jc2.length()) sc2.add(jc2.getInt(i))
            }
            Analysis(best, loss, sec, sc, sc2)
        } catch (e: Exception) {
            null
        }
    }

    fun delete(ctx: Context, id: Long) {
        try {
            File(dir(ctx), "g_" + id + ".json").delete()
            File(dir(ctx), "a_" + id + ".json").delete()
        } catch (e: Exception) {
        }
    }

    fun dateText(id: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date(id))

    fun uciOf(m: Int): String {
        var s = BoardStyle.squareName(Chess.mFrom(m)) + BoardStyle.squareName(Chess.mTo(m))
        when (Chess.mPromo(m)) {
            0 -> {}
            Chess.R -> s += "r"
            Chess.N -> s += "n"
            Chess.B -> s += "b"
            else -> s += "q"
        }
        return s
    }

    fun findMove(p: ChessPos, s: String): Int {
        val t = IntArray(256)
        val n = Chess.legal(p, t)
        for (k in 0 until n) {
            if (uciOf(t[k]) == s) return t[k]
        }
        return 0
    }
}

/** Lista das partidas salvas (mais novas primeiro). Historico e Analise usam a mesma lista, mas com visuais diferentes. */
class GamesActivity : Activity() {

    private lateinit var box: LinearLayout
    private var analise = false

    private val cWin = Color.parseColor("#81B64C")
    private val cLoss = Color.parseColor("#CA3431")
    private val cDraw = Color.parseColor("#CFC6AE")
    private val cOpen = Color.parseColor("#8A8A8A")
    private val cGrave = Color.parseColor("#CA3431")
    private val cErro = Color.parseColor("#E58F2A")
    private val cImp = Color.parseColor("#F7C631")
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun dp(v: Int): Int = ZUi.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        analise = intent.getBooleanExtra("analise", false)
        val col = ZUi.screenGold(
            this,
            if (analise) "Análise de partidas" else "Histórico de partidas",
            if (analise) "Escolha uma partida para analisar ou ver a análise" else "Suas partidas contra o Stockfish"
        )
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        col.addView(box, LinearLayout.LayoutParams(match, wrap))
    }

    override fun onResume() {
        super.onResume()
        box.removeAllViews()
        val all = GameStore.list(this)
        val list = if (analise) all.filter { it.moves.isNotEmpty() } else all
        if (list.isEmpty()) {
            val c = LinearLayout(this)
            c.orientation = LinearLayout.VERTICAL
            c.setPadding(dp(18), dp(22), dp(18), dp(22))
            c.background = Gold.cardBg(this, 20f)
            line(c, "Nenhuma partida salva ainda", 18f, Gold.gold, true).gravity = Gravity.CENTER
            val t = line(c, "As partidas são salvas sozinhas, a cada lance.", 14f, Gold.textSoft, false)
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(6), 0, 0)
            box.addView(c, LinearLayout.LayoutParams(match, wrap))
            return
        }
        if (analise) buildAnalise(list) else buildHistorico(list)
    }

    // ---------- pecas comuns ----------

    private fun line(parent: LinearLayout, text: String, size: Float, color: Int, bold: Boolean): TextView {
        val tv = TextView(this)
        tv.text = text
        Gold.serif(tv, size, color, bold)
        parent.addView(tv, LinearLayout.LayoutParams(wrap, wrap))
        return tv
    }

    // Cartao tocavel da lista (abre a partida)
    private fun cardRow(s: GameStore.Saved): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(14), dp(14), dp(12), dp(14))
        row.isClickable = true
        row.background = Gold.outlineBg(this, 20f)
        row.setOnClickListener {
            startActivity(Intent(this, ReviewActivity::class.java).putExtra("id", s.id))
        }
        val lp = LinearLayout.LayoutParams(match, wrap)
        lp.bottomMargin = dp(12)
        box.addView(row, lp)
        return row
    }

    private fun iconView(row: LinearLayout, res: Int) {
        val ic = ImageView(this)
        ic.setImageResource(res)
        row.addView(ic, LinearLayout.LayoutParams(dp(40), dp(40)))
    }

    private fun textsColumn(row: LinearLayout): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        val lp = LinearLayout.LayoutParams(0, wrap, 1f)
        lp.leftMargin = dp(14)
        row.addView(c, lp)
        return c
    }

    private fun chevron(row: LinearLayout) {
        val ch = ImageView(this)
        ch.setImageResource(R.drawable.ic_chevron)
        val lp = LinearLayout.LayoutParams(dp(22), dp(22))
        lp.leftMargin = dp(6)
        row.addView(ch, lp)
    }

    // Caixa de resumo no topo da lista: varios numeros lado a lado
    private fun statsCard(items: List<Triple<Int, String, Int>>) {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.HORIZONTAL
        c.setPadding(dp(8), dp(14), dp(8), dp(14))
        c.background = Gold.cardBg(this, 20f)
        for (it2 in items) {
            val b = LinearLayout(this)
            b.orientation = LinearLayout.VERTICAL
            b.gravity = Gravity.CENTER
            val n = line(b, it2.first.toString(), 26f, it2.third, true)
            n.gravity = Gravity.CENTER
            val l = line(b, it2.second, 12f, Gold.textSoft, false)
            l.gravity = Gravity.CENTER
            c.addView(b, LinearLayout.LayoutParams(0, wrap, 1f))
        }
        val lp = LinearLayout.LayoutParams(match, wrap)
        lp.bottomMargin = dp(16)
        box.addView(c, lp)
    }

    private fun levelShort(s: GameStore.Saved): String = "Stockfish " + s.level.substringAfter(" - ")

    private fun sideText(s: GameStore.Saved): String = if (s.humanWhite) "Brancas" else "Pretas"

    // 1 = voce ganhou, -1 = voce perdeu, 0 = empate, 2 = nao terminada
    private fun outcome(s: GameStore.Saved): Int {
        val r = s.result
        if (r.startsWith("Empate")) return 0
        val i = r.indexOf("Vitória das ")
        if (i >= 0) {
            val whiteWon = r.substring(i + 12).startsWith("brancas")
            return if (whiteWon == s.humanWhite) 1 else -1
        }
        return 2
    }

    private fun reasonOf(r: String): String = when {
        r.startsWith("Xeque-mate") -> "Xeque-mate"
        r.startsWith("Você desistiu") -> "Abandono"
        r.contains("afogamento") -> "Afogamento"
        r.contains("material insuficiente") -> "Material insuficiente"
        r.contains("tripla") -> "Tripla repetição"
        r.contains("50 lances") -> "Regra dos 50 lances"
        else -> ""
    }

    // ---------- Historico: resultado de cada partida em destaque ----------

    private fun buildHistorico(list: List<GameStore.Saved>) {
        var wins = 0
        var draws = 0
        var losses = 0
        for (s in list) {
            when (outcome(s)) {
                1 -> wins++
                0 -> draws++
                -1 -> losses++
            }
        }
        statsCard(
            listOf(
                Triple(list.size, "Partidas", Gold.gold),
                Triple(wins, "Vitórias", cWin),
                Triple(draws, "Empates", cDraw),
                Triple(losses, "Derrotas", cLoss)
            )
        )
        for (s in list) {
            val o = outcome(s)
            val word = when (o) {
                1 -> "Vitória"
                -1 -> "Derrota"
                0 -> "Empate"
                else -> "Não terminada"
            }
            val color = when (o) {
                1 -> cWin
                -1 -> cLoss
                0 -> cDraw
                else -> cOpen
            }
            val row = cardRow(s)
            iconView(row, if (s.humanWhite) R.drawable.ic_g_crown_white else R.drawable.ic_g_crown_black)
            val c = textsColumn(row)
            line(c, word, 19f, color, true)
            line(c, "vs " + levelShort(s), 15f, Gold.goldLight, false)
            val reason = reasonOf(s.result)
            line(c, sideText(s) + " · " + s.moves.size + " lances" + (if (reason.isEmpty()) "" else " · " + reason), 13f, Gold.textSoft, false)
            line(c, GameStore.dateText(s.id), 12f, Gold.textSoft, false)
            chevron(row)
        }
    }

    // ---------- Analise: situacao da analise de cada partida ----------

    private fun analysisOf(s: GameStore.Saved): GameStore.Analysis? {
        val a = GameStore.loadAnalysis(this, s.id) ?: return null
        return if (a.best.size == s.moves.size && a.loss.size == s.moves.size) a else null
    }

    private fun plural(n: Int, one: String, many: String): String = n.toString() + " " + (if (n == 1) one else many)

    private fun buildAnalise(list: List<GameStore.Saved>) {
        val results = HashMap<Long, GameStore.Analysis?>()
        var done = 0
        for (s in list) {
            val a = analysisOf(s)
            results[s.id] = a
            if (a != null) done++
        }
        statsCard(
            listOf(
                Triple(list.size, "Partidas", Gold.gold),
                Triple(done, "Analisadas", cWin),
                Triple(list.size - done, "Sem análise", cOpen)
            )
        )
        for (s in list) {
            val a = results[s.id]
            val row = cardRow(s)
            iconView(row, if (a != null) R.drawable.ic_g_star else R.drawable.ic_g_search)
            val c = textsColumn(row)
            line(c, "vs " + levelShort(s) + " · " + sideText(s), 16f, Gold.gold, true)
            line(c, GameStore.dateText(s.id) + " · " + s.moves.size + " lances", 12f, Gold.textSoft, false)
            if (a == null) {
                val t = line(c, "Ainda não analisada. Toque para analisar.", 13f, Gold.textSoft, false)
                t.setPadding(0, dp(8), 0, 0)
            } else {
                // so os lances do jogador contam: mesmas faixas de erro da tela de rever partida
                var g1 = 0
                var g2 = 0
                var g3 = 0
                for (i in s.moves.indices) {
                    if ((i % 2 == 0) != s.humanWhite) continue
                    val loss = a.loss[i]
                    if (loss >= AvaliacaoLances.ERRO_GRAVE_DE) g1++ else if (loss >= AvaliacaoLances.ERRO_DE) g2++ else if (loss >= AvaliacaoLances.IMPRECISAO_DE) g3++
                }
                val pills = LinearLayout(this)
                pills.orientation = LinearLayout.HORIZONTAL
                fun addPill(text: String, color: Int) {
                    val p = TextView(this)
                    ZUi.pill(this, p, text, color)
                    p.textSize = 11f
                    p.setPadding(dp(7), dp(3), dp(7), dp(3))
                    val lp = LinearLayout.LayoutParams(wrap, wrap)
                    lp.rightMargin = dp(6)
                    pills.addView(p, lp)
                }
                if (g1 + g2 + g3 == 0) {
                    addPill("Sem erros", cWin)
                } else {
                    if (g1 > 0) addPill(plural(g1, "grave", "graves"), cGrave)
                    if (g2 > 0) addPill(plural(g2, "erro", "erros"), cErro)
                    if (g3 > 0) addPill(plural(g3, "imprecisão", "imprecisões"), cImp)
                }
                val plp = LinearLayout.LayoutParams(wrap, wrap)
                plp.topMargin = dp(8)
                c.addView(pills, plp)
            }
            chevron(row)
        }
    }
}

/** Andamento da analise automatica do fim da partida (feita na tela de jogo). A Revisao le daqui para mostrar a barra de porcentagem. */
object AnaliseAndamento {
    @Volatile var id = 0L
    @Volatile var estado = 0 // 0 = nada, 1 = analisando, 2 = pronta (ja salva), 3 = nao terminou
    @Volatile var feito = 0
    @Volatile var total = 1

    fun comecar(gameId: Long, posicoes: Int) {
        id = gameId
        total = posicoes
        feito = 0
        estado = 1
    }

    fun terminar(gameId: Long, novoEstado: Int) {
        if (id == gameId) estado = novoEstado
    }
}

// ================= Etapa 4: grafico e medidor de vantagem =================

// Nota em centipeoes (positivo = brancas melhor, limitada a +-1000) -> 0..1 (0 = pretas ganhando, 0,5 = igual, 1 = brancas ganhando)
internal fun fracVantagem(cp: Int): Float = (0.5 + 0.5 * Math.tanh(cp.coerceIn(-1000, 1000) / 350.0)).toFloat()

// Texto da vantagem: +1,2 = brancas melhor; -0,8 = pretas melhor. 1000 pode ser mate ou 10 peoes ou mais.
internal fun textoVantagem(cp: Int): String {
    if (cp >= 1000) return "+10 ou mais"
    if (cp <= -1000) return "-10 ou mais"
    val dec = (abs(cp) + 5) / 10
    if (dec == 0) return "0,0"
    return (if (cp > 0) "+" else "-") + (dec / 10) + "," + (dec % 10)
}

/** Medidor de vantagem: barra horizontal. Parte clara = brancas, parte escura = pretas. Numero positivo = brancas melhor. */
internal class MedidorVantagem(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val rect = RectF()
    private val d = ctx.resources.displayMetrics.density
    private var cp = 0

    fun setValue(v: Int) {
        cp = v.coerceIn(-1000, 1000)
        contentDescription = "Vantagem: " + textoVantagem(cp)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        clip.reset()
        clip.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        paint.style = Paint.Style.FILL
        paint.color = 0xFF2B2B2B.toInt()
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.color = 0xFFEDE6D2.toInt()
        canvas.drawRect(0f, 0f, w * fracVantagem(cp), h, paint)
        paint.color = Gold.goldDeep
        canvas.drawRect(w / 2f - d, 0f, w / 2f + d, h, paint)
        canvas.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f * d
        paint.color = Gold.border
        val half = paint.strokeWidth / 2f
        rect.set(half, half, w - half, h - half)
        canvas.drawRoundRect(rect, r - half, r - half, paint)
        paint.style = Paint.Style.FILL
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        paint.textSize = h * 0.5f
        val t = textoVantagem(cp)
        val ty = h / 2f - (paint.descent() + paint.ascent()) / 2f
        if (cp >= 0) {
            paint.color = 0xFF1A1405.toInt()
            canvas.drawText(t, h * 0.5f, ty, paint)
        } else {
            paint.color = Gold.textSoft
            canvas.drawText(t, w - h * 0.5f - paint.measureText(t), ty, paint)
        }
    }
}

/**
 * Grafico da partida: altura da curva = vantagem em cada posicao (parte clara = brancas melhor).
 * Pontos coloridos = erros e jogadas especiais. Toque ou arraste para ir ao lance.
 */
internal class GraficoVantagem(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val d = ctx.resources.displayMetrics.density
    private var vals: IntArray? = null // vantagem das brancas em cada posicao 0..n
    private var cats: List<CategoriaLance> = emptyList()
    var onPick: ((Int) -> Unit)? = null
    var atual = 0
        set(v) {
            field = v
            invalidate()
        }

    init {
        background = Gold.cardBg(ctx, 16f)
    }

    fun setData(v: IntArray?, c: List<CategoriaLance>) {
        vals = v
        cats = c
        invalidate()
    }

    private fun left(): Float = 14f * d
    private fun right(): Float = width - 14f * d
    private fun top(): Float = 12f * d
    private fun bottom(): Float = height - 12f * d
    private fun px(k: Int, n: Int): Float = left() + (right() - left()) * k / maxOf(n, 1)
    private fun py(v: Int): Float = top() + (bottom() - top()) * (1f - fracVantagem(v))

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val v = vals ?: return
        val n = v.size - 1
        if (n < 1 || width <= 0) return
        // area clara: de baixo ate a curva
        path.reset()
        path.moveTo(px(0, n), bottom())
        for (k in 0..n) path.lineTo(px(k, n), py(v[k]))
        path.lineTo(px(n, n), bottom())
        path.close()
        paint.style = Paint.Style.FILL
        paint.pathEffect = null
        paint.color = 0xFFD9D2BE.toInt()
        canvas.drawPath(path, paint)
        // linha do zero (posicao igual)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = d
        paint.color = Gold.goldDeep
        paint.pathEffect = DashPathEffect(floatArrayOf(5f * d, 4f * d), 0f)
        canvas.drawLine(left(), py(0), right(), py(0), paint)
        paint.pathEffect = null
        // curva
        path.reset()
        path.moveTo(px(0, n), py(v[0]))
        for (k in 1..n) path.lineTo(px(k, n), py(v[k]))
        paint.strokeWidth = 1.5f * d
        paint.color = Gold.gold
        canvas.drawPath(path, paint)
        // pontos: erros e jogadas especiais (depois do lance k a posicao e k)
        paint.style = Paint.Style.FILL
        for (k in 1..n) {
            val c = cats.getOrNull(k - 1) ?: continue
            if (c.ruim || c == CategoriaLance.BRILHANTE || c == CategoriaLance.GENIAL) {
                paint.color = c.cor
                canvas.drawCircle(px(k, n), py(v[k]), 3.5f * d, paint)
            }
        }
        // posicao atual
        val a = atual.coerceIn(0, n)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f * d
        paint.color = Gold.goldLight
        canvas.drawLine(px(a, n), top(), px(a, n), bottom(), paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(px(a, n), py(v[a]), 5f * d, paint)
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val v = vals ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val n = v.size - 1
                if (n >= 1 && right() > left()) {
                    val k = Math.round((e.x - left()) / (right() - left()) * n).coerceIn(0, n)
                    if (k != atual) {
                        atual = k
                        onPick?.invoke(k)
                    }
                }
            }
            MotionEvent.ACTION_UP -> performClick()
        }
        return true
    }
}

/** Rever uma partida salva, lance a lance, e analisar com o Stockfish (Etapa 6). */
class ReviewActivity : Activity() {

    private lateinit var board: BoardView
    private lateinit var info: TextView
    private lateinit var game: GameStore.Saved
    private lateinit var col: LinearLayout
    private lateinit var resBox: LinearLayout
    private lateinit var progress: TextView
    private lateinit var bar: ProgressBar
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var analyzeBtn: Button
    private val mv = ArrayList<Int>()
    private val poss = ArrayList<ChessPos>()
    private var idx = 0
    private var analysis: GameStore.Analysis? = null
    private var cats: List<CategoriaLance> = emptyList() // categoria de cada lance, a mesma do fim de partida
    @Volatile private var cancelled = false
    private var analyzing = false
    private var ready = false

    // Etapa 4: grafico, medidor e lista de erros
    private lateinit var graph: GraficoVantagem
    private lateinit var graphHint: TextView
    private lateinit var meter: MedidorVantagem
    private lateinit var rowsBox: LinearLayout
    private val rowMoves = ArrayList<Int>()
    private val rowViews = ArrayList<LinearLayout>()
    private var whiteVals: IntArray? = null // vantagem das brancas em cada posicao (positivo = brancas melhor)
    private var onlyMine = false

    private fun dp(v: Int): Int = ZUi.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra("id", 0L)
        val g = GameStore.load(this, id)
        if (g == null) {
            finish()
            return
        }
        game = g
        var p = BoardStyle.startPosition()
        poss.add(p)
        for (s in g.moves) {
            val m = GameStore.findMove(p, s)
            if (m == 0) break
            mv.add(m)
            p = Chess.make(p, m)
            poss.add(p)
        }
        analysis = GameStore.loadAnalysis(this, id)
        if (analysis != null && analysis!!.best.size != mv.size) analysis = null

        col = ZUi.screen(this, "Rever partida")
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val white = if (g.humanWhite) "Você" else "Stockfish"
        val black = if (g.humanWhite) "Stockfish" else "Você"
        ZUi.label(this, col, GameStore.dateText(g.id) + "\nBrancas: " + white + " · Pretas: " + black + "\nStockfish " + g.level + "\n" + g.result, 13f)

        // Etapa 4: grafico de vantagem no topo (toque ou arraste para ir ao lance) e medidor de vantagem em cima do tabuleiro
        graph = GraficoVantagem(this)
        graph.visibility = View.GONE
        graph.onPick = { k -> show(k, true) }
        val glp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120))
        glp.bottomMargin = dp(4)
        col.addView(graph, glp)
        graphHint = ZUi.label(this, col, "Toque em \"Analisar partida\" para ver o gráfico e o medidor de vantagem.", 12f)
        meter = MedidorVantagem(this)
        meter.visibility = View.GONE
        val mlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30))
        mlp.bottomMargin = dp(10)
        col.addView(meter, mlp)

        board = BoardView(this)
        board.pieceStyle = BoardStyle.pieceStyles.getOrElse(prefs.getInt("pecas", 0)) { "dourado" }
        board.boardStyle = prefs.getInt("tabuleiro", BoardStyle.DEFAULT_BOARD)
        board.whiteAtBottom = g.humanWhite
        board.locked = true
        col.addView(board, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        info = ZUi.label(this, col, "", 16f)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        fun nav(t: String, f: () -> Unit) {
            val b = Button(this)
            b.text = t
            b.isAllCaps = false
            b.textSize = 20f
            b.setTextColor(ZUi.goldText)
            b.background = ZUi.background(this)
            b.stateListAnimator = null
            b.setOnClickListener { f() }
            val lp = LinearLayout.LayoutParams(0, ZUi.dp(this, 52), 1f)
            lp.rightMargin = ZUi.dp(this, 6)
            row.addView(b, lp)
        }
        nav("|<") { show(0) }
        nav("<") { show(idx - 1) }
        nav(">") { show(idx + 1) }
        nav(">|") { show(mv.size) }
        val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rlp.bottomMargin = ZUi.dp(this, 14)
        col.addView(row, rlp)

        analyzeBtn = ZUi.button(this, col, R.drawable.ic_livro, "Analisar partida", 56) { startAnalysis() }
        progress = ZUi.label(this, col, "", 14f)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.max = 100
        bar.progressTintList = ColorStateList.valueOf(Color.parseColor("#E8C547"))
        bar.progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#33FFFFFF"))
        bar.visibility = View.GONE
        val blp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ZUi.dp(this, 10))
        blp.bottomMargin = ZUi.dp(this, 10)
        col.addView(bar, blp)
        resBox = LinearLayout(this)
        resBox.orientation = LinearLayout.VERTICAL
        col.addView(resBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val sb = StringBuilder()
        for (k in mv.indices) {
            if (k % 2 == 0) sb.append(k / 2 + 1).append(". ")
            sb.append(sq2(mv[k])).append("  ")
            if (k % 2 == 1) sb.append("\n")
        }
        ZUi.label(this, col, sb.toString(), 14f)

        ZUi.button(this, col, R.drawable.ic_config, "Apagar esta partida", 56) {
            AlertDialog.Builder(this)
                .setTitle("Apagar esta partida?")
                .setPositiveButton("Apagar") { _, _ ->
                    GameStore.delete(this, id)
                    finish()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        renderAnalysis()
        show(mv.size)
        ready = true
        // Veio do fim da partida e a analise ainda esta rodando la: continua rodando, e aqui aparece a barra de porcentagem
        if (analysis == null && AnaliseAndamento.id == id && AnaliseAndamento.estado == 1) {
            analyzing = true
            showProgress(AnaliseAndamento.feito, AnaliseAndamento.total)
            handler.postDelayed(watcher, 200L)
        }
    }

    override fun onDestroy() {
        cancelled = true
        handler.removeCallbacks(watcher)
        super.onDestroy()
    }

    // Barra e texto de porcentagem (done de total posicoes)
    private fun showProgress(done: Int, total: Int) {
        val pct = if (total <= 0) 0 else (done * 100 / total).coerceIn(0, 100)
        bar.visibility = View.VISIBLE
        bar.progress = pct
        progress.text = "Analisando a partida… " + pct + "%"
    }

    // Acompanha a analise que a tela de jogo esta fazendo e, quando termina, mostra o resultado aqui
    private val watcher = object : Runnable {
        override fun run() {
            if (cancelled) return
            val st = AnaliseAndamento
            if (st.id != game.id || st.estado == 3) {
                analyzing = false
                bar.visibility = View.GONE
                progress.text = "A análise automática não terminou. Toque em \"Analisar partida\" para tentar de novo."
            } else if (st.estado == 2) {
                val a = GameStore.loadAnalysis(applicationContext, game.id)
                analyzing = false
                bar.visibility = View.GONE
                if (a != null && a.best.size == mv.size) {
                    analysis = a
                    progress.text = "Análise pronta."
                    renderAnalysis()
                    show(idx)
                } else {
                    progress.text = "Não consegui carregar a análise. Toque em \"Analisar partida\"."
                }
            } else {
                showProgress(st.feito, st.total)
                handler.postDelayed(this, 200L)
            }
        }
    }

    private fun sq2(m: Int): String = BoardStyle.squareName(Chess.mFrom(m)) + "-" + BoardStyle.squareName(Chess.mTo(m))

    private fun bestText(s: String): String = if (s.length >= 4) s.substring(0, 2) + "-" + s.substring(2) else s

    // Casa em formato UCI (ex.: "g1f3", at = 0 origem, at = 2 destino) -> indice 0..63, ou -1 se invalido
    private fun uciSq(s: String, at: Int): Int {
        if (s.length < at + 2) return -1
        val c = s[at] - 'a'
        val r = s[at + 1] - '1'
        return if (c in 0..7 && r in 0..7) r * 8 + c else -1
    }

    private fun pawns(loss: Int): String = "" + (loss / 100) + "," + ((loss % 100) / 10)

    private fun isHuman(i: Int): Boolean = (i % 2 == 0) == game.humanWhite

    private fun show(i: Int, quiet: Boolean = false) {
        val old = idx
        idx = i.coerceIn(0, mv.size)
        board.reset()
        // Etapa 1: so o ultimo lance anima (e toca som), e so quando se avanca exatamente 1 lance
        for (k in 0 until idx) board.play(mv[k], ready && !quiet && k == idx - 1 && idx == old + 1)
        val an = analysis
        val cat = if (an != null && idx > 0) cats.getOrNull(idx - 1) else null
        info.text = if (idx == 0) {
            "Posição inicial (0 de " + mv.size + ")"
        } else {
            val m = mv[idx - 1]
            var t = "Lance " + idx + " de " + mv.size + ": " + (if (idx % 2 == 1) "brancas " else "pretas ") + sq2(m)
            if (an != null && cat != null) {
                t += "\n" + cat.nome
                if (cat.ruim) t += " (perdeu cerca de " + pawns(an.loss[idx - 1]) + ").\nVermelha: lance jogado. Azul: melhor lance."
            }
            t
        }
        if (an != null && cat != null) {
            // Etapa 3: lance errado = seta azul (melhor lance, da posicao ANTES do lance) e seta vermelha (lance jogado)
            if (cat.ruim) {
                val arr = ArrayList<IntArray>()
                val b = an.best[idx - 1]
                val bf = uciSq(b, 0)
                val bt = uciSq(b, 2)
                if (bf >= 0 && bt >= 0) arr.add(intArrayOf(bf, bt, 1))
                arr.add(intArrayOf(Chess.mFrom(mv[idx - 1]), Chess.mTo(mv[idx - 1]), 0))
                board.setArrows(arr)
            }
            // simbolo da categoria em cima da peca que acabou de mover, em todos os lances
            board.setSeal(Chess.mTo(mv[idx - 1]), cat)
        }
        updateViz()
    }

    // Etapa 4: poe o grafico, o medidor e o destaque da lista na posicao mostrada
    private fun updateViz() {
        graph.atual = idx
        val v = whiteVals
        if (v != null && idx < v.size) meter.setValue(v[idx])
        paintRows()
    }

    private fun linhaBg(sel: Boolean): StateListDrawable {
        val dd = resources.displayMetrics.density
        fun shape(fill: Int, stroke: Int): GradientDrawable {
            val g = GradientDrawable()
            g.shape = GradientDrawable.RECTANGLE
            g.cornerRadius = 16f * dd
            g.setColor(fill)
            g.setStroke((1.5f * dd).toInt(), stroke)
            return g
        }
        val s = StateListDrawable()
        s.addState(intArrayOf(android.R.attr.state_pressed), shape(Gold.pressedFill, Gold.goldLight))
        s.addState(intArrayOf(), if (sel) shape(Gold.pressedFill, Gold.goldLight) else shape(Gold.buttonFill, Gold.border))
        return s
    }

    private fun paintRows() {
        for (j in rowViews.indices) rowViews[j].background = linhaBg(rowMoves[j] == idx - 1)
    }

    private fun scrollTop() {
        var v: View? = col
        while (v != null) {
            if (v is ScrollView) {
                v.smoothScrollTo(0, 0)
                return
            }
            v = v.parent as? View
        }
    }

    private fun renderAnalysis() {
        resBox.removeAllViews()
        rowViews.clear()
        rowMoves.clear()
        val a = analysis ?: return
        analyzeBtn.text = "Analisar de novo"
        cats = try {
            AvaliacaoLances.categorias(mv, poss, a)
        } catch (e: Exception) {
            emptyList()
        }
        // Grafico e medidor: precisam das notas (analises antigas nao tem)
        val wv = if (a.hasExtra && poss.size == mv.size + 1) {
            IntArray(mv.size + 1) { k -> if (poss[k].side > 0) a.score[k] else -a.score[k] }
        } else {
            null
        }
        whiteVals = wv
        graph.setData(wv, cats)
        graph.visibility = if (wv != null) View.VISIBLE else View.GONE
        meter.visibility = if (wv != null) View.VISIBLE else View.GONE
        graphHint.text = if (wv != null) {
            "Parte clara: vantagem das brancas. Toque ou arraste no gráfico para ir ao lance. Pontos coloridos: erros e jogadas especiais."
        } else {
            "Análise antiga: toque em \"Analisar de novo\" para ver o gráfico, o medidor de vantagem e as jogadas geniais (!)."
        }

        // Resumo dos SEUS lances em etiquetas coloridas
        val meus = cats.filterIndexed { i, _ -> isHuman(i) }
        val resumo = ArrayList<Pair<CategoriaLance, Int>>()
        for (c in listOf(CategoriaLance.BRILHANTE, CategoriaLance.GENIAL, CategoriaLance.ERRO_GRAVE, CategoriaLance.ERRO, CategoriaLance.CHANCE_PERDIDA, CategoriaLance.IMPRECISAO)) {
            val n = meus.count { it == c }
            if (n > 0) resumo.add(Pair(c, n))
        }
        ZUi.label(this, resBox, "Seus lances", 16f)
        if (resumo.isEmpty()) {
            ZUi.label(this, resBox, "Nenhum erro nem jogada especial nos seus lances.", 13f)
        } else {
            addPills(resBox, resumo)
        }

        // Lista de erros (toque num lance para vê-lo no tabuleiro)
        val h = ZUi.label(this, resBox, "Erros da partida", 16f)
        h.setPadding(dp(4), dp(16), dp(4), dp(8))
        ZUi.chips(this, resBox, listOf("Todos os erros", "Só os meus"), if (onlyMine) 1 else 0, 2) {
            onlyMine = it == 1
            renderRows()
        }
        rowsBox = LinearLayout(this)
        rowsBox.orientation = LinearLayout.VERTICAL
        val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rlp.topMargin = dp(12)
        resBox.addView(rowsBox, rlp)
        renderRows()
    }

    // Etiquetas coloridas, 2 por linha
    private fun addPills(parent: LinearLayout, items: List<Pair<CategoriaLance, Int>>) {
        var row: LinearLayout? = null
        for (i in items.indices) {
            if (i % 2 == 0) {
                row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                if (i > 0) lp.topMargin = dp(8)
                parent.addView(row, lp)
            }
            val tv = TextView(this)
            ZUi.pill(this, tv, items[i].first.nome + " · " + items[i].second, items[i].first.cor)
            val plp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            plp.rightMargin = dp(8)
            row!!.addView(tv, plp)
        }
    }

    // (Re)monta os botoes dos erros, de acordo com o filtro "Todos os erros" / "Só os meus"
    private fun renderRows() {
        val a = analysis ?: return
        rowsBox.removeAllViews()
        rowViews.clear()
        rowMoves.clear()
        var any = false
        for (i in cats.indices) {
            if (!cats[i].ruim) continue
            if (onlyMine && !isHuman(i)) continue
            any = true
            addRow(i, a)
        }
        if (!any) ZUi.label(this, rowsBox, if (onlyMine) "Nenhum erro nos seus lances." else "Nenhum lance errado encontrado.", 14f)
        paintRows()
    }

    // Um botao de erro: simbolo da categoria, nome, quem jogou e qual lance, melhor lance e quanto perdeu
    private fun addRow(i: Int, a: GameStore.Analysis) {
        val cat = cats[i]
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12), dp(10), dp(14), dp(10))
        row.isClickable = true
        row.setOnClickListener {
            show(i + 1)
            scrollTop()
        }
        row.addView(SeloLance(this, cat), LinearLayout.LayoutParams(dp(38), dp(38)))

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val t1 = TextView(this)
        t1.text = cat.nome
        Gold.serif(t1, 16f, cat.cor, true)
        val who = if (isHuman(i)) "Você" else "Stockfish"
        val t2 = TextView(this)
        t2.text = "" + (i / 2 + 1) + (if (i % 2 == 0) ". " else "... ") + who + " " + sq2(mv[i])
        Gold.serif(t2, 13f, Gold.textSoft, false)
        texts.addView(t1)
        texts.addView(t2)
        if (a.best[i].length >= 4) {
            val t3 = TextView(this)
            t3.text = "Melhor: " + bestText(a.best[i])
            Gold.serif(t3, 12f, Gold.goldMid, false)
            texts.addView(t3)
        }
        val tlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        tlp.leftMargin = dp(12)
        row.addView(texts, tlp)

        val t4 = TextView(this)
        t4.text = "-" + pawns(a.loss[i])
        Gold.serif(t4, 17f, cat.cor, true)
        row.addView(t4, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(10)
        rowsBox.addView(row, lp)
        rowViews.add(row)
        rowMoves.add(i)
    }

    // Etapa 5: nota do 2o melhor lance (mesma escala de value)
    private fun value2(r: SfResult): Int {
        if (r.second.isEmpty()) return 0
        if (r.hasMate2) return if (r.mate2 > 0) 1000 else -1000
        return r.cp2.coerceIn(-1000, 1000)
    }

    // Valor da posicao para quem joga, em centipeoes, limitado a +-1000 (mate vira +-1000)
    private fun value(r: SfResult): Int {
        if (r.hasMate) return if (r.mate > 0) 1000 else -1000
        return r.cp.coerceIn(-1000, 1000)
    }

    private fun startAnalysis() {
        if (analyzing || mv.isEmpty()) return
        analyzing = true
        // o botao nao escurece: enquanto analisa, tocar nele de novo nao faz nada (analyzing) e a barra mostra o andamento
        bar.progress = 0
        bar.visibility = View.VISIBLE
        progress.text = "Iniciando o Stockfish…"
        val n = mv.size
        val list = ArrayList<ChessPos>(poss)
        val played = ArrayList<String>()
        for (m in mv) played.add(GameStore.uciOf(m))
        Thread {
            val eng = StockfishEngine(applicationContext)
            var err = ""
            var ok = true
            val score = IntArray(n + 1)
            val best = Array(n + 1) { "" }
            val second = Array(n + 1) { "" }
            val score2 = IntArray(n + 1)
            try {
                if (!eng.start()) {
                    err = eng.error
                    ok = false
                } else {
                    eng.setGameSkill(20)
                    eng.setHash(64)
                    // setGameSkill deixa 1 linha so; candidates() volta para 2 linhas (o 2o melhor e usado no "Genial")
                    eng.candidates(Chess.toFen(list[0]), 2, 30, { cancelled })
                    for (k in 0..n) {
                        if (cancelled) {
                            ok = false
                            break
                        }
                        val p = list[k]
                        val tmp = IntArray(256)
                        if (Chess.legal(p, tmp) == 0) {
                            score[k] = if (Chess.inCheck(p)) -1000 else 0
                            continue
                        }
                        val r = eng.analyze(Chess.toFen(p), 400, { cancelled })
                        if (r == null) {
                            if (!cancelled) err = if (eng.error.isEmpty()) "falha na análise" else eng.error
                            ok = false
                            break
                        }
                        score[k] = value(r)
                        best[k] = r.best
                        second[k] = r.second
                        score2[k] = value2(r)
                        val kk = k
                        runOnUiThread { showProgress(kk + 1, n + 1) }
                    }
                }
            } catch (e: Exception) {
                ok = false
                err = "erro na análise (" + e.javaClass.simpleName + ")"
            }
            try {
                eng.close()
            } catch (e: Exception) {
            }
            val bl = ArrayList<String>()
            val ll = ArrayList<Int>()
            val sl = ArrayList<String>()
            val sc = ArrayList<Int>()
            val s2 = ArrayList<Int>()
            if (ok && !cancelled) {
                for (i in 0 until n) {
                    bl.add(best[i])
                    sl.add(second[i])
                    s2.add(score2[i])
                    ll.add(if (played[i] == best[i]) 0 else maxOf(0, score[i] + score[i + 1]))
                }
                for (k in 0..n) sc.add(score[k])
                GameStore.saveAnalysis(applicationContext, game.id, GameStore.Analysis(bl, ll, sl, sc, s2))
            }
            if (!cancelled) {
                runOnUiThread {
                    analyzing = false
                    bar.visibility = View.GONE
                    if (ok) {
                        analysis = GameStore.Analysis(bl, ll, sl, sc, s2)
                        progress.text = "Análise pronta."
                        renderAnalysis()
                        show(idx)
                    } else {
                        progress.text = "Não consegui analisar: " + err
                    }
                }
            }
        }.start()
    }
}

