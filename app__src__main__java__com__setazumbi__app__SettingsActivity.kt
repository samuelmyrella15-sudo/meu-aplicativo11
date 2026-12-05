package com.setazumbi.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout

class SettingsActivity : Activity() {

    private lateinit var overlayBtn: Button
    private lateinit var notifBtn: Button
    private lateinit var piecesBtn: Button
    private lateinit var boardBtn: Button
    private lateinit var bookBtn: Button
    private lateinit var limitBtn: Button
    private lateinit var preview: BoardView
    private val pieceLabels = arrayOf("Dourado", "Roxo", "Cartoon")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = ZUi.screen(this, "Configurações")

        ZUi.label(this, col, "Permissões", 14f)
        overlayBtn = ZUi.button(this, col, R.drawable.ic_config, "", 60) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        notifBtn = ZUi.button(this, col, R.drawable.ic_config, "", 60) {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        }

        ZUi.label(this, col, "Livro de aberturas", 14f)
        bookBtn = ZUi.button(this, col, R.drawable.ic_abertura, "", 60) { cycleBook() }
        limitBtn = ZUi.button(this, col, R.drawable.ic_livro, "", 60) { cycleLimit() }

        // Etapa 8: aparencia do jogo (vale na proxima vez que abrir Jogar, Treino ou Rever)
        val prefs = getSharedPreferences("cfg", MODE_PRIVATE)
        ZUi.label(this, col, "Aparência do tabuleiro", 14f)
        preview = BoardView(this)
        preview.locked = true
        col.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        fun applyLook() {
            val pi = prefs.getInt("pecas", 0).coerceIn(0, BoardStyle.pieceStyles.size - 1)
            val bi = prefs.getInt("tabuleiro", BoardStyle.DEFAULT_BOARD).coerceIn(0, BoardStyle.darkColors.size - 1)
            preview.pieceStyle = BoardStyle.pieceStyles[pi]
            preview.boardStyle = bi
            piecesBtn.text = "Peças: " + pieceLabels[pi] + " (toque para mudar)"
            boardBtn.text = "Tabuleiro: " + BoardStyle.boardNames[bi] + " (toque para mudar)"
        }
        piecesBtn = ZUi.button(this, col, R.drawable.ic_config, "", 56) {
            val n = (prefs.getInt("pecas", 0) + 1) % BoardStyle.pieceStyles.size
            prefs.edit().putInt("pecas", n).apply()
            applyLook()
        }
        boardBtn = ZUi.button(this, col, R.drawable.ic_config, "", 56) {
            val n = (prefs.getInt("tabuleiro", BoardStyle.DEFAULT_BOARD) + 1) % BoardStyle.darkColors.size
            prefs.edit().putInt("tabuleiro", n).apply()
            applyLook()
        }
        applyLook()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        overlayBtn.text = "Exibir sobre outros apps: " + (if (Settings.canDrawOverlays(this)) "permitido" else "NÃO permitido")
        val notifOk = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        notifBtn.text = "Notificações: " + (if (notifOk) "permitidas" else "NÃO permitidas")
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
        bookBtn.text = "Abertura: " + bookModeName(p.getInt("book", 0))
        val lim = p.getInt("booklim", 5)
        limitBtn.text = "Lances do Livro: " + (if (lim == 0) "até o fim da linha" else "os primeiros " + lim)
    }

    private fun cycleBook() {
        val p = getSharedPreferences("cfg", MODE_PRIVATE)
        p.edit().putInt("book", (p.getInt("book", 0) + 1) % 4).apply()
        refreshBook()
    }

    private fun cycleLimit() {
        val p = getSharedPreferences("cfg", MODE_PRIVATE)
        val next = when (p.getInt("booklim", 5)) {
            3 -> 5
            5 -> 0
            else -> 3
        }
        p.edit().putInt("booklim", next).apply()
        refreshBook()
    }
}
