package com.setazumbi.app

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.animation.ValueAnimator
import android.os.SystemClock
import android.os.Bundle
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import java.util.concurrent.Executors
import kotlin.math.abs

// Estilos do modo jogo. Na Etapa 8 a tela de Configuracoes passa a gravar "pecas" e "tabuleiro" em "cfg".
object BoardStyle {
    val pieceStyles = arrayOf("dourado", "roxo", "cartoon")
    val boardNames = arrayOf("Azul claro", "Azul escuro", "Preto e branco", "Verde", "Marrom e creme")
    val darkColors = intArrayOf(
        Color.parseColor("#80BEFF"),
        Color.parseColor("#011C62"),
        Color.parseColor("#000000"),
        Color.parseColor("#588848"),
        Color.parseColor("#5B4236")
    )
    val lightColors = intArrayOf(
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#FBFBF7"),
        Color.parseColor("#FBF1DF")
    )
    const val DEFAULT_BOARD = 4

    // Posicao inicial no formato do Chess.kt (indice = linha*8 + coluna; positivo = brancas)
    fun startPosition(): ChessPos {
        val b = IntArray(64)
        val back = intArrayOf(Chess.R, Chess.N, Chess.B, Chess.Q, Chess.K, Chess.B, Chess.N, Chess.R)
        for (c in 0 until 8) {
            b[c] = back[c]
            b[8 + c] = Chess.P
            b[48 + c] = -Chess.P
            b[56 + c] = -back[c]
        }
        return ChessPos(b, 1, 15, -1)
    }

    fun squareName(sq: Int): String = ('a' + (sq % 8)).toString() + ((sq / 8) + 1).toString()
}

// Tabuleiro desenhado no codigo (letras e numeros sempre certos). Brancas embaixo.
// Etapa 2: toque na peça mostra os lances legais; toque no destino faz o lance. As duas cores jogam no mesmo aparelho.
class BoardView(ctx: Context) : View(ctx) {

    // Carrega os sons (arquivos .ogg) uma vez; vale para o jogo, a revisao e o treino
    init { Sounds.init(ctx) }

    var pos: ChessPos = BoardStyle.startPosition()
        set(v) {
            field = v
            stopAnim()
            arrows.clear()
            badgeSq = -1
            selected = -1
            refreshLegal()
            invalidate()
        }
    var pieceStyle: String = "dourado"
        set(v) { field = v; bitmaps.clear(); invalidate() }
    var boardStyle: Int = BoardStyle.DEFAULT_BOARD
        set(v) { field = v.coerceIn(0, BoardStyle.darkColors.size - 1); invalidate() }
    var whiteAtBottom: Boolean = true
        set(v) { field = v; invalidate() }

    // Chamado depois de cada lance feito (recebe o lance). A posicao nova ja esta em "pos".
    var onMoved: ((Int) -> Unit)? = null
    // Etapa 3: true enquanto nao e a vez do jogador (o toque e ignorado)
    var locked: Boolean = false

    // Desfazer: volta para uma posicao guardada (lf/lt = casas do ultimo lance dela, -1 se nao ha)
    fun restore(p: ChessPos, lf: Int, lt: Int) {
        lastFrom = lf
        lastTo = lt
        pos = p
        // Etapa 6: posicao de xeque-mate: simbolos de mate e coroa aparecem nos reis (sem som)
        if (legalCount == 0 && Chess.inCheck(p)) marcarMate(false)
    }

    // Etapa 4 (revisao no tabuleiro): vai para a posicao p, que e a de antes + o lance m, deslizando a peca e tocando o som
    fun stepForward(p: ChessPos, m: Int) {
        val from = Chess.mFrom(m)
        val to = Chess.mTo(m)
        val before = pos
        val mover = before.b[from]
        val capture = before.b[to] != 0 || (abs(mover) == Chess.P && from % 8 != to % 8)
        lastFrom = from
        lastTo = to
        pos = p
        val mate = legalCount == 0 && Chess.inCheck(p)
        val ended = legalCount == 0 || Chess.insufficient(p.b)
        Sounds.play(moveSound(mover, from, to, capture, p, mate, ended))
        startAnim(from, to, p.b[to], mate)
    }

    // Nova partida: posicao inicial, sem realce de ultimo lance
    fun reset() {
        lastFrom = -1
        lastTo = -1
        pos = BoardStyle.startPosition()
    }
    // Chamado quando o peao chega na ultima linha: recebe os 4 lances possiveis (um por peca)
    var onPromotion: ((List<Int>) -> Unit)? = null

    private val bitmaps = HashMap<String, Bitmap?>()
    private val squarePaint = Paint()
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val src = Rect()
    private val dst = Rect()

    private val legalMoves = IntArray(256)
    private var legalCount = 0
    private var selected = -1
    private var lastFrom = -1
    private var lastTo = -1

    init {
        refreshLegal()
    }

    private fun refreshLegal() {
        legalCount = Chess.legal(pos, legalMoves)
    }

    // Faz o lance (ja conferido como legal) e avisa a tela.
    // Etapa 5: tempo do deslize da peca em milissegundos. Mais alto = mais lento (era 550, agora 250). Mude aqui para ajustar.
    private val SLIDE_MS = 250L

    // Etapa 3: true enquanto uma peca ainda esta deslizando (conta pelo relogio, nao depende de a tela ter sido redesenhada)
    val animating: Boolean get() = animTo >= 0 && SystemClock.uptimeMillis() - animStart < SLIDE_MS

    // Escolhe o som do lance: mate/fim > xeque > roque > captura > lance normal
    private fun moveSound(mover: Int, from: Int, to: Int, capture: Boolean, p: ChessPos, mate: Boolean, ended: Boolean): Int {
        val castle = abs(mover) == Chess.K && abs(to - from) == 2
        return when {
            mate -> if (capture) Sounds.CAPTURE else if (castle) Sounds.CASTLE else Sounds.MOVE
            ended -> Sounds.END
            Chess.inCheck(p) -> Sounds.CHECK
            castle -> Sounds.CASTLE
            capture -> Sounds.CAPTURE
            else -> Sounds.MOVE
        }
    }

    // Etapa 1: animate = true faz a peca deslizar (SLIDE_MS) e toca o som; false e para remontar posicoes sem efeito.
    fun play(m: Int, animate: Boolean = true) {
        val from = Chess.mFrom(m)
        val to = Chess.mTo(m)
        val before = pos
        val mover = before.b[from]
        // captura: casa de destino ocupada, ou peao andando na diagonal (en passant)
        val capture = before.b[to] != 0 || (abs(mover) == Chess.P && from % 8 != to % 8)
        lastFrom = from
        lastTo = to
        pos = Chess.make(before, m)
        // Etapa 2: xeque-mate = sem lances legais e rei em xeque; o rei de quem perdeu tomba
        val mate = legalCount == 0 && Chess.inCheck(pos)
        if (animate) {
            val ended = legalCount == 0 || Chess.insufficient(pos.b)
            Sounds.play(moveSound(mover, from, to, capture, pos, mate, ended))
            startAnim(from, to, pos.b[to], mate)
        } else if (mate) {
            marcarMate(false)
        }
        onMoved?.invoke(m)
    }

    // ---- Etapa 1: peca deslizando ----
    private var animFrom = -1
    private var animTo = -1
    private var animPiece = 0
    private var animT = 1f
    // Relogio proprio (SystemClock): o deslize nao depende da escala de animacao do Android nem do modo economia
    private var animStart = 0L
    private var animThenFall = false

    // ---- Etapa 3: setas da analise ----
    private val arrows = ArrayList<IntArray>()
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // Cada seta: [casa de origem, casa de destino, cor] (cor 0 = vermelha, 1 = azul). Uma posicao nova apaga as setas.
    fun setArrows(list: List<IntArray>) {
        arrows.clear()
        arrows.addAll(list)
        invalidate()
    }

    // ---- Etapa 4: selo (?!, ?, ??, !) no canto da peca que acabou de mover ----
    private var badgeSq = -1
    private var badgeText = ""
    private var badgeColor = 0

    private var sealCat: CategoriaLance? = null
    private val sealPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sealPath = Path()

    // Simbolo da categoria no canto da peca (mesma regra: chame depois de montar a posicao)
    fun setSeal(sq: Int, cat: CategoriaLance) {
        badgeSq = sq
        badgeText = ""
        sealCat = cat
        invalidate()
    }

    // Uma posicao nova apaga o selo; chame depois de montar a posicao.
    fun setBadge(sq: Int, text: String, color: Int) {
        sealCat = null
        badgeSq = sq
        badgeText = text
        badgeColor = color
        invalidate()
    }

    // ---- Etapa 6: simbolos de fim de partida (o rei NAO cai mais) ----
    // markKind: 0 = nada, 1 = xeque-mate, 2 = abandono. markLoser = casa do rei de quem perdeu; markWinner = casa do rei de quem ganhou (so no mate).
    private var markKind = 0
    private var markLoser = -1
    private var markWinner = -1
    private val markBmps = HashMap<String, Bitmap?>()
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    // Xeque-mate: o rei de quem perdeu (quem esta com a vez) fica em pe com o simbolo de mate, e o de quem ganhou recebe a coroa.
    // som = true toca o som do mate.
    private fun marcarMate(som: Boolean) {
        val perdeu = Chess.kingSq(pos.b, pos.side)
        if (perdeu < 0) return
        markKind = 1
        markLoser = perdeu
        markWinner = Chess.kingSq(pos.b, -pos.side)
        if (som) Sounds.play(Sounds.MATE)
        invalidate()
    }

    // Abandono: o rei de quem desistiu (lado: 1 = brancas, -1 = pretas) recebe a bandeira.
    fun marcarAbandono(lado: Int) {
        val ks = Chess.kingSq(pos.b, lado)
        if (ks < 0) return
        markKind = 2
        markLoser = ks
        markWinner = -1
        invalidate()
    }

    private fun markBitmap(nome: String): Bitmap? {
        if (markBmps.containsKey(nome)) return markBmps[nome]
        val id = resources.getIdentifier(nome, "drawable", context.packageName)
        val bmp = if (id != 0) BitmapFactory.decodeResource(resources, id) else null
        markBmps[nome] = bmp
        return bmp
    }

    // Desenha o simbolo no canto de cima, a direita, da casa (mesmo lugar e tamanho dos selos dos lances)
    private fun desenharMarca(canvas: Canvas, sqIdx: Int, nome: String, sq: Float) {
        val bmp = markBitmap(nome) ?: return
        val d = sq * 0.44f
        val cx = sqX(sqIdx, sq) + sq - d * 0.5f
        val cy = sqY(sqIdx, sq) + d * 0.5f
        canvas.drawBitmap(bmp, null, android.graphics.RectF(cx - d / 2f, cy - d / 2f, cx + d / 2f, cy + d / 2f), markPaint)
    }

    // Avanca o deslize da peca pelo relogio. Chamado no comeco de cada onDraw.
    private fun tickAnim() {
        val now = SystemClock.uptimeMillis()
        if (animTo >= 0) {
            val x = ((now - animStart) / SLIDE_MS.toFloat()).coerceIn(0f, 1f)
            if (x >= 1f) {
                animT = 1f
                animFrom = -1
                animTo = -1
                animPiece = 0
                if (animThenFall) marcarMate(true)
            } else {
                animT = 1f - (1f - x) * (1f - x) // desacelera no fim (igual ao DecelerateInterpolator)
                postInvalidateOnAnimation()
            }
        }
    }

    private fun stopAnim() {
        markKind = 0
        markLoser = -1
        markWinner = -1
        animThenFall = false
        animFrom = -1
        animTo = -1
        animPiece = 0
        animT = 1f
    }

    private fun startAnim(from: Int, to: Int, piece: Int, thenFall: Boolean) {
        // Etapa 3: se outra peca ainda estava deslizando, ela e substituida pela nova (so existe uma animacao por vez)
        animFrom = from
        animTo = to
        animPiece = piece
        animT = 0f
        animThenFall = thenFall
        animStart = SystemClock.uptimeMillis()
        invalidate()
    }

    // canto esquerdo / topo da casa na tela (respeita o lado de baixo)
    private fun sqX(idx: Int, sq: Float): Float {
        val col = idx % 8
        return (if (whiteAtBottom) col else 7 - col) * sq
    }

    private fun sqY(idx: Int, sq: Float): Float {
        val row = idx / 8
        return (if (whiteAtBottom) 7 - row else row) * sq
    }

    private fun drawPiece(canvas: Canvas, v: Int, x0: Float, y0: Float, sq: Float) {
        val bmp = bitmapFor(v)
        if (bmp != null) {
            val pad = sq * 0.04f
            src.set(0, 0, bmp.width, bmp.height)
            dst.set((x0 + pad).toInt(), (y0 + pad).toInt(), (x0 + sq - pad).toInt(), (y0 + sq - pad).toInt())
            canvas.drawBitmap(bmp, src, dst, bmpPaint)
        } else {
            // sem imagem: desenha a letra da peca
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.textSize = sq * 0.6f
            textPaint.color = if (v > 0) Color.parseColor("#F3E9D0") else Color.parseColor("#2A2A2E")
            textPaint.setShadowLayer(sq * 0.05f, 0f, 0f, if (v > 0) Color.BLACK else Color.parseColor("#C8A951"))
            canvas.drawText(pieceLetter(abs(v)), x0 + sq / 2f, y0 + sq * 0.68f, textPaint)
            textPaint.clearShadowLayer()
        }
    }

    private fun tap(sq: Int) {
        if (locked) return
        if (selected >= 0) {
            val c = ArrayList<Int>()
            for (k in 0 until legalCount) {
                val m = legalMoves[k]
                if (Chess.mFrom(m) == selected && Chess.mTo(m) == sq) c.add(m)
            }
            if (c.size == 1) {
                play(c[0])
                return
            }
            if (c.size > 1) {
                c.sortByDescending { Chess.mPromo(it) }
                onPromotion?.invoke(c)
                return
            }
        }
        val v = pos.b[sq]
        selected = if (v != 0 && v * pos.side > 0 && sq != selected) sq else -1
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) return true
        if (e.action == MotionEvent.ACTION_UP && width > 0) {
            val sq = width / 8f
            val sc = (e.x / sq).toInt().coerceIn(0, 7)
            val sr = (e.y / sq).toInt().coerceIn(0, 7)
            val row = if (whiteAtBottom) 7 - sr else sr
            val col = if (whiteAtBottom) sc else 7 - sc
            tap(row * 8 + col)
            performClick()
            return true
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w)
    }

    private fun pieceName(t: Int): String = when (t) {
        Chess.P -> "peao"
        Chess.R -> "torre"
        Chess.N -> "cavalo"
        Chess.B -> "bispo"
        Chess.Q -> "dama"
        else -> "rei"
    }

    private fun pieceLetter(t: Int): String = when (t) {
        Chess.P -> "P"
        Chess.R -> "T"
        Chess.N -> "C"
        Chess.B -> "B"
        Chess.Q -> "D"
        else -> "R"
    }

    // Procura a imagem do recurso (ex.: dourado_peca_rei_branco). Se nao existir, devolve null e o app desenha uma letra.
    private fun bitmapFor(v: Int): Bitmap? {
        val key = pieceName(abs(v)) + (if (v > 0) "_branco" else "_preto")
        if (bitmaps.containsKey(key)) return bitmaps[key]
        val name = pieceStyle + "_peca_" + key
        val id = resources.getIdentifier(name, "drawable", context.packageName)
        val bmp = if (id != 0) BitmapFactory.decodeResource(resources, id) else null
        bitmaps[key] = bmp
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        tickAnim()
        val size = width.toFloat()
        val sq = size / 8f
        val dark = BoardStyle.darkColors[boardStyle]
        val light = BoardStyle.lightColors[boardStyle]
        textPaint.typeface = Typeface.DEFAULT_BOLD

        // casas de destino da peca selecionada
        val dest = BooleanArray(64)
        if (selected >= 0) {
            for (k in 0 until legalCount) {
                val m = legalMoves[k]
                if (Chess.mFrom(m) == selected) dest[Chess.mTo(m)] = true
            }
        }
        val kingInCheck = if (Chess.inCheck(pos)) Chess.kingSq(pos.b, pos.side) else -1

        for (sr in 0 until 8) {
            for (sc in 0 until 8) {
                val row = if (whiteAtBottom) 7 - sr else sr
                val col = if (whiteAtBottom) sc else 7 - sc
                val idx = row * 8 + col
                val isDark = (row + col) % 2 == 0
                val x0 = sc * sq
                val y0 = sr * sq
                squarePaint.color = if (isDark) dark else light
                canvas.drawRect(x0, y0, x0 + sq, y0 + sq, squarePaint)

                // ultimo lance, peca selecionada e rei em xeque
                if (idx == lastFrom || idx == lastTo) {
                    squarePaint.color = Color.parseColor("#66F5E050")
                    canvas.drawRect(x0, y0, x0 + sq, y0 + sq, squarePaint)
                }
                if (idx == selected) {
                    squarePaint.color = Color.parseColor("#99E8C547")
                    canvas.drawRect(x0, y0, x0 + sq, y0 + sq, squarePaint)
                }
                if (idx == kingInCheck) {
                    squarePaint.color = Color.parseColor("#99E03030")
                    canvas.drawRect(x0, y0, x0 + sq, y0 + sq, squarePaint)
                }

                // numeros na coluna da esquerda e letras na linha de baixo
                textPaint.color = if (isDark) light else dark
                textPaint.textSize = sq * 0.20f
                if (sc == 0) {
                    textPaint.textAlign = Paint.Align.LEFT
                    canvas.drawText((row + 1).toString(), x0 + sq * 0.06f, y0 + sq * 0.22f, textPaint)
                }
                if (sr == 7) {
                    textPaint.textAlign = Paint.Align.RIGHT
                    canvas.drawText(('a' + col).toString(), x0 + sq * 0.94f, y0 + sq * 0.94f, textPaint)
                }

                val v = pos.b[idx]
                if (v != 0 && idx != animTo) {
                    drawPiece(canvas, v, x0, y0, sq)
                }

                // bolinha na casa vazia, aro na casa com peca para capturar
                if (dest[idx]) {
                    dotPaint.color = Color.parseColor("#A03DDC84")
                    if (v == 0 && !(pos.ep == idx && selected >= 0 && abs(pos.b[selected]) == Chess.P)) {
                        dotPaint.style = Paint.Style.FILL
                        canvas.drawCircle(x0 + sq / 2f, y0 + sq / 2f, sq * 0.16f, dotPaint)
                    } else {
                        dotPaint.style = Paint.Style.STROKE
                        dotPaint.strokeWidth = sq * 0.08f
                        canvas.drawCircle(x0 + sq / 2f, y0 + sq / 2f, sq * 0.44f, dotPaint)
                    }
                }
            }
        }

        // Etapa 1: a peca que esta deslizando, desenhada por cima de tudo
        if (animTo >= 0 && animPiece != 0) {
            val fx = sqX(animFrom, sq)
            val fy = sqY(animFrom, sq)
            val tx = sqX(animTo, sq)
            val ty = sqY(animTo, sq)
            drawPiece(canvas, animPiece, fx + (tx - fx) * animT, fy + (ty - fy) * animT, sq)
        }

        // Etapa 3: setas da analise (50% transparentes; cada uma e uma figura so, por isso a cor nao "dobra")
        for (a in arrows) {
            val ax1 = sqX(a[0], sq) + sq / 2f
            val ay1 = sqY(a[0], sq) + sq / 2f
            val ax2 = sqX(a[1], sq) + sq / 2f
            val ay2 = sqY(a[1], sq) + sq / 2f
            arrowPaint.style = Paint.Style.FILL
            val gold = a[2] == 2
            arrowPaint.color = if (gold) Color.argb(235, 240, 196, 70) else if (a[2] == 0) Color.argb(128, 224, 48, 48) else Color.argb(128, 61, 139, 255)
            val shape = ArrowShape.path(ax1, ay1, ax2, ay2, sq)
            canvas.drawPath(shape, arrowPaint)
            if (gold) {
                // cor 2 (treino): seta dourada com contorno escuro para aparecer nas casas claras e escuras
                arrowPaint.style = Paint.Style.STROKE
                arrowPaint.strokeWidth = sq * 0.025f
                arrowPaint.color = Color.argb(220, 60, 40, 5)
                canvas.drawPath(shape, arrowPaint)
                arrowPaint.style = Paint.Style.FILL
            }
        }

        // Etapa 6: fim de partida. Mate: simbolo de mate no rei de quem perdeu e coroa no de quem ganhou. Abandono: bandeira.
        if (markKind != 0 && markLoser >= 0) {
            desenharMarca(canvas, markLoser, if (markKind == 1) "sel_mate" else "sel_bandeira", sq)
            if (markWinner >= 0) desenharMarca(canvas, markWinner, "sel_coroa", sq)
        }

        // Etapa 4: selo no canto de cima, a direita, da casa da peca que acabou de mover (some enquanto ela desliza)
        val seal = sealCat
        if (badgeSq >= 0 && seal != null && animTo != badgeSq) {
            val d = sq * 0.44f
            SeloLance.desenhar(canvas, seal, sqX(badgeSq, sq) + sq - d * 0.5f, sqY(badgeSq, sq) + d * 0.5f, d, sealPaint, sealPath)
        } else if (badgeSq >= 0 && badgeText.isNotEmpty() && animTo != badgeSq) {
            val r = sq * 0.19f
            val bcx = sqX(badgeSq, sq) + sq - r * 0.95f
            val bcy = sqY(badgeSq, sq) + r * 0.95f
            arrowPaint.style = Paint.Style.FILL
            arrowPaint.color = badgeColor
            canvas.drawCircle(bcx, bcy, r, arrowPaint)
            arrowPaint.style = Paint.Style.STROKE
            arrowPaint.strokeWidth = sq * 0.02f
            arrowPaint.color = Color.WHITE
            canvas.drawCircle(bcx, bcy, r, arrowPaint)
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = Color.WHITE
            textPaint.textSize = if (badgeText.length > 1) r * 1.05f else r * 1.35f
            val fm = textPaint.fontMetrics
            canvas.drawText(badgeText, bcx, bcy - (fm.ascent + fm.descent) / 2f, textPaint)
        }
    }
}

internal class BarBtn(val box: LinearLayout, val icon: ImageView, val label: TextView)

// Etapa 8: frases do robo (balao de fala em cima do tabuleiro). Para mudar ou acrescentar frases, mexa nas listas abaixo.
internal object FalasRobo {
    private var ultima = ""

    // Sorteia uma frase, sem repetir a ultima que o robo falou
    private fun pick(l: List<String>): String {
        var s = l[kotlin.random.Random.nextInt(l.size)]
        if (l.size > 1 && s == ultima) s = l[(l.indexOf(s) + 1) % l.size]
        ultima = s
        return s
    }

    private val inicioBrancas = listOf(
        "Vamos jogar! Você começa com as brancas.",
        "Boa sorte! As brancas são suas, faça o primeiro lance.",
        "Tabuleiro pronto. Pode começar quando quiser!",
        "Estou pronto! Sua vez de abrir o jogo.",
        "Vamos lá! Que tal ocupar o centro?"
    )
    private val inicioPretas = listOf(
        "Eu começo com as brancas. Fique de olho!",
        "Você está de pretas. Deixa eu abrir o jogo...",
        "Vamos lá! Vou fazer o primeiro lance.",
        "Boa sorte! Eu abro a partida."
    )
    private val aberturaE = listOf(
        "Peão do rei duas casas: abertura clássica!",
        "Um clássico para abrir o jogo!",
        "Começando pelo centro. Gostei!"
    )
    private val aberturaD = listOf(
        "Peão da dama: um começo sólido!",
        "Abertura do peão da dama. Boa escolha!",
        "Começo firme pelo centro. Gostei!"
    )
    private val aberturaOutra = listOf(
        "Abertura diferente, hein? Vamos ver onde isso vai dar.",
        "Hmm, um começo fora do comum!",
        "Interessante! Vou pensar no que responder."
    )

    // Seu lance (tipo: 0 comum, 1 captura, 2 xeque, 3 roque, 4 promocao)
    private val humanoComum = listOf(
        "Hmm, deixa eu pensar...",
        "Interessante... vou responder.",
        "Estou calculando aqui…",
        "Hum, me dá um segundo.",
        "Boa jogada, deixa eu ver o que faço."
    )
    private val humanoCaptura = listOf(
        "Ei, você pegou uma peça minha!",
        "Boa captura! Agora eu quero a revanche.",
        "Essa peça eu não queria perder...",
        "Capturou, é? Vou pensar na resposta."
    )
    private val humanoXeque = listOf(
        "Xeque! Preciso proteger meu rei.",
        "Opa, meu rei está em perigo!",
        "Xeque? Deixa eu ver como escapo."
    )
    private val humanoRoque = listOf(
        "Rei seguro com o roque. Boa!",
        "Roque! Gosto de quem cuida do rei."
    )
    private val humanoPromocao = listOf(
        "Peão promovido! Que susto.",
        "Você coroou um peão. Esperto!"
    )

    // Lance do bot
    private val botComum = listOf(
        "Sua vez!",
        "Pronto, jogue quando quiser.",
        "Agora é com você.",
        "Fiz minha jogada. E agora?",
        "Sua vez de brilhar!",
        "Pode jogar, estou esperando."
    )
    private val botCaptura = listOf(
        "Peguei uma peça sua! Cuidado.",
        "Hehe, essa peça agora é minha.",
        "Capturei! Dá uma olhada no tabuleiro.",
        "Essa era sua? Agora é minha!"
    )
    private val botXeque = listOf(
        "Xeque! Cuide do seu rei.",
        "Seu rei está sob ataque!",
        "Xeque! Qual vai ser a sua resposta?"
    )
    private val botRoque = listOf(
        "Roque feito, meu rei está seguro.",
        "Hora de proteger o rei: roque!"
    )
    private val botPromocao = listOf(
        "Meu peão chegou lá e virou peça nova!",
        "Promoção! Olha o que eu ganhei."
    )

    // Comentario sobre o seu lance (so com a "Avaliacao dos lances" ligada)
    private fun categoriaLista(c: CategoriaLance): List<String> = when (c) {
        CategoriaLance.BRILHANTE -> listOf("Brilhante! Eu não esperava essa.", "Uau, que lance incrível!")
        CategoriaLance.GENIAL -> listOf("Genial! Você achou o lance difícil.", "Essa foi esperta mesmo!")
        CategoriaLance.MELHOR -> listOf("Melhor lance! Você está afiado.", "Perfeito, era exatamente esse.", "O Stockfish também jogaria isso.")
        CategoriaLance.OTIMO -> listOf("Ótimo lance!", "Muito bom, continue assim.")
        CategoriaLance.BOM -> listOf("Bom lance.", "Está indo bem, siga assim.")
        CategoriaLance.LIVRO -> listOf("Lance de livro, abertura conhecida.", "Você conhece a teoria, hein?")
        CategoriaLance.IMPRECISAO -> listOf("Hmm, dava para jogar melhor aqui.", "Pequena imprecisão, mas tudo bem.")
        CategoriaLance.ERRO -> listOf("Opa, esse lance foi um erro.", "Cuidado, você deixou escapar vantagem.")
        CategoriaLance.CHANCE_PERDIDA -> listOf("Você tinha uma chance melhor aí.", "Perdeu uma boa oportunidade desta vez.")
        CategoriaLance.ERRO_GRAVE -> listOf("Ih, erro grave! Dá uma olhada no tabuleiro.", "Cuidado! Esse lance foi um erro grave.")
    }

    private val desfazerLista = listOf(
        "Sem problemas, vamos tentar de novo.",
        "Voltei o lance. Pense com calma!",
        "Desfeito! Qual vai ser dessa vez?"
    )

    fun inicio(humanoBrancas: Boolean): String = pick(if (humanoBrancas) inicioBrancas else inicioPretas)

    // lance = origem+destino do seu primeiro lance, ex.: "e2e4"
    fun abertura(lance: String): String = when (lance) {
        "e2e4", "e7e5" -> pick(aberturaE)
        "d2d4", "d7d5" -> pick(aberturaD)
        else -> pick(aberturaOutra)
    }

    fun lanceHumano(tipo: Int): String = pick(
        when (tipo) {
            1 -> humanoCaptura
            2 -> humanoXeque
            3 -> humanoRoque
            4 -> humanoPromocao
            else -> humanoComum
        }
    )

    fun lanceBot(tipo: Int): String = pick(
        when (tipo) {
            1 -> botCaptura
            2 -> botXeque
            3 -> botRoque
            4 -> botPromocao
            else -> botComum
        }
    )

    fun categoria(c: CategoriaLance): String = pick(categoriaLista(c))

    fun desfazer(): String = pick(desfazerLista)

    // Etapa 10: frases do fim da partida (janela de fim de partida). Edite as listas a vontade.
    private val fimVitoria = listOf(
        "Parabéns, você jogou muito bem! Quero a revanche.",
        "Boa partida! Dessa vez você levou a melhor.",
        "Você venceu! Eu vou estudar mais para a próxima.",
        "Que jogo! Você merece essa vitória.",
        "Impressionante! Você me pegou de jeito.",
        "Vitória sua! Aperto de mão (de robô) para você."
    )
    private val fimDerrota = listOf(
        "Boa tentativa! Na próxima você consegue.",
        "Foi uma boa partida. Quer a revanche?",
        "Ganhei desta vez, mas foi bem disputado!",
        "Não desanime, cada partida ensina algo novo.",
        "Que tal ver a revisão e descobrir onde dava para melhorar?",
        "Você jogou bem! Vamos de novo?"
    )
    private val fimEmpate = listOf(
        "Partida equilibrada! Quer jogar de novo?",
        "Empate justo. Vamos de novo?",
        "Nenhum de nós cedeu. Quero a revanche!",
        "Ficou tudo igual desta vez. Jogamos outra?",
        "Empate! Dois jogadores muito bem combinados."
    )
    private val fimAbandono = listOf(
        "Desistir às vezes faz parte. Vamos tentar de novo?",
        "Tudo bem! Na próxima a gente joga até o fim.",
        "Sem problemas. Quer uma revanche?",
        "Uma partida difícil, né? Vamos tentar outra."
    )

    // kind: 1 = voce venceu, -1 = voce perdeu, 0 = empate. motivo = o texto de resultReason (ex.: "por Abandono")
    fun fim(kind: Int, motivo: String): String = when {
        motivo == "por Abandono" -> pick(fimAbandono)
        kind > 0 -> pick(fimVitoria)
        kind < 0 -> pick(fimDerrota)
        else -> pick(fimEmpate)
    }
}

// Etapa 5: lista vertical dos bots. Voce arrasta para cima/baixo e ela encaixa no bot do centro (igual ao Brilliant).
// itemH = altura de cada bot; a lista mostra 3 por vez e o do meio e o escolhido.
internal class RodaBots(ctx: Context, val itemH: Int, val n: Int) : android.widget.ScrollView(ctx) {
    var onMudou: ((Int) -> Unit)? = null   // chamado quando o bot do centro muda
    var onRolou: (() -> Unit)? = null      // chamado a cada pedacinho que a lista anda
    var indice = 0
        private set
    private var ultimoY = -1
    private val encaixar = object : Runnable {
        override fun run() {
            if (scrollY == ultimoY) {
                smoothScrollTo(0, indice * itemH)
            } else {
                ultimoY = scrollY
                postDelayed(this, 60)
            }
        }
    }

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    fun irPara(i: Int, suave: Boolean) {
        indice = i.coerceIn(0, n - 1)
        if (suave) smoothScrollTo(0, indice * itemH) else scrollTo(0, indice * itemH)
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        val i = ((t + itemH / 2) / itemH).coerceIn(0, n - 1)
        if (i != indice) {
            indice = i
            onMudou?.invoke(i)
        }
        onRolou?.invoke()
    }

    // A tela de escolha tambem rola; enquanto o dedo esta na lista, so a lista anda
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
        return super.dispatchTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val r = super.onTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            ultimoY = -1
            removeCallbacks(encaixar)
            postDelayed(encaixar, 60)
        }
        return r
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(encaixar)
        super.onDetachedFromWindow()
    }
}

// ================= Etapa 3: categorias dos lances =================

// As 10 categorias, da melhor para a pior (a ordem aqui e a ordem de qualidade)
enum class CategoriaLance(val nome: String, val cor: Int) {
    BRILHANTE("Brilhante", 0xFF2EC4B6.toInt()),
    GENIAL("Genial", 0xFF5B93C7.toInt()),
    MELHOR("Melhor", 0xFF8DBF45.toInt()),
    OTIMO("Ótimo", 0xFFA9CF6B.toInt()),
    BOM("Bom", 0xFF93AE8A.toInt()),
    LIVRO("Livro", 0xFFB8925F.toInt()),
    IMPRECISAO("Imprecisão", 0xFFE8B422.toInt()),
    ERRO("Erro", 0xFFEC9138.toInt()),
    CHANCE_PERDIDA("Chance Perdida", 0xFFEE7566.toInt()),
    ERRO_GRAVE("Erro grave", 0xFFD93636.toInt());

    // Imprecisao para baixo
    val ruim: Boolean get() = ordinal >= IMPRECISAO.ordinal
}

object AvaliacaoLances {
    // ---------- CORTES: ajuste aqui. "Perda" = vantagem perdida em centipeoes (100 = um peao) ----------
    const val MELHOR_ATE = 10          // perda ate aqui = Melhor
    const val BOM_DE = 35              // abaixo disso = Otimo; daqui ate a imprecisao = Bom
    const val IMPRECISAO_DE = 70
    const val ERRO_DE = 150
    const val ERRO_GRAVE_DE = 300
    const val GENIAL_FOLGA = 150       // Genial: o 2o melhor lance era pelo menos isto pior
    const val BRILHANTE_MATERIAL = 200 // Brilhante: material entregue (liquido)
    const val BRILHANTE_NOTA_MAX = 500 // Brilhante: nao vale se a partida ja estava muito ganha
    const val CHANCE_ADVERSARIO = 150  // Chance Perdida: o adversario tinha perdido pelo menos isto no lance anterior
    const val CHANCE_PERDA = 150       // ...e voce perdeu pelo menos isto
    const val CHANCE_NOTA_MIN = -100   // ...sem ficar pior do que isto (se ficou, e Erro ou Erro grave)

    private fun chave(p: ChessPos, uci: String): String = Chess.toFen(p).split(" ").take(3).joinToString(" ") + "|" + uci

    private val livroPronto: HashSet<String> by lazy { montarLivro() }

    // Posicao + lance de todas as linhas do OpeningBook.kt (abertura e treino)
    private fun montarLivro(): HashSet<String> {
        val out = HashSet<String>()
        val buf = IntArray(256)
        for (lado in arrayOf("B", "P")) {
            for (abertura in OpeningBook.trainOpenings(lado)) {
                for (linha in OpeningBook.trainLines(lado, abertura)) {
                    var p = BoardStyle.startPosition()
                    for (uci in linha[1].split(" ")) {
                        val n = Chess.legal(p, buf)
                        var m = 0
                        for (k in 0 until n) if (GameStore.uciOf(buf[k]) == uci) m = buf[k]
                        if (m == 0) break
                        out.add(chave(p, uci))
                        p = Chess.make(p, m)
                    }
                }
            }
        }
        return out
    }

    private fun material(p: ChessPos, lado: Int): Int {
        var s = 0
        for (v in p.b) {
            if (v == 0) continue
            val valor = when (abs(v)) {
                Chess.P -> 100
                Chess.N -> 300
                Chess.B -> 300
                Chess.R -> 500
                Chess.Q -> 900
                else -> 0
            }
            s += if (v * lado > 0) valor else -valor
        }
        return s
    }

    // Regra simples (pode errar): o adversario captura uma peca sua em seguida, voce fica com menos material e sem perder a vantagem
    private fun brilhante(i: Int, moves: List<Int>, positions: List<ChessPos>, a: GameStore.Analysis): Boolean {
        if (i + 1 >= moves.size || a.score.size <= i + 1) return false
        val antes = a.score[i]
        if (antes < 0 || antes >= BRILHANTE_NOTA_MAX || -a.score[i + 1] < 0) return false
        val capturada = abs(positions[i + 1].b[Chess.mTo(moves[i + 1])])
        if (capturada != Chess.N && capturada != Chess.B && capturada != Chess.R && capturada != Chess.Q) return false
        val lado = positions[i].side
        // olha um lance depois da resposta, para uma troca normal nao contar como sacrificio
        val fim = minOf(i + 3, moves.size)
        return material(positions[i], lado) - material(positions[fim], lado) >= BRILHANTE_MATERIAL
    }

    // Unico lance muito bom da posicao (recaptura obvia nao conta)
    private fun genial(i: Int, moves: List<Int>, positions: List<ChessPos>, a: GameStore.Analysis): Boolean {
        if (a.second.size <= i || a.score2.size <= i || a.score.size <= i || a.second[i].isEmpty()) return false
        // Etapa 6: se quem joga ja esta perdido (pior que -1 peao), o unico lance que adia o mate nao e Genial
        if (a.score[i] < -100) return false
        if (i > 0) {
            val casa = Chess.mTo(moves[i - 1])
            if (positions[i - 1].b[casa] != 0 && Chess.mTo(moves[i]) == casa) return false
        }
        return a.score[i] - a.score2[i] >= GENIAL_FOLGA
    }

    private fun classificar(i: Int, livro: Boolean, moves: List<Int>, positions: List<ChessPos>, a: GameStore.Analysis): CategoriaLance {
        if (livro) return CategoriaLance.LIVRO
        val perda = a.loss[i]
        if (perda <= MELHOR_ATE) {
            val ehMelhor = GameStore.uciOf(moves[i]) == a.best[i]
            if (brilhante(i, moves, positions, a)) return CategoriaLance.BRILHANTE
            if (ehMelhor && genial(i, moves, positions, a)) return CategoriaLance.GENIAL
            return CategoriaLance.MELHOR
        }
        if (perda >= CHANCE_PERDA && i > 0 && a.loss[i - 1] >= CHANCE_ADVERSARIO &&
            a.score.size > i + 1 && -a.score[i + 1] >= CHANCE_NOTA_MIN) return CategoriaLance.CHANCE_PERDIDA
        return when {
            perda >= ERRO_GRAVE_DE -> CategoriaLance.ERRO_GRAVE
            perda >= ERRO_DE -> CategoriaLance.ERRO
            perda >= IMPRECISAO_DE -> CategoriaLance.IMPRECISAO
            perda >= BOM_DE -> CategoriaLance.BOM
            else -> CategoriaLance.OTIMO
        }
    }

    // Categoria de cada lance da partida (dos dois lados)
    fun categorias(moves: List<Int>, positions: List<ChessPos>, a: GameStore.Analysis): List<CategoriaLance> {
        val livro = livroPronto
        var noLivro = true
        val out = ArrayList<CategoriaLance>()
        for (i in moves.indices) {
            // depois do primeiro lance fora do livro, nada mais conta como Livro
            noLivro = noLivro && livro.contains(chave(positions[i], GameStore.uciOf(moves[i])))
            out.add(classificar(i, noLivro, moves, positions, a))
        }
        return out
    }

    // Ao vivo: true se TODOS os lances feitos ate agora (dos dois lados, inclusive o ultimo) estao no livro de aberturas.
    // moves[i] e jogado na posicao positions[i] (mesma regra de categorias()).
    fun aindaNoLivro(moves: List<Int>, positions: List<ChessPos>): Boolean {
        if (moves.isEmpty() || positions.size < moves.size) return false
        val livro = livroPronto
        for (i in moves.indices) {
            if (!livro.contains(chave(positions[i], GameStore.uciOf(moves[i])))) return false
        }
        return true
    }

    // Ao vivo: categoria so pela perda em centipeoes, com os mesmos cortes da analise final.
    // Brilhante, Genial e Chance Perdida ficam so para a analise final (precisam da partida inteira).
    fun aoVivo(perda: Int): CategoriaLance = when {
        perda <= MELHOR_ATE -> CategoriaLance.MELHOR
        perda >= ERRO_GRAVE_DE -> CategoriaLance.ERRO_GRAVE
        perda >= ERRO_DE -> CategoriaLance.ERRO
        perda >= IMPRECISAO_DE -> CategoriaLance.IMPRECISAO
        perda >= BOM_DE -> CategoriaLance.BOM
        else -> CategoriaLance.OTIMO
    }

    // Resumo de um lado: as 3 MELHORES categorias que ele fez, da melhor para a pior, com a contagem
    fun destaques(brancas: Boolean, cats: List<CategoriaLance>): List<Pair<CategoriaLance, Int>> {
        val meus = cats.filterIndexed { i, _ -> (i % 2 == 0) == brancas }
        return CategoriaLance.values()
            .map { c -> Pair(c, meus.count { it == c }) }
            .filter { it.second > 0 }
            .take(3)
    }
}

// Simbolo de uma categoria, desenhado no codigo: circulo cheio na cor da categoria com o sinal em branco
class SeloLance(ctx: Context, inicial: CategoriaLance) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    var cat: CategoriaLance = inicial
        set(v) {
            field = v
            contentDescription = v.nome
            invalidate()
        }

    init {
        contentDescription = inicial.nome
    }

    override fun onDraw(canvas: Canvas) {
        desenhar(canvas, cat, width / 2f, height / 2f, minOf(width, height).toFloat(), paint, path)
    }

    companion object {
        // Desenha o selo com centro (cx, cy) e tamanho s (usado no quadro de resultado e em cima das pecas)
        fun desenhar(canvas: Canvas, cat: CategoriaLance, cx: Float, cy: Float, s: Float, paint: Paint, path: Path) {
            paint.style = Paint.Style.FILL
            paint.color = 0x66000000 // sombra
            canvas.drawCircle(cx, cy + s * 0.03f, s * 0.47f, paint)
            paint.color = cat.cor
            canvas.drawCircle(cx, cy, s * 0.47f, paint)
            paint.color = 0xFFFFFFFF.toInt()
            canvas.save()
            canvas.translate(cx - s / 2f, cy - s / 2f)
            canvas.scale(s, s) // daqui em diante o selo mede 1 x 1
            path.reset()
            when (cat) {
                CategoriaLance.MELHOR -> {
                    for (k in 0 until 10) {
                        val ang = Math.PI * k / 5 - Math.PI / 2
                        val r = if (k % 2 == 0) 0.29 else 0.125
                        val x = (0.5 + r * Math.cos(ang)).toFloat()
                        val y = (0.515 + r * Math.sin(ang)).toFloat()
                        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    canvas.drawPath(path, paint)
                }
                CategoriaLance.OTIMO -> {
                    canvas.drawRect(0.27f, 0.47f, 0.37f, 0.71f, paint)
                    path.moveTo(0.41f, 0.47f)
                    path.lineTo(0.49f, 0.39f)
                    path.lineTo(0.51f, 0.27f)
                    path.quadTo(0.61f, 0.26f, 0.59f, 0.37f)
                    path.lineTo(0.57f, 0.45f)
                    path.lineTo(0.70f, 0.45f)
                    path.quadTo(0.76f, 0.47f, 0.73f, 0.55f)
                    path.lineTo(0.68f, 0.68f)
                    path.quadTo(0.67f, 0.71f, 0.62f, 0.71f)
                    path.lineTo(0.41f, 0.71f)
                    path.close()
                    canvas.drawPath(path, paint)
                }
                CategoriaLance.LIVRO -> {
                    path.moveTo(0.485f, 0.37f)
                    path.quadTo(0.39f, 0.29f, 0.26f, 0.33f)
                    path.lineTo(0.26f, 0.66f)
                    path.quadTo(0.39f, 0.62f, 0.485f, 0.70f)
                    path.close()
                    path.moveTo(0.515f, 0.37f)
                    path.quadTo(0.61f, 0.29f, 0.74f, 0.33f)
                    path.lineTo(0.74f, 0.66f)
                    path.quadTo(0.61f, 0.62f, 0.515f, 0.70f)
                    path.close()
                    canvas.drawPath(path, paint)
                }
                CategoriaLance.BOM, CategoriaLance.CHANCE_PERDIDA -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 0.12f
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.strokeJoin = Paint.Join.ROUND
                    if (cat == CategoriaLance.BOM) {
                        path.moveTo(0.30f, 0.52f)
                        path.lineTo(0.44f, 0.65f)
                        path.lineTo(0.70f, 0.37f)
                    } else {
                        path.moveTo(0.35f, 0.35f)
                        path.lineTo(0.65f, 0.65f)
                        path.moveTo(0.65f, 0.35f)
                        path.lineTo(0.35f, 0.65f)
                    }
                    canvas.drawPath(path, paint)
                }
                else -> {}
            }
            canvas.restore()
            val sinal = when (cat) {
                CategoriaLance.BRILHANTE -> "!!"
                CategoriaLance.GENIAL -> "!"
                CategoriaLance.IMPRECISAO -> "?!"
                CategoriaLance.ERRO -> "?"
                CategoriaLance.ERRO_GRAVE -> "??"
                else -> ""
            }
            if (sinal.isNotEmpty()) {
                paint.style = Paint.Style.FILL
                paint.typeface = Typeface.DEFAULT_BOLD
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = s * (if (sinal.length > 1) 0.54f else 0.66f)
                canvas.drawText(sinal, cx, cy - (paint.ascent() + paint.descent()) / 2f, paint)
            }
        }
    }
}

class GameActivity : Activity() {

    private lateinit var board: BoardView
    private lateinit var status: TextView
    private lateinit var roboBalao: TextView // Etapa 8: balao de fala do robo
    private lateinit var botName: TextView
    private lateinit var userName: TextView
    private lateinit var bHint: BarBtn
    private lateinit var bResign: BarBtn
    private lateinit var bUndo: BarBtn
    private lateinit var prefs: android.content.SharedPreferences
    private var lastText = ""
    private var level = 3
    private var humanWhite = true
    @Volatile private var gen = 0
    @Volatile private var destroyed = false
    private val exec = Executors.newSingleThreadExecutor()
    private var engine: StockfishEngine? = null
    private var useSimple = false
    private var simpleWhy = ""
    private var appliedSkill = -1
    private var over = false
    private var hinting = false
    private var started = false
    private var evalOn = false
    private var verdictText = ""
    private var setupDlg: Dialog? = null
    private var resultText = ""
    // Etapa 3: dados do cartao de fim de partida. resultKind: 1 = voce venceu, 0 = empate, -1 = voce perdeu
    private var resultKind = 0
    private var resultReason = ""
    private var endDlg: Dialog? = null
    // Analise automatica ao fim da partida. endState: 0 = nao comecou, 1 = analisando, 2 = pronta, 3 = indisponivel
    private var endState = 0
    private var endGameId = 0L
    private var endProgress = ""
    private var endDestaques: List<Pair<CategoriaLance, Int>> = emptyList()
    private var endCats: List<CategoriaLance> = emptyList() // categoria de cada lance (os dois lados)
    private var endRefresh: (() -> Unit)? = null
    @Volatile private var endToken = 0
    private var endAnalysis: GameStore.Analysis? = null
    // Etapa 4: revisao da partida no proprio tabuleiro
    private var reviewing = false
    private var reviewIdx = 0
    private val sanList = ArrayList<String>()
    private val plyViews = ArrayList<TextView>()
    private lateinit var moveScroll: HorizontalScrollView
    private lateinit var moveRow: LinearLayout
    // Etapa 9: faixa de lances DURANTE a partida (so para ver; o tabuleiro fica travado enquanto voce olha)
    private var peekIdx = -1 // -1 = posicao atual; k >= 0 = vendo a posicao depois de k lances
    private lateinit var stripBox: LinearLayout
    private lateinit var stripScroll: HorizontalScrollView
    private lateinit var stripRow: LinearLayout
    private lateinit var stripPrev: TextView
    private lateinit var stripNext: TextView
    private val stripSan = ArrayList<String>()
    private val stripViews = ArrayList<TextView>()
    private lateinit var normalBar: LinearLayout
    private lateinit var reviewBar: LinearLayout
    private lateinit var bRvBack: BarBtn
    private lateinit var bRvFwd: BarBtn
    private lateinit var bRvOpen: LinearLayout
    private val moves = ArrayList<Int>()
    private val keys = ArrayList<String>()
    // Etapa 1 (tela nova): posicao e contador dos 50 lances ANTES de cada lance (indice 0 = posicao inicial). Serve para o Desfazer.
    private val positions = ArrayList<ChessPos>()
    private val halfHist = ArrayList<Int>()
    private var half = 0
    private var gameId = 0L
    private var prevPos: ChessPos = BoardStyle.startPosition()

    private val bgColor = Color.parseColor("#121212")

    private val levelNames = arrayOf("1 - Iniciante", "2 - Fácil", "3 - Casual", "4 - Intermediário", "5 - Avançado", "6 - Forte", "7 - Mestre", "8 - Máximo")
    private val levelTitles = arrayOf("Iniciante", "Fácil", "Casual", "Intermediário", "Avançado", "Forte", "Mestre", "Máximo")
    // Elo APROXIMADO de cada nivel (estimativa; nao e igual ao do chess.com; mude aqui se quiser outros numeros)
    private val levelElo = intArrayOf(250, 500, 800, 1100, 1500, 1900, 2400, 3000)
    // Bot humano: o Stockfish roda sempre na forca maxima so para listar e dar nota aos melhores lances;
    // quem ESCOLHE o lance e o app, com as 5 tabelas abaixo (uma posicao por nivel, do 1 ao 8).
    // Tempo de busca do Stockfish por lance (ms)
    private val levelMs = intArrayOf(100, 130, 150, 250, 400, 700, 1200, 2500)
    // Quantos lances candidatos ele lista (1 = joga sempre o melhor)
    private val levelCands = intArrayOf(6, 6, 5, 5, 4, 3, 3, 1)
    // "Temperatura" em centipeoes: quanto maior, mais ele aceita lances piores
    private val levelTemp = intArrayOf(380, 210, 150, 85, 45, 25, 10, 1)
    // Pior perda (centipeoes) que ele aceita num candidato (100 = um peao)
    private val levelMaxLoss = intArrayOf(850, 450, 380, 230, 130, 70, 30, 0)
    // Chance de jogar um lance legal qualquer (so nos niveis mais baixos)
    private val levelRandom = doubleArrayOf(0.14, 0.03, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
    // O bot espera entre estes dois tempos (ms), contados desde o seu lance, antes de jogar
    private val botWaitMin = 1000L
    private val botWaitMax = 2000L
    // Tempo (ms) que o Stockfish gasta em CADA uma das 2 posicoes da avaliacao ao vivo do seu lance (antes eram 350)
    private val evalMs = 1000

    private fun humanSide(): Int = if (humanWhite) 1 else -1

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun botLabel(l: Int): String = levelTitles[l] + " (≈" + levelElo[l] + ")"

    private fun dlg(): AlertDialog.Builder = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        level = prefs.getInt("nivel", 3).coerceIn(0, levelNames.size - 1)
        humanWhite = prefs.getBoolean("brancas", true)
        evalOn = prefs.getBoolean("avalia", false)

        // Tela toda escura (sem o fundo do menu), barras do sistema pretas
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor
        window.decorView.systemUiVisibility = window.decorView.systemUiVisibility and
            (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR).inv()

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(bgColor)

        // Topo: seta de voltar
        val top = FrameLayout(this)
        val back = ImageView(this)
        back.setImageResource(R.drawable.ic_b_voltar)
        back.setColorFilter(Color.WHITE)
        back.setPadding(dp(10), dp(10), dp(10), dp(10))
        back.setOnClickListener { finish() }
        top.addView(back, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START or Gravity.CENTER_VERTICAL))
        // Etapa 4: lista de lances (so aparece na revisao, depois do fim da partida)
        moveScroll = HorizontalScrollView(this)
        moveScroll.isHorizontalScrollBarEnabled = false
        moveRow = LinearLayout(this)
        moveRow.orientation = LinearLayout.HORIZONTAL
        moveRow.gravity = Gravity.CENTER_VERTICAL
        moveScroll.addView(moveRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val msl = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        msl.leftMargin = dp(48)
        msl.rightMargin = dp(8)
        top.addView(moveScroll, msl)
        moveScroll.visibility = View.GONE
        root.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)))

        // Etapa 8: robo pequeno com balao de fala no espaco de cima do tabuleiro
        val roboArea = LinearLayout(this)
        roboArea.orientation = LinearLayout.HORIZONTAL
        roboArea.gravity = Gravity.BOTTOM
        roboArea.setPadding(dp(14), 0, dp(14), dp(6))
        roboArea.addView(roboView(), LinearLayout.LayoutParams(dp(48), dp(72)))
        roboBalao = TextView(this)
        roboBalao.setTextColor(Color.parseColor("#E8E8E8"))
        roboBalao.textSize = 15f
        roboBalao.maxLines = 3
        roboBalao.background = Gold.cardBg(this, 16f)
        roboBalao.setPadding(dp(14), dp(10), dp(14), dp(10))
        roboBalao.text = "Olá! Escolha o adversário e vamos jogar?"
        val rbl = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        rbl.leftMargin = dp(10)
        rbl.bottomMargin = dp(14)
        roboArea.addView(roboBalao, rbl)
        root.addView(roboArea, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Bot (nome e Elo) em cima do tabuleiro
        botName = TextView(this)
        root.addView(playerRow("\uD83E\uDD16", Color.parseColor("#1E88E5"), botName, true))

        board = BoardView(this)
        board.pieceStyle = BoardStyle.pieceStyles.getOrElse(prefs.getInt("pecas", 0)) { "dourado" }
        board.boardStyle = prefs.getInt("tabuleiro", BoardStyle.DEFAULT_BOARD)
        board.whiteAtBottom = humanWhite
        root.addView(board, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Voce embaixo do tabuleiro
        userName = TextView(this)
        root.addView(playerRow("\u265E", Color.parseColor("#6A1B9A"), userName))

        // Etapa 9: faixa de lances  ‹ 1. e4 h6 ›  embaixo do tabuleiro
        stripBox = LinearLayout(this)
        stripBox.orientation = LinearLayout.HORIZONTAL
        stripBox.gravity = Gravity.CENTER_VERTICAL
        stripBox.setBackgroundColor(Color.parseColor("#1A1A1A"))
        stripPrev = txt("\u2039", 28f, Color.WHITE, true)
        stripPrev.gravity = Gravity.CENTER
        stripPrev.setOnClickListener { peekStep(-1) }
        stripBox.addView(stripPrev, LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT))
        stripScroll = HorizontalScrollView(this)
        stripScroll.isHorizontalScrollBarEnabled = false
        stripRow = LinearLayout(this)
        stripRow.orientation = LinearLayout.HORIZONTAL
        stripRow.gravity = Gravity.CENTER_VERTICAL
        stripScroll.addView(stripRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        stripBox.addView(stripScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        stripNext = txt("\u203A", 28f, Color.WHITE, true)
        stripNext.gravity = Gravity.CENTER
        stripNext.setOnClickListener { peekStep(1) }
        stripBox.addView(stripNext, LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(stripBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
        stripSync()

        status = TextView(this)
        status.setTextColor(Color.parseColor("#9A9A9A"))
        status.textSize = 13f
        status.minLines = 2
        status.maxLines = 4
        status.setPadding(dp(16), dp(2), dp(16), 0)
        root.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(View(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.3f))

        // Barra de baixo: Opcoes, Dica, Abandonar, Desfazer
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setBackgroundColor(Color.parseColor("#0A0A0A"))
        bar.setPadding(0, dp(6), 0, dp(8))
        barButton(bar, R.drawable.ic_b_opcoes, "Opções", Color.parseColor("#D8D8D8")) { showOptions() }
        bHint = barButton(bar, R.drawable.ic_b_dica, "Dica", Color.parseColor("#FFB300")) { hint() }
        bResign = barButton(bar, R.drawable.ic_b_abandonar, "Abandonar", Color.parseColor("#D8D8D8")) { resignOrNew() }
        bUndo = barButton(bar, R.drawable.ic_b_desfazer, "Desfazer", Color.parseColor("#D8D8D8")) { undo() }
        normalBar = bar
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Etapa 4: barra da revisao (Opcoes, Outro bot, Revisar, Voltar, Avancar). So aparece depois do fim da partida.
        reviewBar = LinearLayout(this)
        reviewBar.orientation = LinearLayout.HORIZONTAL
        reviewBar.gravity = Gravity.CENTER_VERTICAL
        reviewBar.setBackgroundColor(Color.parseColor("#0A0A0A"))
        reviewBar.setPadding(0, dp(6), 0, dp(8))
        barButton(reviewBar, R.drawable.ic_b_opcoes, "Opções", Color.parseColor("#D8D8D8")) { showOptions() }
        barButton(reviewBar, R.drawable.ic_b_nova, "Outro bot", Color.parseColor("#D8D8D8")) { showSetup(false) }
        val rv = LinearLayout(this)
        rv.orientation = LinearLayout.VERTICAL
        rv.gravity = Gravity.CENTER
        rv.background = pill(green, 10)
        rv.setPadding(0, dp(6), 0, dp(6))
        rv.addView(txt("\u2605", 18f, Color.WHITE, true))
        rv.addView(txt("Revisar", 12f, Color.WHITE, true))
        rv.setOnClickListener {
            startActivity(android.content.Intent(this, ReviewActivity::class.java).putExtra("id", gameId))
        }
        val rvp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f)
        rvp.leftMargin = dp(6)
        rvp.rightMargin = dp(6)
        reviewBar.addView(rv, rvp)
        bRvOpen = rv
        bRvBack = barButton(reviewBar, R.drawable.ic_b_voltar, "Voltar", Color.parseColor("#D8D8D8")) { goPly(reviewIdx - 1, false) }
        bRvFwd = barButton(reviewBar, R.drawable.ic_b_voltar, "Avançar", Color.parseColor("#D8D8D8")) { goPly(reviewIdx + 1, true) }
        bRvFwd.icon.rotation = 180f
        root.addView(reviewBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        reviewBar.visibility = View.GONE

        setContentView(root)

        board.onMoved = { m ->
            val before = prevPos
            val humanMoved = before.side == humanSide()
            lastText = "Último lance: " + BoardStyle.squareName(Chess.mFrom(m)) + " → " + BoardStyle.squareName(Chess.mTo(m))
            if (humanMoved) verdictText = ""
            registerMove(m)
            board.locked = over || board.pos.side != humanSide()
            refreshStatus()
            if (over) {
                beginEndAnalysis()
                val t = IntArray(256)
                val mate = Chess.inCheck(board.pos) && Chess.legal(board.pos, t) == 0
                if (mate) board.postDelayed({ showEnd() }, 1300L) else showEnd()
            } else {
                falarLance(before, m, humanMoved)
                if (humanMoved && evalOn) evalMyMove(before, m, board.pos)
                maybeEngineMove()
            }
        }
        board.onPromotion = { list ->
            val names = Array(list.size) { promoName(Chess.mPromo(list[it])) }
            dlg()
                .setTitle("Promover o peão para:")
                .setItems(names) { _, which -> board.play(list[which]) }
                .show()
        }

        // A partida so comeca quando o usuario escolhe o bot na folha e toca em Jogar
        board.locked = true
        refreshButtons()
        refreshStatus()
        showSetup(true)
    }

    // Linha com a bolinha (avatar) e o nome
    private fun playerRow(avatar: String, avatarBg: Int, nameView: TextView, robo: Boolean = false): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(14), dp(8), dp(14), dp(8))
        if (robo) {
            // Etapa 8: o robo pequeno no lugar da bolinha com emoji
            row.addView(roboView(), LinearLayout.LayoutParams(dp(27), dp(40)))
        } else {
            val av = TextView(this)
            av.text = avatar
            av.textSize = 18f
            av.gravity = Gravity.CENTER
            val bg = GradientDrawable()
            bg.shape = GradientDrawable.OVAL
            bg.setColor(avatarBg)
            av.background = bg
            row.addView(av, LinearLayout.LayoutParams(dp(36), dp(36)))
        }
        nameView.setTextColor(Color.parseColor("#E8E8E8"))
        nameView.textSize = 16f
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = dp(10)
        row.addView(nameView, lp)
        return row
    }

    // Etapa 8: o robo em pe (robo_pe.png em drawable-nodpi). Se a imagem nao estiver no projeto, usa o emoji.
    private fun roboView(): View {
        val id = resources.getIdentifier("robo_pe", "drawable", packageName)
        if (id != 0) {
            val iv = ImageView(this)
            iv.setImageResource(id)
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            return iv
        }
        val t = txt("\uD83E\uDD16", 28f, Color.WHITE, false)
        t.gravity = Gravity.CENTER
        return t
    }

    // O robo fala no balao
    private fun falar(t: String) {
        roboBalao.text = t
        roboBalao.visibility = View.VISIBLE
    }

    // 0 = lance comum, 1 = captura, 2 = xeque, 3 = roque, 4 = promocao
    private fun tipoLance(before: ChessPos, m: Int, after: ChessPos): Int {
        val from = Chess.mFrom(m)
        val to = Chess.mTo(m)
        val mover = before.b[from]
        val capture = before.b[to] != 0 || (abs(mover) == Chess.P && from % 8 != to % 8)
        val castle = abs(mover) == Chess.K && abs(to - from) == 2
        return when {
            Chess.inCheck(after) -> 2
            Chess.mPromo(m) != 0 -> 4
            castle -> 3
            capture -> 1
            else -> 0
        }
    }

    // Comentario do robo depois de cada lance (o seu e o do bot)
    private fun falarLance(before: ChessPos, m: Int, humanMoved: Boolean) {
        val tipo = tipoLance(before, m, board.pos)
        if (humanMoved) {
            val primeiro = moves.size == (if (humanWhite) 1 else 2)
            if (primeiro && tipo == 0) {
                falar(FalasRobo.abertura(BoardStyle.squareName(Chess.mFrom(m)) + BoardStyle.squareName(Chess.mTo(m))))
            } else {
                falar(FalasRobo.lanceHumano(tipo))
            }
        } else {
            falar(FalasRobo.lanceBot(tipo))
        }
    }

    private fun barButton(bar: LinearLayout, iconRes: Int, text: String, color: Int, onClick: () -> Unit): BarBtn {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(0, dp(6), 0, dp(4))
        val ic = ImageView(this)
        ic.setImageResource(iconRes)
        ic.setColorFilter(color)
        box.addView(ic, LinearLayout.LayoutParams(dp(26), dp(26)))
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 12f
        tv.setTextColor(color)
        tv.gravity = Gravity.CENTER
        tv.maxLines = 1
        val tp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        tp.topMargin = dp(3)
        box.addView(tv, tp)
        box.isClickable = true
        box.setOnClickListener { onClick() }
        bar.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return BarBtn(box, ic, tv)
    }

    private fun setOn(b: BarBtn, on: Boolean) {
        b.box.isEnabled = on
        b.box.alpha = if (on) 1f else 0.35f
    }

    private fun refreshBar() {
        if (!started) {
            setOn(bHint, false)
            setOn(bUndo, false)
            setOn(bResign, false)
            return
        }
        setOn(bHint, !over && !hinting && peekIdx < 0 && board.pos.side == humanSide())
        setOn(bUndo, canUndo())
        if (over) {
            bResign.icon.setImageResource(R.drawable.ic_b_nova)
            bResign.label.text = "Nova"
            setOn(bResign, true)
        } else {
            bResign.icon.setImageResource(R.drawable.ic_b_abandonar)
            bResign.label.text = "Abandonar"
            setOn(bResign, moves.isNotEmpty())
        }
    }

    // ---------------- Opcoes ----------------

    private fun showOptions() {
        val items = arrayOf(
            "Nova partida / outro bot",
            "Avaliação dos lances: " + (if (evalOn) "ligada (desligar)" else "desligada (ligar)"),
            "Minhas partidas",
            "Sair do jogo"
        )
        dlg().setTitle("Opções").setItems(items) { _, which ->
            when (which) {
                0 -> showSetup(false)
                1 -> {
                    evalOn = !evalOn
                    prefs.edit().putBoolean("avalia", evalOn).apply()
                    verdictText = ""
                    refreshStatus()
                }
                2 -> startActivity(android.content.Intent(this, GamesActivity::class.java))
                else -> finish()
            }
        }.show()
    }

    // Abandonar (durante a partida) ou Nova (depois que acabou)
    private fun resignOrNew() {
        if (over) {
            showSetup(false)
        } else if (moves.isNotEmpty()) {
            dlg()
                .setTitle("Desistir da partida?")
                .setPositiveButton("Desistir") { _, _ -> resign() }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    // ---------------- Etapa 2: folha de escolha do bot (dificuldade, cor, avaliacao dos lances) ----------------

    private val green = Color.parseColor("#3DBE78")

    private fun pill(color: Int, radius: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radius).toFloat()
        return g
    }

    private fun txt(text: String, size: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    private fun halfTile(sym: String, bgc: Int, fg: Int): TextView {
        val t = txt(sym, 22f, fg, false)
        t.gravity = Gravity.CENTER
        t.setBackgroundColor(bgc)
        return t
    }

        private fun showSetup(initial: Boolean) {
            if (setupDlg?.isShowing == true) return
            var selLevel = level
            var selColor = prefs.getInt("cor", 0).coerceIn(0, 2)
            var selEval = evalOn
            val match = ViewGroup.LayoutParams.MATCH_PARENT
            val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

            // Tela cheia: fundo escuro do jogo e o conteudo numa rolagem (cabe em telas menores)
            val d = Dialog(this, android.R.style.Theme_Material_NoActionBar)
            d.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val root = FrameLayout(this)
            root.setBackgroundColor(ZUi.gameBg)
            val scroll = android.widget.ScrollView(this)
            scroll.isFillViewport = true
            root.addView(scroll, FrameLayout.LayoutParams(match, match))
            val sheet = LinearLayout(this)
            sheet.orientation = LinearLayout.VERTICAL
            sheet.setPadding(dp(16), dp(4), dp(16), dp(20))
            scroll.addView(sheet, ViewGroup.LayoutParams(match, wrap))
            d.setContentView(root)

            fun render() {
                sheet.removeAllViews()

                // seta de voltar (dourada)
                val back = ImageView(this)
                back.setImageResource(R.drawable.ic_b_voltar)
                back.setColorFilter(Gold.gold)
                back.setPadding(dp(10), dp(10), dp(10), dp(10))
                back.setOnClickListener {
                    if (initial) {
                        d.dismiss()
                        finish()
                    } else {
                        d.cancel()
                    }
                }
                sheet.addView(back, LinearLayout.LayoutParams(dp(48), dp(48)))

                // espaco em cima: sobra de tela vai para ca e deixa as pecas do fundo aparecerem
                sheet.addView(View(this), LinearLayout.LayoutParams(match, dp(16), 1f))

                // tabuleiro (so para enfeite, nao reage ao toque), com moldura dourada
                val boardFrame = FrameLayout(this)
                boardFrame.setPadding(dp(2), dp(2), dp(2), dp(2))
                boardFrame.background = Gold.cardBg(this, 4f)
                val pv = BoardView(this)
                pv.pieceStyle = BoardStyle.pieceStyles.getOrElse(prefs.getInt("pecas", 0)) { "dourado" }
                pv.boardStyle = prefs.getInt("tabuleiro", BoardStyle.DEFAULT_BOARD)
                pv.whiteAtBottom = selColor != 2
                pv.locked = true
                boardFrame.addView(pv, FrameLayout.LayoutParams(match, wrap))
                val bfl = LinearLayout.LayoutParams(match, wrap)
                bfl.topMargin = dp(8)
                bfl.leftMargin = dp(28)
                bfl.rightMargin = dp(28)
                sheet.addView(boardFrame, bfl)

                // painel "Escolha o adversario"
                val panel = LinearLayout(this)
                panel.orientation = LinearLayout.VERTICAL
                panel.setPadding(dp(14), dp(14), dp(14), dp(14))
                panel.background = Gold.cardBg(this, 22f)
                val title = txt("Escolha o adversário", 21f, Gold.gold, false)
                Gold.serif(title, 21f, Gold.gold, false)
                title.gravity = Gravity.CENTER
                val tlp = LinearLayout.LayoutParams(match, wrap)
                tlp.bottomMargin = dp(12)
                panel.addView(title, tlp)

                // Etapa 5: lista de bots que se arrasta de cima para baixo. O bot que para no centro (borda dourada) e o escolhido.
                val itemH = dp(54)
                val wheelFrame = FrameLayout(this)
                val bordaSel = View(this)
                bordaSel.background = Gold.cardBg(this, 18f)
                wheelFrame.addView(bordaSel, FrameLayout.LayoutParams(match, itemH - dp(4), Gravity.CENTER_VERTICAL))
                val roda = RodaBots(this, itemH, levelNames.size)
                val lista = LinearLayout(this)
                lista.orientation = LinearLayout.VERTICAL
                lista.addView(View(this), LinearLayout.LayoutParams(match, itemH))
                val itens = ArrayList<FrameLayout>()
                for (k in 0 until levelNames.size) {
                    val item = FrameLayout(this)
                    // aparencia de vizinho: so nome e Elo, apagado
                    val viz = txt(levelTitles[k] + "  ≈" + levelElo[k], 15f, Color.parseColor("#B0B0B0"), false)
                    viz.gravity = Gravity.CENTER
                    item.addView(viz, FrameLayout.LayoutParams(match, match))
                    // aparencia do escolhido: robo, nome, Elo, barra de nivel
                    val cen = LinearLayout(this)
                    cen.orientation = LinearLayout.HORIZONTAL
                    cen.gravity = Gravity.CENTER_VERTICAL
                    cen.setPadding(dp(14), 0, dp(14), 0)
                    cen.addView(roboView(), LinearLayout.LayoutParams(dp(31), dp(46)))
                    val info = LinearLayout(this)
                    info.orientation = LinearLayout.VERTICAL
                    val nameRow = LinearLayout(this)
                    nameRow.orientation = LinearLayout.HORIZONTAL
                    nameRow.addView(txt(levelTitles[k], 17f, Color.WHITE, true))
                    val eloTv = txt("≈" + levelElo[k], 13f, Color.parseColor("#A0A0A0"), false)
                    eloTv.setPadding(dp(8), dp(3), 0, 0)
                    nameRow.addView(eloTv)
                    info.addView(nameRow)
                    val segRow = LinearLayout(this)
                    segRow.orientation = LinearLayout.HORIZONTAL
                    segRow.gravity = Gravity.CENTER_VERTICAL
                    for (j in 0 until levelNames.size) {
                        val cell = FrameLayout(this)
                        val seg = View(this)
                        seg.background = pill(if (j <= k) Gold.gold else Color.parseColor("#4A4A4A"), 2)
                        cell.addView(seg, FrameLayout.LayoutParams(match, dp(5), Gravity.CENTER_VERTICAL))
                        val sp = LinearLayout.LayoutParams(0, dp(12), 1f)
                        sp.rightMargin = dp(3)
                        segRow.addView(cell, sp)
                    }
                    val lvTv = txt("Nível " + (k + 1), 12f, Color.parseColor("#A0A0A0"), false)
                    lvTv.setPadding(dp(6), 0, 0, 0)
                    segRow.addView(lvTv)
                    info.addView(segRow, LinearLayout.LayoutParams(match, wrap))
                    val ip = LinearLayout.LayoutParams(0, wrap, 1f)
                    ip.leftMargin = dp(12)
                    cen.addView(info, ip)
                    item.addView(cen, FrameLayout.LayoutParams(match, match))
                    lista.addView(item, LinearLayout.LayoutParams(match, itemH))
                    itens.add(item)
                }
                lista.addView(View(this), LinearLayout.LayoutParams(match, itemH))
                roda.addView(lista, ViewGroup.LayoutParams(match, wrap))
                // Quanto mais perto do centro, mais o bot aparece por inteiro; os de fora ficam menores e apagados
                fun atualizarRoda(y: Int) {
                    for (k in 0 until itens.size) {
                        val d = Math.abs(y - k * itemH).toFloat() / itemH
                        val t = if (d > 1f) 1f else d
                        val iv = itens[k]
                        val vizA = Math.min(t * 2f, 1f) * (1f - 0.45f * t)
                        val cenA = Math.max(0f, 1f - t * 2f)
                        iv.getChildAt(0).alpha = vizA
                        iv.getChildAt(1).alpha = cenA
                        iv.scaleX = 1f - 0.1f * t
                        iv.scaleY = 1f - 0.1f * t
                    }
                }
                roda.onRolou = { atualizarRoda(roda.scrollY) }
                roda.onMudou = { i -> selLevel = i }
                atualizarRoda(selLevel * itemH)
                roda.post { roda.irPara(selLevel, false) }
                wheelFrame.addView(roda, FrameLayout.LayoutParams(match, itemH * 3))
                panel.addView(wheelFrame, LinearLayout.LayoutParams(match, itemH * 3))
                val pnl = LinearLayout.LayoutParams(match, wrap)
                pnl.topMargin = dp(12)
                sheet.addView(panel, pnl)

                // cor das pecas: Brancas, Aleatorias (coroa metade branca e metade preta), Pretas
                val tiles = LinearLayout(this)
                tiles.orientation = LinearLayout.HORIZONTAL
                val cnames = arrayOf("Brancas", "Aleatórias", "Pretas")
                val cicons = intArrayOf(R.drawable.ic_g_crown_white, R.drawable.ic_g_crown_half, R.drawable.ic_g_crown_black)
                for (i in 0..2) {
                    val sel = i == selColor
                    val box = LinearLayout(this)
                    box.orientation = LinearLayout.VERTICAL
                    box.gravity = Gravity.CENTER
                    box.isClickable = true
                    box.background = if (sel) Gold.fillBg(this, 16f) else Gold.outlineBg(this, 16f)
                    val ic = ImageView(this)
                    ic.setImageResource(cicons[i])
                    box.addView(ic, LinearLayout.LayoutParams(dp(30), dp(30)))
                    val lb = txt(cnames[i], 14f, if (sel) Gold.textDark else Gold.textSoft, sel)
                    lb.gravity = Gravity.CENTER
                    lb.setPadding(0, dp(4), 0, 0)
                    box.addView(lb, LinearLayout.LayoutParams(wrap, wrap))
                    box.setOnClickListener {
                        selColor = i
                        render()
                    }
                    val bp = LinearLayout.LayoutParams(0, dp(78), 1f)
                    bp.leftMargin = dp(4)
                    bp.rightMargin = dp(4)
                    tiles.addView(box, bp)
                }
                val tl = LinearLayout.LayoutParams(match, wrap)
                tl.topMargin = dp(12)
                sheet.addView(tiles, tl)

                // linha fina dourada
                val line = View(this)
                line.setBackgroundColor(Color.parseColor("#55B8923A"))
                val lnp = LinearLayout.LayoutParams(match, dp(1))
                lnp.topMargin = dp(16)
                sheet.addView(line, lnp)

                // avaliacao dos lances
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                val labels = LinearLayout(this)
                labels.orientation = LinearLayout.VERTICAL
                labels.addView(txt("Avaliação dos lances", 17f, Color.parseColor("#EEEEEE"), false))
                labels.addView(txt("Avisa quando você faz um lance ruim (deixa o jogo um pouco mais pesado).", 12f, Color.parseColor("#9A9A9A"), false))
                val lblp = LinearLayout.LayoutParams(0, wrap, 1f)
                lblp.rightMargin = dp(12)
                row.addView(labels, lblp)
                val sw = Switch(this)
                sw.isChecked = selEval
                Gold.tintSwitch(sw)
                sw.setOnCheckedChangeListener { _, c -> selEval = c }
                row.addView(sw)
                val rl = LinearLayout.LayoutParams(match, wrap)
                rl.topMargin = dp(14)
                sheet.addView(row, rl)

                // botao Jogar (espadas + texto serifado, borda dourada)
                val play = LinearLayout(this)
                play.orientation = LinearLayout.HORIZONTAL
                play.gravity = Gravity.CENTER
                play.isClickable = true
                play.background = Gold.outlineBg(this, 24f)
                val pic = ImageView(this)
                pic.setImageResource(R.drawable.ic_g_swords)
                play.addView(pic, LinearLayout.LayoutParams(dp(30), dp(30)))
                val ptxt = txt("Jogar", 24f, Gold.gold, false)
                Gold.serif(ptxt, 24f, Gold.gold, false)
                ptxt.setPadding(dp(12), 0, 0, 0)
                play.addView(ptxt)
                play.setOnClickListener {
                    level = selLevel
                    evalOn = selEval
                    humanWhite = when (selColor) {
                        0 -> true
                        1 -> kotlin.random.Random.nextBoolean()
                        else -> false
                    }
                    prefs.edit()
                        .putInt("nivel", level)
                        .putInt("cor", selColor)
                        .putBoolean("avalia", evalOn)
                        .putBoolean("brancas", humanWhite)
                        .apply()
                    d.dismiss()
                    newGame()
                }
                val pl = LinearLayout.LayoutParams(match, dp(60))
                pl.topMargin = dp(18)
                sheet.addView(play, pl)
            }

            val w = d.window
            w?.setBackgroundDrawable(ColorDrawable(ZUi.gameBg))
            w?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            w?.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            w?.statusBarColor = ZUi.gameBg
            w?.navigationBarColor = ZUi.gameBg
            d.setCanceledOnTouchOutside(false)
            // Na primeira vez, fechar com o botao voltar do celular comeca a partida com o que estava salvo
            d.setOnCancelListener { if (initial) newGame() }
            setupDlg = d
            render()
            d.show()
        }

    // ---------------- Etapa 2: avaliacao dos lances durante o jogo ----------------

    // Valor da posicao para quem joga, em centipeoes, limitado a +-1000 (mate vira +-1000), igual ao da analise de partidas
    private fun evalValue(r: SfResult): Int {
        if (r.hasMate) return if (r.mate > 0) 1000 else -1000
        return r.cp.coerceIn(-1000, 1000)
    }

    // Avalia o lance m que o usuario acabou de fazer (before -> after). Roda na fila do motor ANTES da resposta do bot.
    // Ao vivo so aparecem: Livro, Melhor, Otimo, Bom, Imprecisao, Erro e Erro grave.
    private fun evalMyMove(before: ChessPos, m: Int, after: ChessPos) {
        val myGen = gen
        val cancel: () -> Boolean = { destroyed || myGen != gen }
        val fenB = Chess.toFen(before)
        val fenA = Chess.toFen(after)
        // copias, porque a fila do motor roda em outra linha e as listas mudam na tela
        val movesCopy = ArrayList(moves)
        val positionsCopy = ArrayList(positions)
        exec.execute {
            var cat: CategoriaLance? = null
            var bestUci = ""
            try {
                if (AvaliacaoLances.aindaNoLivro(movesCopy, positionsCopy)) {
                    // lance do livro: nao precisa gastar o motor
                    cat = CategoriaLance.LIVRO
                } else if (!useSimple) {
                    val e = engine ?: StockfishEngine(applicationContext).also {
                        engine = it
                        if (!it.start()) {
                            simpleWhy = it.error
                            useSimple = true
                        }
                    }
                    if (!useSimple) {
                        e.setGameSkill(20)
                        appliedSkill = 20
                        val rb = e.analyze(fenB, evalMs, cancel)
                        val ra = if (rb != null) e.analyze(fenA, evalMs, cancel) else null
                        if (rb != null && ra != null) {
                            val loss = if (uciOf(m) == rb.best) 0 else maxOf(0, evalValue(rb) + evalValue(ra))
                            cat = AvaliacaoLances.aoVivo(loss)
                            bestUci = rb.best
                        }
                    }
                }
            } catch (ex: Exception) {
            }
            val c = cat
            val b = bestUci
            if (!destroyed) {
                runOnUiThread {
                    if (!destroyed && myGen == gen && board.pos === after) showVerdict(m, c, b)
                }
            }
        }
    }

    // cat == null: nao deu para avaliar. O simbolo vai em cima da peca e o texto usa o mesmo nome da categoria.
    private fun showVerdict(m: Int, cat: CategoriaLance?, bestUci: String) {
        if (cat == null) {
            verdictText = if (useSimple) "Avaliação indisponível (sem Stockfish)" else ""
            refreshStatus()
            return
        }
        board.setSeal(Chess.mTo(m), cat)
        falar(FalasRobo.categoria(cat))
        var t = "Seu lance: " + cat.nome
        if (cat.ruim && bestUci.length >= 4) t += " — melhor era " + bestUci.substring(0, 2) + "-" + bestUci.substring(2, 4)
        verdictText = t
        refreshStatus()
    }

    // ---------------- Dica ----------------

    private fun hint() {
        if (over || hinting || peekIdx >= 0 || board.pos.side != humanSide()) return
        val p = board.pos
        val fen = Chess.toFen(p)
        val myGen = gen
        hinting = true
        lastText = "Procurando a melhor jogada…"
        refreshStatus()
        val cancel: () -> Boolean = { destroyed || myGen != gen || board.pos !== p }
        exec.execute {
            var mv = 0
            try {
                mv = computeHint(p, fen, cancel)
            } catch (e: Exception) {
            }
            if (!destroyed) {
                runOnUiThread {
                    hinting = false
                    if (!destroyed && myGen == gen && board.pos === p && mv != 0) {
                        board.setArrows(listOf(intArrayOf(Chess.mFrom(mv), Chess.mTo(mv), 1)))
                        lastText = "Dica: " + BoardStyle.squareName(Chess.mFrom(mv)) + " → " + BoardStyle.squareName(Chess.mTo(mv))
                    } else if (board.pos === p) {
                        lastText = ""
                    }
                    refreshStatus()
                }
            }
        }
    }

    // Roda na linha do motor. O Stockfish joga a dica com a forca maxima (o bot continua no nivel dele nos proximos lances).
    private fun computeHint(p: ChessPos, fen: String, cancel: () -> Boolean): Int {
        if (!useSimple) {
            val e = engine ?: StockfishEngine(applicationContext).also {
                engine = it
                if (!it.start()) {
                    simpleWhy = it.error
                    useSimple = true
                }
            }
            if (!useSimple) {
                e.setGameSkill(20)
                appliedSkill = 20
                val r = e.analyze(fen, 1200, cancel)
                if (r != null) {
                    val m = findMove(p, r.best)
                    if (m != 0) return m
                }
                if (cancel()) return 0
                if (!e.alive()) {
                    simpleWhy = e.error
                    useSimple = true
                }
            }
        }
        if (cancel()) return 0
        return Chess.search(p, 5, 1000L, cancel).move
    }

    // ---------------- Desfazer ----------------

    // Indice da posicao (antes de um lance) em que e a SUA vez, a mais recente possivel. -1 = nada para desfazer.
    private fun undoTarget(): Int {
        var k = moves.size - 1
        while (k >= 0) {
            if (positions[k].side == humanSide()) return k
            k--
        }
        return -1
    }

    private fun canUndo(): Boolean = !over && undoTarget() >= 0

    private fun undo() {
        if (over) return
        val k = undoTarget()
        if (k < 0) return
        peekIdx = -1
        gen++
        hinting = false
        verdictText = ""
        while (moves.size > k) moves.removeAt(moves.size - 1)
        while (keys.size > k + 1) keys.removeAt(keys.size - 1)
        while (positions.size > k + 1) positions.removeAt(positions.size - 1)
        while (halfHist.size > k + 1) halfHist.removeAt(halfHist.size - 1)
        half = halfHist[k]
        prevPos = positions[k]
        lastText = ""
        var lf = -1
        var lt = -1
        if (k > 0) {
            lf = Chess.mFrom(moves[k - 1])
            lt = Chess.mTo(moves[k - 1])
        }
        board.restore(positions[k], lf, lt)
        board.locked = false
        if (moves.isEmpty()) {
            GameStore.delete(this, gameId)
        } else {
            saveGame()
        }
        stripSync()
        refreshStatus()
        falar(FalasRobo.desfazer())
    }

    private fun posKey(p: ChessPos): String = Chess.toFen(p).split(" ").take(4).joinToString(" ")

    private fun countPieces(p: ChessPos): Int {
        var c = 0
        for (i in 0 until 64) if (p.b[i] != 0) c++
        return c
    }

    // Guarda o lance, atualiza o contador dos 50 lances e as posicoes repetidas, e confere se a partida acabou
    private fun registerMove(m: Int) {
        val old = prevPos
        val np = board.pos
        moves.add(m)
        if (countPieces(np) < countPieces(old) || abs(old.b[Chess.mFrom(m)]) == Chess.P) half = 0 else half++
        prevPos = np
        positions.add(np)
        halfHist.add(half)
        val k = posKey(np)
        keys.add(k)
        val tmp = IntArray(256)
        val n = Chess.legal(np, tmp)
        val loser = if (np.side == 1) "brancas" else "pretas"
        val winner = if (np.side == 1) "pretas" else "brancas"
        if (n == 0) {
            over = true
            if (Chess.inCheck(np)) {
                resultText = "Xeque-mate! Vitória das " + winner + "."
                resultKind = if (np.side != humanSide()) 1 else -1
                resultReason = "por Xeque-Mate"
            } else {
                resultText = "Empate: rei sem lances (afogamento)."
                resultKind = 0
                resultReason = "por Afogamento"
            }
        } else if (Chess.insufficient(np.b)) {
            over = true
            resultText = "Empate: material insuficiente."
            resultKind = 0
            resultReason = "por Material Insuficiente"
        } else if (keys.count { it == k } >= 3) {
            over = true
            resultText = "Empate: tripla repetição."
            resultKind = 0
            resultReason = "por Tripla Repetição"
        } else if (half >= 100) {
            over = true
            resultText = "Empate: regra dos 50 lances."
            resultKind = 0
            resultReason = "pela Regra dos 50 Lances"
        }
        if (over) gen++
        stripSync()
        saveGame()
    }

    // Etapa 5: salva a partida (sobrescreve o mesmo arquivo a cada lance)
    private fun saveGame() {
        if (moves.isEmpty()) return
        val list = ArrayList<String>()
        for (m in moves) list.add(uciOf(m))
        GameStore.save(this, GameStore.Saved(gameId, humanWhite, levelNames[level], if (over) resultText else "Partida não terminada", list))
    }

    // ---------------- Etapa 3: cartao de fim de partida + analise automatica ----------------

    // Nota do 2o melhor lance (mesma escala de evalValue)
    private fun evalValue2(r: SfResult): Int {
        if (r.second.isEmpty()) return 0
        if (r.hasMate2) return if (r.mate2 > 0) 1000 else -1000
        return r.cp2.coerceIn(-1000, 1000)
    }

    // Comeca a analisar a partida que acabou (so uma vez por partida). Roda na fila do motor, como o resto da tela de jogo,
    // e grava o resultado no mesmo arquivo da "Análise de partidas", entao a Revisão ja abre com tudo pronto.
    private fun beginEndAnalysis() {
        if (endGameId == gameId && endState != 0) return
        endGameId = gameId
        endAnalysis = null
        endDestaques = emptyList()
        endCats = emptyList()
        if (moves.isEmpty()) {
            endState = 3
            endProgress = ""
            return
        }
        if (useSimple) {
            endState = 3
            endProgress = "Análise indisponível (sem Stockfish)."
            return
        }
        endState = 1
        endProgress = ""
        endToken++
        val myToken = endToken
        val id = gameId
        val n = moves.size
        val list = ArrayList<ChessPos>(positions)
        if (list.size != n + 1) {
            endState = 3
            endProgress = "Não consegui analisar a partida."
            return
        }
        AnaliseAndamento.comecar(id, n + 1)
        val played = ArrayList<String>()
        for (m in moves) played.add(uciOf(m))
        val humanIsWhite = humanWhite
        val playedMoves = ArrayList<Int>(moves)
        val cancel: () -> Boolean = { destroyed || myToken != endToken }
        exec.execute {
            var ok = true
            val score = IntArray(n + 1)
            val best = Array(n + 1) { "" }
            val second = Array(n + 1) { "" }
            val score2 = IntArray(n + 1)
            val mates = IntArray(n + 1)
            try {
                val e = engine ?: StockfishEngine(applicationContext).also {
                    engine = it
                    if (!it.start()) {
                        simpleWhy = it.error
                        useSimple = true
                    }
                }
                if (useSimple) {
                    ok = false
                } else {
                    e.setGameSkill(20)
                    // setGameSkill deixa 1 linha so; candidates() volta para 2 linhas (o 2o melhor e usado no "Genial")
                    e.candidates(Chess.toFen(list[0]), 2, 30, cancel)
                    appliedSkill = -1 // o proximo lance do bot aplica o nivel dele de novo
                    for (k in 0..n) {
                        AnaliseAndamento.feito = k
                        if (cancel()) {
                            ok = false
                            break
                        }
                        val p = list[k]
                        val tmp = IntArray(256)
                        if (Chess.legal(p, tmp) == 0) {
                            score[k] = if (Chess.inCheck(p)) -1000 else 0
                            continue
                        }
                        val r = e.analyze(Chess.toFen(p), 400, cancel)
                        if (r == null) {
                            ok = false
                            break
                        }
                        score[k] = evalValue(r)
                        mates[k] = if (r.hasMate) r.mate.toInt() else 0
                        best[k] = r.best
                        second[k] = r.second
                        score2[k] = evalValue2(r)
                    }
                }
            } catch (ex: Exception) {
                ok = false
            }
            if (cancel()) {
                AnaliseAndamento.terminar(id, 3)
                return@execute
            }
            if (ok) {
                val bl = ArrayList<String>()
                val ll = ArrayList<Int>()
                val sl = ArrayList<String>()
                val sc = ArrayList<Int>()
                val s2 = ArrayList<Int>()
                for (i in 0 until n) {
                    bl.add(best[i])
                    sl.add(second[i])
                    s2.add(score2[i])
                    ll.add(if (played[i] == best[i]) 0 else maxOf(0, score[i] + score[i + 1]))
                }
                for (k in 0..n) sc.add(score[k])
                val ml = ArrayList<Int>()
                for (k in 0..n) ml.add(mates[k])
                val an = GameStore.Analysis(bl, ll, sl, sc, s2, ml)
                GameStore.saveAnalysis(applicationContext, id, an)
                AnaliseAndamento.terminar(id, 2)
                // Etapa 3: resumo dos seus lances (se algo falhar aqui, o resumo fica vazio e a revisao continua funcionando)
                var resumo: List<Pair<CategoriaLance, Int>> = emptyList()
                var todas: List<CategoriaLance> = emptyList()
                try {
                    todas = AvaliacaoLances.categorias(playedMoves, list, an)
                    resumo = AvaliacaoLances.destaques(humanIsWhite, todas)
                } catch (ex: Exception) {
                }
                runOnUiThread {
                    if (!destroyed && myToken == endToken) {
                        endDestaques = resumo
                        endCats = todas
                        endState = 2
                        endAnalysis = an
                        onAnalysisChanged()
                    }
                }
            } else {
                AnaliseAndamento.terminar(id, 3)
                runOnUiThread {
                    if (!destroyed && myToken == endToken) {
                        endState = 3
                        endProgress = if (useSimple) "Análise indisponível (sem Stockfish)." else "Não consegui analisar a partida."
                        onAnalysisChanged()
                    }
                }
            }
        }
    }

    // Uma coluna do resumo: selo da categoria + numero, e o nome embaixo
    private fun statCol(cat: CategoriaLance, count: Int): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(SeloLance(this, cat), LinearLayout.LayoutParams(dp(34), dp(34)))
        val num = txt(count.toString(), 24f, cat.cor, true)
        num.setPadding(dp(8), 0, 0, 0)
        top.addView(num)
        col.addView(top)
        val lb = txt(cat.nome, 13f, cat.cor, true)
        lb.gravity = Gravity.CENTER
        lb.setPadding(0, dp(4), 0, 0)
        col.addView(lb)
        return col
    }

    // Enquanto analisa: 3 selos que ficam trocando de categoria, subindo e descendo um depois do outro
    private fun waitingRow(): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.clipChildren = false
        val icons = ArrayList<SeloLance>()
        for (cat in listOf(CategoriaLance.OTIMO, CategoriaLance.MELHOR, CategoriaLance.GENIAL)) {
            val cell = FrameLayout(this)
            cell.clipChildren = false
            val ic = SeloLance(this, cat)
            cell.addView(ic, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
            row.addView(cell, LinearLayout.LayoutParams(0, dp(58), 1f))
            icons.add(ic)
        }
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 1200L
        anim.repeatCount = ValueAnimator.INFINITE
        anim.interpolator = LinearInterpolator()
        anim.addUpdateListener { a ->
            val t = a.animatedValue as Float
            for (i in icons.indices) {
                val wave = maxOf(0f, kotlin.math.sin(2.0 * Math.PI * (t - i * 0.18f)).toFloat())
                icons[i].translationY = -dp(9) * wave
                icons[i].scaleX = 0.9f + 0.18f * wave
                icons[i].scaleY = 0.9f + 0.18f * wave
                icons[i].alpha = 0.55f + 0.45f * wave
            }
        }
        // A troca usa um relogio proprio: funciona mesmo com as animacoes do celular desligadas
        val all = CategoriaLance.values()
        var step = 0
        val swap = object : Runnable {
            override fun run() {
                step++
                for (i in icons.indices) icons[i].cat = all[(step + i * 3) % all.size]
                row.postDelayed(this, 200L) // tempo de cada troca em milissegundos (era 450)
            }
        }
        row.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                anim.start()
                row.postDelayed(swap, 200L)
            }

            override fun onViewDetachedFromWindow(v: View) {
                anim.cancel()
                row.removeCallbacks(swap)
            }
        })
        return row
    }

        private fun showEnd() {
            if (isFinishing || destroyed || !over) return
            if (setupDlg?.isShowing == true) return
            beginEndAnalysis()
            try {
                endDlg?.dismiss()
            } catch (e: Exception) {
            }
            val match = ViewGroup.LayoutParams.MATCH_PARENT
            val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
            val gray = Color.parseColor("#B0B0B0")
            val cream = Color.parseColor("#E9D9A6")

            // Etapa 3: janela transparente por cima da partida, com o tabuleiro escurecido atras e o quadro no meio
            val d = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
            d.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val root = FrameLayout(this)
            root.setBackgroundColor(Color.parseColor("#A6000000"))
            val scroll = android.widget.ScrollView(this)
            scroll.isFillViewport = true
            root.addView(scroll, FrameLayout.LayoutParams(match, match))
            val holder = LinearLayout(this)
            holder.orientation = LinearLayout.VERTICAL
            holder.gravity = Gravity.CENTER
            holder.setPadding(dp(20), dp(20), dp(20), dp(20))
            scroll.addView(holder, ViewGroup.LayoutParams(match, wrap))

            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.background = Gold.cardBg(this, 26f)
            val cardW = minOf(resources.displayMetrics.widthPixels - dp(40), dp(440))
            holder.addView(card, LinearLayout.LayoutParams(cardW, wrap))
            d.setContentView(root)

            // Etapa 10: robo jogando (robo_jogando.png em drawable-nodpi) no topo do quadro; sem a imagem, usa o emoji de antes
            val bigId = resources.getIdentifier("robo_jogando", "drawable", packageName)
            if (bigId != 0) {
                val big = ImageView(this)
                big.setImageResource(bigId)
                big.scaleType = ImageView.ScaleType.FIT_CENTER
                val bgp = LinearLayout.LayoutParams(match, dp(150))
                bgp.topMargin = dp(20)
                card.addView(big, bgp)
            }

            // cabecalho: resultado, motivo e X
            val head = FrameLayout(this)
            val titleBox = LinearLayout(this)
            titleBox.orientation = LinearLayout.VERTICAL
            titleBox.gravity = Gravity.CENTER_HORIZONTAL
            titleBox.setPadding(dp(44), if (bigId != 0) dp(8) else dp(26), dp(44), dp(18))
            val title = txt(
                if (resultKind > 0) "Você venceu!" else if (resultKind < 0) "Você perdeu" else "Empate",
                30f, cream, false
            )
            Gold.serif(title, 30f, cream, false)
            title.gravity = Gravity.CENTER
            titleBox.addView(title)
            if (resultReason.isNotEmpty()) {
                val sub = txt(resultReason, 17f, gray, false)
                Gold.serif(sub, 17f, gray, false)
                sub.gravity = Gravity.CENTER
                titleBox.addView(sub)
            }
            head.addView(titleBox, FrameLayout.LayoutParams(match, wrap))
            val x = txt("\u2715", 18f, Gold.gold, false)
            x.setPadding(dp(14), dp(14), dp(16), dp(14))
            x.setOnClickListener { d.cancel() }
            head.addView(x, FrameLayout.LayoutParams(wrap, wrap, Gravity.END or Gravity.TOP))
            card.addView(head, LinearLayout.LayoutParams(match, wrap))

            val line1 = View(this)
            line1.setBackgroundColor(Color.parseColor("#55B8923A"))
            val l1p = LinearLayout.LayoutParams(match, dp(1))
            l1p.leftMargin = dp(20)
            l1p.rightMargin = dp(20)
            card.addView(line1, l1p)

            val body = LinearLayout(this)
            body.orientation = LinearLayout.VERTICAL
            body.setPadding(dp(20), dp(18), dp(20), dp(20))
            card.addView(body, LinearLayout.LayoutParams(match, wrap))

            // bot com a mensagem
            val botRow = LinearLayout(this)
            botRow.orientation = LinearLayout.HORIZONTAL
            botRow.gravity = Gravity.CENTER_VERTICAL
            if (bigId == 0) {
                val av = txt("\uD83E\uDD16", 28f, Color.WHITE, false)
                av.gravity = Gravity.CENTER
                val ab = GradientDrawable()
                ab.shape = GradientDrawable.OVAL
                ab.setColor(Color.parseColor("#1E88E5"))
                av.background = ab
                botRow.addView(av, LinearLayout.LayoutParams(dp(64), dp(64)))
            }
            val fala = FalasRobo.fim(resultKind, resultReason)
            falar(fala) // o balao de cima do tabuleiro fica com a mesma frase
            val bubble = txt(fala, 15f, Color.parseColor("#EDEDED"), false)
            bubble.gravity = Gravity.CENTER
            bubble.setPadding(dp(16), dp(12), dp(16), dp(12))
            val bb = pill(Color.parseColor("#1C1C1C"), 18)
            bb.setStroke(dp(1), Color.parseColor("#3C3C3C"))
            bubble.background = bb
            val bl = LinearLayout.LayoutParams(0, wrap, 1f)
            bl.leftMargin = if (bigId != 0) 0 else dp(12)
            botRow.addView(bubble, bl)
            body.addView(botRow, LinearLayout.LayoutParams(match, wrap))

            val line2 = View(this)
            line2.setBackgroundColor(Color.parseColor("#33B8923A"))
            val l2p = LinearLayout.LayoutParams(match, dp(1))
            l2p.topMargin = dp(16)
            body.addView(line2, l2p)

            // resumo dos seus lances (ou os selos oscilando enquanto analisa), no mesmo lugar
            val statsBox = LinearLayout(this)
            statsBox.orientation = LinearLayout.VERTICAL
            statsBox.gravity = Gravity.CENTER_VERTICAL
            statsBox.minimumHeight = dp(100)
            statsBox.clipChildren = false
            body.clipChildren = false
            statsBox.setPadding(0, dp(12), 0, dp(12))
            body.addView(statsBox, LinearLayout.LayoutParams(match, wrap))

            // Revisao da Partida (estrela dourada + texto serifado)
            val review = LinearLayout(this)
            review.orientation = LinearLayout.HORIZONTAL
            review.gravity = Gravity.CENTER
            review.isClickable = true
            review.background = Gold.outlineBg(this, 20f)
            val rvIc = ImageView(this)
            rvIc.setImageResource(R.drawable.ic_g_star)
            review.addView(rvIc, LinearLayout.LayoutParams(dp(26), dp(26)))
            val rvTx = txt("Revisão da Partida", 21f, Gold.gold, false)
            Gold.serif(rvTx, 21f, Gold.gold, false)
            rvTx.setPadding(dp(12), 0, 0, 0)
            review.addView(rvTx)
            // abre a Revisao mesmo com a analise em andamento: la aparece a barra de porcentagem
            review.setOnClickListener {
                startActivity(android.content.Intent(this, ReviewActivity::class.java).putExtra("id", gameId))
            }
            if (moves.isNotEmpty()) body.addView(review, LinearLayout.LayoutParams(match, dp(60)))

            // Novo Bot e Revanche (icone de recarregar + texto serifado)
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            fun smallBtn(label: String): LinearLayout {
                val b = LinearLayout(this)
                b.orientation = LinearLayout.HORIZONTAL
                b.gravity = Gravity.CENTER
                b.isClickable = true
                b.background = Gold.outlineBg(this, 18f)
                val ic = ImageView(this)
                ic.setImageResource(R.drawable.ic_g_reload)
                b.addView(ic, LinearLayout.LayoutParams(dp(22), dp(22)))
                val tx = txt(label, 19f, Gold.gold, false)
                Gold.serif(tx, 19f, Gold.gold, false)
                tx.setPadding(dp(10), 0, 0, 0)
                b.addView(tx)
                return b
            }
            val newBot = smallBtn("Novo Bot")
            newBot.setOnClickListener {
                d.dismiss()
                showSetup(false)
            }
            val rematch = smallBtn("Revanche")
            rematch.setOnClickListener {
                d.dismiss()
                // mesmo bot e mesma escolha de cor da folha (se for Aleatória, sorteia de novo)
                humanWhite = when (prefs.getInt("cor", 0).coerceIn(0, 2)) {
                    0 -> true
                    1 -> kotlin.random.Random.nextBoolean()
                    else -> false
                }
                prefs.edit().putBoolean("brancas", humanWhite).apply()
                newGame()
            }
            val r1 = LinearLayout.LayoutParams(0, dp(52), 1f)
            r1.rightMargin = dp(5)
            val r2 = LinearLayout.LayoutParams(0, dp(52), 1f)
            r2.leftMargin = dp(5)
            row.addView(newBot, r1)
            row.addView(rematch, r2)
            val rl = LinearLayout.LayoutParams(match, wrap)
            rl.topMargin = dp(10)
            body.addView(row, rl)

            var shownState = -1
            fun refresh() {
                // so remonta quando o estado muda, para a animacao nao recomecar
                if (shownState != endState) {
                    shownState = endState
                    statsBox.removeAllViews()
                    if (endState == 1) {
                        statsBox.addView(waitingRow(), LinearLayout.LayoutParams(match, wrap))
                    } else if (endState == 2 && endDestaques.isNotEmpty()) {
                        val r = LinearLayout(this)
                        r.orientation = LinearLayout.HORIZONTAL
                        for (item in endDestaques) r.addView(statCol(item.first, item.second), LinearLayout.LayoutParams(0, wrap, 1f))
                        statsBox.addView(r, LinearLayout.LayoutParams(match, wrap))
                    } else {
                        val msg = if (endState == 2) "Sem lances seus para avaliar." else endProgress
                        if (msg.isNotEmpty()) {
                            val t = txt(msg, 14f, gray, false)
                            t.gravity = Gravity.CENTER
                            statsBox.addView(t, LinearLayout.LayoutParams(match, wrap))
                        }
                    }
                }
                review.isEnabled = true
                review.alpha = 1f
            }
            endRefresh = { refresh() }
            // Etapa 4: fechar o cartao (X ou botao voltar) abre a revisao da partida no tabuleiro
            d.setOnCancelListener { enterReview() }
            d.setOnDismissListener {
                if (endDlg === d) {
                    endDlg = null
                    endRefresh = null
                }
            }
            val w = d.window
            w?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND) // o escurecido e o fundo do root
            w?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            w?.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            val barShade = Color.parseColor("#060606") // a cor do jogo ja escurecida
            w?.statusBarColor = barShade
            w?.navigationBarColor = barShade
            d.setCanceledOnTouchOutside(false)
            endDlg = d
            refresh()
            d.show()
        }

    // ---------------- Etapa 4: revisao da partida no proprio tabuleiro ----------------

    // Letra da peca em portugues: Rei, Dama, Torre, Bispo, Cavalo (peao nao tem letra)
    private fun pieceLetterPt(t: Int): String = when (t) {
        Chess.K -> "R"
        Chess.Q -> "D"
        Chess.R -> "T"
        Chess.B -> "B"
        Chess.N -> "C"
        else -> ""
    }

    // Lance m na notacao de xadrez (ex.: Cf3, exd5, O-O, e8=D+), jogado na posicao before
    private fun sanOf(before: ChessPos, m: Int): String {
        val from = Chess.mFrom(m)
        val to = Chess.mTo(m)
        val flag = Chess.mFlag(m)
        val after = Chess.make(before, m)
        var s: String
        if (flag == Chess.F_CASTLE) {
            s = if (to > from) "O-O" else "O-O-O"
        } else {
            val t = abs(before.b[from])
            val cap = before.b[to] != 0 || flag == Chess.F_EP
            val sq = BoardStyle.squareName(to)
            if (t == Chess.P) {
                s = (if (cap) ('a' + (from % 8)).toString() + "x" else "") + sq
                val pr = Chess.mPromo(m)
                if (pr != 0) s += "=" + pieceLetterPt(pr)
            } else {
                s = pieceLetterPt(t)
                // se outra peca igual tambem pode ir para a mesma casa, diz de onde saiu
                val tmp = IntArray(256)
                val n = Chess.legal(before, tmp)
                var other = false
                var sameFile = false
                var sameRank = false
                for (k in 0 until n) {
                    val o = tmp[k]
                    if (o == m || Chess.mTo(o) != to) continue
                    val of = Chess.mFrom(o)
                    if (abs(before.b[of]) != t) continue
                    other = true
                    if (of % 8 == from % 8) sameFile = true
                    if (of / 8 == from / 8) sameRank = true
                }
                if (other) {
                    if (!sameFile) {
                        s += ('a' + (from % 8)).toString()
                    } else if (!sameRank) {
                        s += ((from / 8) + 1).toString()
                    } else {
                        s += ('a' + (from % 8)).toString() + ((from / 8) + 1).toString()
                    }
                }
                if (cap) s += "x"
                s += sq
            }
        }
        if (Chess.inCheck(after)) {
            val t2 = IntArray(256)
            s += if (Chess.legal(after, t2) == 0) "#" else "+"
        }
        return s
    }

    // ---------------- Etapa 9: faixa de lances durante a partida ----------------

    // Refaz a faixa a partir da lista de lances (chamada depois de cada lance, desfazer e nova partida)
    private fun stripSync() {
        if (!::stripRow.isInitialized) return
        while (stripSan.size > moves.size) stripSan.removeAt(stripSan.size - 1)
        while (stripSan.size < moves.size && positions.size > stripSan.size) {
            stripSan.add(sanOf(positions[stripSan.size], moves[stripSan.size]))
        }
        if (peekIdx > moves.size) peekIdx = -1
        stripRow.removeAllViews()
        stripViews.clear()
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        for (i in stripSan.indices) {
            if (i % 2 == 0) {
                val num = txt("" + (i / 2 + 1) + ".", 14f, Color.parseColor("#8A8A8A"), false)
                num.setPadding(dp(8), 0, dp(4), 0)
                stripRow.addView(num, LinearLayout.LayoutParams(wrap, wrap))
            }
            val tv = txt(stripSan[i], 15f, Color.parseColor("#BDBDBD"), true)
            tv.setPadding(dp(8), dp(4), dp(8), dp(4))
            val target = i + 1
            tv.setOnClickListener { peekTo(target, false) }
            stripRow.addView(tv, LinearLayout.LayoutParams(wrap, wrap))
            stripViews.add(tv)
        }
        stripBox.visibility = if (over || !started) View.INVISIBLE else View.VISIBLE
        stripPaint()
    }

    // Destaque do lance mostrado, setas ligadas/desligadas e rolagem da faixa
    private fun stripPaint() {
        if (!::stripRow.isInitialized) return
        val k = if (peekIdx < 0) moves.size else peekIdx
        for (i in stripViews.indices) {
            val sel = (i + 1 == k)
            stripViews[i].background = if (sel) pill(Color.parseColor("#5A5A5A"), 6) else null
            stripViews[i].setTextColor(if (sel) Color.WHITE else Color.parseColor("#BDBDBD"))
        }
        val canPrev = started && !over && k > 0
        val canNext = started && !over && peekIdx >= 0
        stripPrev.alpha = if (canPrev) 1f else 0.3f
        stripNext.alpha = if (canNext) 1f else 0.3f
        if (k >= 1 && k <= stripViews.size) {
            val v = stripViews[k - 1]
            stripScroll.post { stripScroll.smoothScrollTo(maxOf(0, v.left - stripScroll.width / 2 + v.width / 2), 0) }
        } else {
            stripScroll.post { stripScroll.scrollTo(0, 0) }
        }
    }

    private fun peekStep(d: Int) {
        val cur = if (peekIdx < 0) moves.size else peekIdx
        peekTo(cur + d, d == 1)
    }

    // Mostra a posicao depois de k lances. Chegando no ultimo lance, volta para a posicao atual da partida.
    private fun peekTo(k0: Int, animate: Boolean) {
        if (over || !started || reviewing || board.animating) return
        if (positions.size != moves.size + 1) return
        val k = k0.coerceIn(0, moves.size)
        val prev = if (peekIdx < 0) moves.size else peekIdx
        if (k == prev) return
        peekIdx = if (k >= moves.size) -1 else k
        if (animate && k == prev + 1 && k >= 1) {
            board.stepForward(positions[k], moves[k - 1])
        } else {
            var lf = -1
            var lt = -1
            if (k > 0) {
                lf = Chess.mFrom(moves[k - 1])
                lt = Chess.mTo(moves[k - 1])
            }
            board.restore(positions[k], lf, lt)
        }
        board.locked = peekIdx >= 0 || board.pos.side != humanSide()
        refreshStatus()
        stripPaint()
    }

    // Sai do "vendo lance antigo" sem som: volta o tabuleiro para a posicao atual da partida
    private fun exitPeek() {
        if (peekIdx < 0) return
        peekIdx = -1
        val k = moves.size
        if (positions.size == k + 1) {
            var lf = -1
            var lt = -1
            if (k > 0) {
                lf = Chess.mFrom(moves[k - 1])
                lt = Chess.mTo(moves[k - 1])
            }
            board.restore(positions[k], lf, lt)
            board.locked = over || board.pos.side != humanSide()
        }
        stripPaint()
    }

    // Entra na revisao: lista de lances no topo, barra com Voltar/Avancar, tabuleiro na posicao final
    private fun enterReview() {
        if (reviewing || destroyed || isFinishing || !over || moves.isEmpty()) return
        if (positions.size != moves.size + 1) return
        reviewing = true
        sanList.clear()
        for (i in moves.indices) sanList.add(sanOf(positions[i], moves[i]))
        moveRow.removeAllViews()
        plyViews.clear()
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        for (i in moves.indices) {
            if (i % 2 == 0) {
                val num = txt("" + (i / 2 + 1) + ".", 14f, Color.parseColor("#8A8A8A"), false)
                num.setPadding(dp(8), 0, dp(4), 0)
                moveRow.addView(num, LinearLayout.LayoutParams(wrap, wrap))
            }
            val tv = txt(sanList[i], 15f, Color.parseColor("#BDBDBD"), true)
            tv.setPadding(dp(8), dp(4), dp(8), dp(4))
            val target = i + 1
            tv.setOnClickListener { goPly(target, false) }
            moveRow.addView(tv, LinearLayout.LayoutParams(wrap, wrap))
            plyViews.add(tv)
        }
        normalBar.visibility = View.GONE
        reviewBar.visibility = View.VISIBLE
        moveScroll.visibility = View.VISIBLE
        board.locked = true
        reviewIdx = moves.size
        goPly(moves.size, false)
    }

    private fun exitReview() {
        if (!reviewing) return
        reviewing = false
        reviewIdx = 0
        moveRow.removeAllViews()
        plyViews.clear()
        sanList.clear()
        moveScroll.visibility = View.GONE
        reviewBar.visibility = View.GONE
        normalBar.visibility = View.VISIBLE
    }

    // Mostra a posicao depois de k lances (0 = inicial). animate: desliza a peca quando e o proximo lance.
    private fun goPly(k0: Int, animate: Boolean) {
        if (!reviewing) return
        val k = k0.coerceIn(0, moves.size)
        val prev = reviewIdx
        reviewIdx = k
        if (animate && k == prev + 1 && k >= 1) {
            board.stepForward(positions[k], moves[k - 1])
        } else {
            var lf = -1
            var lt = -1
            if (k > 0) {
                lf = Chess.mFrom(moves[k - 1])
                lt = Chess.mTo(moves[k - 1])
            }
            board.restore(positions[k], lf, lt)
        }
        board.locked = true
        refreshReviewView()
    }

    // Atualiza tudo que depende do lance mostrado: selo, texto, destaque na lista e botoes
    private fun refreshReviewView() {
        if (!reviewing) return
        val k = reviewIdx
        val a = endAnalysis
        val mine = k >= 1 && ((k - 1) % 2 == 0) == humanWhite
        var verdict = ""
        if (a != null && k >= 1 && k - 1 < endCats.size && k - 1 < a.loss.size) {
            val cat = endCats[k - 1]
            board.setSeal(Chess.mTo(moves[k - 1]), cat)
            verdict = (if (mine) "Seu lance: " else "Lance do bot: ") + cat.nome
            val b = a.best[k - 1]
            if (mine && cat.ruim && b.length >= 4) verdict += " — melhor era " + b.substring(0, 2) + "-" + b.substring(2, 4)
        }
        lastText = if (k == 0) "Posição inicial" else "Lance " + k + " de " + moves.size + ": " + sanList[k - 1]
        verdictText = verdict
        refreshStatus()
        for (i in plyViews.indices) {
            val sel = (i + 1 == k)
            plyViews[i].background = if (sel) pill(Color.parseColor("#5A5A5A"), 6) else null
            plyViews[i].setTextColor(if (sel) Color.WHITE else Color.parseColor("#BDBDBD"))
        }
        if (k >= 1 && k <= plyViews.size) {
            val v = plyViews[k - 1]
            moveScroll.post { moveScroll.smoothScrollTo(maxOf(0, v.left - moveScroll.width / 2 + v.width / 2), 0) }
        }
        setOn(bRvBack, k > 0)
        setOn(bRvFwd, k < moves.size)
        bRvOpen.alpha = 1f // nao escurece mais enquanto analisa
    }

    // A analise andou ou terminou: atualiza o cartao (se aberto) e a revisao (se aberta)
    private fun onAnalysisChanged() {
        endRefresh?.invoke()
        if (reviewing) refreshReviewView()
    }

    private fun resign() {
        exitPeek()
        gen++
        over = true
        stripSync()
        board.locked = true
        board.marcarAbandono(humanSide())
        Sounds.play(Sounds.END)
        resultText = "Você desistiu. Vitória das " + (if (humanWhite) "pretas" else "brancas") + "."
        resultKind = -1
        resultReason = "por Abandono"
        saveGame()
        beginEndAnalysis()
        refreshStatus()
        showEnd()
    }

    private fun refreshButtons() {
        botName.text = botLabel(level)
        userName.text = prefs.getString("nome", "Você") ?: "Você"
    }

    private fun newGame() {
        gen++
        endToken++
        exitReview()
        peekIdx = -1
        stripSan.clear()
        endAnalysis = null
        try {
            endDlg?.dismiss()
        } catch (e: Exception) {
        }
        endDlg = null
        endState = 0
        endRefresh = null
        resultKind = 0
        resultReason = ""
        started = true
        hinting = false
        verdictText = ""
        lastText = ""
        over = false
        resultText = ""
        gameId = System.currentTimeMillis()
        moves.clear()
        keys.clear()
        half = 0
        board.whiteAtBottom = humanWhite
        board.reset()
        prevPos = board.pos
        positions.clear()
        halfHist.clear()
        positions.add(prevPos)
        halfHist.add(0)
        keys.add(posKey(prevPos))
        stripSync()
        board.locked = board.pos.side != humanSide()
        refreshButtons()
        refreshStatus()
        falar(FalasRobo.inicio(humanWhite))
        maybeEngineMove()
    }

    // Se for a vez do computador, pensa em outra linha de execucao e joga na tela
    private fun maybeEngineMove() {
        val p = board.pos
        if (p.side == humanSide()) return
        val tmp = IntArray(256)
        if (Chess.legal(p, tmp) == 0) return
        board.locked = true
        val myGen = gen
        val fen = Chess.toFen(p)
        val lvl = level
        val cancel: () -> Boolean = { destroyed || myGen != gen }
        // o bot nao joga na hora: espera entre botWaitMin e botWaitMax, contados desde agora (o tempo da avaliacao do seu lance conta)
        val t0 = System.currentTimeMillis()
        val wantMs = botWaitMin + kotlin.random.Random.nextLong(botWaitMax - botWaitMin + 1L)
        exec.execute {
            var mv = 0
            try {
                mv = computeMove(p, fen, lvl, cancel)
            } catch (e: Exception) {
            }
            if (!cancel()) {
                runOnUiThread {
                    // Etapa 3: se a peca do usuario ainda esta deslizando, o bot espera ela chegar
                    fun go() {
                        if (!destroyed && myGen == gen) {
                            if (board.animating) {
                                board.postDelayed({ go() }, 40L)
                                return
                            }
                            exitPeek() // se voce estava vendo um lance antigo, volta ao atual antes de o bot jogar
                            if (mv == 0) {
                                val t = IntArray(256)
                                val n = Chess.legal(board.pos, t)
                                if (n > 0) mv = t[0]
                            }
                            if (mv != 0) board.play(mv)
                        }
                    }
                    val wait = wantMs - (System.currentTimeMillis() - t0)
                    if (wait > 0L) board.postDelayed({ go() }, wait) else go()
                }
            }
        }
    }

    // Roda na linha do motor (a mesma do start e do analyze do Stockfish).
    // Bot humano: o Stockfish lista os melhores lances com nota; o app escolhe (pickHuman) pelo nivel. O nivel 8 joga sempre o melhor.
    private fun computeMove(p: ChessPos, fen: String, lvl: Int, cancel: () -> Boolean): Int {
        // niveis mais baixos: as vezes joga um lance legal qualquer
        if (levelRandom[lvl] > 0.0 && kotlin.random.Random.nextDouble() < levelRandom[lvl]) {
            val t = IntArray(256)
            val n = Chess.legal(p, t)
            if (n > 0) return t[kotlin.random.Random.nextInt(n)]
        }
        if (!useSimple) {
            val e = engine ?: StockfishEngine(applicationContext).also {
                engine = it
                if (!it.start()) {
                    simpleWhy = it.error
                    useSimple = true
                }
            }
            if (!useSimple) {
                e.setGameSkill(20) // forca maxima (deixa 1 linha); o erro humano vem do pickHuman, nao do Skill Level
                appliedSkill = 20
                if (levelCands[lvl] > 1) {
                    val cands = e.candidatesScored(fen, levelCands[lvl], levelMs[lvl], cancel)
                    if (cancel()) return 0
                    if (cands.isNotEmpty()) {
                        val m = findMove(p, pickHuman(cands, lvl))
                        if (m != 0) return m
                    }
                }
                val r = e.analyze(fen, levelMs[lvl], cancel)
                if (r != null) {
                    val m = findMove(p, r.best)
                    if (m != 0) return m
                }
                if (cancel()) return 0
                if (!e.alive()) {
                    simpleWhy = e.error
                    useSimple = true
                }
            }
        }
        if (cancel()) return 0
        // Reserva: motor simples do app (mais fraco), se o Stockfish nao funcionar
        return Chess.search(p, 2 + lvl / 2, levelMs[lvl].toLong(), cancel).move
    }

    // Escolhe entre os candidatos (do melhor para o pior): cada um pesa exp(-perda / temperatura) e candidatos
    // com perda acima do limite do nivel ficam de fora. Perda = nota do melhor - nota do candidato (centipeoes).
    private fun pickHuman(c: List<SfCand>, lvl: Int): String {
        val best = c[0].cp
        val w = DoubleArray(c.size)
        var total = 0.0
        for (i in c.indices) {
            val loss = maxOf(0, best - c[i].cp)
            if (i > 0 && loss > levelMaxLoss[lvl]) continue
            w[i] = Math.exp(-loss.toDouble() / levelTemp[lvl].toDouble())
            total += w[i]
        }
        var r = kotlin.random.Random.nextDouble() * total
        for (i in c.indices) {
            r -= w[i]
            if (w[i] > 0.0 && r <= 0.0) return c[i].uci
        }
        return c[0].uci
    }

    private fun uciOf(m: Int): String {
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

    private fun findMove(p: ChessPos, s: String): Int {
        val t = IntArray(256)
        val n = Chess.legal(p, t)
        for (k in 0 until n) {
            if (uciOf(t[k]) == s) return t[k]
        }
        return 0
    }

    override fun onDestroy() {
        destroyed = true
        try {
            setupDlg?.dismiss()
        } catch (e: Exception) {
        }
        try {
            endDlg?.dismiss()
        } catch (e: Exception) {
        }
        gen++
        exec.execute {
            try {
                engine?.close()
            } catch (e: Exception) {
            }
        }
        exec.shutdown()
        super.onDestroy()
    }

    private fun promoName(t: Int): String = when (t) {
        Chess.Q -> "Dama"
        Chess.R -> "Torre"
        Chess.B -> "Bispo"
        else -> "Cavalo"
    }

    private fun refreshStatus() {
        val p = board.pos
        val check = Chess.inCheck(p)
        val line1 = if (!started) {
            "Escolha o adversário e toque em Jogar"
        } else if (over) {
            resultText
        } else if (peekIdx >= 0) {
            "Revendo a partida: lance " + peekIdx + " de " + moves.size + " (toque em › para voltar)"
        } else if (p.side != humanSide()) {
            "Stockfish está pensando…" + (if (check) " (xeque!)" else "")
        } else {
            "Sua vez" + (if (check) " — xeque!" else "")
        }
        var t = if (lastText.isEmpty()) line1 else line1 + "\n" + lastText
        if (verdictText.isNotEmpty()) t += "\n" + verdictText
        if (useSimple) t += "\nStockfish indisponível (" + simpleWhy + "), usando motor simples."
        status.text = t
        refreshBar()
    }
}
