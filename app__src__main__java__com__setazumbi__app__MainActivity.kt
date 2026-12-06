package com.setazumbi.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class MainActivity : Activity() {

    private val reqCapture = 100

    // Barra de cima e de baixo transparentes: o fundo passa por baixo delas
    @Suppress("DEPRECATION")
    private fun edgeToEdge() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 28) {
            val wlp = window.attributes
            wlp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = wlp
        }
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdge()
        val d = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()
        // Etapa 5: onde fica o TOPO VISIVEL da logo, como fracao da altura da tela (0.26 = 26%, a linha vermelha).
        // Aumente para a logo ir mais para baixo, diminua para subir.
        val logoTopoFrac = 0.26f
        // Espaco entre a logo e o primeiro botao (era 40; agora um pouco maior). Mude aqui se quiser mais ou menos.
        val espacoLogo = dp(52)

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        val bg = ImageView(this)
        bg.scaleType = ImageView.ScaleType.CENTER_CROP
        bg.setImageResource(R.drawable.zerach_fundo)
        root.addView(bg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val shade = View(this)
        shade.setBackgroundColor(Color.parseColor("#80000000"))
        root.addView(shade, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Piso de xadrez que continua ate o fim da tela (tampa a parte preta de baixo)
        root.addView(FloorView(this), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(dp(24), dp(48), dp(24), dp(12))

        val logo = ImageView(this)
        logo.adjustViewBounds = true
        logo.scaleType = ImageView.ScaleType.FIT_CENTER
        logo.setImageResource(R.drawable.zerach_logo)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = espacoLogo
        col.addView(logo, lp)

        // A imagem da logo pode ter uma parte transparente em cima. Medimos quanto (fracao da altura da imagem)
        // e a proporcao altura/largura dela, para o topo VISIVEL da logo cair certinho na posicao pedida.
        var logoVazio = 0f
        var logoProp = 0f
        try {
            val op = BitmapFactory.Options()
            op.inSampleSize = 4
            val bm = BitmapFactory.decodeResource(resources, R.drawable.zerach_logo, op)
            if (bm != null) {
                logoProp = bm.height.toFloat() / bm.width.toFloat()
                if (bm.hasAlpha()) {
                    val w = bm.width
                    val h = bm.height
                    val linha = IntArray(w)
                    var y = 0
                    var achou = false
                    while (y < h && !achou) {
                        bm.getPixels(linha, 0, w, 0, y, w, 1)
                        for (px in linha) {
                            if ((px ushr 24) > 40) {
                                achou = true
                                break
                            }
                        }
                        if (!achou) y++
                    }
                    if (achou) logoVazio = y.toFloat() / h.toFloat()
                }
            }
        } catch (e: Exception) {
            logoVazio = 0f
            logoProp = 0f
        }

        // Coloca a coluna (logo + botoes) na altura certa. insTop/insBottom = barras do sistema.
        fun colocar(insTop: Int, insBottom: Int) {
            val altura = if (root.height > 0) root.height else resources.displayMetrics.heightPixels
            val largura = if (root.width > 0) root.width else resources.displayMetrics.widthPixels
            val alturaLogo = (largura - dp(48)) * logoProp
            val vazio = (logoVazio * alturaLogo).toInt()
            val topo = (altura * logoTopoFrac).toInt() - vazio
            col.setPadding(dp(24), if (topo > insTop) topo else insTop, dp(24), insBottom + dp(12))
        }

        // Menu: 6 botoes (Abertura e Lances do Livro agora ficam em Configuracoes)
        ZUi.menuButton(this, col, R.drawable.ic_m_jogar, "Jogar", "Comece uma partida") {
            startActivity(Intent(this, GameActivity::class.java))
        }
        ZUi.menuButton(this, col, R.drawable.ic_m_treino, "Treinamento", "Aberturas e exercícios") {
            startActivity(Intent(this, TrainPickActivity::class.java))
        }
        ZUi.menuButton(this, col, R.drawable.ic_m_historico, "Histórico de partidas", "Revise suas partidas") {
            startActivity(Intent(this, GamesActivity::class.java))
        }
        ZUi.menuButton(this, col, R.drawable.ic_m_analise, "Análise de partidas", "Estude e melhore seu jogo") {
            startActivity(Intent(this, GamesActivity::class.java).putExtra("analise", true))
        }
        ZUi.menuButton(this, col, R.drawable.ic_m_config, "Configurações", "Personalize o jogo") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        ZUi.menuButton(this, col, R.drawable.ic_m_painel, "Abrir Painel", "Acesse o painel do jogo") {
            startPanel()
        }

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        // Como o fundo passa por baixo das barras, o conteudo desce a altura da barra de cima
        var barraCima = 0
        var barraBaixo = 0
        @Suppress("DEPRECATION")
        root.setOnApplyWindowInsetsListener { _, ins ->
            barraCima = ins.systemWindowInsetTop
            barraBaixo = ins.systemWindowInsetBottom
            colocar(barraCima, barraBaixo)
            ins
        }
        root.requestApplyInsets()
        // Depois que a tela ja tem tamanho, acerta de novo (a altura real so existe depois)
        root.post { colocar(barraCima, barraBaixo) }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    // Abrir Painel = o antigo "MODO SOLO - COMECAR"
    private fun startPanel() {
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(mpm.createScreenCaptureIntent(), reqCapture)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != reqCapture) return
        if (resultCode == RESULT_OK && data != null) {
            val i = Intent(this, SenderService::class.java)
            i.putExtra(SenderService.EXTRA_CODE, resultCode)
            i.putExtra(SenderService.EXTRA_DATA, data)
            startForegroundService(i)
            if (Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Painel ligado. Abra o jogo.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(
                    this,
                    "Libere 'Exibir sobre outros apps' para este app, volte e abra o jogo.",
                    Toast.LENGTH_LONG
                ).show()
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            }
        } else {
            Toast.makeText(this, "Captura de tela não autorizada.", Toast.LENGTH_SHORT).show()
        }
    }
}
