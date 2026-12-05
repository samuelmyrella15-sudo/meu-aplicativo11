package com.setazumbi.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

// Configuracoes organizadas em grupos: Aparencia, Livro de aberturas e Permissoes.
class SettingsActivity : Activity() {

    private lateinit var overlayVal: TextView
    private lateinit var notifVal: TextView
    private lateinit var bookDesc: TextView
    private lateinit var limitDesc: TextView
    private lateinit var preview: BoardView
    private val pieceLabels = listOf("Dourado", "Roxo", "Cartoon")
    private val bookLabels = listOf("Automática", "Francesa", "Italiana", "Nenhuma")
    private val limitValues = intArrayOf(3, 5, 0)
    private val limitLabels = listOf("3", "5", "Até o fim")
    private val okColor = Color.parseColor("#81B64C")
    private val badColor = Color.parseColor("#CA3431")

    private fun dp(v: Int): Int = ZUi.dp(this, v)

    // Texto pequeno que nomeia uma opcao dentro do cartao
    private fun optionLabel(parent: LinearLayout, text: String, first: Boolean) {
        val tv = TextView(this)
        tv.text = text
        Gold.serif(tv, 16f, Gold.goldLight, true)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = if (first) 0 else dp(16)
        lp.bottomMargin = dp(8)
        parent.addView(tv, lp)
    }

    private fun optionNote(parent: LinearLayout): TextView {
        val tv = TextView(this)
        Gold.serif(tv, 13f, Gold.textSoft, false)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        parent.addView(tv, lp)
        return tv
    }

    // Linha de permissao: titulo, explicacao, etiqueta de situacao e seta. Devolve a etiqueta para atualizar.
    private fun permRow(parent: LinearLayout, title: String, sub: String, first: Boolean, onClick: () -> Unit): TextView {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(16), dp(12), dp(12), dp(12))
        row.isClickable = true
        row.background = Gold.outlineBg(this, 16f)
        row.setOnClickListener { onClick() }

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val t = TextView(this)
        t.text = title
        Gold.serif(t, 16f, Gold.gold, true)
        val s = TextView(this)
        s.text = sub
        Gold.serif(s, 13f, Gold.textSoft, false)
        texts.addView(t)
        texts.addView(s)
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val pill = TextView(this)
        val plp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        plp.leftMargin = dp(8)
        row.addView(pill, plp)

        val chev = ImageView(this)
        chev.setImageResource(R.drawable.ic_chevron)
        row.addView(chev, LinearLayout.LayoutParams(dp(22), dp(22)))

        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        if (!first) lp.topMargin = dp(10)
        parent.addView(row, lp)
        return pill
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        val col = ZUi.screenGold(this, "Configurações", "Personalize o jogo")

        // ---- Aparencia (vale na proxima vez que abrir Jogar, Treino ou Rever) ----
        val look = ZUi.section(this, col, "APARÊNCIA")
        val frame = FrameLayout(this)
        frame.setPadding(dp(2), dp(2), dp(2), dp(2))
        frame.background = Gold.cardBg(this, 4f)
        preview = BoardView(this)
        preview.locked = true
        frame.addView(preview, FrameLayout.LayoutParams(match, wrap))
        val flp = LinearLayout.LayoutParams(dp(230), wrap)
        flp.gravity = Gravity.CENTER_HORIZONTAL
        flp.bottomMargin = dp(18)
        look.addView(frame, flp)

        fun applyLook() {
            val pi = prefs.getInt("pecas", 0).coerceIn(0, BoardStyle.pieceStyles.size - 1)
            val bi = prefs.getInt("tabuleiro", BoardStyle.DEFAULT_BOARD).coerceIn(0, BoardStyle.darkColors.size - 1)
            preview.pieceStyle = BoardStyle.pieceStyles[pi]
            preview.boardStyle = bi
        }
        optionLabel(look, "Peças", true)
        ZUi.chips(this, look, pieceLabels, prefs.getInt("pecas", 0).coerceIn(0, pieceLabels.size - 1), 3) { i ->
            prefs.edit().putInt("pecas", i).apply()
            applyLook()
        }
        optionLabel(look, "Tabuleiro", false)
        ZUi.chips(
            this, look, BoardStyle.boardNames.toList(),
            prefs.getInt("tabuleiro", BoardStyle.DEFAULT_BOARD).coerceIn(0, BoardStyle.boardNames.size - 1), 3
        ) { i ->
            prefs.edit().putInt("tabuleiro", i).apply()
            applyLook()
        }
        applyLook()

        // ---- Livro de aberturas ----
        val book = ZUi.section(this, col, "LIVRO DE ABERTURAS")
        optionLabel(book, "Abertura", true)
        ZUi.chips(this, book, bookLabels, prefs.getInt("book", 0).coerceIn(0, bookLabels.size - 1), 4) { i ->
            prefs.edit().putInt("book", i).apply()
            refreshBook()
        }
        bookDesc = optionNote(book)
        optionLabel(book, "Lances do livro", false)
        ZUi.chips(this, book, limitLabels, limitValues.indexOf(prefs.getInt("booklim", 5)), 3) { i ->
            prefs.edit().putInt("booklim", limitValues[i]).apply()
            refreshBook()
        }
        limitDesc = optionNote(book)

        // ---- Permissoes ----
        val perm = ZUi.section(this, col, "PERMISSÕES")
        overlayVal = permRow(perm, "Exibir sobre outros apps", "Painel flutuante por cima do jogo", true) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        notifVal = permRow(perm, "Notificações", "Aviso do painel ligado", false) {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val overlayOk = Settings.canDrawOverlays(this)
        ZUi.pill(this, overlayVal, if (overlayOk) "Permitido" else "Não permitido", if (overlayOk) okColor else badColor)
        val notifOk = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ZUi.pill(this, notifVal, if (notifOk) "Permitidas" else "Não permitidas", if (notifOk) okColor else badColor)
        refreshBook()
    }

    private fun bookModeName(m: Int): String {
        return when (m) {
            1 -> "Francesa (defesa, pretas)"
            2 -> "Italiana (ataque, brancas)"
            3 -> "Nenhuma (só o Stockfish)"
            else -> "Automática (pelo seu lado)"
        }
    }

    private fun refreshBook() {
        val p = getSharedPreferences("cfg", MODE_PRIVATE)
        bookDesc.text = bookModeName(p.getInt("book", 0))
        val lim = p.getInt("booklim", 5)
        limitDesc.text = if (lim == 0) "Segue o livro até o fim da linha" else "Segue o livro nos primeiros " + lim + " lances"
    }
}
