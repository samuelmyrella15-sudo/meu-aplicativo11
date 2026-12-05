package com.setazumbi.app

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.widget.Toast

class ToolsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = ZUi.screen(this, "Ferramentas")

        ZUi.button(this, col, R.drawable.ic_ferramentas, "Apagar modelos das peças", 60) { confirmClear() }
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle("Apagar modelos das peças?")
            .setMessage("O app terá de reaprender as peças (use REAPRENDER na notificação do painel).")
            .setPositiveButton("Apagar") { _, _ ->
                getSharedPreferences("pieces", MODE_PRIVATE).edit().clear().apply()
                Toast.makeText(this, "Modelos das peças apagados.", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
