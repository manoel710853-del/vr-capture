package com.example.vrcapture

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.view.Surface

/** Qualquer coisa que consiga desenhar vídeo em uma Surface. */
interface VideoSource {
    fun start(surface: Surface, width: Int, height: Int)
    fun stop()
}

/**
 * Fonte de teste: desenha um padrão animado, para você testar o modo VR
 * (distância, curvatura, lentes) sem precisar da placa de captura conectada.
 */
class TestPatternSource : VideoSource {
    @Volatile private var running = false
    private var thread: Thread? = null

    override fun start(surface: Surface, width: Int, height: Int) {
        running = true
        thread = Thread {
            val line = Paint().apply { color = Color.rgb(80, 90, 120); strokeWidth = 2f }
            val box = Paint().apply { color = Color.rgb(255, 140, 0) }
            val text = Paint().apply {
                color = Color.WHITE
                textSize = 72f
                isAntiAlias = true
            }
            var t = 0
            while (running) {
                try {
                    val c = surface.lockCanvas(null)
                    c.drawColor(Color.rgb(20, 24, 40))
                    var x = 0f
                    while (x < c.width) { c.drawLine(x, 0f, x, c.height.toFloat(), line); x += 80f }
                    var y = 0f
                    while (y < c.height) { c.drawLine(0f, y, c.width.toFloat(), y, line); y += 80f }
                    val bx = (t * 6 % (c.width - 200)).toFloat()
                    c.drawRect(bx, c.height / 2f - 100f, bx + 200f, c.height / 2f + 100f, box)
                    c.drawText("TESTE ${c.width}x${c.height}", 40f, 100f, text)
                    surface.unlockCanvasAndPost(c)
                } catch (e: Exception) {
                    break
                }
                t++
                try { Thread.sleep(16) } catch (e: InterruptedException) { break }
            }
        }.also { it.start() }
    }

    override fun stop() {
        running = false
        thread?.interrupt()
        thread = null
    }
}

/**
 * Fonte real: placa de captura USB (UVC).
 *
 * AINDA NÃO IMPLEMENTADA. O ponto de ligação é este: a biblioteca UVC (por exemplo
 * UVCCamera/libuvc ou AndroidUSBCamera) precisa receber a [Surface] em start() como
 * destino do preview. O renderer já cuida do resto.
 *
 * Passos: 1) detectar o dispositivo USB (UsbManager) e pedir permissão;
 *         2) abrir a câmera UVC com a biblioteca escolhida;
 *         3) apontar o preview para a Surface recebida e iniciar.
 */
class UvcVideoSource(private val context: Context) : VideoSource {
    override fun start(surface: Surface, width: Int, height: Int) {
        TODO("Ligar a biblioteca UVC aqui")
    }

    override fun stop() {}
}
