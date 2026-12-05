package com.setazumbi.app

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class SenderService : Service() {

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_RELEARN = "com.setazumbi.app.RELEARN"
        const val ACTION_SIDE = "com.setazumbi.app.SIDE"
        const val ACTION_ARROWS = "com.setazumbi.app.ARROWS"
        const val ACTION_BOOK = "com.setazumbi.app.BOOK"
        const val ACTION_LIMIT = "com.setazumbi.app.LIMIT"
        // Etapa 7b: mudanca de cor media (soma R+G+B) que conta como "o tabuleiro mexeu"; e quanto as setas esperam o tabuleiro ficar quieto
        const val SIG_LIMIT = 30
        const val HOLD_MS = 1000L
        // Etapa 2 (pos-8c): espera menor quando o lance foi confirmado pelas casas amarelas
        const val HOLD_FAST_MS = 300L
        // Etapa 8b: tempo total que o Stockfish pensa em cada posicao (ms) e quando sai a primeira seta (ms). Mude aqui para ajustar.
        const val THINK_MS = 15000L
        const val FIRST_MS = 500L
        // Etapa 9a: na vez do ADVERSARIO o motor pensa so PRED_MS (so para adivinhar a jogada dele) e depois gasta THINK_MS
        // calculando a SUA resposta a essa jogada. Se ele jogar o previsto, a seta sai na hora. Mude aqui para ajustar.
        const val PRED_MS = 2000L
        // Etapa 3 (pos-8c): na vez do adversario, pre-calcula a sua resposta para os PONDER_N lances mais provaveis dele.
        // PONDER_FIND_MS = tempo para achar esses lances; PONDER_FIRST_MS = tempo de cada resposta na 1a rodada (dobra a cada rodada, ate PONDER_ROUNDS).
        const val PONDER_N = 5
        const val PONDER_FIND_MS = 1500L
        const val PONDER_FIRST_MS = 1000L
        const val PONDER_ROUNDS = 4
    }

    private var projection: MediaProjection? = null
    private var projectionCb: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null

    private var started = false
    private var capW = 0
    private var capH = 0
    private var lastProcess = 0L

    // Lances
    private var tracker = MoveTracker()
    @Volatile private var recognizer: PieceRecognizer? = null
    // sideOverride: 0 = adivinhar, 1 = brancas, 2 = pretas
    @Volatile private var sideOverride = 0
    // Painel flutuante e livro de aberturas (0 = automatica, 1 = Francesa, 2 = Italiana, 3 = nenhuma; limite 0 = ate o fim da linha)
    @Volatile private var bookMode = 0
    @Volatile private var bookLimit = 5
    private var movesSeen = 0
    @Volatile private var panel: PanelOverlay? = null
    private var lastPanelKey = ""

    // Etapa 7: setas das dicas por cima do jogo. Tudo isto e mexido so na linha da captura (handler);
    // a camada em si (overlay) so na linha principal (mainHandler).
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlay: ArrowOverlay? = null
    @Volatile private var arrowsOn = true
    private var hintSide = 0                                  // de quem e a vez na analise (1 brancas, -1 pretas, 0 = sem dicas)
    private var hintArrows: List<IntArray> = emptyList()      // [casa origem, casa destino] NA TELA: melhor e 2o melhor
    private var shownArrows: List<FloatArray> = emptyList()   // setas que estao na tela agora (pixels da captura)
    private var shownKey = ""
    private var arrowInfo = ""
    private var lostFrames = 0                               // quadros seguidos sem achar o tabuleiro
    private var maskSrc: List<FloatArray> = emptyList()       // setas que o leitor do tabuleiro deve ignorar
    private var maskVer = 0
    private var maskUntil = 0L
    private var maskKey = ""
    private var maskCache: BooleanArray? = null
    // Etapa 7b: com as setas na tela a leitura das pecas fica parada; so se confere se o tabuleiro mexeu
    private var refSig: IntArray? = null
    private var lastSig: IntArray? = null
    private var sigHits = 0
    private var holdUntil = 0L
    private var arrowsSince = 0L

    // Motor (Etapa 5): roda numa linha de execucao propria para nao travar a captura
    private val engineExec = Executors.newSingleThreadExecutor()
    @Volatile private var engineVer = 0
    private var engineKey = ""
    private var engineText = ""
    // Etapa 3 (pos-8c): respostas pre-calculadas, uma por lance provavel do adversario (chave = Analyzer.keyOf da posicao depois do lance)
    private val ponderMap = java.util.concurrent.ConcurrentHashMap<String, HintPart>()
    // Etapa 5b: Stockfish (mexer so na linha do motor, engineExec)
    @Volatile private var sf: StockfishEngine? = null
    @Volatile private var sfWhy = ""
    private var sfFails = 0
    private var lastBoard: FloatArray? = null
    private var lastFrameW = 0
    private var lastFrameH = 0

    private var themeInfo = ""
    private var pieceInfo = ""
    private var fixedTotal = 0
    private var checkOk = 0
    private var checkUnk = 0
    private var checkBad = 0

    // Notificacao
    private val history = ArrayList<String>()
    private var lastEvent = ""
    private var lastEventTime = 0L
    private var lastStatus = "Procurando o tabuleiro..."
    private var lastText = ""
    private var lastNotif = 0L

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                try {
                    setupCapture()
                } catch (e: Exception) {
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun relearnAction(): Notification.Action {
        val i = Intent(this, SenderService::class.java)
        i.action = ACTION_RELEARN
        val pi = PendingIntent.getService(
            this, 3, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Action.Builder(0, "REAPRENDER", pi).build()
    }

    private fun arrowsAction(): Notification.Action {
        val i = Intent(this, SenderService::class.java)
        i.action = ACTION_ARROWS
        val pi = PendingIntent.getService(
            this, 5, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val label = if (arrowsOn) "SETAS: desligar" else "SETAS: ligar"
        return Notification.Action.Builder(0, label, pi).build()
    }

    // Lado do usuario: o escolhido no botao, ou a cor que esta embaixo na tela (1 = brancas, 2 = pretas)
    private fun userSide(): Int {
        if (sideOverride != 0) return sideOverride
        return if (MoveTracker.inverted) 2 else 1
    }

    private fun sideAction(): Notification.Action {
        val i = Intent(this, SenderService::class.java)
        i.action = ACTION_SIDE
        val pi = PendingIntent.getService(
            this, 4, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val label = if (userSide() == 1) "Voce: BRANCAS (trocar)" else "Voce: PRETAS (trocar)"
        return Notification.Action.Builder(0, label, pi).build()
    }

    // Botoes da notificacao: lado, reaprender e setas
    private fun actionList(): Array<Notification.Action> {
        return arrayOf(sideAction(), relearnAction(), arrowsAction())
    }

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_RELEARN) {
            handler?.post {
                recognizer?.clear()
                movesSeen = 0
                tracker = MoveTracker()
                fixedTotal = 0
                checkOk = 0
                checkUnk = 0
                checkBad = 0
                pieceInfo = "Pecas: sem modelos (aprendo na posicao inicial)"
                sideOverride = 0
                engineKey = ""
                engineText = ""
                engineVer++
                clearHints()
                noteTap("Modelos apagados. Memorizo o tabuleiro de novo e reaprendo se for a posicao inicial")
            }
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_SIDE) {
            handler?.post {
                sideOverride = if (userSide() == 1) 2 else 1
                updateArrows(SystemClock.elapsedRealtime())
                noteTap("Agora voce joga de " + (if (sideOverride == 1) "BRANCAS" else "PRETAS"))
            }
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_ARROWS) {
            handler?.post {
                arrowsOn = !arrowsOn
                updateArrows(SystemClock.elapsedRealtime())
                noteTap(if (arrowsOn) "Setas LIGADAS" else "Setas DESLIGADAS")
            }
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_BOOK) {
            handler?.post {
                bookMode = (bookMode + 1) % 4
                saveBook()
                engineKey = ""
                maybeAnalyze()
                noteTap("Abertura: " + bookName())
            }
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_LIMIT) {
            handler?.post {
                bookLimit = when (bookLimit) {
                    3 -> 5
                    5 -> 0
                    else -> 3
                }
                saveBook()
                engineKey = ""
                maybeAnalyze()
                noteTap("Livro ate: " + limitName())
            }
            return START_NOT_STICKY
        }

        if (!started) {
            val cfg = getSharedPreferences("cfg", MODE_PRIVATE)
            bookMode = cfg.getInt("book", 0)
            bookLimit = cfg.getInt("booklim", 5)
        }
        Notif.startFg(
            this, "Procurando o tabuleiro...",
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION, *actionList()
        )
        if (started) return START_NOT_STICKY

        val data: Intent? = intent.getParcelableExtra(EXTRA_DATA)
        val code = intent.getIntExtra(EXTRA_CODE, 0)
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        started = true
            mainHandler.post { panelShow() }
        recognizer = PieceRecognizer(applicationContext)

        try {
            val t = HandlerThread("captura")
            t.start()
            thread = t
            val h = Handler(t.looper)
            handler = h

            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val proj = mpm.getMediaProjection(code, data)
            projection = proj
            val cb = object : MediaProjection.Callback() {
                override fun onStop() {
                    this@SenderService.stopSelf()
                }
            }
            projectionCb = cb
            proj.registerCallback(cb, h)

            val dmgr = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dmgr.registerDisplayListener(displayListener, h)
            setupCapture()
        } catch (e: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun realMetrics(): DisplayMetrics {
        val dm = DisplayMetrics()
        val dmgr = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        dmgr.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(dm)
        return dm
    }

    @Synchronized
    private fun setupCapture() {
        val proj = projection ?: return
        val dm = realMetrics()
        val scale = max(1f, max(dm.widthPixels, dm.heightPixels) / 640f)
        val w = max(16, (dm.widthPixels / scale).toInt())
        val h = max(16, (dm.heightPixels / scale).toInt())
        if (w == capW && h == capH && virtualDisplay != null) return
        capW = w
        capH = h

        val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener({ r -> onFrame(r) }, handler)
        val old = imageReader
        imageReader = reader

        val vd = virtualDisplay
        if (vd == null) {
            virtualDisplay = proj.createVirtualDisplay(
                "seta", w, h, dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface, null, handler
            )
        } else {
            vd.resize(w, h, dm.densityDpi)
            vd.surface = reader.surface
        }
        try {
            old?.close()
        } catch (e: Exception) {
        }
    }

    private fun onFrame(reader: ImageReader) {
        val image: Image? = try {
            reader.acquireLatestImage()
        } catch (e: Exception) {
            null
        }
        if (image == null) return
        try {
            val now = SystemClock.elapsedRealtime()
            if (now - lastProcess < 200) return
            lastProcess = now
            lastFrameW = image.width
            lastFrameH = image.height
            val plane = image.planes[0]
            val mask = currentMask(now, image.width, image.height)
            val det = ArrowDetector.detect(
                plane.buffer, image.width, image.height, plane.rowStride, plane.pixelStride, mask
            )
            handleResult(det, now)
        } catch (e: Exception) {
        } finally {
            image.close()
        }
    }

    // ---------------- notificacao ----------------

    private fun addNote(text: String, now: Long) {
        lastEvent = text
        lastEventTime = now
        history.add(text)
        while (history.size > 4) history.removeAt(0)
    }

    // Etapa 8a: so texto. Mostra na PRIMEIRA linha da notificacao a seta atual ou o MOTIVO de nao ter seta.
    private fun bestMoveText(): String {
        for (line in engineText.split("\n")) {
            if (line.startsWith("Melhor (")) {
                val k = line.indexOf("): ")
                if (k < 0) return ""
                var s = line.substring(k + 3)
                val j = s.indexOf(" | ")
                if (j >= 0) s = s.substring(0, j)
                return s
            }
        }
        return ""
    }

    // Etapa 1 (pos-8c): diz na 1a linha quem gerou a seta: motor simples, Stockfish (com a profundidade) ou livro de aberturas
    private fun engineTag(): String {
        if (engineText.contains("Stockfish indisponivel")) return " [motor simples]"
        for (line in engineText.split("\n")) {
            if (line.startsWith("Melhor (")) {
                val k = line.indexOf(" | prof ")
                if (k >= 0) {
                    var s = line.substring(k + 8)
                    val j = s.indexOf(" |")
                    if (j >= 0) s = s.substring(0, j)
                    return " (Stockfish prof " + s.trim() + ")"
                }
                if (line.contains("| livro")) return " (livro)"
            }
        }
        return ""
    }

    private fun arrowHeadline(now: Long): String {
        if (!arrowsOn) return "Setas desligadas (botao SETAS: ligar)"
        if (!Settings.canDrawOverlays(this)) return "Sem seta: falta permissao (Exibir sobre outros apps)"
        if (shownArrows.isNotEmpty()) {
            val m = bestMoveText()
            return (if (m.isNotEmpty()) "Seta: " + m else "Seta na tela") + engineTag()
        }
        if (lostFrames >= 3 || lastBoard == null) return "Sem seta: nao acho o tabuleiro"
        if (tracker.doubtful()) return "Sem seta: leitura duvidosa (mudanca estranha ignorada)"
        val p = tracker.position() ?: return "Sem seta: ainda lendo o tabuleiro"
        val me = if (userSide() == 1) 1 else -1
        var e = engineText
        val nl = e.indexOf('\n')
        if (nl >= 0) e = e.substring(0, nl)
        if (e.startsWith("Motor: ")) e = e.substring(7)
        if (e.startsWith("faltam")) {
            val k = e.indexOf(" (")
            if (k > 0) e = e.substring(0, k)
            return "Sem seta: " + e
        }
        if (e.startsWith("posicao invalida") || e.startsWith("FIM")) return "Sem seta: " + e
        if (e.startsWith("erro")) {
            val k = e.indexOf('(')
            return "Sem seta: motor falhou" + (if (k >= 0) " " + e.substring(k) else "")
        }
        if (hintArrows.isNotEmpty()) {
            if (hintSide != me) return "Sem seta: vez do adversario" + (if (!p.turnKnown) " (vez e chute)" else "")
            if (now < holdUntil) return "Sem seta: tabuleiro mexendo"
            return "Sem seta: aguardando a tela"
        }
        if (e.isEmpty() || e.startsWith("pensando") || e.startsWith("cancelado")) return "Sem seta: pensando..."
        return "Sem seta: " + e
    }

    private fun composeText(now: Long): String {
        val head = if (lastEvent.isNotEmpty() && now - lastEventTime < 15000) lastEvent else lastStatus
        val sb = StringBuilder()
        var eng = engineText
        // Etapa 8a: primeira linha = seta ou motivo. Etapa 6: o aviso de mate vai junto, na mesma primeira linha.
        var first = arrowHeadline(now)
        if (eng.startsWith("MATE") || eng.startsWith("CUIDADO")) {
            val k = eng.indexOf('\n')
            first = (if (k < 0) eng else eng.substring(0, k)) + "  |  " + first
            eng = if (k < 0) "" else eng.substring(k + 1)
        }
        sb.append(first).append("\n")
        sb.append(head)
        if (head != lastStatus) sb.append("  |  ").append(lastStatus)
        val pos = positionText()
        if (pos.isNotEmpty()) sb.append("\n").append(pos)
        if (eng.isNotEmpty()) sb.append("\n").append(eng)
        if (themeInfo.isNotEmpty()) sb.append("\n").append(themeInfo)
        if (pieceInfo.isNotEmpty()) sb.append("\n").append(pieceInfo)
        if (arrowInfo.isNotEmpty()) sb.append("\n").append(arrowInfo)
        if (checkOk + checkUnk + checkBad > 0) {
            sb.append("\nLances conferidos: ").append(checkOk).append(" ok | ")
                .append(checkUnk).append(" sem tipo | ").append(checkBad).append(" recusados")
        }
        if (history.isNotEmpty()) {
            sb.append("\nUltimos: ")
            for (i in history.indices) {
                if (i > 0) sb.append("  ")
                sb.append(history[i])
            }
        }
        return sb.toString()
    }

    // Etapa 5: quando a posicao muda, o motor pensa (ate 1,5 s) e o resultado vai para a notificacao
    private fun maybeAnalyze() {
        val p = tracker.position()
        if (p == null) {
            engineText = ""
            clearHints()
            return
        }
        val sb = StringBuilder()
        for (i in 0 until 64) sb.append((p.colors[i] * 8 + p.types[i]).toChar())
        sb.append(p.turn).append(p.castle).append(p.epText).append(p.inverted)
        val key = sb.toString()
        if (key == engineKey) return
        engineKey = key
        val ver = ++engineVer
        val me = if (userSide() == 1) 1 else -1
        val oppTurn = (if (p.turn == 1) 1 else -1) != me
        // Etapa 9b: livro da Abertura Francesa (so para quem joga de PRETAS): se a posicao esta no livro, a seta sai na hora e o motor nem roda.
        val bk = if (bookMode != 3 && bookWithin(me)) OpeningBook.lookup(p, me, bookMode) else null
        if (bk != null) {
            hintSide = bk.side
            hintArrows = bk.arrows
            engineText = bk.text
            updateArrows(SystemClock.elapsedRealtime())
            return
        }
        // Etapa 9a: se a pre-analise ja calculou ESTA posicao (o adversario jogou o que eu previ), a seta sai na hora.
        // A analise normal continua logo depois e so troca a seta se achar um lance melhor (Etapa 8b).
        val fk = Analyzer.fenKey(p)
        val pc = if (fk.isNotEmpty()) ponderMap[fk] else null
        if (!oppTurn && pc != null && pc.side == me) {
            hintSide = pc.side
            hintArrows = pc.arrows
            engineText = pc.text
            updateArrows(SystemClock.elapsedRealtime())
        } else {
            clearHints()
            engineText = "Motor: pensando..."
        }
        val thinkMs = if (oppTurn) PRED_MS else THINK_MS
        engineExec.execute {
            if (ver == engineVer) {
                val hint = HintOut()
                val t = try {
                    val eng = ensureStockfish()
                    // Etapa 8b: o Stockfish avisa a cada profundidade nova (applyPart) e a resposta final vem no fim do tempo
                    Analyzer.analyze(p, thinkMs, eng, sfWhy, me, hint, { ver != engineVer }, { part ->
                        handler?.post {
                            if (ver == engineVer) applyPart(part)
                        }
                    }, FIRST_MS)
                } catch (e: Exception) {
                    "Motor: erro (" + e.javaClass.simpleName + ")"
                }
                if (ver == engineVer) {
                    handler?.post {
                        if (ver == engineVer) {
                            engineText = t
                            hintSide = hint.side
                            hintArrows = hint.arrows
                            updateArrows(SystemClock.elapsedRealtime())
                            refreshNotif(SystemClock.elapsedRealtime(), true)
                        }
                    }
                }
                // Etapa 3 (pos-8c): na vez do adversario, pre-calcula a SUA resposta para os lances mais provaveis dele (antes era so 1 lance, Etapa 9a)
                val cp0 = hint.chessPos
                if (ver == engineVer && oppTurn && cp0 != null && hint.side != me) {
                    try {
                        ponderMany(ver, cp0, p.inverted, me, t)
                    } catch (e: Exception) {
                    }
                }
            }
        }
    }

    // Etapa 3 (pos-8c): roda na linha do motor (engineExec). Acha os PONDER_N lances mais provaveis do adversario e calcula a sua resposta
    // para cada um. Rodada 1: PONDER_FIRST_MS por lance; as rodadas seguintes dobram o tempo e melhoram as respostas guardadas em ponderMap.
    // Para sozinho quando a posicao real chega (engineVer muda).
    private fun ponderMany(ver: Int, cp: ChessPos, inverted: Boolean, me: Int, base: String) {
        val eng = ensureStockfish() ?: return
        val fen = Chess.toFen(cp)
        if (fen.isEmpty()) return
        val ucis = eng.candidates(fen, PONDER_N, PONDER_FIND_MS.toInt(), { ver != engineVer })
        if (ucis.isEmpty() || ver != engineVer) return
        val reps = Analyzer.replies(cp, ucis)
        if (reps.isEmpty()) return
        ponderMap.clear()
        val names = StringBuilder()
        for (r in reps) {
            if (names.isNotEmpty()) names.append(", ")
            names.append(r.text)
        }
        handler?.post {
            if (ver == engineVer) {
                engineText = base + "\nPre-analise: respostas para " + reps.size + " lances dele (" + names + ")"
                refreshNotif(SystemClock.elapsedRealtime(), true)
            }
        }
        var ms = PONDER_FIRST_MS
        var round = 0
        while (round < PONDER_ROUNDS && ver == engineVer) {
            for (r in reps) {
                if (ver != engineVer) return
                val ph = HintOut()
                val pt = Analyzer.analyzeChess(r.pos, inverted, "", ms, eng, sfWhy, me, ph, { ver != engineVer }, null, FIRST_MS)
                if (ver == engineVer && ph.side == me && ph.arrows.isNotEmpty()) {
                    ponderMap[r.key] = HintPart(pt, ph.arrows, ph.side)
                }
            }
            round++
            ms *= 2
        }
    }

    // Etapa 8b: resposta parcial do motor (roda na linha da captura). Se o MELHOR lance mudou, a seta troca (so redesenha, sem esconder);
    // se e o mesmo lance, so o texto e a nota se atualizam.
    private fun applyPart(part: HintPart) {
        if (part.arrows.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        val cur = hintArrows
        val bestChanged = cur.isEmpty() || !cur[0].contentEquals(part.arrows[0])
        engineText = part.text
        if (bestChanged) {
            hintSide = part.side
            hintArrows = part.arrows
            updateArrows(now)
        }
        refreshNotif(now, bestChanged)
    }

    // Etapa 5b: liga o Stockfish na primeira vez (roda na linha do motor). Se falhar 3 vezes, desiste ate reiniciar o servico.
    private fun ensureStockfish(): StockfishEngine? {
        val cur = sf
        if (cur != null) {
            if (cur.alive()) return cur
            sfWhy = "o Stockfish parou (" + cur.error + ")"
            cur.close()
            sf = null
            sfFails++
        }
        if (sfFails >= 3) return null
        val e = StockfishEngine(this)
        if (e.start()) {
            sf = e
            sfWhy = ""
            return e
        }
        sfWhy = e.error
        e.close()
        sfFails++
        return null
    }

    // ---------------- Etapa 7: setas das dicas ----------------

    private fun clearHints() {
        hintSide = 0
        hintArrows = emptyList()
        updateArrows(SystemClock.elapsedRealtime())
    }

    // Decide quais setas ficam na tela agora e liga/desliga a camada. So na vez do usuario.
    // Chamado sempre na linha da captura.
    private fun updateArrows(now: Long) {
        var want: List<FloatArray> = emptyList()
        var info = ""
        val b = lastBoard
        val me = if (userSide() == 1) 1 else -1
        if (!arrowsOn) {
            info = "Setas: desligadas"
        } else if (b != null && hintArrows.isNotEmpty() && hintSide == me &&
            lostFrames < 3 && now >= holdUntil && !tracker.doubtful() && frameW() > 0 && frameH() > 0
        ) {
            if (Settings.canDrawOverlays(this)) {
                val cell = min(b[2], b[3])
                val list = ArrayList<FloatArray>()
                for (k in hintArrows.indices) {
                    val a = hintArrows[k]
                    list.add(
                        floatArrayOf(
                            b[0] + ((a[0] % 8) + 0.5f) * b[2],
                            b[1] + ((a[0] / 8) + 0.5f) * b[3],
                            b[0] + ((a[1] % 8) + 0.5f) * b[2],
                            b[1] + ((a[1] / 8) + 0.5f) * b[3],
                            cell,
                            k.toFloat()
                        )
                    )
                }
                want = list
            } else {
                info = "Setas: libere 'Exibir sobre outros apps' para este app"
            }
        }
        if (want.isNotEmpty()) {
            info = "Setas: na tela (" + want.size + ") - leitura parada ate voce jogar"
        } else if (info.isEmpty()) {
            info = if (now < holdUntil) "Setas: pausadas, o tabuleiro mexeu" else "Setas: aparecem na sua vez"
        }
        arrowInfo = info
        val fw = frameW()
        val fh = frameH()
        var key = ""
        if (want.isNotEmpty()) {
            val sb = StringBuilder()
            sb.append(fw).append('x').append(fh)
            for (a in want) {
                for (v in a) {
                    sb.append(',').append(v.toInt())
                }
            }
            key = sb.toString()
        }
        if (key == shownKey) return
        shownKey = key
        if (want.isEmpty()) {
            shownArrows = emptyList()
            maskUntil = now + 600L   // o leitor continua ignorando a area por mais um instante (a camada some devagar)
            mainHandler.post { overlayHide() }
        } else {
            // Etapa 8b: tambem quando a seta TROCA (a mascara das setas muda): refaz a foto de referencia do tabuleiro
            arrowsSince = now
            refSig = null
            sigHits = 0
            shownArrows = want
            maskSrc = want
            maskVer++
            maskUntil = Long.MAX_VALUE
            mainHandler.post { overlayShow(want, fw, fh) }
        }
    }

    // Mascara dos pixels das setas (tamanho da captura) para o leitor do tabuleiro ignorar. null = sem setas.
    private fun currentMask(now: Long, w: Int, h: Int): BooleanArray? {
        if (maskSrc.isEmpty() || now > maskUntil) return null
        val key = "" + maskVer + ":" + w + "x" + h
        if (key == maskKey) return maskCache
        maskCache = try {
            ArrowMask.build(maskSrc, w, h)
        } catch (e: Exception) {
            null
        }
        maskKey = key
        return maskCache
    }

    // Estas duas rodam na linha principal
    private fun overlayShow(list: List<FloatArray>, w: Int, h: Int) {
        try {
            var ov = overlay
            if (ov == null) {
                ov = ArrowOverlay(this)
                overlay = ov
            }
            ov.show(list, w, h)
        } catch (e: Exception) {
        }
    }

    private fun overlayHide() {
        try {
            overlay?.hide()
        } catch (e: Exception) {
        }
    }

    // Linhas da posicao (Etapa 4): lado do usuario, de quem e a vez, roque e en passant
    private fun positionText(): String {
        val p = tracker.position() ?: return ""
        val me = userSide()
        val sb = StringBuilder()
        sb.append("Voce: ").append(if (me == 1) "BRANCAS" else "PRETAS")
        sb.append(if (sideOverride != 0) " (escolhido)" else " (adivinhei pela tela)")
        sb.append("\nVez: ").append(if (p.turn == 1) "brancas" else "pretas")
        if (!p.turnKnown) sb.append(" (chute)")
        sb.append(if (p.turn == me) " - SUA VEZ" else " - vez do adversario")
        sb.append("\nRoque: ").append(p.castle).append(" | En passant: ").append(p.epText)
        return sb.toString()
    }

    private fun bookName(): String {
        return when (bookMode) {
            1 -> "Francesa"
            2 -> "Italiana"
            3 -> "Nenhuma"
            else -> "Auto"
        }
    }

    private fun limitName(): String {
        return if (bookLimit == 0) "tudo" else bookLimit.toString()
    }

    private fun saveBook() {
        getSharedPreferences("cfg", MODE_PRIVATE).edit().putInt("book", bookMode).putInt("booklim", bookLimit).apply()
    }

    // Quantos lances MEUS ja foram jogados nesta partida (pelos lances que vi): o livro so vale ate o limite escolhido
    private fun bookWithin(me: Int): Boolean {
        if (bookLimit == 0) return true
        val n = if (me == 1) movesSeen / 2 + 1 else (movesSeen + 1) / 2
        return n <= bookLimit
    }

    private fun panelShow() {
        if (panel != null) return
        if (!Settings.canDrawOverlays(this)) return
        try {
            val pn = PanelOverlay(this) { act -> onPanelAction(act) }
            panel = pn
            pn.show()
        } catch (e: Exception) {
        }
    }

    // Botoes do painel: viram os mesmos comandos dos botoes da notificacao (linha principal)
    private fun onPanelAction(act: String) {
        val a = when (act) {
            PanelOverlay.A_SIDE -> ACTION_SIDE
            PanelOverlay.A_ARROWS -> ACTION_ARROWS
            PanelOverlay.A_RELEARN -> ACTION_RELEARN
            PanelOverlay.A_BOOK -> ACTION_BOOK
            PanelOverlay.A_LIMIT -> ACTION_LIMIT
            else -> return
        }
        val i = Intent(this, SenderService::class.java)
        i.action = a
        onStartCommand(i, 0, 0)
    }

    private fun pushPanel(now: Long) {
        val pn = panel ?: return
        val me = if (userSide() == 1) 1 else -1
        val head = arrowHeadline(now)
        val sb = StringBuilder()
        val p = tracker.position()
        if (p == null) {
            sb.append("Lendo o tabuleiro...")
        } else {
            val mine = (if (p.turn == 1) 1 else -1) == me
            sb.append(if (me == 1) "Voce: BRANCAS" else "Voce: PRETAS")
            sb.append(if (mine) " | SUA VEZ" else " | vez do adversario")
        }
        if (bookMode == 1 && me == 1) sb.append("\nA Francesa e de PRETAS (voce esta de BRANCAS)")
        if (bookMode == 2 && me == -1) sb.append("\nA Italiana e de BRANCAS (voce esta de PRETAS)")
        val line = sb.toString()
        val detail = engineText + "\n" + lastStatus + (if (pieceInfo.isNotEmpty()) "\n" + pieceInfo else "")
        val side = if (me == 1) "Voce: BRANCAS" else "Voce: PRETAS"
        val arrows = if (arrowsOn) "Setas: LIGADAS" else "Setas: OFF"
        val book = "Abert: " + bookName()
        val limit = "Livro: " + limitName()
        val key = head + "|" + line + "|" + detail + "|" + side + "|" + arrows + "|" + book + "|" + limit
        if (key == lastPanelKey) return
        lastPanelKey = key
        mainHandler.post { pn.update(head, line, detail, side, arrows, book, limit) }
    }

    private fun refreshNotif(now: Long, force: Boolean) {
        val text = composeText(now)
        pushPanel(now)
        if (text != lastText && (force || now - lastNotif > 1000)) {
            lastText = text
            lastNotif = now
            Notif.update(this, text, *actionList())
        }
    }

    private fun noteTap(msg: String) {
        val now = SystemClock.elapsedRealtime()
        addNote(msg, now)
        refreshNotif(now, true)
    }

    // ---------------- lances e toques ----------------

    private fun onMoveEvent(ev: MoveEvent, now: Long) {
        if (ev.kind == MoveEvent.MOVE || ev.kind == MoveEvent.MOVE_FLIP) {
            movesSeen += if (ev.text.startsWith("2 lances")) 2 else 1
        } else if (ev.kind == MoveEvent.MEMO) {
            movesSeen = 0
        } else if (ev.kind == MoveEvent.STRANGE && ev.text.startsWith("Reli o tabuleiro do zero")) {
            movesSeen = 0
        }
        if (ev.kind == MoveEvent.MOVE || ev.kind == MoveEvent.MOVE_FLIP) {
            if (ev.verdict == MoveEvent.V_OK) {
                checkOk++
            } else if (ev.verdict == MoveEvent.V_UNKNOWN) {
                checkUnk++
            } else {
                checkBad++
            }
        }
    }

    // ---------------- posicao na tela ----------------

    private fun frameW(): Int = if (lastFrameW > 0) lastFrameW else capW

    private fun frameH(): Int = if (lastFrameH > 0) lastFrameH else capH

    // Aprende os modelos das pecas quando o tabuleiro e memorizado
    private fun learnPieces(det: Detection, grid: ByteArray, now: Long) {
        val rec = recognizer ?: return
        val sil = det.sil ?: return
        addNote(rec.learn(grid, sil, det.theme), now)
    }

    // Linha de diagnostico: quantas pecas o reconhecedor entendeu (nao mexe no acompanhamento do lance)
    private fun updatePieceInfo(det: Detection, grid: ByteArray) {
        val rec = recognizer
        val sil = det.sil
        if (rec == null || sil == null) {
            pieceInfo = ""
            return
        }
        val rd = rec.read(grid, sil, det.theme)
        // (com setas na tela, parte das pecas fica coberta: nao corrige tipos nesse momento)
        if (rd.hasModels && shownArrows.isEmpty()) fixedTotal += tracker.syncTypes(grid, rd.types)
        pieceInfo = if (!rd.hasModels) {
            "Pecas: sem modelos (aprendo na posicao inicial)"
        } else {
            "Reconhecidas: " + rd.ok + "/" + rd.total + " (" + rd.unsure + " ?) | correcoes: " + fixedTotal
        }
    }

    // Etapa 7b: quantas casas mudaram de cor media entre duas fotos (ignora casas sem leitura)
    private fun sigChanged(a: IntArray, b: IntArray): Int {
        var n = 0
        val cells = min(a.size, b.size) / 3
        for (c in 0 until cells) {
            val k = c * 3
            if (a[k] < 0 || b[k] < 0) continue
            val d = abs(a[k] - b[k]) + abs(a[k + 1] - b[k + 1]) + abs(a[k + 2] - b[k + 2])
            if (d > SIG_LIMIT) n++
        }
        return n
    }

    // Etapa 7b: se o tabuleiro mexeu de um quadro pro outro (sem setas na tela), as setas esperam ele ficar quieto por HOLD_MS
    private fun trackSig(sig: IntArray?, now: Long) {
        val prev = lastSig
        lastSig = sig?.copyOf()
        if (sig == null || prev == null) return
        if (shownArrows.isEmpty() && sigChanged(prev, sig) > 0) holdUntil = now + HOLD_MS
    }

    // Etapa 7b: roda so com as setas na tela. true = tabuleiro igual ao de quando a seta apareceu (leitura continua parada);
    // false = o tabuleiro mexeu (provavel lance): esconde as setas e deixa a leitura normal ver o que aconteceu.
    private fun watchBoard(det: Detection, now: Long): Boolean {
        val sig = det.sig ?: return true
        val ref = refSig
        if (ref == null) {
            // espera a camada aparecer de verdade antes de guardar a foto de referencia
            if (now - arrowsSince >= 500L) refSig = sig.copyOf()
            return true
        }
        if (sigChanged(ref, sig) == 0) {
            sigHits = 0
            return true
        }
        sigHits++
        // Etapa 1 (pos-8c): esconde a seta velha ja na 1a mudanca do tabuleiro (antes esperava 2 quadros)
        if (sigHits < 1) return true
        sigHits = 0
        refSig = null
        holdUntil = now + HOLD_MS
        addNote("Tabuleiro mexeu: escondo as setas e releio", now)
        updateArrows(now)
        return false
    }

    private fun handleResult(det: Detection, now: Long) {
        lastStatus = if (!det.boardFound) {
            "Tabuleiro nao encontrado"
        } else if (det.dots.isEmpty()) {
            "Tabuleiro ok - sem setas"
        } else {
            "Vendo " + det.dots.size + " seta(s)"
        }

        val tn = if (det.theme >= 0 && det.theme < ArrowDetector.THEME_NAMES.size) ArrowDetector.THEME_NAMES[det.theme] else "?"
        themeInfo = if (det.boardFound) "Tema: " + tn + " | Silhuetas: " + det.silCount + " casas" else ""

        var force = false
        val grid = det.grid
        if (det.boardFound && grid != null) {
            lastBoard = det.board
            lostFrames = 0
            trackSig(det.sig, now)
            // Etapa 7b: com as setas na tela a leitura fica parada (as setas cobrem pecas e confundiam o leitor).
            // So se confere se ALGO mudou no tabuleiro; quando muda, as setas saem e a leitura volta ao normal.
            val frozen = shownArrows.isNotEmpty() && watchBoard(det, now)
            if (!frozen) {
                val ev = tracker.feed(grid, det.hl)
                if (ev != null) {
                    // Etapa 2 (pos-8c): lance confirmado pelas casas amarelas: as setas esperam bem menos que HOLD_MS
                    if (tracker.takeFast()) holdUntil = now + HOLD_FAST_MS
                    addNote(ev.text, now)
                    force = true
                    onMoveEvent(ev, now)
                    if (ev.kind == MoveEvent.MEMO) learnPieces(det, grid, now)
                }
                updatePieceInfo(det, grid)
                maybeAnalyze()
            }
        } else {
            pieceInfo = ""
            lostFrames++
            lastSig = null
        }
        updateArrows(now)
        refreshNotif(now, force)
    }

    override fun onDestroy() {
        try {
            val dmgr = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dmgr.unregisterDisplayListener(displayListener)
        } catch (e: Exception) {
        }
        try {
            virtualDisplay?.release()
        } catch (e: Exception) {
        }
        try {
            imageReader?.close()
        } catch (e: Exception) {
        }
        val cb = projectionCb
        if (cb != null) {
            try {
                projection?.unregisterCallback(cb)
            } catch (e: Exception) {
            }
        }
        try {
            projection?.stop()
        } catch (e: Exception) {
        }
        try {
            mainHandler.removeCallbacksAndMessages(null)
                panel?.hide()
            overlay?.hide()
        } catch (e: Exception) {
        }
        engineVer++
        engineExec.shutdownNow()
        try {
            sf?.close()
        } catch (e: Exception) {
        }
        thread?.quitSafely()
        super.onDestroy()
    }
}
