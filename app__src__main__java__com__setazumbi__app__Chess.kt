package com.setazumbi.app

import kotlin.math.abs
import kotlin.math.max

/**
 * Posicao para as regras (Etapa 5).
 * b: 64 casas, indice = linha*8 + coluna (linha 0 = linha "1" do xadrez, coluna 0 = "a").
 * Valor positivo = brancas, negativo = pretas; 1 peao, 2 torre, 3 cavalo, 4 bispo, 5 dama, 6 rei.
 * side: 1 = vez das brancas, -1 = vez das pretas.
 * castle: bits 1 = K, 2 = Q (brancas), 4 = k, 8 = q (pretas).
 * ep: casa do en passant (indice) ou -1.
 */
class ChessPos(val b: IntArray, val side: Int, val castle: Int, val ep: Int)

class SearchResult(val move: Int, val score: Int, val depth: Int, val nodes: Int)

/** Etapa 7: o Analyzer devolve aqui de quem e a vez (1 brancas, -1 pretas, 0 = sem dicas) e as setas: [casa de origem, casa de destino] NA TELA (linha*8+coluna), melhor primeiro. */
class HintOut {
    @Volatile var side = 0
    @Volatile var arrows: List<IntArray> = emptyList()
    // Etapa 3 (pos-8c): a posicao de xadrez analisada (para achar os lances provaveis do adversario)
    @Volatile var chessPos: ChessPos? = null
}

/** Etapa 3 (pos-8c): uma resposta pre-calculada: a posicao depois de um lance provavel do adversario, a chave dela e o texto do lance. */
class PonderReply(val pos: ChessPos, val key: String, val text: String)

/** Etapa 8b: resposta parcial (ou final) do motor: texto da notificacao, setas na tela (melhor primeiro) e de quem e a vez. */
class HintPart(val text: String, val arrows: List<IntArray>, val side: Int)

object Chess {
    const val P = 1
    const val R = 2
    const val N = 3
    const val B = 4
    const val Q = 5
    const val K = 6
    const val MATE = 100000
    const val INF = 1000000
    const val F_EP = 1
    const val F_CASTLE = 2
    const val F_DOUBLE = 3

    private val KN_R = intArrayOf(1, 2, 2, 1, -1, -2, -2, -1)
    private val KN_F = intArrayOf(2, 1, -1, -2, -2, -1, 1, 2)
    private val KG_R = intArrayOf(1, 1, 1, 0, 0, -1, -1, -1)
    private val KG_F = intArrayOf(-1, 0, 1, -1, 1, -1, 0, 1)
    // direcoes 0..3 = retas (torre), 4..7 = diagonais (bispo)
    private val ST_R = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
    private val ST_F = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)
    private val VAL = intArrayOf(0, 100, 500, 320, 330, 900, 0)

    // Lance = origem (6 bits) | destino (6 bits) | peca da promocao (3 bits) | marca (2 bits)
    fun mk(from: Int, to: Int, promo: Int, flag: Int): Int = from or (to shl 6) or (promo shl 12) or (flag shl 15)

    fun mFrom(m: Int): Int = m and 63

    fun mTo(m: Int): Int = (m shr 6) and 63

    fun mPromo(m: Int): Int = (m shr 12) and 7

    fun mFlag(m: Int): Int = (m shr 15) and 3

    // Etapa 5b: texto FEN da posicao (formato que o Stockfish entende). Devolve "" se a posicao nao serve.
    fun toFen(p: ChessPos): String {
        val sb = StringBuilder()
        for (r in 7 downTo 0) {
            var empty = 0
            for (f in 0 until 8) {
                val v = p.b[r * 8 + f]
                if (v == 0) {
                    empty++
                    continue
                }
                if (empty > 0) {
                    sb.append(empty)
                    empty = 0
                }
                val t = abs(v)
                if (t == P && (r == 0 || r == 7)) return ""
                val ch = when (t) {
                    P -> 'p'
                    R -> 'r'
                    N -> 'n'
                    B -> 'b'
                    Q -> 'q'
                    else -> 'k'
                }
                sb.append(if (v > 0) ch.uppercaseChar() else ch)
            }
            if (empty > 0) sb.append(empty)
            if (r > 0) sb.append('/')
        }
        sb.append(if (p.side == 1) " w " else " b ")
        // So conta o roque se o rei e a torre estao mesmo nas casas de origem (o Stockfish se perde se nao estiverem)
        val b = p.b
        var c = ""
        if ((p.castle and 1) != 0 && b[4] == K && b[7] == R) c += "K"
        if ((p.castle and 2) != 0 && b[4] == K && b[0] == R) c += "Q"
        if ((p.castle and 4) != 0 && b[60] == -K && b[63] == -R) c += "k"
        if ((p.castle and 8) != 0 && b[60] == -K && b[56] == -R) c += "q"
        sb.append(if (c.isEmpty()) "-" else c)
        sb.append(' ')
        if (p.ep in 0..63) {
            sb.append('a' + p.ep % 8).append(p.ep / 8 + 1)
        } else {
            sb.append('-')
        }
        sb.append(" 0 1")
        return sb.toString()
    }


    fun kingSq(b: IntArray, side: Int): Int {
        for (i in 0 until 64) {
            if (b[i] == side * K) return i
        }
        return -1
    }

    // A casa sq esta atacada por pecas do lado "by" (1 ou -1)?
    fun attacked(b: IntArray, sq: Int, by: Int): Boolean {
        val r = sq / 8
        val f = sq % 8
        val pr = r - by
        if (pr in 0..7) {
            if (f > 0 && b[pr * 8 + f - 1] == by * P) return true
            if (f < 7 && b[pr * 8 + f + 1] == by * P) return true
        }
        for (k in 0 until 8) {
            val nr = r + KN_R[k]
            val nf = f + KN_F[k]
            if (nr in 0..7 && nf in 0..7 && b[nr * 8 + nf] == by * N) return true
            val kr = r + KG_R[k]
            val kf = f + KG_F[k]
            if (kr in 0..7 && kf in 0..7 && b[kr * 8 + kf] == by * K) return true
        }
        for (d in 0 until 8) {
            val straight = d < 4
            var cr = r + ST_R[d]
            var cf = f + ST_F[d]
            while (cr in 0..7 && cf in 0..7) {
                val v = b[cr * 8 + cf]
                if (v != 0) {
                    if (v * by > 0) {
                        val t = abs(v)
                        if (t == Q || (straight && t == R) || (!straight && t == B)) return true
                    }
                    break
                }
                cr += ST_R[d]
                cf += ST_F[d]
            }
        }
        return false
    }

    fun inCheck(p: ChessPos): Boolean {
        val ks = kingSq(p.b, p.side)
        if (ks < 0) return false
        return attacked(p.b, ks, -p.side)
    }

    private fun addPromos(out: IntArray, n0: Int, from: Int, to: Int): Int {
        var n = n0
        out[n++] = mk(from, to, Q, 0)
        out[n++] = mk(from, to, R, 0)
        out[n++] = mk(from, to, B, 0)
        out[n++] = mk(from, to, N, 0)
        return n
    }

    // Lances possiveis sem conferir se o proprio rei fica em xeque. Devolve quantos.
    fun pseudo(p: ChessPos, out: IntArray): Int {
        val b = p.b
        val s = p.side
        var n = 0
        for (i in 0 until 64) {
            val v = b[i]
            if (v == 0 || v * s <= 0) continue
            val t = abs(v)
            val r = i / 8
            val f = i % 8
            if (t == P) {
                val nr = r + s
                if (nr < 0 || nr > 7) continue
                val last = nr == 0 || nr == 7
                val one = nr * 8 + f
                if (b[one] == 0) {
                    if (last) {
                        n = addPromos(out, n, i, one)
                    } else {
                        out[n++] = mk(i, one, 0, 0)
                        val start = if (s == 1) 1 else 6
                        val two = (r + 2 * s) * 8 + f
                        if (r == start && b[two] == 0) out[n++] = mk(i, two, 0, F_DOUBLE)
                    }
                }
                var df = -1
                while (df <= 1) {
                    val nf = f + df
                    df += 2
                    if (nf < 0 || nf > 7) continue
                    val to = nr * 8 + nf
                    if (b[to] * s < 0) {
                        if (last) {
                            n = addPromos(out, n, i, to)
                        } else {
                            out[n++] = mk(i, to, 0, 0)
                        }
                    } else if (to == p.ep && b[to] == 0 && b[r * 8 + nf] == -s * P) {
                        out[n++] = mk(i, to, 0, F_EP)
                    }
                }
            } else if (t == N || t == K) {
                for (k in 0 until 8) {
                    val nr = r + (if (t == N) KN_R[k] else KG_R[k])
                    val nf = f + (if (t == N) KN_F[k] else KG_F[k])
                    if (nr < 0 || nr > 7 || nf < 0 || nf > 7) continue
                    val to = nr * 8 + nf
                    if (b[to] * s <= 0) out[n++] = mk(i, to, 0, 0)
                }
                if (t == K) {
                    val home = if (s == 1) 4 else 60
                    if (i == home) {
                        val kBit = if (s == 1) 1 else 4
                        val qBit = if (s == 1) 2 else 8
                        val enemy = -s
                        if ((p.castle and kBit) != 0 && b[home + 3] == s * R && b[home + 1] == 0 && b[home + 2] == 0 &&
                            !attacked(b, home, enemy) && !attacked(b, home + 1, enemy) && !attacked(b, home + 2, enemy)
                        ) {
                            out[n++] = mk(home, home + 2, 0, F_CASTLE)
                        }
                        if ((p.castle and qBit) != 0 && b[home - 4] == s * R && b[home - 1] == 0 && b[home - 2] == 0 &&
                            b[home - 3] == 0 &&
                            !attacked(b, home, enemy) && !attacked(b, home - 1, enemy) && !attacked(b, home - 2, enemy)
                        ) {
                            out[n++] = mk(home, home - 2, 0, F_CASTLE)
                        }
                    }
                }
            } else {
                val d0 = if (t == B) 4 else 0
                val d1 = if (t == R) 4 else 8
                for (d in d0 until d1) {
                    var cr = r + ST_R[d]
                    var cf = f + ST_F[d]
                    while (cr in 0..7 && cf in 0..7) {
                        val to = cr * 8 + cf
                        val w = b[to]
                        if (w == 0) {
                            out[n++] = mk(i, to, 0, 0)
                        } else {
                            if (w * s < 0) out[n++] = mk(i, to, 0, 0)
                            break
                        }
                        cr += ST_R[d]
                        cf += ST_F[d]
                    }
                }
            }
        }
        return n
    }

    // Faz o lance e devolve a nova posicao (a vez passa para o outro lado)
    fun make(p: ChessPos, m: Int): ChessPos {
        val nb = p.b.copyOf()
        val from = mFrom(m)
        val to = mTo(m)
        val promo = mPromo(m)
        val flag = mFlag(m)
        val piece = nb[from]
        nb[to] = if (promo != 0) p.side * promo else piece
        nb[from] = 0
        if (flag == F_EP) nb[(from / 8) * 8 + to % 8] = 0
        if (flag == F_CASTLE) {
            if (to > from) {
                nb[from + 1] = nb[from + 3]
                nb[from + 3] = 0
            } else {
                nb[from - 1] = nb[from - 4]
                nb[from - 4] = 0
            }
        }
        var c = p.castle
        if (from == 4) c = c and 12
        if (from == 60) c = c and 3
        if (from == 0 || to == 0) c = c and 13
        if (from == 7 || to == 7) c = c and 14
        if (from == 56 || to == 56) c = c and 7
        if (from == 63 || to == 63) c = c and 11
        val ep = if (flag == F_DOUBLE) (from + to) / 2 else -1
        return ChessPos(nb, -p.side, c, ep)
    }

    // Lances legais (o proprio rei nao pode ficar em xeque). Devolve quantos.
    fun legal(p: ChessPos, out: IntArray): Int {
        val tmp = IntArray(256)
        val cnt = pseudo(p, tmp)
        var n = 0
        for (k in 0 until cnt) {
            val np = make(p, tmp[k])
            val ks = kingSq(np.b, p.side)
            if (ks >= 0 && !attacked(np.b, ks, -p.side)) out[n++] = tmp[k]
        }
        return n
    }

    // Reis sozinhos, ou rei e uma peca leve contra rei: ninguem consegue dar mate
    fun insufficient(b: IntArray): Boolean {
        var count = 0
        var type = 0
        for (i in 0 until 64) {
            val t = abs(b[i])
            if (t == 0 || t == K) continue
            count++
            type = t
        }
        if (count == 0) return true
        return count == 1 && (type == N || type == B)
    }

    // Nota da posicao, do ponto de vista de quem joga (positivo = bom para quem joga)
    fun eval(p: ChessPos): Int {
        var s = 0
        val b = p.b
        for (i in 0 until 64) {
            val v = b[i]
            if (v == 0) continue
            val t = abs(v)
            val col = if (v > 0) 1 else -1
            val r = i / 8
            val f = i % 8
            val adv = if (col == 1) r else 7 - r
            val dc = (abs(2 * f - 7) + abs(2 * r - 7)) / 2
            var x = VAL[t]
            if (t == P) {
                x += adv * 6
                if (f == 3 || f == 4) x += adv * 2
            } else if (t == N) {
                x += (7 - dc) * 6
            } else if (t == B) {
                x += (7 - dc) * 3
            } else if (t == Q) {
                x += 7 - dc
            }
            s += col * x
        }
        return s * p.side
    }

    // Capturas e promocoes primeiro
    private fun orderScore(p: ChessPos, m: Int): Int {
        var sc = 0
        val cap = abs(p.b[mTo(m)])
        if (cap != 0) {
            sc = 20000 + 10 * VAL[cap] - VAL[abs(p.b[mFrom(m)])]
        } else if (mFlag(m) == F_EP) {
            sc = 20000 + 900
        }
        if (mPromo(m) != 0) sc += 15000 + VAL[mPromo(m)]
        return sc
    }

    fun orderMoves(p: ChessPos, m: IntArray, n: Int) {
        val sc = IntArray(n)
        for (k in 0 until n) sc[k] = orderScore(p, m[k])
        for (a in 1 until n) {
            val mv = m[a]
            val s = sc[a]
            var j = a - 1
            while (j >= 0 && sc[j] < s) {
                m[j + 1] = m[j]
                sc[j + 1] = sc[j]
                j--
            }
            m[j + 1] = mv
            sc[j + 1] = s
        }
    }

    private class Searcher(val deadline: Long, val cancel: () -> Boolean) {
        var nodes = 0
        var stopped = false

        fun tick() {
            nodes++
            if ((nodes and 1023) == 0) {
                if (System.currentTimeMillis() > deadline || cancel()) stopped = true
            }
        }

        fun quiesce(p: ChessPos, alphaIn: Int, beta: Int, ply: Int, qd: Int): Int {
            tick()
            if (stopped) return 0
            val stand = eval(p)
            if (qd >= 6 || ply >= 40) return stand
            if (stand >= beta) return stand
            var alpha = max(alphaIn, stand)
            val moves = IntArray(256)
            val n = legal(p, moves)
            orderMoves(p, moves, n)
            for (k in 0 until n) {
                val mv = moves[k]
                if (p.b[mTo(mv)] == 0 && mFlag(mv) != F_EP && mPromo(mv) == 0) continue
                val sc = -quiesce(make(p, mv), -beta, -alpha, ply + 1, qd + 1)
                if (stopped) return 0
                if (sc >= beta) return sc
                if (sc > alpha) alpha = sc
            }
            return alpha
        }

        fun negamax(p: ChessPos, depth: Int, alphaIn: Int, beta: Int, ply: Int): Int {
            tick()
            if (stopped) return 0
            if (ply >= 40) return eval(p)
            var d = depth
            if (d <= 0) {
                if (!inCheck(p)) return quiesce(p, alphaIn, beta, ply, 0)
                d = 1
            }
            val moves = IntArray(256)
            val n = legal(p, moves)
            if (n == 0) return if (inCheck(p)) -(MATE - ply) else 0
            orderMoves(p, moves, n)
            var alpha = alphaIn
            var best = -INF
            for (k in 0 until n) {
                val sc = -negamax(make(p, moves[k]), d - 1, -beta, -alpha, ply + 1)
                if (stopped) return 0
                if (sc > best) best = sc
                if (sc > alpha) alpha = sc
                if (alpha >= beta) break
            }
            return best
        }
    }

    // Busca cada vez mais funda (ate maxDepth) dentro do tempo; devolve o melhor lance da ultima profundidade completa
    // Etapa 7: exclude = lance que fica de fora (para achar o 2o melhor); -1 = nenhum
    fun search(p: ChessPos, maxDepth: Int, timeMs: Long, cancel: () -> Boolean, exclude: Int = -1): SearchResult {
        val moves = IntArray(256)
        var n = legal(p, moves)
        if (exclude >= 0) {
            var jj = 0
            for (qq in 0 until n) {
                if (moves[qq] != exclude) {
                    moves[jj] = moves[qq]
                    jj++
                }
            }
            n = jj
        }
        if (n == 0) return SearchResult(0, 0, 0, 0)
        orderMoves(p, moves, n)
        val s = Searcher(System.currentTimeMillis() + timeMs, cancel)
        var best = moves[0]
        var bestScore = 0
        var doneDepth = 0
        var depth = 1
        while (depth <= maxDepth) {
            var alpha = -INF
            var curBest = moves[0]
            var curScore = -INF
            var k = 0
            while (k < n) {
                val sc = -s.negamax(make(p, moves[k]), depth - 1, -INF, -alpha, 1)
                if (s.stopped) break
                if (sc > curScore) {
                    curScore = sc
                    curBest = moves[k]
                }
                if (sc > alpha) alpha = sc
                k++
            }
            if (s.stopped) break
            best = curBest
            bestScore = curScore
            doneDepth = depth
            // o melhor lance vai para a frente da lista na proxima profundidade
            var idx = 0
            for (q in 0 until n) {
                if (moves[q] == best) idx = q
            }
            while (idx > 0) {
                moves[idx] = moves[idx - 1]
                idx--
            }
            moves[0] = best
            if (abs(bestScore) > MATE - 100) break
            depth++
        }
        return SearchResult(best, bestScore, doneDepth, s.nodes)
    }
}

/** Junta tudo para a notificacao: confere a posicao, diz xeque/mate/empate e a melhor jogada. */
/**
 * Etapa 6: busca propria de mate forcado (reserva, para quando o Stockfish nao esta disponivel).
 * Procura mate de quem joga em ate maxN lances. Rapida ate mate em 2; mate em 3 e 4 so se der no tempo.
 */
object MateFinder {
    private class Ctx(val deadline: Long, val cancel: () -> Boolean) {
        var nodes = 0
        var stopped = false

        fun tick() {
            nodes++
            if ((nodes and 255) == 0) {
                if (System.currentTimeMillis() > deadline || cancel()) stopped = true
            }
        }
    }

    // Devolve [n, lance] com o menor n (1..maxN) em que quem joga forca o mate; ou null
    fun find(p: ChessPos, maxN: Int, budgetMs: Long, cancel: () -> Boolean): IntArray? {
        val cx = Ctx(System.currentTimeMillis() + budgetMs, cancel)
        for (n in 1..maxN) {
            val m = attack(p, n, cx)
            if (cx.stopped) return null
            if (m >= 0) return intArrayOf(n, m)
        }
        return null
    }

    // Quem joga procura um lance que force mate em ate n lances. Devolve o lance ou -1.
    private fun attack(p: ChessPos, n: Int, cx: Ctx): Int {
        val moves = IntArray(256)
        val cnt = Chess.legal(p, moves)
        val qs = arrayOfNulls<ChessPos>(cnt)
        val chk = BooleanArray(cnt)
        for (i in 0 until cnt) {
            val q = Chess.make(p, moves[i])
            qs[i] = q
            chk[i] = Chess.inCheck(q)
        }
        // primeiro os lances que dao xeque; no ultimo lance so o xeque pode dar mate
        for (pass in 0..1) {
            if (pass == 1 && n == 1) break
            for (i in 0 until cnt) {
                if (cx.stopped) return -1
                if (chk[i] != (pass == 0)) continue
                val q = qs[i] ?: continue
                if (defend(q, n - 1, cx)) return moves[i]
            }
        }
        return -1
    }

    // Quem defende joga: true se TODAS as respostas perdem para um mate em ate k lances (k = 0: tem que ja ser mate)
    private fun defend(q: ChessPos, k: Int, cx: Ctx): Boolean {
        cx.tick()
        if (cx.stopped) return false
        val moves = IntArray(256)
        val cnt = Chess.legal(q, moves)
        if (cnt == 0) return Chess.inCheck(q)
        if (k == 0) return false
        for (i in 0 until cnt) {
            val q2 = Chess.make(q, moves[i])
            if (attack(q2, k, cx) < 0) return false
            if (cx.stopped) return false
        }
        return true
    }
}

object Analyzer {
    // Etapa 1 (pos-8c): profundidade minima do Stockfish para uma resposta PARCIAL virar seta. Mude aqui para ajustar.
    const val MIN_DEPTH = 12

    private fun sqName(i: Int): String = "" + ('a' + i % 8) + (i / 8 + 1)

    private fun colorName(s: Int): String = if (s == 1) "brancas" else "pretas"

    private fun moveText(p: ChessPos, m: Int): String {
        val from = Chess.mFrom(m)
        val to = Chess.mTo(m)
        val t = abs(p.b[from])
        val flag = Chess.mFlag(m)
        if (flag == Chess.F_CASTLE) return if (to > from) "Roque pequeno" else "Roque grande"
        val cap = p.b[to] != 0 || flag == Chess.F_EP
        var s = MoveTracker.typeName(t) + " " + sqName(from) + (if (cap) " x " else " -> ") + sqName(to)
        if (Chess.mPromo(m) != 0) s += " =" + MoveTracker.typeName(Chess.mPromo(m))
        return s
    }

    private fun evalText(cp: Int): String {
        if (abs(cp) > Chess.MATE - 100) return if (cp > 0) "mate das brancas a vista" else "mate das pretas a vista"
        val a = abs(cp)
        return (if (cp >= 0) "+" else "-") + (a / 100) + "." + ((a % 100) / 10)
    }

    // Etapa 9b: usados pelo livro de aberturas (OpeningBook)
    fun moveLabel(p: ChessPos, m: Int): String = moveText(p, m)

    fun uciOf(m: Int): String = uci(m)

    fun screenOf(sq: Int, inverted: Boolean): Int = toScreen(sq, inverted)

    // Lance no formato do Stockfish (ex.: g1f3, e7e8q)
    private fun uci(m: Int): String {
        var s = sqName(Chess.mFrom(m)) + sqName(Chess.mTo(m))
        val pr = Chess.mPromo(m)
        if (pr != 0) {
            s += when (pr) {
                Chess.R -> "r"
                Chess.N -> "n"
                Chess.B -> "b"
                else -> "q"
            }
        }
        return s
    }

    // "score mate N": N positivo = quem joga da mate em N lances; negativo = quem joga leva mate
    private fun mateText(m: Int, side: Int): String {
        val winner = if (m > 0) side else -side
        return "mate das " + colorName(winner) + " em " + abs(m)
    }

    // Casa do tabuleiro normal (linha*8+coluna com a1 = 0) para a casa NA TELA (linha*8+coluna, de cima para baixo)
    private fun toScreen(sq: Int, inverted: Boolean): Int {
        val file = sq % 8
        val rank = sq / 8
        val col = if (inverted) 7 - file else file
        val row = if (inverted) rank else 7 - rank
        return row * 8 + col
    }

    // Devolve o texto para a notificacao (1 a 5 linhas). Etapa 7: as setas vao em "out".
    fun analyze(
        pos: Position, timeMs: Long, sf: StockfishEngine?, sfWhy: String, me: Int, out: HintOut, cancel: () -> Boolean,
        onPart: ((HintPart) -> Unit)? = null, firstMs: Long = 500L
    ): String {
        val b = IntArray(64)
        var unknown = 0
        var wk = 0
        var bk = 0
        for (i in 0 until 64) {
            val c = pos.colors[i].toInt()
            if (c == 0) continue
            val t = pos.types[i].toInt()
            if (t !in 1..6) {
                unknown++
                continue
            }
            val file = if (pos.inverted) 7 - i % 8 else i % 8
            val rank = if (pos.inverted) i / 8 else 7 - i / 8
            b[rank * 8 + file] = if (c == 1) t else -t
            if (t == Chess.K) {
                if (c == 1) wk++ else bk++
            }
        }
        if (unknown > 0) return "Motor: faltam $unknown pecas sem tipo (o reconhecedor ainda nao leu todas)"
        if (wk != 1 || bk != 1) return "Motor: posicao invalida (reis: $wk brancos, $bk pretos)"

        var castle = 0
        for (ch in pos.castle) {
            if (ch == 'K') castle = castle or 1
            if (ch == 'Q') castle = castle or 2
            if (ch == 'k') castle = castle or 4
            if (ch == 'q') castle = castle or 8
        }
        var ep = -1
        if (pos.epText.length == 2) ep = (pos.epText[1] - '1') * 8 + (pos.epText[0] - 'a')

        var side = if (pos.turn == 1) 1 else -1
        var p = ChessPos(b, side, castle, ep)
        var note = ""
        // O lado que NAO joga nao pode estar em xeque: se estiver, a vez estava errada
        if (Chess.attacked(b, Chess.kingSq(b, -side), side)) {
            side = -side
            p = ChessPos(b, side, castle, -1)
            note = " (vez ajustada: o outro lado estava em xeque)"
        }

        return analyzeChess(p, pos.inverted, note, timeMs, sf, sfWhy, me, out, cancel, onPart, firstMs)
    }

    // Etapa 9a: chave de uma posicao (tabuleiro, vez e roque do FEN) para saber se a pre-analise e a posicao real. "" se nao serve.
    fun keyOf(p: ChessPos): String {
        val fen = Chess.toFen(p)
        if (fen.isEmpty()) return ""
        val t = fen.split(" ")
        if (t.size < 3) return ""
        return t[0] + " " + t[1] + " " + t[2]
    }

    // Etapa 3 (pos-8c): para cada lance (formato do Stockfish, ex.: e7e5) que e legal em p, a posicao que surgiria, a chave dela e o texto do lance
    fun replies(p: ChessPos, ucis: List<String>): List<PonderReply> {
        val moves = IntArray(256)
        val n = Chess.legal(p, moves)
        val out = ArrayList<PonderReply>()
        for (u in ucis) {
            for (i in 0 until n) {
                if (uci(moves[i]) == u) {
                    val np = Chess.make(p, moves[i])
                    val k = keyOf(np)
                    if (k.isNotEmpty()) out.add(PonderReply(np, k, moveText(p, moves[i])))
                    break
                }
            }
        }
        return out
    }

    fun fenKey(pos: Position): String {
        val b = IntArray(64)
        var wk = 0
        var bk = 0
        for (i in 0 until 64) {
            val c = pos.colors[i].toInt()
            if (c == 0) continue
            val t = pos.types[i].toInt()
            if (t !in 1..6) return ""
            val file = if (pos.inverted) 7 - i % 8 else i % 8
            val rank = if (pos.inverted) i / 8 else 7 - i / 8
            b[rank * 8 + file] = if (c == 1) t else -t
            if (t == Chess.K) {
                if (c == 1) wk++ else bk++
            }
        }
        if (wk != 1 || bk != 1) return ""
        var castle = 0
        for (ch in pos.castle) {
            if (ch == 'K') castle = castle or 1
            if (ch == 'Q') castle = castle or 2
            if (ch == 'k') castle = castle or 4
            if (ch == 'q') castle = castle or 8
        }
        return keyOf(ChessPos(b, if (pos.turn == 1) 1 else -1, castle, -1))
    }

    // Etapa 9a: a parte da analise que so precisa da posicao de xadrez (serve tambem para a pre-analise)
    fun analyzeChess(
        p: ChessPos, inverted: Boolean, note: String, timeMs: Long, sf: StockfishEngine?, sfWhy: String, me: Int, out: HintOut,
        cancel: () -> Boolean, onPart: ((HintPart) -> Unit)? = null, firstMs: Long = 500L
    ): String {
        val b = p.b
        val side = p.side
        val moves = IntArray(256)
        val n = Chess.legal(p, moves)
        val check = Chess.inCheck(p)
        val who = colorName(side)
        if (n == 0) {
            return if (check) "FIM: MATE - vencem as " + colorName(-side) else "FIM: EMPATE (afogamento)"
        }
        if (Chess.insufficient(b)) return "FIM: EMPATE (material insuficiente)"

        // Etapa 8b: dados fixos da posicao, usados pelas funcoes abaixo
        val pF = p
        val sideF = side
        val inv = inverted

        // Etapa 8b: monta o texto da notificacao e as setas (melhor e 2o melhor) de um lance.
        // Serve ao Stockfish (resposta parcial e final) e ao motor simples (reserva).
        fun buildOut(
            best: Int, second: Int, evalStr: String, secondEval: String, depthShown: Int,
            engineLine: String, mateWinner: Int, mateN: Int
        ): HintPart {
            val sb = StringBuilder()
            // Etapa 6: a primeira linha avisa o mate (a notificacao leva essa linha para o alto)
            if (mateWinner != 0) {
                if (mateWinner == me) {
                    sb.append("MATE EM ").append(mateN).append(" PARA VOCE (").append(colorName(mateWinner)).append(")!\n")
                } else {
                    sb.append("CUIDADO: MATE EM ").append(mateN).append(" PARA O ADVERSARIO (").append(colorName(mateWinner)).append(")\n")
                }
            }
            if (check) sb.append("XEQUE nas ").append(who).append("! ")
            sb.append("Lances legais: ").append(n).append(note)
            sb.append("\nMelhor (").append(who).append("): ").append(moveText(pF, best))
            sb.append(" | aval ").append(evalStr)
            if (depthShown > 0) sb.append(" | prof ").append(depthShown)
            if (second >= 0) {
                sb.append("\n2o melhor: ").append(moveText(pF, second))
                if (secondEval.isNotEmpty()) sb.append(" | aval ").append(secondEval)
            }
            sb.append("\n").append(engineLine)
            // Etapa 7: setas (melhor e 2o melhor) em casas da tela
            val arr = ArrayList<IntArray>()
            arr.add(intArrayOf(toScreen(Chess.mFrom(best), inv), toScreen(Chess.mTo(best), inv)))
            if (second >= 0 && !(Chess.mFrom(second) == Chess.mFrom(best) && Chess.mTo(second) == Chess.mTo(best))) {
                arr.add(intArrayOf(toScreen(Chess.mFrom(second), inv), toScreen(Chess.mTo(second), inv)))
            }
            return HintPart(sb.toString(), arr, sideF)
        }

        // Etapa 8b: resposta do Stockfish (parcial = ainda pensando, ou final) vira texto e setas. null = lance que nao confere com os lances legais.
        fun fromSf(sr: SfResult, thinking: Boolean): HintPart? {
            // Etapa 1 (pos-8c): resposta parcial rasa nao vira seta (so a partir de MIN_DEPTH, ou se achou mate). A final sempre vale.
            if (thinking && sr.depth < MIN_DEPTH && !sr.hasMate) return null
            var found = -1
            for (i in 0 until n) {
                if (uci(moves[i]) == sr.best) found = moves[i]
            }
            if (found < 0) return null
            // Etapa 7: 2o melhor lance do Stockfish (MultiPV 2), conferido contra os lances legais
            var second = -1
            var secondEval = ""
            if (sr.second.length >= 4) {
                var f2 = -1
                for (i in 0 until n) {
                    if (uci(moves[i]) == sr.second) f2 = moves[i]
                }
                if (f2 >= 0 && f2 != found) {
                    second = f2
                    secondEval = if (sr.hasMate2) mateText(sr.mate2, sideF) else evalText(sr.cp2 * sideF)
                }
            }
            val evalStr = if (sr.hasMate) mateText(sr.mate, sideF) else evalText(sr.cp * sideF)
            // Etapa 6: aviso de mate em ate 4 lances
            var mateWinner = 0
            var mateN = 0
            if (sr.hasMate && abs(sr.mate) <= 4) {
                mateWinner = if (sr.mate > 0) sideF else -sideF
                mateN = abs(sr.mate)
            }
            val line = if (thinking) "Motor: Stockfish (ainda pensando)" else "Motor: Stockfish"
            return buildOut(found, second, evalStr, secondEval, sr.depth, line, mateWinner, mateN)
        }

        // Etapa 5b: tenta o Stockfish; se nao der, usa o motor simples e diz o motivo
        var why = sfWhy
        if (sf != null) {
            val fen = Chess.toFen(p)
            if (fen.isEmpty()) {
                why = "posicao que o Stockfish nao aceita"
            } else {
                // Etapa 8b: o Stockfish vai avisando (onPart) a cada profundidade nova; a resposta final vem no fim do tempo
                val sr = sf.analyze(fen, timeMs.toInt(), cancel, { part ->
                    val r = fromSf(part, true)
                    if (r != null) onPart?.invoke(r)
                }, firstMs)
                if (sr == null) {
                    if (cancel()) return "Motor: cancelado"
                    why = sf.error
                } else {
                    val fin = fromSf(sr, false)
                    if (fin != null) {
                        out.arrows = fin.arrows
                        out.side = fin.side
                        out.chessPos = pF
                        return fin.text
                    }
                    why = "lance estranho do Stockfish (" + sr.best + ")"
                }
            }
        }

        // Motor simples (reserva): resposta unica, no maximo 1,5 s (nao usa o tempo longo do Stockfish)
        val simpleMs = if (timeMs > 1500L) 1500L else timeMs
        var best = -1
        var evalStr = ""
        var depthShown = 0
        var mateWinner = 0
        var mateN = 0
        var second = -1
        var secondEval = ""
        val engineLine = "Motor: Stockfish indisponivel" + (if (why.isNotEmpty()) " (" + why + ")" else "") + ", usando motor simples"
        // Etapa 6 (reserva): busca propria de mate de quem joga, ate 4 lances (na pratica acha ate 2 ou 3)
        val mt = MateFinder.find(p, 4, simpleMs / 2, cancel)
        if (mt != null) {
            best = mt[1]
            mateWinner = sideF
            mateN = mt[0]
            evalStr = mateText(mt[0], sideF)
            depthShown = 0
        } else {
            val r = Chess.search(p, 5, simpleMs, cancel)
            best = r.move
            depthShown = r.depth
            evalStr = evalText(r.score * sideF)
        }
        // Etapa 7 (reserva): 2o melhor lance = busca de novo sem o melhor
        if (n >= 2 && !cancel()) {
            val r2 = Chess.search(p, 4, simpleMs / 2, cancel, best)
            if (!cancel() && r2.move != 0 && r2.move != best) {
                second = r2.move
                secondEval = evalText(r2.score * sideF)
            }
        }
        if (cancel()) return "Motor: cancelado"
        val res = buildOut(best, second, evalStr, secondEval, depthShown, engineLine, mateWinner, mateN)
        out.arrows = res.arrows
        out.side = res.side
        return res.text
    }
}
