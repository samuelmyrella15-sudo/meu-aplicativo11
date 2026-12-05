package com.setazumbi.app

import android.content.Context
import kotlin.math.abs
import kotlin.math.max

/** Resultado de ler as pecas do tabuleiro. types: por casa (0..63), 0 = vazia, 1..6 = tipo, 7 = nao sei. */
class Reading(val types: ByteArray, val ok: Int, val unsure: Int, val total: Int, val hasModels: Boolean)

/**
 * Aprende a silhueta de cada tipo de peca na posicao inicial e depois reconhece as pecas pela silhueta.
 * Um modelo por (tema, cor, tipo). Cor: 0 = clara, 1 = escura. Modelos ficam em SharedPreferences "pieces".
 */
class PieceRecognizer(ctx: Context) {

    companion object {
        const val PAWN = 1
        const val ROOK = 2
        const val KNIGHT = 3
        const val BISHOP = 4
        const val QUEEN = 5
        const val KING = 6
        const val UNSURE = 7

        private const val CELLS = 256
        private const val THEMES = 2
        private const val MAX_BAD = 2
        private const val MARGIN = 0.05f
        private const val MAX_DIST = 0.55f
        private const val MIN_AREA = 8f
    }

    private val prefs = ctx.getSharedPreferences("pieces", Context.MODE_PRIVATE)
    private val models = arrayOfNulls<FloatArray>(THEMES * 2 * 7)

    init {
        for (i in models.indices) {
            val s = prefs.getString("m$i", null)
            if (s != null && s.length == CELLS) models[i] = decode(s)
        }
    }

    private fun slot(theme: Int, color: Int, type: Int): Int = (theme * 2 + color) * 7 + type

    private fun encode(m: FloatArray): String {
        val sb = StringBuilder()
        for (v in m) {
            if (v < 0f) {
                sb.append('x')
            } else {
                sb.append(('0'.code + Math.round(v * 9f)).toChar())
            }
        }
        return sb.toString()
    }

    private fun decode(s: String): FloatArray {
        val m = FloatArray(CELLS)
        for (k in 0 until CELLS) {
            val c = s[k]
            m[k] = if (c == 'x') -1f else (c - '0') / 9f
        }
        return m
    }

    private fun save(i: Int) {
        val m = models[i]
        val e = prefs.edit()
        if (m == null) {
            e.remove("m$i")
        } else {
            e.putString("m$i", encode(m))
        }
        e.apply()
    }

    /** Apaga todos os modelos (memoria e arquivo). */
    fun clear() {
        for (i in models.indices) models[i] = null
        prefs.edit().clear().apply()
    }

    fun hasModels(theme: Int): Boolean {
        if (theme < 0 || theme >= THEMES) return false
        for (color in 0..1) {
            for (t in 1..6) {
                if (models[slot(theme, color, t)] != null) return true
            }
        }
        return false
    }

    /**
     * Aprende os modelos se o grid parece a posicao inicial (ate 2 casas diferentes, p.ex. as brancas ja jogaram).
     * grid: 0 vazia, 1 clara, 2 escura (linha*8+coluna, linha 0 = topo da tela). sil: 256 valores por casa.
     * Devolve um texto para a notificacao.
     */
    fun learn(grid: ByteArray, sil: ByteArray, theme: Int): String {
        if (theme < 0 || theme >= THEMES) return "Nao aprendi: tema desconhecido"
        var darkBottom = 0
        var darkTop = 0
        for (c in 0 until 8) {
            for (r in 6..7) {
                if (grid[r * 8 + c].toInt() == 2) darkBottom++
            }
            for (r in 0..1) {
                if (grid[r * 8 + c].toInt() == 2) darkTop++
            }
        }
        if (darkBottom == darkTop) return "Nao aprendi: nao parece a posicao inicial"
        val inverted = darkBottom > darkTop
        val back = if (inverted) {
            intArrayOf(ROOK, KNIGHT, BISHOP, KING, QUEEN, BISHOP, KNIGHT, ROOK)
        } else {
            intArrayOf(ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK)
        }
        val topState = if (inverted) 1 else 2
        val botState = if (inverted) 2 else 1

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
                    expType[i] = PAWN
                }
                if (grid[i].toInt() != expState[i]) bad++
            }
        }
        if (bad > MAX_BAD) return "Nao aprendi: nao parece a posicao inicial ($bad casas diferentes)"

        val sum = Array(14) { FloatArray(CELLS) }
        val cnt = Array(14) { IntArray(CELLS) }
        val copies = IntArray(14)
        var used = 0
        for (i in 0 until 64) {
            val st = grid[i].toInt()
            if (st == 0 || st != expState[i]) continue
            val color = if (st == 1) 0 else 1
            val k0 = color * 7 + expType[i]
            val base = i * CELLS
            for (k in 0 until CELLS) {
                val v = sil[base + k].toInt()
                if (v != 2) {
                    sum[k0][k] += v.toFloat()
                    cnt[k0][k]++
                }
            }
            copies[k0]++
            used++
        }
        for (color in 0..1) {
            for (t in 1..6) {
                val k0 = color * 7 + t
                if (copies[k0] == 0) continue
                val m = FloatArray(CELLS) { k -> if (cnt[k0][k] > 0) sum[k0][k] / cnt[k0][k] else -1f }
                val sl = slot(theme, color, t)
                models[sl] = m
                save(sl)
            }
        }
        val kind = if (inverted) "tabuleiro invertido" else "tabuleiro normal"
        return "Modelos aprendidos: $used pecas ($kind)"
    }

    private fun distance(sil: ByteArray, base: Int, m: FloatArray): Float {
        var diff = 0f
        var area = 0f
        for (k in 0 until CELLS) {
            val v = sil[base + k].toInt()
            val mv = m[k]
            if (v == 2 || mv < 0f) continue
            diff += abs(v - mv)
            area += max(v.toFloat(), mv)
        }
        if (area < MIN_AREA) return 9f
        return diff / area
    }

    /** Compara a silhueta de cada casa ocupada com os modelos da mesma cor e tema. So diagnostico. */
    fun read(grid: ByteArray, sil: ByteArray, theme: Int): Reading {
        val types = ByteArray(64)
        var ok = 0
        var unsure = 0
        var total = 0
        val has = hasModels(theme)
        if (has) {
            for (sq in 0 until 64) {
                val st = grid[sq].toInt()
                if (st == 0) continue
                total++
                val color = if (st == 1) 0 else 1
                var best = 9f
                var second = 9f
                var bestT = 0
                val base = sq * CELLS
                for (t in 1..6) {
                    val m = models[slot(theme, color, t)] ?: continue
                    val d = distance(sil, base, m)
                    if (d < best) {
                        second = best
                        best = d
                        bestT = t
                    } else if (d < second) {
                        second = d
                    }
                }
                if (bestT == 0 || best > MAX_DIST || second - best < MARGIN) {
                    types[sq] = UNSURE.toByte()
                    unsure++
                } else {
                    types[sq] = bestT.toByte()
                    ok++
                }
            }
        }
        return Reading(types, ok, unsure, total, has)
    }
}
