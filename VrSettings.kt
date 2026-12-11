package com.example.vrcapture

import android.content.Context

/** Configurações ajustáveis da tela virtual. Distâncias em "metros" virtuais. */
data class VrSettings(
    val distance: Float = 3.0f,    // distância da tela até os olhos (1..10)
    val size: Float = 3.2f,        // largura da tela (1..8)
    val curvature: Float = 0.4f,   // 0 = plana, 1 = bem curva
    val ipd: Float = 0.06f,        // separação entre os olhos (0 = mesma imagem nos dois)
    val lensK1: Float = 0.20f,     // correção de distorção das lentes
    val lensK2: Float = 0.05f,
    val gyro: Boolean = true       // a tela acompanha o movimento da cabeça
) {
    fun save(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("distance", distance)
            .putFloat("size", size)
            .putFloat("curvature", curvature)
            .putFloat("ipd", ipd)
            .putFloat("lensK1", lensK1)
            .putFloat("lensK2", lensK2)
            .putBoolean("gyro", gyro)
            .apply()
    }

    companion object {
        private const val PREFS = "vr_settings"

        fun load(ctx: Context): VrSettings {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val d = VrSettings()
            return VrSettings(
                distance = p.getFloat("distance", d.distance),
                size = p.getFloat("size", d.size),
                curvature = p.getFloat("curvature", d.curvature),
                ipd = p.getFloat("ipd", d.ipd),
                lensK1 = p.getFloat("lensK1", d.lensK1),
                lensK2 = p.getFloat("lensK2", d.lensK2),
                gyro = p.getBoolean("gyro", d.gyro)
            )
        }
    }
}
