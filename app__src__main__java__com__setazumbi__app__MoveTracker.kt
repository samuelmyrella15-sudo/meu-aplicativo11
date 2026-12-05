package com.setazumbi.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * special: 0 nada, 1 en passant, 2 roque, 3 promocao.
 * verdict: 0 = lance combina com a peca, 1 = tipo da peca desconhecido (nao conferi), 2 = NAO combina com a peca.
 * No roque, from/to sao as casas do REI.
 */
class MoveEvent(
    val kind: Int,
    val from: Int,
    val to: Int,
    val text: String,
    val special: Int = 0,
    val verdict: Int = 0
) {
    companion object {
        const val MEMO = 0
        const val MOVE = 1
        const val FLIP = 2
        const val MOVE_FLIP = 3
        const val STRANGE = 4

        const val NONE = 0
        const val EN_PASSANT = 1
        const val CASTLE = 2
        const val PROMOTION = 3

        const val V_OK = 0
        const val V_UNKNOWN = 1
        const val V_BAD = 2
    }
}

/**
 * Foto da posicao (Etapa 4). turn: 1 = vez das brancas (pecas claras), 2 = vez das pretas.
 * turnKnown = false enquanto a vez e so um chute (nenhum lance visto ainda).
 * castle: letras K Q k q (maiuscula = brancas) ou "-". epText: casa do en passant ("e3") ou "-".
 */
class Position(
    val colors: ByteArray,
    val types: ByteArray,
    val turn: Int,
    val turnKnown: Boolean,
    val castle: String,
    val epText: String,
    val inverted: Boolean
)

/**
 * Acompanha o tabuleiro e descobre qual lance foi feito (casa de origem e de destino).
 * Tambem guarda o TIPO de cada casa (0 vazia, 1 peao, 2 torre, 3 cavalo, 4 bispo, 5 dama, 6 rei, 7 nao sei)
 * e move o tipo junto com o lance. O reconhecedor corrige o tipo com syncTypes().
 * Etapa 3: confere se o lance combina com a peca (bispo na diagonal etc.) e entende roque, promocao e en passant.
 * Nomes das casas: tabuleiro normal = colunas a..h da esquerda pra direita, linhas 1..8 de baixo pra cima;
 * tabuleiro invertido (pretas embaixo) = h..a da esquerda pra direita, linhas 1..8 de cima pra baixo.
 */
class MoveTracker {
    private var settled: ByteArray? = null
    private var cand: ByteArray? = null
    private var candCount = 0
    private var types = ByteArray(64)

    // Posicao completa (Etapa 4). rights: 0 = K brancas, 1 = Q brancas, 2 = k pretas, 3 = q pretas.
    // O en passant guarda coluna (arquivo 0..7) e linha (0..7) em nomes de xadrez, por isso nao muda se o tabuleiro inverte.
    private var turn = 1
    private var turnKnown = false
    private val rights = BooleanArray(4) { true }
    private var epFile = -1
    private var epRank = -1

    // Etapa 8c: leitura estavel que NAO bate com nenhum lance legal (ignorada). ignoredResync = true: se durar muito, releio a tela.
    private var ignored: ByteArray? = null
    private var ignoredResync = false
    @Volatile private var doubt = false

    // Etapa 8c (regra 5): a leitura ignorada deixaria uma posicao IMPOSSIVEL; fico na ultima posicao boa e so releio do zero se durar muito
    private var ignoredHard = false

    // Destaque amarelo: par de casas (a*64+b, a<b) do ultimo lance que a posicao guardada JA reflete; curHl = par visto neste quadro (-1 = nao ha exatamente 2 casas amarelas)
    private var lastHl = -1
    private var curHl = -1

    // Etapa 8c (regra 5): as ultimas posicoes boas (a mais nova e a ultima da lista)
    private class Snap(
        val grid: ByteArray,
        val types: ByteArray,
        val turn: Int,
        val turnKnown: Boolean,
        val rights: BooleanArray,
        val epFile: Int,
        val epRank: Int,
        val inv: Boolean
    )

    private val history = ArrayList<Snap>()

    companion object {
        const val STABLE_FRAMES = 3

        // Etapa 8c: quantos quadros seguidos a tela pode ficar diferente da posicao guardada ate eu reler tudo (5 quadros por segundo, mais ou menos)
        const val RESYNC_FRAMES = 15

        // Etapa 8c: quantas pecas podem estar "escondidas" (a tela mostra a casa vazia) sem eu desconfiar
        const val MAX_HIDDEN = 3

        // Etapa 8c (regra 5): se a leitura da tela daria uma posicao impossivel, espero tantos quadros (~15 s) antes de reler do zero
        const val HARD_FRAMES = 75

        // Etapa 8c (regra 5): quantas posicoes boas guardo
        const val HIST_SIZE = 8

        // Destaque amarelo: com o MESMO par de antes, ate tantas casas diferentes na leitura sao so leitura ruim (ignora, sem duvida)
        const val HL_TOLERATE = 4

        // Destaque amarelo: um lance novo so vale se a posicao esperada difere da tela em no maximo tantas casas
        const val HL_MAX_DIFF = 6

        // Coluna (0 = a .. 7 = h) e linha (0 = 1 .. 7 = 8) de uma casa, e o caminho de volta
        fun fileOf(i: Int): Int = if (inverted) 7 - i % 8 else i % 8

        fun rankOf(i: Int): Int = if (inverted) i / 8 else 7 - i / 8

        fun sq(file: Int, rank: Int): Int = if (inverted) rank * 8 + (7 - file) else (7 - rank) * 8 + file

        /** true = tabuleiro invertido (pecas escuras embaixo). */
        @Volatile var inverted = false

        fun name(i: Int): String {
            val col = i % 8
            val row = i / 8
            return if (inverted) {
                "" + ('a' + (7 - col)) + (row + 1)
            } else {
                "" + ('a' + col) + (8 - row)
            }
        }

        fun typeName(t: Int): String {
            return when (t) {
                1 -> "Peao"
                2 -> "Torre"
                3 -> "Cavalo"
                4 -> "Bispo"
                5 -> "Dama"
                6 -> "Rei"
                else -> ""
            }
        }
    }

    // Devolve um texto quando acontece algo (lance, inversao...), ou null
    // Etapa 2 (pos-8c): true quando o ultimo lance foi aceito de cara pelas casas amarelas (o SenderService le e zera)
    @Volatile private var fastFlag = false

    fun takeFast(): Boolean {
        val f = fastFlag
        fastFlag = false
        return f
    }

    fun feed(g: ByteArray, hl: BooleanArray? = null): MoveEvent? {
        curHl = hlPair(hl)
        val before = settled
        val ev = feedCore(g, hl)
        if (settled !== before) {
            lastHl = curHl
        } else if (ev == null && curHl >= 0 && lastHl != curHl && settled?.contentEquals(g) == true) {
            lastHl = curHl
        }
        return ev
    }

    // Par de casas amarelas (a*64+b, a<b) ou -1 se nao ha exatamente 2
    private fun hlPair(hl: BooleanArray?): Int {
        if (hl == null) return -1
        var a = -1
        var b = -1
        var n = 0
        for (i in 0 until 64) {
            if (hl[i]) {
                n++
                if (a < 0) a = i else if (b < 0) b = i
            }
        }
        return if (n == 2) a * 64 + b else -1
    }

    private fun countDiff(x: ByteArray, y: ByteArray): Int {
        var n = 0
        for (i in 0 until 64) {
            if (x[i] != y[i]) n++
        }
        return n
    }

    // Tenta explicar o par amarelo (a, b) como UM lance legal a partir da posicao guardada o.
    // A peca tem que ter saido de uma casa (agora vazia na tela) e chegado na outra (agora com a cor dela).
    // O resto da tela NAO precisa bater: a nova posicao vem das regras, nao dos pixels. Devolve o evento (e guarda a nova posicao) ou null.
    private fun fromHighlight(o: ByteArray, g: ByteArray, a: Int, b: Int): MoveEvent? {
        for (k in 0..1) {
            val from = if (k == 0) a else b
            val to = if (k == 0) b else a
            val color = o[from].toInt()
            if (color == 0 || g[from].toInt() != 0 || g[to].toInt() != color) continue
            if (o[to].toInt() == color) continue
            val cp = chessPosFor(o, if (color == 1) 1 else -1) ?: return null
            val mv = IntArray(256)
            val cnt = Chess.legal(cp, mv)
            val f = chessIdx(from)
            val t = chessIdx(to)
            var m = -1
            for (i in 0 until cnt) {
                if (Chess.mFrom(mv[i]) == f && Chess.mTo(mv[i]) == t) {
                    m = mv[i]
                    break
                }
            }
            if (m < 0) continue
            val np = Chess.make(cp, m)
            val ng = toScreenGrid(np.b)
            if (countDiff(ng, g) > HL_MAX_DIFF) continue
            val ev = playChessMove(o, m, color)
            settled = ng
            return ev
        }
        return null
    }

    private fun feedCore(g: ByteArray, hl: BooleanArray?): MoveEvent? {
        val old = settled
        if (old == null) {
            if (cand != null && cand!!.contentEquals(g)) candCount++ else {
                cand = g
                candCount = 1
            }
            if (candCount >= STABLE_FRAMES) {
                settled = g
                cand = null
                candCount = 0
                types = ByteArray(64)
                var n = 0
                var darkTop = 0
                var darkBottom = 0
                for (i in 0 until 64) {
                    val v = g[i].toInt()
                    if (v != 0) n++
                    if (v == 2) {
                        if (i / 8 < 4) darkTop++ else darkBottom++
                    }
                }
                if (darkTop != darkBottom) inverted = darkBottom > darkTop
                resetPosition()
                history.clear()
                seedTypes(g)
                saveSnap()
                val lado = if (inverted) "invertido" else "normal"
                return MoveEvent(MoveEvent.MEMO, -1, -1, "Tabuleiro memorizado ($n pecas, $lado)")
            }
            return null
        }
        if (old.contentEquals(g)) {
            finishChange()
            return null
        }
        // Destaque amarelo = caminho principal: um par NOVO de casas amarelas, com a peca saindo de uma e chegando na outra e um lance legal pelas regras, e um lance.
        val hk = curHl
        if (hk >= 0 && hk != lastHl) {
            val evh = fromHighlight(old, g, hk / 64, hk % 64)
            if (evh != null) {
                finishChange()
                updateRights()
                saveSnap()
                fastFlag = true
                return evh
            }
        }
        // Mesmo par amarelo de antes = nao houve lance novo. Se a leitura so difere em poucas casas, e leitura ruim: ignora, sem marcar duvida.
        if (hk >= 0 && hk == lastHl && countDiff(old, g) <= HL_TOLERATE) {
            finishChange()
            return null
        }
        // Etapa 2 (pos-8c): as 2 casas amarelas do ultimo lance dizem de onde a peca saiu e para onde foi.
        // Se so essas 2 casas mudaram e isso e um lance LEGAL, aceita ja no 1o quadro (sem esperar STABLE_FRAMES).
        // Qualquer outro caso (roque, en passant, leitura confusa) segue o caminho de sempre.
        if (hl != null) {
            var ha = -1
            var hb = -1
            var nh = 0
            for (i in 0 until 64) {
                if (hl[i]) {
                    nh++
                    if (ha < 0) ha = i else if (hb < 0) hb = i
                }
            }
            if (nh == 2) {
                var onlyPair = true
                var changed = 0
                for (i in 0 until 64) {
                    if (old[i] != g[i]) {
                        changed++
                        if (i != ha && i != hb) onlyPair = false
                    }
                }
                if (onlyPair && changed == 2) {
                    val evf = describe(old, g)
                    if (evf != null) {
                        settled = g
                        finishChange()
                        updateRights()
                        saveSnap()
                        fastFlag = true
                        return evf
                    }
                }
            }
        }
        if (cand != null && cand!!.contentEquals(g)) candCount++ else {
            cand = g
            candCount = 1
        }
        if (candCount < STABLE_FRAMES) return null

        // Etapa 8c: essa leitura ja foi vista e ignorada. Se durar muitos quadros, releio a tela do zero.
        val ig = ignored
        if (ig != null && ig.contentEquals(g)) {
            if (ignoredResync && candCount >= RESYNC_FRAMES) {
                val evr = resync(old, g)
                if (evr != null) {
                    finishChange()
                    updateRights()
                    saveSnap()
                    return evr
                }
                // Etapa 8c (regra 5): a tela daria uma posicao impossivel: continuo na ultima posicao boa
                ignoredResync = false
                ignoredHard = true
                return MoveEvent(MoveEvent.STRANGE, -1, -1, "Leitura impossivel (pecas demais ou peao na ultima linha): fico na ultima posicao boa")
            }
            if (ignoredHard && candCount >= HARD_FRAMES) {
                val evh = hardResync(g)
                finishChange()
                updateRights()
                saveSnap()
                return evh
            }
            return null
        }

        // 1) um lance (ou roque, ou inversao) que combina com as regras
        val ev = describe(old, g)
        if (ev != null) {
            settled = g
            finishChange()
            updateRights()
            saveSnap()
            return ev
        }
        // 2) um ou dois lances legais, aceitando algumas pecas escondidas (rei sumido por destaque etc.)
        val lo = looseMatch(old, g)
        if (lo != null) {
            val lg = lo.grid
            if (lg == null) {
                // so sumiram pecas da vista: nada aconteceu de verdade
                ignored = g
                ignoredResync = false
                ignoredHard = false
                doubt = false
                return null
            }
            settled = lg
            finishChange()
            updateRights()
            saveSnap()
            return lo.ev
        }
        // 2b) Etapa 8c (regra 5): a tela voltou a ser igual a uma posicao boa de antes (ex.: lance desfeito): volto para ela
        if (restoreFromHistory(g)) {
            finishChange()
            return MoveEvent(MoveEvent.STRANGE, -1, -1, "Tela igual a uma posicao anterior: voltei para ela")
        }
        // 3) nao entendi: ignora. A posicao guardada continua valendo (e as setas ficam pausadas).
        ignored = g
        ignoredResync = true
        ignoredHard = false
        val txt = diffText(old, g)
        doubt = true
        return MoveEvent(MoveEvent.STRANGE, -1, -1, txt + " - ignorada")
    }

    // Etapa 8c: a leitura voltou ao normal (ou foi aceita): limpa as marcas de duvida
    private fun finishChange() {
        cand = null
        candCount = 0
        ignored = null
        ignoredResync = false
        ignoredHard = false
        doubt = false
    }

    /** Etapa 8c: true = a tela ficou diferente da posicao guardada e eu nao entendi (as setas esperam). */
    fun doubtful(): Boolean = doubt

    // Etapa 8c: a tela ficou diferente por muitos quadros: adota a tela, mas guarda o tipo das pecas que nao mudaram
    // e nunca deixa um rei sumir (se o rei sumiu da casa e nenhuma peca nova da mesma cor apareceu por perto, ele continua la).
    private fun resync(old: ByteArray, g: ByteArray): MoveEvent? {
        val grid = g.copyOf()
        val nt = ByteArray(64)
        for (i in 0 until 64) {
            if (g[i].toInt() != 0 && g[i] == old[i]) nt[i] = types[i]
        }
        for (i in 0 until 64) {
            if (old[i].toInt() == 0 || types[i].toInt() != PieceRecognizer.KING) continue
            if (g[i].toInt() != 0) continue
            val c = old[i]
            var moved = false
            for (j in 0 until 64) {
                if (g[j] == c && old[j].toInt() == 0 && abs(j / 8 - i / 8) <= 2 && abs(j % 8 - i % 8) <= 2) moved = true
            }
            if (!moved) {
                grid[i] = c
                nt[i] = PieceRecognizer.KING.toByte()
            }
        }
        // Etapa 8c (regra 5): posicao impossivel (pecas demais, dois reis, peao na 1a/8a linha...): nao adota
        if (!plausible(grid, nt)) return null
        settled = grid
        types = nt
        turnKnown = false
        epFile = -1
        epRank = -1
        return MoveEvent(MoveEvent.STRANGE, -1, -1, "Reli o tabuleiro (a tela nao bateu por varios quadros)")
    }

    // Etapa 8c (regra 5): a tela ficou impossivel por muito tempo (ex.: jogo novo): comeca de novo, como na primeira memorizacao
    private fun hardResync(g: ByteArray): MoveEvent {
        settled = g
        types = ByteArray(64)
        resetPosition()
        history.clear()
        seedTypes(g)
        return MoveEvent(MoveEvent.STRANGE, -1, -1, "Reli o tabuleiro do zero (leitura impossivel por muito tempo)")
    }

    // ---------------- Etapa 8c (regras 5 e 8): historico de posicoes boas e pecas duvidosas ----------------

    // A posicao e possivel? (no maximo 16 pecas por cor, 8 peoes, 1 rei, e nenhum peao na 1a ou 8a linha). So olha os tipos que ja conheco.
    private fun plausible(g: ByteArray, t: ByteArray): Boolean {
        val cnt = IntArray(3)
        val pawns = IntArray(3)
        val kings = IntArray(3)
        for (i in 0 until 64) {
            val c = g[i].toInt()
            if (c < 1 || c > 2) continue
            cnt[c]++
            val ty = t[i].toInt()
            if (ty == PieceRecognizer.PAWN) {
                pawns[c]++
                val r = rankOf(i)
                if (r == 0 || r == 7) return false
            }
            if (ty == PieceRecognizer.KING) kings[c]++
        }
        for (c in 1..2) {
            if (cnt[c] > 16 || pawns[c] > 8 || kings[c] > 1) return false
        }
        return true
    }

    // Guarda a posicao atual no historico (so se for possivel). Se a tela e igual a ultima guardada, so atualiza ela.
    private fun saveSnap() {
        val s = settled ?: return
        if (!plausible(s, types)) return
        val last = if (history.isEmpty()) null else history[history.size - 1]
        if (last != null && last.inv == inverted && last.grid.contentEquals(s)) history.removeAt(history.size - 1)
        if (history.size >= HIST_SIZE) history.removeAt(0)
        history.add(Snap(s.copyOf(), types.copyOf(), turn, turnKnown, rights.copyOf(), epFile, epRank, inverted))
    }

    // Se a tela g e igual a uma posicao boa de antes, volta para ela (e esquece as mais novas). true = voltou.
    private fun restoreFromHistory(g: ByteArray): Boolean {
        for (k in history.size - 1 downTo 0) {
            val sn = history[k]
            if (sn.inv != inverted || !sn.grid.contentEquals(g)) continue
            settled = sn.grid.copyOf()
            types = sn.types.copyOf()
            turn = sn.turn
            turnKnown = sn.turnKnown
            for (j in 0 until 4) rights[j] = sn.rights[j]
            epFile = sn.epFile
            epRank = sn.epRank
            inverted = sn.inv
            while (history.size > k + 1) history.removeAt(history.size - 1)
            return true
        }
        return false
    }

    // Regra 8: se o tabuleiro memorizado parece a posicao inicial (ate 2 casas diferentes), ja sei o tipo das pecas que estao no lugar de partida.
    private fun seedTypes(g: ByteArray) {
        var darkTop = 0
        var darkBottom = 0
        for (c in 0 until 8) {
            for (r in 0..1) {
                if (g[r * 8 + c].toInt() == 2) darkTop++
            }
            for (r in 6..7) {
                if (g[r * 8 + c].toInt() == 2) darkBottom++
            }
        }
        if (darkTop == darkBottom) return
        val inv = darkBottom > darkTop
        val back = if (inv) {
            intArrayOf(PieceRecognizer.ROOK, PieceRecognizer.KNIGHT, PieceRecognizer.BISHOP, PieceRecognizer.KING, PieceRecognizer.QUEEN, PieceRecognizer.BISHOP, PieceRecognizer.KNIGHT, PieceRecognizer.ROOK)
        } else {
            intArrayOf(PieceRecognizer.ROOK, PieceRecognizer.KNIGHT, PieceRecognizer.BISHOP, PieceRecognizer.QUEEN, PieceRecognizer.KING, PieceRecognizer.BISHOP, PieceRecognizer.KNIGHT, PieceRecognizer.ROOK)
        }
        val topState = if (inv) 1 else 2
        val botState = if (inv) 2 else 1
        val expState = IntArray(64)
        val expType = IntArray(64)
        var bad = 0
        for (r in 0 until 8) {
            for (c in 0 until 8) {
                val i = r * 8 + c
                if (r <= 1) {
                    expState[i] = topState
                } else if (r >= 6) {
                    expState[i] = botState
                }
                if (r == 0 || r == 7) {
                    expType[i] = back[c]
                } else if (r == 1 || r == 6) {
                    expType[i] = PieceRecognizer.PAWN
                }
                if (g[i].toInt() != expState[i]) bad++
            }
        }
        if (bad > 2) return
        for (i in 0 until 64) {
            if (expState[i] != 0 && g[i].toInt() == expState[i]) types[i] = expType[i].toByte()
        }
    }

    // Regra 8: peca de tipo desconhecido (o reconhecedor tambem nao tem certeza): decide pelas pecas que ja conheco da mesma cor.
    // Conta quantas pecas de cada tipo ainda "faltam" em relacao a posicao inicial e tira os tipos impossiveis naquela casa.
    // So decide quando sobra UM tipo possivel (melhor deixar sem tipo do que chutar errado).
    private fun inferUnknown() {
        val s = settled ?: return
        val init = intArrayOf(0, 8, 2, 2, 2, 1, 1)
        for (c in 1..2) {
            val rem = init.copyOf()
            val unk = ArrayList<Int>()
            val bishopPar = BooleanArray(2)
            for (i in 0 until 64) {
                if (s[i].toInt() != c) continue
                val t = types[i].toInt()
                if (t in 1..6) {
                    rem[t]--
                    if (t == PieceRecognizer.BISHOP) bishopPar[(i / 8 + i % 8) % 2] = true
                } else {
                    unk.add(i)
                }
            }
            if (unk.isEmpty()) continue
            val only = IntArray(unk.size)
            val sole = IntArray(7)
            for (u in 0 until unk.size) {
                val i = unk[u]
                var n = 0
                var which = 0
                for (t in 1..6) {
                    if (rem[t] <= 0) continue
                    if (t == PieceRecognizer.PAWN && (rankOf(i) == 0 || rankOf(i) == 7)) continue
                    if (t == PieceRecognizer.BISHOP && bishopPar[(i / 8 + i % 8) % 2]) continue
                    // se falta o rei e so sobrou esta peca sem tipo, ela e o rei
                    if (t != PieceRecognizer.KING && rem[PieceRecognizer.KING] > 0 && unk.size == 1) continue
                    n++
                    which = t
                }
                if (n == 1) {
                    only[u] = which
                    sole[which]++
                }
            }
            for (u in 0 until unk.size) {
                val t = only[u]
                if (t == 0) continue
                if (sole[t] > rem[t]) continue
                types[unk[u]] = t.toByte()
            }
        }
    }

    // Texto das casas que mudaram (c = peca clara, e = peca escura, . = vazia). Nao mexe em nada.
    private fun diffText(o: ByteArray, n: ByteArray): String {
        val sym = charArrayOf('.', 'c', 'e')
        val sb = StringBuilder()
        var cnt = 0
        for (i in 0 until 64) {
            if (o[i] != n[i]) {
                if (cnt < 6) {
                    if (cnt > 0) sb.append(", ")
                    sb.append(name(i)).append(' ').append(sym[o[i].toInt()]).append('>').append(sym[n[i].toInt()])
                }
                cnt++
            }
        }
        return "Mudanca estranha ($cnt casas: $sb)"
    }

    // ---------------- posicao completa (Etapa 4) ----------------

    // Chamado quando o tabuleiro e memorizado: vez das brancas (chute), todos os roques possiveis ate provar o contrario
    private fun resetPosition() {
        turn = 1
        turnKnown = false
        for (k in 0 until 4) rights[k] = true
        epFile = -1
        epRank = -1
        updateRights()
    }

    // Um direito de roque se perde para sempre quando o rei ou a torre da casa de origem nao esta mais la.
    // So olha a COR da casa (nao depende do reconhecedor de pecas).
    private fun updateRights() {
        val g = settled ?: return
        for (k in 0 until 4) {
            if (!rights[k]) continue
            val color = if (k < 2) 1 else 2
            val rank = if (k < 2) 0 else 7
            val rookFile = if (k % 2 == 0) 7 else 0
            if (g[sq(4, rank)].toInt() != color || g[sq(rookFile, rank)].toInt() != color) rights[k] = false
        }
    }

    // Depois de um lance: passa a vez e marca o en passant (so se um peao inimigo esta do lado)
    private fun trackPosition(o: ByteArray, from: Int, to: Int, color: Int, t: Int, verdict: Int) {
        turn = if (color == 1) 2 else 1
        turnKnown = true
        epFile = -1
        epRank = -1
        if (t == PieceRecognizer.PAWN && verdict == MoveEvent.V_OK &&
            abs(to / 8 - from / 8) == 2 && to % 8 == from % 8
        ) {
            val enemy = 3 - color
            var adj = false
            for (dc in intArrayOf(-1, 1)) {
                val c = to % 8 + dc
                if (c < 0 || c > 7) continue
                val j = (to / 8) * 8 + c
                val tj = types[j].toInt()
                if (o[j].toInt() == enemy && (tj == PieceRecognizer.PAWN || tj !in 1..6)) adj = true
            }
            if (adj) {
                val mid = ((from / 8 + to / 8) / 2) * 8 + from % 8
                epFile = fileOf(mid)
                epRank = rankOf(mid)
            }
        }
    }

    // Foto da posicao atual, ou null se o tabuleiro ainda nao foi memorizado
    fun position(): Position? {
        val s = settled ?: return null
        val sb = StringBuilder()
        if (rights[0]) sb.append('K')
        if (rights[1]) sb.append('Q')
        if (rights[2]) sb.append('k')
        if (rights[3]) sb.append('q')
        val castle = if (sb.isEmpty()) "-" else sb.toString()
        val ep = if (epFile >= 0) "" + ('a' + epFile) + (epRank + 1) else "-"
        return Position(s.copyOf(), types.copyOf(), turn, turnKnown, castle, ep, inverted)
    }

    // Move o tipo da peca junto com o lance (en passant tambem tira o peao capturado)
    private fun applyMove(from: Int, to: Int, ep: Int) {
        types[to] = types[from]
        types[from] = 0
        if (ep == 1) types[(from / 8) * 8 + (to % 8)] = 0
    }

    /**
     * O reconhecedor diz o tipo de cada casa (rec). So corrige quando o tabuleiro esta igual ao memorizado.
     * Casa que o reconhecedor nao tem certeza (0 ou 7) fica com o tipo acompanhado.
     * Devolve quantas casas tinham um tipo diferente e foram corrigidas.
     */
    fun syncTypes(g: ByteArray, rec: ByteArray): Int {
        val s = settled ?: return 0
        // Etapa 8c: pode haver pecas escondidas (guardadas na posicao, mas a tela mostra vazio): essas casas nao sao corrigidas
        var hid = 0
        for (i in 0 until 64) {
            if (s[i] == g[i]) continue
            if (s[i].toInt() != 0 && g[i].toInt() == 0) {
                hid++
                continue
            }
            return 0
        }
        if (hid > MAX_HIDDEN) return 0
        val before = types.copyOf()
        var fixed = 0
        for (i in 0 until 64) {
            if (s[i].toInt() == 0) {
                types[i] = 0
                continue
            }
            if (g[i].toInt() == 0) continue
            val r = rec[i].toInt()
            if (r in 1..6 && r != types[i].toInt()) {
                // Etapa 8c: o rei guardado nao vira outra peca por causa de uma leitura, e nao nasce um segundo rei da mesma cor
                if (types[i].toInt() == PieceRecognizer.KING) continue
                if (r == PieceRecognizer.KING && hasKing(s[i].toInt())) continue
                if (types[i].toInt() in 1..6) fixed++
                types[i] = r.toByte()
            }
        }
        // Etapa 8c (regra 8): pecas sem tipo que o reconhecedor tambem nao entendeu: decide pela posicao guardada (so sem pecas escondidas)
        if (hid == 0) inferUnknown()
        // Etapa 8c (regra 5): se os tipos ficaram impossiveis (ex.: 9 peoes), desfaz
        if (!plausible(s, types)) {
            types = before
            return 0
        }
        if (!before.contentEquals(types)) saveSnap()
        return fixed
    }

    private fun hasKing(color: Int): Boolean {
        val s = settled ?: return false
        for (i in 0 until 64) {
            if (s[i].toInt() == color && types[i].toInt() == PieceRecognizer.KING) return true
        }
        return false
    }

    private fun rot180(a: ByteArray): ByteArray {
        val o = ByteArray(64)
        for (i in 0 until 64) o[i] = a[63 - i]
        return o
    }

    // ---------------- regras de cada peca (Etapa 3) ----------------

    // Para onde o peao anda na tela: -1 = pra cima (linha diminui), 1 = pra baixo.
    // Peca clara (1) anda pra cima quando o tabuleiro e normal; peca escura (2) anda pra cima quando e invertido.
    private fun forwardDir(color: Int): Int {
        val upIsForward = (color == 1) != inverted
        return if (upIsForward) -1 else 1
    }

    private fun sgn(v: Int): Int {
        if (v > 0) return 1
        if (v < 0) return -1
        return 0
    }

    // Casas entre f e d (sem contar as duas) estao vazias? So vale para linha reta ou diagonal.
    private fun pathClear(g: ByteArray, f: Int, d: Int): Boolean {
        val stepR = sgn(d / 8 - f / 8)
        val stepC = sgn(d % 8 - f % 8)
        var r = f / 8 + stepR
        var c = f % 8 + stepC
        while (r != d / 8 || c != d % 8) {
            if (g[r * 8 + c].toInt() != 0) return false
            r += stepR
            c += stepC
        }
        return true
    }

    // O lance f -> d e possivel para uma peca do tipo t e cor color? g = tabuleiro ANTES do lance.
    private fun geomOk(t: Int, color: Int, f: Int, d: Int, capture: Boolean, ep: Boolean, g: ByteArray): Boolean {
        val dr = d / 8 - f / 8
        val dc = d % 8 - f % 8
        val ar = abs(dr)
        val ac = abs(dc)
        if (ar == 0 && ac == 0) return false
        if (ep && t != PieceRecognizer.PAWN) return false
        if (t == PieceRecognizer.PAWN) {
            val dir = forwardDir(color)
            val step = dr * dir
            if (ac == 0) {
                if (capture) return false
                if (step == 1) return true
                if (step == 2) {
                    val home = if (dir == -1) 6 else 1
                    if (f / 8 != home) return false
                    return g[(f / 8 + dir) * 8 + f % 8].toInt() == 0
                }
                return false
            }
            if (ac == 1 && step == 1) return capture || ep
            return false
        }
        if (t == PieceRecognizer.ROOK) return (ar == 0 || ac == 0) && pathClear(g, f, d)
        if (t == PieceRecognizer.KNIGHT) return (ar == 1 && ac == 2) || (ar == 2 && ac == 1)
        if (t == PieceRecognizer.BISHOP) return ar == ac && pathClear(g, f, d)
        if (t == PieceRecognizer.QUEEN) return (ar == 0 || ac == 0 || ar == ac) && pathClear(g, f, d)
        if (t == PieceRecognizer.KING) return ar <= 1 && ac <= 1
        return false
    }

    // ---------------- descobrir o lance ----------------

    // Se so mudou um lance simples, devolve (origem, destino, 1 se for en passant)
    private fun moveBetween(o: ByteArray, n: ByteArray): IntArray? {
        val ch = ArrayList<Int>()
        for (i in 0 until 64) {
            if (o[i] != n[i]) ch.add(i)
        }
        val em = ArrayList<Int>()
        val fi = ArrayList<Int>()
        for (i in ch) {
            if (o[i].toInt() != 0 && n[i].toInt() == 0) em.add(i)
            if (n[i].toInt() != 0) fi.add(i)
        }
        if (ch.size == 2 && em.size == 1 && fi.size == 1) {
            return intArrayOf(em[0], fi[0], 0)
        }
        if (ch.size == 3 && em.size == 2 && fi.size == 1 && o[fi[0]].toInt() == 0) {
            val to = fi[0]
            var from = -1
            var cap = -1
            var cnt = 0
            for (i in em) {
                if (i % 8 != to % 8) {
                    from = i
                    cnt++
                } else {
                    cap = i
                }
            }
            if (cnt == 1 && cap >= 0) {
                // en passant: o peao anda 1 na diagonal e o peao capturado fica na linha de origem, coluna de destino
                val sameRow = from / 8 == cap / 8
                val diag = abs(from % 8 - to % 8) == 1 && abs(from / 8 - to / 8) == 1
                if (sameRow && diag && o[cap] != n[to]) return intArrayOf(from, to, 1)
            }
        }
        return null
    }

    // Se mudou um roque, devolve (rei origem, rei destino, torre origem, torre destino)
    private fun castleBetween(o: ByteArray, n: ByteArray): IntArray? {
        val em = ArrayList<Int>()
        val fi = ArrayList<Int>()
        var changed = 0
        for (i in 0 until 64) {
            if (o[i] == n[i]) continue
            changed++
            if (o[i].toInt() != 0 && n[i].toInt() == 0) {
                em.add(i)
            } else if (o[i].toInt() == 0 && n[i].toInt() != 0) {
                fi.add(i)
            } else {
                return null
            }
        }
        if (changed != 4 || em.size != 2 || fi.size != 2) return null
        val row = em[0] / 8
        if (row != 0 && row != 7) return null
        if (em[1] / 8 != row || fi[0] / 8 != row || fi[1] / 8 != row) return null
        // O rei sai da coluna dele (4 no tabuleiro normal, 3 no invertido) e anda 2 casas
        val homeCol = if (inverted) 3 else 4
        var found: IntArray? = null
        var count = 0
        for (e in em) {
            for (f in fi) {
                if (e % 8 != homeCol) continue
                if (abs(e % 8 - f % 8) != 2) continue
                val e2 = if (e == em[0]) em[1] else em[0]
                val f2 = if (f == fi[0]) fi[1] else fi[0]
                // a torre termina entre a origem e o destino do rei
                if ((f2 % 8) * 2 != e % 8 + f % 8) continue
                if (o[e] != n[f] || o[e2] != n[f2] || o[e] != o[e2]) continue
                // nao pode ter peca entre o rei e a torre
                val lo = min(e % 8, e2 % 8) + 1
                val hi = max(e % 8, e2 % 8) - 1
                var clear = true
                for (c in lo..hi) {
                    if (o[row * 8 + c].toInt() != 0) clear = false
                }
                if (!clear) continue
                found = intArrayOf(e, f, e2, f2)
                count++
            }
        }
        return if (count == 1) found else null
    }

    // Monta o evento de um lance simples: confere com o tipo da peca e marca en passant e promocao
    private fun buildMove(o: ByteArray, m: IntArray, flipToo: Boolean): MoveEvent {
        val from = m[0]
        val to = m[1]
        val ep = m[2] == 1
        val capture = o[to].toInt() != 0
        val color = o[from].toInt()
        var t = types[from].toInt()
        if (ep && t !in 1..6) {
            // en passant so existe para peao
            t = PieceRecognizer.PAWN
            types[from] = PieceRecognizer.PAWN.toByte()
        }
        var verdict = MoveEvent.V_UNKNOWN
        var special = if (ep) MoveEvent.EN_PASSANT else MoveEvent.NONE
        if (t in 1..6) {
            if (geomOk(t, color, from, to, capture, ep, o)) {
                verdict = MoveEvent.V_OK
                if (t == PieceRecognizer.PAWN) {
                    val last = if (forwardDir(color) == -1) 0 else 7
                    if (to / 8 == last) special = MoveEvent.PROMOTION
                }
            } else {
                verdict = MoveEvent.V_BAD
            }
        }
        val tn = typeName(t)
        val head = if (tn.isEmpty()) "Lance: " else "$tn "
        val sep = if (capture || ep) " x " else " -> "
        var text = head + name(from) + sep + name(to)
        if (ep) text += " (en passant)"
        if (special == MoveEvent.PROMOTION) text += " (promocao)"
        if (verdict == MoveEvent.V_UNKNOWN) text += " (nao conferi)"
        if (verdict == MoveEvent.V_BAD) text += " - NAO COMBINA com $tn"
        if (turnKnown && color != turn) text += " (fora da vez)"
        trackPosition(o, from, to, color, t, verdict)

        applyMove(from, to, if (ep) 1 else 0)
        // peca promovida ou lance estranho: o tipo novo e desconhecido ate o reconhecedor ler
        if (verdict == MoveEvent.V_BAD || special == MoveEvent.PROMOTION) types[to] = 0
        if (flipToo) {
            text += " (e tabuleiro invertido)"
            types = rot180(types)
            inverted = !inverted
        }
        val kind = if (flipToo) MoveEvent.MOVE_FLIP else MoveEvent.MOVE
        return MoveEvent(kind, from, to, text, special, verdict)
    }

    // Monta o evento de um roque (from/to = casas do rei)
    private fun buildCastle(c: IntArray, flipToo: Boolean, color: Int): MoveEvent {
        turn = if (color == 1) 2 else 1
        turnKnown = true
        epFile = -1
        epRank = -1
        val kf = c[0]
        val kt = c[1]
        val rf = c[2]
        val rt = c[3]
        val longSide = abs(rf % 8 - kf % 8) != 3
        var text = (if (longSide) "Roque grande: " else "Roque pequeno: ") + name(kf) + " -> " + name(kt)
        types[kf] = 0
        types[rf] = 0
        types[kt] = PieceRecognizer.KING.toByte()
        types[rt] = PieceRecognizer.ROOK.toByte()
        if (flipToo) {
            text += " (e tabuleiro invertido)"
            types = rot180(types)
            inverted = !inverted
        }
        val kind = if (flipToo) MoveEvent.MOVE_FLIP else MoveEvent.MOVE
        return MoveEvent(kind, kf, kt, text, MoveEvent.CASTLE, MoveEvent.V_OK)
    }

    // Etapa 8c: so devolve um evento se a mudanca e um lance LEGAL (ou roque, ou inversao do tabuleiro).
    // null = nao entendi; nesse caso nada e alterado (nem a posicao guardada, nem os tipos das pecas).
    private fun describe(o: ByteArray, n: ByteArray): MoveEvent? {
        if (n.contentEquals(rot180(o))) {
            types = rot180(types)
            inverted = !inverted
            return MoveEvent(MoveEvent.FLIP, -1, -1, "Tabuleiro invertido")
        }
        val m = moveBetween(o, n)
        if (m != null && moveAllowed(o, n, m)) return buildMove(o, m, false)
        val c = castleBetween(o, n)
        if (c != null && legalCheck(o, c[0], c[1], o[c[0]].toInt())) return buildCastle(c, false, o[c[0]].toInt())
        val rn = rot180(n)
        val m2 = moveBetween(o, rn)
        if (m2 != null && moveAllowed(o, rn, m2)) return buildMove(o, m2, true)
        val c2 = castleBetween(o, rn)
        if (c2 != null && legalCheck(o, c2[0], c2[1], o[c2[0]].toInt())) return buildCastle(c2, true, o[c2[0]].toInt())
        return null
    }

    // ---------------- Etapa 8c: so aceita o que as regras do xadrez permitem ----------------

    private class Loose(val ev: MoveEvent?, val grid: ByteArray?)

    private class Best {
        var cost = 1000
        var plies = 0
        var m1 = 0
        var m2 = 0
        var side1 = 0
        var hidden = 0
        var key = ""
        var ambiguous = false
        var pos: ChessPos? = null
    }

    // Casa da tela (0..63) -> casa em nomes de xadrez (linha*8 + coluna, a1 = 0), e o caminho de volta
    private fun chessIdx(i: Int): Int = rankOf(i) * 8 + fileOf(i)

    private fun scr(ci: Int): Int = sq(ci % 8, ci / 8)

    // Posicao para as regras de xadrez, a partir do que foi guardado. null se algum tipo ainda e desconhecido ou nao ha um rei de cada cor.
    private fun chessPosFor(g: ByteArray, side: Int): ChessPos? {
        val b = IntArray(64)
        var wk = 0
        var bk = 0
        for (i in 0 until 64) {
            val c = g[i].toInt()
            if (c == 0) continue
            val t = types[i].toInt()
            if (t !in 1..6) return null
            b[chessIdx(i)] = if (c == 1) t else -t
            if (t == PieceRecognizer.KING) {
                if (c == 1) wk++ else bk++
            }
        }
        if (wk != 1 || bk != 1) return null
        var castle = 0
        if (rights[0]) castle = castle or 1
        if (rights[1]) castle = castle or 2
        if (rights[2]) castle = castle or 4
        if (rights[3]) castle = castle or 8
        val ep = if (epFile >= 0) epRank * 8 + epFile else -1
        return ChessPos(b, side, castle, ep)
    }

    // O lance from -> to e legal para a cor color (1 = claras, 2 = escuras)? Se nao da para conferir (tipos desconhecidos), deixa passar.
    private fun legalCheck(o: ByteArray, from: Int, to: Int, color: Int): Boolean {
        val cp = chessPosFor(o, if (color == 1) 1 else -1) ?: return true
        val mv = IntArray(256)
        val cnt = Chess.legal(cp, mv)
        val f = chessIdx(from)
        val t = chessIdx(to)
        for (k in 0 until cnt) {
            if (Chess.mFrom(mv[k]) == f && Chess.mTo(mv[k]) == t) return true
        }
        return false
    }

    // Lance simples achado por moveBetween: a peca que chegou tem a cor de quem saiu, combina com o tipo e e legal.
    private fun moveAllowed(o: ByteArray, n: ByteArray, m: IntArray): Boolean {
        val from = m[0]
        val to = m[1]
        val color = o[from].toInt()
        if (color == 0 || n[to].toInt() != color) return false
        if (m[2] == 1) return true // en passant: confere so a forma
        val t = types[from].toInt()
        val capture = o[to].toInt() != 0
        if (t in 1..6 && !geomOk(t, color, from, to, capture, false, o)) return false
        return legalCheck(o, from, to, color)
    }

    private fun toScreenGrid(b: IntArray): ByteArray {
        val g = ByteArray(64)
        for (i in 0 until 64) {
            val v = b[chessIdx(i)]
            g[i] = (if (v > 0) 1 else if (v < 0) 2 else 0).toByte()
        }
        return g
    }

    // Compara o tabuleiro das regras (b) com a leitura da tela (n).
    // Devolve quantas pecas de b NAO aparecem na tela (escondidas), ou -1 se a tela mostra algo que b nao tem ou escondeu pecas demais.
    private fun hiddenCount(b: IntArray, n: ByteArray): Int {
        var hidden = 0
        for (i in 0 until 64) {
            val v = b[chessIdx(i)]
            val c = if (v > 0) 1 else if (v < 0) 2 else 0
            val s = n[i].toInt()
            if (c == s) continue
            if (c != 0 && s == 0) {
                hidden++
                if (hidden > MAX_HIDDEN) return -1
            } else {
                return -1
            }
        }
        return hidden
    }

    private fun consider(best: Best, plies: Int, m1: Int, m2: Int, side1: Int, hidden: Int, penalty: Int, pos: ChessPos) {
        val cost = plies + 2 * hidden + penalty
        if (cost > best.cost) return
        val sb = StringBuilder()
        for (v in pos.b) sb.append((v + 8).toChar())
        sb.append(pos.side)
        val key = sb.toString()
        if (cost < best.cost) {
            best.cost = cost
            best.plies = plies
            best.m1 = m1
            best.m2 = m2
            best.side1 = side1
            best.hidden = hidden
            best.key = key
            best.pos = pos
            best.ambiguous = false
            return
        }
        if (key != best.key) best.ambiguous = true
    }

    // Aplica um lance das regras (Chess) no acompanhamento: atualiza tipos, vez, roque e en passant. color = 1 claras, 2 escuras.
    private fun playChessMove(cur: ByteArray, m: Int, color: Int): MoveEvent {
        val fc = Chess.mFrom(m)
        val tc = Chess.mTo(m)
        if (Chess.mFlag(m) == Chess.F_CASTLE) {
            val rf = if (tc > fc) fc + 3 else fc - 4
            val rt = if (tc > fc) fc + 1 else fc - 1
            return buildCastle(intArrayOf(scr(fc), scr(tc), scr(rf), scr(rt)), false, color)
        }
        val ep = if (Chess.mFlag(m) == Chess.F_EP) 1 else 0
        return buildMove(cur, intArrayOf(scr(fc), scr(tc), ep), false)
    }

    /**
     * Etapa 8c: tenta explicar a leitura n como NADA, UM ou DOIS lances legais a partir da posicao guardada o,
     * aceitando que ate MAX_HIDDEN pecas estejam escondidas (a tela mostra a casa vazia, por exemplo rei com destaque).
     * Devolve null se nada explica (ou se ha duas explicacoes diferentes). Se so sumiram pecas da vista, devolve Loose(null, null).
     */
    private fun looseMatch(o: ByteArray, n: ByteArray): Loose? {
        val cp0 = chessPosFor(o, 1) ?: return null
        val turnSide = if (turn == 1) 1 else -1
        val epIdx = if (epFile >= 0) epRank * 8 + epFile else -1
        val best = Best()

        val h0 = hiddenCount(cp0.b, n)
        if (h0 > 0) consider(best, 0, 0, 0, 0, h0, 0, cp0)

        val buf1 = IntArray(256)
        val buf2 = IntArray(256)
        val sides = intArrayOf(turnSide, -turnSide)
        for (s1 in sides) {
            val pen = if (s1 == turnSide) 0 else 1
            val cs = ChessPos(cp0.b, s1, cp0.castle, if (s1 == turnSide) epIdx else -1)
            val k1 = Chess.legal(cs, buf1)
            for (a in 0 until k1) {
                val m1 = buf1[a]
                val p1 = Chess.make(cs, m1)
                val h1 = hiddenCount(p1.b, n)
                if (h1 >= 0) consider(best, 1, m1, 0, s1, h1, pen, p1)
                val k2 = Chess.legal(p1, buf2)
                for (c in 0 until k2) {
                    val m2 = buf2[c]
                    val p2 = Chess.make(p1, m2)
                    val h2 = hiddenCount(p2.b, n)
                    if (h2 >= 0) consider(best, 2, m1, m2, s1, h2, pen, p2)
                }
            }
        }

        val bp = best.pos
        if (bp == null || best.ambiguous) return null
        if (best.plies == 0) return Loose(null, null)

        val first = ChessPos(cp0.b, best.side1, cp0.castle, if (best.side1 == turnSide) epIdx else -1)
        val color1 = if (best.side1 == 1) 1 else 2
        val ev1 = playChessMove(o, best.m1, color1)
        var last = ev1
        var text = ev1.text
        if (best.plies == 2) {
            val mid = toScreenGrid(Chess.make(first, best.m1).b)
            val ev2 = playChessMove(mid, best.m2, 3 - color1)
            last = ev2
            text = "2 lances: " + ev1.text + " / " + ev2.text
        }
        if (best.hidden > 0) text += " [" + best.hidden + " peca(s) escondida(s)]"
        val ev = MoveEvent(MoveEvent.MOVE, last.from, last.to, text, last.special, last.verdict)
        return Loose(ev, toScreenGrid(bp.b))
    }

}
