package com.setazumbi.app

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** cor: 0 = vermelho (seta marrom), 1 = azul (seta azul). col/row = casa na tela (0..7, de cima pra baixo). */
data class Dot(val cor: Int, val col: Int, val row: Int)

/** grid: 64 casas (linha*8+coluna). 0 = vazia, 1 = peca clara, 2 = peca escura. */
/** board = [esquerda, topo, largura da casa, altura da casa] em pixels da captura. */
/** theme = indice do tema (0 bege/marrom, 1 creme/verde, -1 = nenhum). */
/** sil = silhueta de cada casa com peca: 16x16 por casa (indice casa*256 + linha*16 + coluna). 0 = fundo, 1 = peca, 2 = desconhecido (coberto por seta). Casa vazia fica toda 0. */
/** silCount = quantas casas tem silhueta. */
class Detection(
    val boardFound: Boolean,
    val dots: List<Dot>,
    val grid: ByteArray?,
    val board: FloatArray?,
    val theme: Int = -1,
    val sil: ByteArray? = null,
    val silCount: Int = 0,
    val sig: IntArray? = null,
    /** Etapa 2 (pos-8c): casas com fundo amarelo (destaque do ultimo lance), indice linha*8+coluna na tela. */
    val hl: BooleanArray? = null
)

object ArrowDetector {

    const val COLS = 8

    private const val TOL = 18
    private const val PULL = 0.15
    private const val MIN_ELONG = 3.0

    /** Silhueta por casa: SIL x SIL celulas na regiao de 10% a 90% da casa. */
    const val SIL = 16
    private const val SIL_DIFF = 18

    val THEME_NAMES = arrayOf("bege e marrom", "creme e verde")

    // Temas de tabuleiro: casa clara (R,G,B) e casa escura (R,G,B)
    private val THEMES = arrayOf(
        intArrayOf(240, 217, 183, 181, 135, 99),  // bege e marrom (jogo de voces)
        intArrayOf(236, 236, 208, 114, 149, 81)   // creme e verde (Brilliant)
    )

    private class Tip(val x: Double, val y: Double, val dx: Double, val dy: Double)

    // Etapa 2 (pos-8c): fundo amarelo do destaque do ultimo lance (Brilliant: 247,247,114 na casa clara e 199,213,63 na escura)
    private fun isYellow(r: Int, g: Int, b: Int): Boolean {
        return r >= 140 && g >= 150 && b <= 140 && (r + g) / 2 - b >= 70 && abs(r - g) <= 50
    }

    private fun near(r: Int, g: Int, b: Int, t: IntArray, k: Int): Boolean {
        return abs(r - t[3 * k]) <= TOL && abs(g - t[3 * k + 1]) <= TOL && abs(b - t[3 * k + 2]) <= TOL
    }

    // 0 = outro, 1 = casa clara, 2 = casa escura, 3 = seta azul, 4 = seta marrom
    private fun classify(r: Int, g: Int, b: Int, th: IntArray): Int {
        val avg = (r + g + b) / 3
        if (near(r, g, b, th, 0)) return 1
        if (near(r, g, b, th, 1)) return 2
        if (avg < 70 || avg > 235) return 0
        if (b >= r + 2 && b >= g + 3) return 3
        if (r >= g && g >= b - 4 && r - b >= 10) return 4
        return 0
    }

    private fun erode(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val o = BooleanArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                if (m[i] && m[i - 1] && m[i + 1] && m[i - w] && m[i + w] &&
                    m[i - w - 1] && m[i - w + 1] && m[i + w - 1] && m[i + w + 1]
                ) {
                    o[i] = true
                }
            }
        }
        return o
    }

    private fun dilate(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val o = BooleanArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                if (!m[i]) continue
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val nx = x + dx
                        val ny = y + dy
                        if (nx >= 0 && ny >= 0 && nx < w && ny < h) o[ny * w + nx] = true
                    }
                }
            }
        }
        return o
    }

    private fun components(m: BooleanArray, w: Int, h: Int, minArea: Int): List<IntArray> {
        val out = ArrayList<IntArray>()
        var cnt = 0
        for (v in m) {
            if (v) cnt++
        }
        if (cnt < minArea) return out
        val total = w * h
        val visited = BooleanArray(total)
        val stack = IntArray(cnt)
        val buf = IntArray(cnt)
        for (start in 0 until total) {
            if (!m[start] || visited[start]) continue
            var sp = 0
            var n = 0
            stack[sp++] = start
            visited[start] = true
            while (sp > 0) {
                val p = stack[--sp]
                buf[n++] = p
                val px = p % w
                val py = p / w
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = px + dx
                        val ny = py + dy
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                        val q = ny * w + nx
                        if (m[q] && !visited[q]) {
                            visited[q] = true
                            stack[sp++] = q
                        }
                    }
                }
            }
            if (n >= minArea) out.add(buf.copyOf(n))
        }
        return out
    }

    // Descobre se a forma e uma seta e acha a ponta e a direcao
    private fun analyze(pts: IntArray, w: Int, s: Float): Tip? {
        val n = pts.size
        var sx = 0.0
        var sy = 0.0
        for (p in pts) {
            sx += (p % w).toDouble()
            sy += (p / w).toDouble()
        }
        val cx = sx / n
        val cy = sy / n
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (p in pts) {
            val dx = (p % w) - cx
            val dy = (p / w) - cy
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        val a = sxx / n
        val b = syy / n
        val c = sxy / n
        val half = (a + b) / 2
        val diff = sqrt(((a - b) / 2) * ((a - b) / 2) + c * c)
        val l1 = half + diff
        val l2 = half - diff
        val ratio = if (l2 < 1e-6) 1e9 else l1 / l2
        if (ratio < MIN_ELONG) return null

        val theta = 0.5 * atan2(2 * c, a - b)
        val ux = cos(theta)
        val uy = sin(theta)

        val projs = DoubleArray(n)
        var minP = Double.MAX_VALUE
        var maxP = -Double.MAX_VALUE
        for (i in 0 until n) {
            val p = pts[i]
            val t = ((p % w) - cx) * ux + ((p / w) - cy) * uy
            projs[i] = t
            if (t < minP) minP = t
            if (t > maxP) maxP = t
        }
        val len = maxP - minP
        if (len < 0.5 * s) return null

        // A ponta fica do lado mais largo (a "cabeca" da seta)
        val bins = 12
        val count = IntArray(bins)
        for (t in projs) {
            var k = ((t - minP) / len * bins).toInt()
            if (k >= bins) k = bins - 1
            if (k < 0) k = 0
            count[k]++
        }
        var widest = 0
        for (i in 1 until bins) {
            if (count[i] > count[widest]) widest = i
        }
        val tipAtMax = widest >= bins / 2
        val tipT = if (tipAtMax) maxP else minP
        val dirX = if (tipAtMax) ux else -ux
        val dirY = if (tipAtMax) uy else -uy
        return Tip(cx + ux * tipT + 0.5, cy + uy * tipT + 0.5, dirX, dirY)
    }

    // Etapa 7: extraMask = pixels (w*h) das setas que o PROPRIO app desenha por cima do jogo; eles nao contam (nem como seta, nem como peca)
    fun detect(buf: ByteBuffer, w: Int, h: Int, rowStride: Int, pixelStride: Int, extraMask: BooleanArray? = null): Detection {
        val none = Detection(false, emptyList(), null, null)
        val total = w * h

        // Le a imagem
        val px = IntArray(total)
        for (y in 0 until h) {
            var idx = y * rowStride
            for (x in 0 until w) {
                val r = buf.get(idx).toInt() and 0xFF
                val g = buf.get(idx + 1).toInt() and 0xFF
                val b = buf.get(idx + 2).toInt() and 0xFF
                idx += pixelStride
                px[y * w + x] = (r shl 16) or (g shl 8) or b
            }
        }

        // 0) Escolhe o tema do tabuleiro (bege/marrom ou creme/verde)
        var bestTheme = -1
        var bestCount = 0
        for (ti in THEMES.indices) {
            val th = THEMES[ti]
            var c = 0
            for (i in 0 until total) {
                val v = px[i]
                val r = (v shr 16) and 0xFF
                val g = (v shr 8) and 0xFF
                val b = v and 0xFF
                if (near(r, g, b, th, 0) || near(r, g, b, th, 1)) c++
            }
            if (c > bestCount) {
                bestCount = c
                bestTheme = ti
            }
        }
        if (bestTheme < 0 || bestCount < total * 3 / 100) return none
        val theme = THEMES[bestTheme]

        val cls = ByteArray(total)
        for (i in 0 until total) {
            val v = px[i]
            cls[i] = classify((v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF, theme).toByte()
        }
        val own = if (extraMask != null && extraMask.size == total) extraMask else null
        if (own != null) {
            for (i in 0 until total) {
                if (own[i]) cls[i] = 0
            }
        }

        // 1) Acha o tabuleiro
        val colCount = IntArray(w)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val k = cls[y * w + x].toInt()
                if (k == 1 || k == 2) colCount[x]++
            }
        }
        var maxCol = 0
        for (v in colCount) {
            if (v > maxCol) maxCol = v
        }
        if (maxCol < 20) return none
        val thrC = maxCol * 3 / 10
        var xmin = -1
        var xmax = -1
        for (x in 0 until w) {
            if (colCount[x] >= thrC) {
                if (xmin < 0) xmin = x
                xmax = x
            }
        }
        val boardW = xmax - xmin + 1
        if (xmin < 0 || boardW < COLS * 8) return none

        var ymin = -1
        var ymax = -1
        for (y in 0 until h) {
            var c = 0
            for (x in xmin..xmax) {
                val k = cls[y * w + x].toInt()
                if (k == 1 || k == 2) c++
            }
            if (c * 4 >= boardW) {
                if (ymin < 0) ymin = y
                ymax = y
            }
        }
        if (ymin < 0) return none
        val boardH = ymax - ymin + 1
        val sx = boardW.toFloat() / COLS
        val sy = boardH.toFloat() / COLS
        if (abs(sx - sy) > 0.12f * sx) return none

        // 2) Procura as setas de cada tipo
        val dots = ArrayList<Dot>()
        val accepted = BooleanArray(total)
        val minArea = max(20, (0.04f * sx * sx).toInt())
        for (type in 3..4) {
            val mask = BooleanArray(total)
            for (y in ymin..ymax) {
                for (x in xmin..xmax) {
                    if (cls[y * w + x].toInt() == type) mask[y * w + x] = true
                }
            }
            val comps = components(erode(mask, w, h), w, h, minArea).sortedByDescending { it.size }
            var used = 0
            for (pts in comps) {
                if (used >= 3) break
                val tip = analyze(pts, w, sx) ?: continue
                for (p in pts) accepted[p] = true
                val tx = tip.x - tip.dx * PULL * sx
                val ty = tip.y - tip.dy * PULL * sx
                val col = floor((tx - xmin) / sx).toInt()
                val row = floor((ty - ymin) / sy).toInt()
                if (col < 0 || col >= COLS || row < 0 || row >= COLS) continue
                used++
                dots.add(Dot(if (type == 4) 0 else 1, col, row))
            }
        }
        if (own != null) {
            for (i in 0 until total) {
                if (own[i]) accepted[i] = true
            }
        }
        // Pixels das setas nao contam como peca
        val arrowPix = dilate(dilate(dilate(accepted, w, h), w, h), w, h)

        // 3) Quais casas tem peca (e de que cor)
        val grid = ByteArray(COLS * COLS)
        val hist = IntArray(4096)
        val histRgb = IntArray(4096)
        val sil = ByteArray(COLS * COLS * SIL * SIL)
        var silCount = 0
        // Etapa 7b: cor media do miolo de cada casa (sem os pixels das setas). -1 = casa coberta demais.
        val sig = IntArray(COLS * COLS * 3) { -1 }
        val hl = BooleanArray(COLS * COLS)
        for (row in 0 until COLS) {
            for (col in 0 until COLS) {
                java.util.Arrays.fill(hist, 0)
                // cor de fundo da casa: olha os cantos (a peca quase nunca chega la)
                for (qx in 0..1) {
                    for (qy in 0..1) {
                        val fx0 = if (qx == 0) 0.05f else 0.80f
                        val fx1 = if (qx == 0) 0.20f else 0.95f
                        val fy0 = if (qy == 0) 0.05f else 0.80f
                        val fy1 = if (qy == 0) 0.20f else 0.95f
                        val x0 = (xmin + (col + fx0) * sx).toInt()
                        val x1 = (xmin + (col + fx1) * sx).toInt()
                        val y0 = (ymin + (row + fy0) * sy).toInt()
                        val y1 = (ymin + (row + fy1) * sy).toInt()
                        for (y in y0 until y1) {
                            for (x in x0 until x1) {
                                if (x < 0 || y < 0 || x >= w || y >= h) continue
                                val i = y * w + x
                                if (arrowPix[i]) continue
                                val v = px[i]
                                val r = (v shr 16) and 0xFF
                                val g = (v shr 8) and 0xFF
                                val b = v and 0xFF
                                val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
                                hist[key]++
                                histRgb[key] = v
                            }
                        }
                    }
                }
                var bestKey = -1
                var bestN = 0
                for (k in 0 until 4096) {
                    if (hist[k] > bestN) {
                        bestN = hist[k]
                        bestKey = k
                    }
                }
                if (bestKey < 0) continue
                val bg = histRgb[bestKey]
                val bgR = (bg shr 16) and 0xFF
                val bgG = (bg shr 8) and 0xFF
                val bgB = bg and 0xFF
                if (isYellow(bgR, bgG, bgB)) hl[row * COLS + col] = true

                // miolo da casa: quanto dele e diferente do fundo, e quanto e branco
                val ix0 = (xmin + (col + 0.2f) * sx).toInt()
                val ix1 = (xmin + (col + 0.8f) * sx).toInt()
                val iy0 = (ymin + (row + 0.2f) * sy).toInt()
                val iy1 = (ymin + (row + 0.8f) * sy).toInt()
                var tot = 0
                var pieceCnt = 0
                var whiteCnt = 0
                var minX = Int.MAX_VALUE
                var maxX = -1
                var minY = Int.MAX_VALUE
                var maxY = -1
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (y in iy0 until iy1) {
                    for (x in ix0 until ix1) {
                        if (x < 0 || y < 0 || x >= w || y >= h) continue
                        val i = y * w + x
                        if (arrowPix[i]) continue
                        val v = px[i]
                        val r = (v shr 16) and 0xFF
                        val g = (v shr 8) and 0xFF
                        val b = v and 0xFF
                        tot++
                        sumR += r
                        sumG += g
                        sumB += b
                        if (abs(r - bgR) + abs(g - bgG) + abs(b - bgB) > 40) {
                            pieceCnt++
                            if (x < minX) minX = x
                            if (x > maxX) maxX = x
                            if (y < minY) minY = y
                            if (y > maxY) maxY = y
                        }
                        if (min(r, min(g, b)) >= 215) whiteCnt++
                    }
                }
                if (tot > 0 && tot * 4 >= (iy1 - iy0) * (ix1 - ix0)) {
                    val s3 = (row * COLS + col) * 3
                    sig[s3] = sumR / tot
                    sig[s3 + 1] = sumG / tot
                    sig[s3 + 2] = sumB / tot
                }
                // Peca de verdade e alta e larga; bolinha de "lance possivel" e pequena e nao conta
                val big = pieceCnt > 0 &&
                    (maxY - minY + 1) >= 0.45f * sy &&
                    (maxX - minX + 1) >= 0.35f * sx
                var state = 0
                if (tot > 0 && big && pieceCnt * 100 >= tot * 12) {
                    state = if (whiteCnt * 100 >= tot * 8) 1 else 2
                }
                grid[row * COLS + col] = state.toByte()
                if (state != 0) {
                    val base = (row * COLS + col) * SIL * SIL
                    val rx = xmin + (col + 0.10f) * sx
                    val ry = ymin + (row + 0.10f) * sy
                    val cw = 0.80f * sx / SIL
                    val ch = 0.80f * sy / SIL
                    for (cy in 0 until SIL) {
                        val py0 = (ry + cy * ch).toInt()
                        val py1 = max(py0 + 1, (ry + (cy + 1) * ch).toInt())
                        for (cx in 0 until SIL) {
                            val px0 = (rx + cx * cw).toInt()
                            val px1 = max(px0 + 1, (rx + (cx + 1) * cw).toInt())
                            var cTot = 0
                            var cCov = 0
                            var cDiff = 0
                            for (yy in py0 until py1) {
                                for (xx in px0 until px1) {
                                    if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue
                                    val pi = yy * w + xx
                                    cTot++
                                    if (arrowPix[pi]) {
                                        cCov++
                                    } else {
                                        val pv = px[pi]
                                        val pr = (pv shr 16) and 0xFF
                                        val pg = (pv shr 8) and 0xFF
                                        val pb = pv and 0xFF
                                        if (abs(pr - bgR) + abs(pg - bgG) + abs(pb - bgB) > SIL_DIFF) cDiff++
                                    }
                                }
                            }
                            var sv = 0
                            if (cTot == 0 || cCov * 2 >= cTot) {
                                sv = 2
                            } else if (cDiff * 2 >= cTot - cCov) {
                                sv = 1
                            }
                            sil[base + cy * SIL + cx] = sv.toByte()
                        }
                    }
                    silCount++
                }
            }
        }
        return Detection(
            true, dots, grid, floatArrayOf(xmin.toFloat(), ymin.toFloat(), sx, sy),
            bestTheme, sil, silCount, sig, hl
        )
    }
}
