package com.example.vrcapture

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Surface
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: VrRenderer
    private lateinit var head: HeadTracker
    private lateinit var panel: View
    private lateinit var distanceBar: SeekBar
    private var source: VideoSource? = null
    private var settings = VrSettings()

    @Suppress("DEPRECATION")
    private fun rotation() = windowManager.defaultDisplay.rotation

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        settings = VrSettings.load(this)
        head = HeadTracker(this) { rotation() }
        renderer = VrRenderer(head) { surface -> runOnUiThread { startSource(surface) } }
        renderer.settings = settings

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            setOnClickListener { togglePanel() }
        }
        panel = buildPanel().apply { visibility = View.GONE }

        val root = FrameLayout(this)
        root.addView(glView)
        root.addView(panel, FrameLayout.LayoutParams(dp(380), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        setContentView(root)
    }

    private fun startSource(surface: Surface) {
        source?.stop()
        renderer.setVideoSize(1280, 720)
        // Troque por UvcVideoSource(this) quando a placa de captura estiver ligada.
        source = TestPatternSource().also { it.start(surface, 1280, 720) }
    }

    override fun onResume() {
        super.onResume()
        glView.onResume()
        head.start()
    }

    override fun onPause() {
        super.onPause()
        head.stop()
        source?.stop()
        source = null
        glView.onPause()
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        }
    }

    /** Botões de volume ajustam a distância com o celular dentro do óculos. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val step = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> -0.25f   // aproxima
            KeyEvent.KEYCODE_VOLUME_DOWN -> 0.25f  // afasta
            else -> return super.onKeyDown(keyCode, event)
        }
        val d = (settings.distance + step).coerceIn(DIST_MIN, DIST_MAX)
        distanceBar.progress = ((d - DIST_MIN) / (DIST_MAX - DIST_MIN) * 1000).toInt()
        return true
    }

    private fun togglePanel() {
        panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    private fun update(s: VrSettings) {
        settings = s
        renderer.settings = s
        s.save(this)
    }

    private fun buildPanel(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(220, 20, 20, 30))
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        distanceBar = slider(box, "Distância", DIST_MIN, DIST_MAX, settings.distance) {
            update(settings.copy(distance = it))
        }
        slider(box, "Tamanho", 1f, 8f, settings.size) { update(settings.copy(size = it)) }
        slider(box, "Curvatura", 0f, 1f, settings.curvature) { update(settings.copy(curvature = it)) }
        slider(box, "Distância entre os olhos", 0f, 0.1f, settings.ipd) { update(settings.copy(ipd = it)) }
        slider(box, "Lente (K1)", 0f, 0.6f, settings.lensK1) { update(settings.copy(lensK1 = it)) }

        val gyro = Switch(this).apply {
            text = "Acompanhar movimento da cabeça"
            setTextColor(Color.WHITE)
            isChecked = settings.gyro
            setOnCheckedChangeListener { _, checked -> update(settings.copy(gyro = checked)) }
        }
        box.addView(gyro)

        box.addView(Button(this).apply {
            text = "Recentralizar"
            setOnClickListener { renderer.recenter = true }
        })
        box.addView(Button(this).apply {
            text = "Fechar"
            setOnClickListener { togglePanel() }
        })

        return ScrollView(this).apply { addView(box) }
    }

    private fun slider(
        parent: LinearLayout,
        label: String,
        min: Float,
        max: Float,
        value: Float,
        onChange: (Float) -> Unit
    ): SeekBar {
        val tv = TextView(this).apply { setTextColor(Color.WHITE) }
        fun fmt(v: Float) = "$label: ${"%.2f".format(v)}"
        tv.text = fmt(value)
        val startProgress = ((value - min) / (max - min) * 1000).toInt()
        val sb = SeekBar(this)
        sb.max = 1000
        sb.progress = startProgress
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, p: Int, fromUser: Boolean) {
                val v = min + (max - min) * p / 1000f
                tv.text = fmt(v)
                onChange(v)
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
        parent.addView(tv)
        parent.addView(sb)
        return sb
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val DIST_MIN = 1f
        private const val DIST_MAX = 10f
    }
}
