package com.example.vrcapture

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

/**
 * Desenha o vídeo numa tela virtual (curva) flutuando no escuro, uma vez para cada olho.
 * Não há chão nem cenário: só a tela sobre fundo preto.
 */
class VrRenderer(
    private val head: HeadTracker,
    private val onSurfaceReady: (Surface) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile
    var settings = VrSettings()
        set(value) { field = value; meshDirty = true }

    @Volatile var recenter = true

    @Volatile private var meshDirty = true
    @Volatile private var videoAspect = 9f / 16f // altura / largura do vídeo

    fun setVideoSize(width: Int, height: Int) {
        videoAspect = height.toFloat() / width.toFloat()
        meshDirty = true
    }

    private var viewW = 1
    private var viewH = 1
    private var program = 0
    private var texId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private val frameAvailable = AtomicBoolean(false)

    private var aPos = 0
    private var aUv = 0
    private var uMvp = 0
    private var uTexMat = 0
    private var uTex = 0
    private var uK1 = 0
    private var uK2 = 0

    private var vertexBuf: FloatBuffer? = null
    private var indexBuf: ShortBuffer? = null
    private var indexCount = 0

    private val texMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val mvp = FloatArray(16)
    private val eyeT = FloatArray(16)
    private val headRot = FloatArray(16)
    private val ref = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        texId = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(texId)
        st.setDefaultBufferSize(1280, 720)
        st.setOnFrameAvailableListener { frameAvailable.set(true) }
        surfaceTexture = st

        program = link(compile(GLES20.GL_VERTEX_SHADER, VERTEX), compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT))
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aUv = GLES20.glGetAttribLocation(program, "aUv")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uTexMat = GLES20.glGetUniformLocation(program, "uTexMat")
        uTex = GLES20.glGetUniformLocation(program, "uTex")
        uK1 = GLES20.glGetUniformLocation(program, "uK1")
        uK2 = GLES20.glGetUniformLocation(program, "uK2")

        meshDirty = true
        onSurfaceReady(Surface(st))
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width
        viewH = height
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val st = surfaceTexture ?: return
        if (frameAvailable.getAndSet(false)) {
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)
        }

        val s = settings
        if (meshDirty) {
            meshDirty = false
            buildMesh(s)
        }

        // Rotação da cabeça relativa à posição "central" (recentralizar)
        val current = head.matrix
        if (recenter && head.ready) {
            recenter = false
            Matrix.transposeM(ref, 0, current, 0)
        }
        if (s.gyro) Matrix.multiplyMM(headRot, 0, current, 0, ref, 0)
        else Matrix.setIdentityM(headRot, 0)

        val halfW = viewW / 2
        Matrix.perspectiveM(proj, 0, 90f, halfW.toFloat() / viewH, 0.1f, 50f)

        GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
        for (eye in 0..1) {
            val x0 = eye * halfW
            GLES20.glViewport(x0, 0, halfW, viewH)
            GLES20.glScissor(x0, 0, halfW, viewH)

            // Olho esquerdo vê o mundo deslocado para a direita, e vice-versa
            val offset = if (eye == 0) s.ipd / 2f else -s.ipd / 2f
            Matrix.setIdentityM(eyeT, 0)
            Matrix.translateM(eyeT, 0, offset, 0f, 0f)
            Matrix.multiplyMM(view, 0, eyeT, 0, headRot, 0)
            Matrix.multiplyMM(mvp, 0, proj, 0, view, 0)

            drawScreen(s)
        }
    }

    private fun drawScreen(s: VrSettings) {
        val vb = vertexBuf ?: return
        val ib = indexBuf ?: return
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uTexMat, 1, false, texMatrix, 0)
        GLES20.glUniform1f(uK1, s.lensK1)
        GLES20.glUniform1f(uK2, s.lensK2)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
        GLES20.glUniform1i(uTex, 0)

        vb.position(0)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, STRIDE, vb)
        GLES20.glEnableVertexAttribArray(aPos)
        vb.position(3)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, STRIDE, vb)
        GLES20.glEnableVertexAttribArray(aUv)

        ib.position(0)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, ib)

        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aUv)
    }

    /** Monta a malha da tela: um trecho de cilindro (curvatura 0 = plano). */
    private fun buildMesh(s: VrSettings) {
        val cols = 48
        val rows = 16
        val w = s.size
        val h = w * videoAspect
        val arc = s.curvature * (Math.PI / 2).toFloat() // até 90 graus

        val verts = FloatArray((cols + 1) * (rows + 1) * 5)
        var i = 0
        for (r in 0..rows) {
            val v = r / rows.toFloat()
            val y = (0.5f - v) * h
            for (c in 0..cols) {
                val u = c / cols.toFloat()
                val x: Float
                val z: Float
                if (arc < 0.01f) {
                    x = (u - 0.5f) * w
                    z = -s.distance
                } else {
                    val radius = w / arc
                    val th = (u - 0.5f) * arc
                    x = radius * sin(th)
                    z = -s.distance + radius * (1f - cos(th)) // bordas vêm na sua direção
                }
                verts[i++] = x
                verts[i++] = y
                verts[i++] = z
                verts[i++] = u
                verts[i++] = 1f - v
            }
        }

        val idx = ShortArray(cols * rows * 6)
        var k = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val i0 = (r * (cols + 1) + c).toShort()
                val i1 = (i0 + 1).toShort()
                val i2 = (i0 + cols + 1).toShort()
                val i3 = (i2 + 1).toShort()
                idx[k++] = i0; idx[k++] = i2; idx[k++] = i1
                idx[k++] = i1; idx[k++] = i2; idx[k++] = i3
            }
        }
        indexCount = idx.size

        vertexBuf = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder())
            .asFloatBuffer().apply { put(verts); position(0) }
        indexBuf = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder())
            .asShortBuffer().apply { put(idx); position(0) }
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        check(ok[0] != 0) { "Shader: " + GLES20.glGetShaderInfoLog(s) }
        return s
    }

    private fun link(vs: Int, fs: Int): Int {
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Programa: " + GLES20.glGetProgramInfoLog(p) }
        return p
    }

    companion object {
        private const val STRIDE = 5 * 4

        // A distorção das lentes é aplicada no vértice (a malha é bem subdividida).
        private val VERTEX = """
            uniform mat4 uMvp;
            uniform mat4 uTexMat;
            uniform float uK1;
            uniform float uK2;
            attribute vec3 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
                vec4 p = uMvp * vec4(aPos, 1.0);
                vec2 ndc = p.xy / p.w;
                float r2 = dot(ndc, ndc);
                float k = 1.0 / (1.0 + uK1 * r2 + uK2 * r2 * r2);
                gl_Position = vec4(ndc * k * p.w, p.z, p.w);
                vUv = (uTexMat * vec4(aUv, 0.0, 1.0)).xy;
            }
        """.trimIndent()

        private val FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTex;
            varying vec2 vUv;
            void main() {
                gl_FragColor = texture2D(uTex, vUv);
            }
        """.trimIndent()
    }
}
