package com.setazumbi.app

import android.content.Context
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Resultado do Stockfish: lance no formato UCI (ex.: g1f3), nota em centipeoes ou mate, e profundidade.
 * Etapa 7: tambem o 2o melhor lance (second, "" se nao houver) e a nota dele (cp2/mate2/hasMate2).
 */
class SfResult(
    val best: String, val cp: Int, val mate: Int, val hasMate: Boolean, val depth: Int,
    val second: String = "", val cp2: Int = 0, val mate2: Int = 0, val hasMate2: Boolean = false
)

/** Um lance candidato (MultiPV): lance UCI e nota em centipeoes para quem joga (mate vira +-10000). */
class SfCand(val uci: String, val cp: Int)

/**
 * Etapa 5b: roda o Stockfish como programa de linha de comando e fala com ele pelo protocolo UCI.
 * O programa vem dentro do APK como libstockfish.so (so assim o Android deixa executar).
 * start() e analyze() devem ser chamados sempre da MESMA linha de execucao (a do motor). close() pode vir de qualquer uma.
 * Se algo der errado, "error" guarda o motivo em portugues e alive() passa a dar false.
 */
class StockfishEngine(private val ctx: Context) {

    @Volatile var error = ""
    @Volatile private var proc: Process? = null
    private var writer: BufferedWriter? = null
    private val lines = LinkedBlockingQueue<String>()
    private val eofMark = "\u0000EOF"
    @Volatile private var tail = ""

    fun alive(): Boolean {
        val p = proc ?: return false
        return error.isEmpty() && p.isAlive
    }

    fun start(): Boolean {
        try {
            val f = File(ctx.applicationInfo.nativeLibraryDir, "libstockfish.so")
            if (!f.exists()) {
                error = "o libstockfish.so nao veio no APK (o Stockfish nao compilou no build)"
                return false
            }
            if (!f.canExecute()) {
                error = "o Android nao deixou executar o libstockfish.so"
                return false
            }
            val pb = ProcessBuilder(f.absolutePath)
            pb.redirectErrorStream(true)
            pb.directory(ctx.filesDir)
            val p = pb.start()
            proc = p
            writer = BufferedWriter(OutputStreamWriter(p.outputStream))
            val t = Thread {
                try {
                    val r = p.inputStream.bufferedReader()
                    while (true) {
                        val line = r.readLine() ?: break
                        lines.offer(line)
                    }
                } catch (e: Exception) {
                }
                lines.offer(eofMark)
            }
            t.isDaemon = true
            t.start()

            send("uci")
            if (!waitFor("uciok", 10000L)) return false
            // Etapa 1 (pos-8c): todos os nucleos do celular e 256 MB de memoria (se o Android fechar o app, volte Hash para 128)
            val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
            send("setoption name Threads value $cores")
            send("setoption name Hash value 256")
            send("setoption name MultiPV value 2")
            send("isready")
            if (!waitFor("readyok", 30000L)) return false
            return true
        } catch (e: Exception) {
            if (error.isEmpty()) error = "nao consegui abrir o Stockfish (" + e.javaClass.simpleName + ": " + (e.message ?: "") + ")"
            return false
        }
    }

    // Pede a melhor jogada. Devolve null se der erro (veja "error") ou se for cancelado (cancel() == true).
    // Etapa 8b: onUpdate (se houver) e chamado a cada profundidade nova com o melhor lance do momento, a partir de firstMs.
    // Continua pensando ate moveMs; devolve o resultado final (bestmove) como antes.
    fun analyze(fen: String, moveMs: Int, cancel: () -> Boolean, onUpdate: ((SfResult) -> Unit)? = null, firstMs: Long = 500L): SfResult? {
        try {
            lines.clear()
            send("position fen $fen")
            send("go movetime $moveMs")
            val t0 = System.currentTimeMillis()
            val end = t0 + moveMs + 8000L
            var bestPv = ""
            var emitted = false
            var lastBest = ""
            var lastSecond = ""
            var lastDepth = -1
            var cp = 0
            var mate = 0
            var hasMate = false
            var depth = 0
            var second = ""
            var cp2 = 0
            var mate2 = 0
            var hasMate2 = false
            var stopSent = false
            while (true) {
                if (!stopSent && cancel()) {
                    send("stop")
                    stopSent = true
                }
                if (System.currentTimeMillis() > end) {
                    fail("o Stockfish demorou demais para responder")
                    return null
                }
                val line = lines.poll(100L, TimeUnit.MILLISECONDS) ?: continue
                if (line == eofMark) {
                    fail(closedMsg())
                    return null
                }
                if (line.startsWith("bestmove")) {
                    if (stopSent) return null
                    val parts = line.trim().split(" ")
                    val best = if (parts.size > 1) parts[1] else ""
                    if (best.length < 4) {
                        fail("o Stockfish nao achou lance (" + line + ")")
                        return null
                    }
                    return SfResult(best, cp, mate, hasMate, depth, second, cp2, mate2, hasMate2)
                }
                if (line.startsWith("info") && line.contains(" score ") &&
                    !line.contains("lowerbound") && !line.contains("upperbound")) {
                    val tk = line.trim().split(" ")
                    // Etapa 7: com MultiPV 2 chegam linhas "multipv 1" (melhor) e "multipv 2" (2o melhor)
                    var mpv = 1
                    var j = 0
                    while (j < tk.size - 1) {
                        if (tk[j] == "multipv") mpv = tk[j + 1].toIntOrNull() ?: 1
                        j++
                    }
                    var lcp = 0
                    var lmate = 0
                    var lhas = false
                    var gotScore = false
                    var ldepth = -1
                    var first = ""
                    var i = 0
                    while (i < tk.size - 1) {
                        val w = tk[i]
                        if (w == "depth") {
                            ldepth = tk[i + 1].toIntOrNull() ?: ldepth
                        } else if (w == "score" && i + 2 < tk.size) {
                            val v = tk[i + 2].toIntOrNull()
                            if (v != null) {
                                if (tk[i + 1] == "cp") {
                                    lcp = v
                                    lmate = 0
                                    lhas = false
                                    gotScore = true
                                } else if (tk[i + 1] == "mate") {
                                    lmate = v
                                    lhas = true
                                    gotScore = true
                                }
                            }
                        } else if (w == "pv" && first.isEmpty()) {
                            first = tk[i + 1]
                        }
                        i++
                    }
                    if (gotScore) {
                        if (mpv == 1) {
                            cp = lcp
                            mate = lmate
                            hasMate = lhas
                            if (ldepth >= 0) depth = ldepth
                            if (first.length >= 4) bestPv = first
                        } else if (mpv == 2) {
                            cp2 = lcp
                            mate2 = lmate
                            hasMate2 = lhas
                            if (first.length >= 4) second = first
                        }
                        // Etapa 8b: resposta parcial (a linha do 2o melhor fecha a profundidade; sem 2o melhor, vale a do melhor)
                        if (onUpdate != null && !stopSent && bestPv.length >= 4 && (mpv == 2 || second.isEmpty())) {
                            val el = System.currentTimeMillis() - t0
                            if (emitted || el >= firstMs) {
                                if (!emitted || bestPv != lastBest || second != lastSecond || depth > lastDepth) {
                                    emitted = true
                                    lastBest = bestPv
                                    lastSecond = second
                                    lastDepth = depth
                                    try {
                                        onUpdate(SfResult(bestPv, cp, mate, hasMate, depth, second, cp2, mate2, hasMate2))
                                    } catch (e: Exception) {
                                    }
                                }
                            }
                        }
                    }
                } else if (!line.startsWith("info")) {
                    tail = line.take(80)
                }
            }
        } catch (e: Exception) {
            if (error.isEmpty()) fail("erro falando com o Stockfish (" + e.javaClass.simpleName + ")")
            return null
        }
    }

    // Etapa 3 (pos-8c): os n lances mais provaveis (MultiPV n) em ate moveMs, do melhor para o pior. Volta o MultiPV para 2 no fim.
    // Lista vazia se der erro ou se for cancelado (cancel() == true).
    fun candidates(fen: String, n: Int, moveMs: Int, cancel: () -> Boolean): List<String> {
        try {
            lines.clear()
            send("setoption name MultiPV value $n")
            send("position fen $fen")
            send("go movetime $moveMs")
            val end = System.currentTimeMillis() + moveMs + 8000L
            val found = HashMap<Int, String>()
            var stopSent = false
            while (true) {
                if (!stopSent && cancel()) {
                    send("stop")
                    stopSent = true
                }
                if (System.currentTimeMillis() > end) {
                    fail("o Stockfish demorou demais para responder")
                    return emptyList()
                }
                val line = lines.poll(100L, TimeUnit.MILLISECONDS) ?: continue
                if (line == eofMark) {
                    fail(closedMsg())
                    return emptyList()
                }
                if (line.startsWith("bestmove")) break
                if (line.startsWith("info") && line.contains(" multipv ") && line.contains(" pv ") &&
                    !line.contains("lowerbound") && !line.contains("upperbound")) {
                    val tk = line.trim().split(" ")
                    var mpv = 0
                    var first = ""
                    var i = 0
                    while (i < tk.size - 1) {
                        if (tk[i] == "multipv") {
                            mpv = tk[i + 1].toIntOrNull() ?: 0
                        } else if (tk[i] == "pv" && first.isEmpty()) {
                            first = tk[i + 1]
                        }
                        i++
                    }
                    if (mpv > 0 && first.length >= 4) found[mpv] = first
                }
            }
            send("setoption name MultiPV value 2")
            if (stopSent) return emptyList()
            val out = ArrayList<String>()
            for (k in 1..n) {
                val m = found[k] ?: continue
                out.add(m)
            }
            return out
        } catch (e: Exception) {
            if (error.isEmpty()) fail("erro falando com o Stockfish (" + e.javaClass.simpleName + ")")
            return emptyList()
        }
    }

    // Bot humano: os n melhores lances COM a nota de cada um (MultiPV n), em ate moveMs, do melhor para o pior.
    // Volta o MultiPV para 1 no fim (como setGameSkill). Lista vazia se der erro ou se for cancelado (cancel() == true).
    fun candidatesScored(fen: String, n: Int, moveMs: Int, cancel: () -> Boolean): List<SfCand> {
        try {
            lines.clear()
            send("setoption name MultiPV value $n")
            send("position fen $fen")
            send("go movetime $moveMs")
            val end = System.currentTimeMillis() + moveMs + 8000L
            val moveOf = HashMap<Int, String>()
            val scoreOf = HashMap<Int, Int>()
            var stopSent = false
            while (true) {
                if (!stopSent && cancel()) {
                    send("stop")
                    stopSent = true
                }
                if (System.currentTimeMillis() > end) {
                    fail("o Stockfish demorou demais para responder")
                    return emptyList()
                }
                val line = lines.poll(100L, TimeUnit.MILLISECONDS) ?: continue
                if (line == eofMark) {
                    fail(closedMsg())
                    return emptyList()
                }
                if (line.startsWith("bestmove")) break
                if (line.startsWith("info") && line.contains(" multipv ") && line.contains(" pv ") && line.contains(" score ") &&
                    !line.contains("lowerbound") && !line.contains("upperbound")) {
                    val tk = line.trim().split(" ")
                    var mpv = 0
                    var first = ""
                    var sc = 0
                    var gotScore = false
                    var i = 0
                    while (i < tk.size - 1) {
                        val w = tk[i]
                        if (w == "multipv") {
                            mpv = tk[i + 1].toIntOrNull() ?: 0
                        } else if (w == "pv" && first.isEmpty()) {
                            first = tk[i + 1]
                        } else if (w == "score" && i + 2 < tk.size) {
                            val v = tk[i + 2].toIntOrNull()
                            if (v != null) {
                                if (tk[i + 1] == "cp") {
                                    sc = v.coerceIn(-9000, 9000)
                                    gotScore = true
                                } else if (tk[i + 1] == "mate") {
                                    sc = if (v > 0) 10000 else -10000
                                    gotScore = true
                                }
                            }
                        }
                        i++
                    }
                    // a linha mais nova (maior profundidade) de cada posicao no ranking sobrescreve a anterior
                    if (mpv > 0 && gotScore && first.length >= 4) {
                        moveOf[mpv] = first
                        scoreOf[mpv] = sc
                    }
                }
            }
            send("setoption name MultiPV value 1")
            if (stopSent) return emptyList()
            val out = ArrayList<SfCand>()
            for (k in 1..n) {
                val m = moveOf[k] ?: continue
                val v = scoreOf[k] ?: continue
                out.add(SfCand(m, v))
            }
            return out
        } catch (e: Exception) {
            if (error.isEmpty()) fail("erro falando com o Stockfish (" + e.javaClass.simpleName + ")")
            return emptyList()
        }
    }

    // Etapa 6: memoria da tabela de hash (MB)
    fun setHash(mb: Int) {
        try {
            send("setoption name Hash value " + mb)
        } catch (e: Exception) {
        }
    }


    // Etapa 3 (jogo): forca do Stockfish (Skill Level 0 a 20) e uma so linha de analise
    fun setGameSkill(skill: Int) {
        try {
            send("setoption name Skill Level value " + skill)
            send("setoption name MultiPV value 1")
        } catch (e: Exception) {
        }
    }


    fun close() {
        try {
            writer?.write("quit\n")
            writer?.flush()
        } catch (e: Exception) {
        }
        try {
            proc?.destroy()
        } catch (e: Exception) {
        }
    }

    private fun send(s: String) {
        val w = writer ?: throw IllegalStateException("sem conexao")
        w.write(s)
        w.write("\n")
        w.flush()
    }

    private fun fail(msg: String) {
        error = msg
        try {
            proc?.destroy()
        } catch (e: Exception) {
        }
    }

    private fun closedMsg(): String {
        var code = ""
        try {
            val p = proc
            if (p != null && p.waitFor(500L, TimeUnit.MILLISECONDS)) code = "codigo " + p.exitValue()
        } catch (e: Exception) {
        }
        return "o Stockfish fechou sozinho (" + code + (if (tail.isNotEmpty()) ", ultima linha: " + tail else "") + ")"
    }

    private fun waitFor(word: String, timeoutMs: Long): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            val left = end - System.currentTimeMillis()
            if (left <= 0L) {
                fail("o Stockfish demorou demais (esperando " + word + ")")
                return false
            }
            val line = lines.poll(left, TimeUnit.MILLISECONDS) ?: continue
            if (line == eofMark) {
                fail(closedMsg())
                return false
            }
            if (line.trim() == word) return true
            if (!line.startsWith("info")) tail = line.take(80)
        }
    }
}
