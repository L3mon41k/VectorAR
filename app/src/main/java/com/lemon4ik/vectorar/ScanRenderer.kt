package com.lemon4ik.vectorar

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import com.google.ar.core.Config
import com.google.ar.core.Session
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class ScanRenderer(private val changed: (Int) -> Unit) : GLSurfaceView.Renderer {
    @Volatile var session: Session? = null
    @Volatile var scanning = false
    @Volatile var mode = "room"
    @Volatile private var displayRotation = android.view.Surface.ROTATION_0
    @Volatile private var geometryDirty = true
    fun updateDisplayRotation(rotation: Int) { displayRotation = rotation; geometryDirty = true }
    private val points = CopyOnWriteArrayList<Float>()
    fun snapshot() = points.toFloatArray()
    private var texture = -1
    private var program = 0
    private var frameNo = 0
    private var width = 1
    private var height = 1
    private val vertices = floatArrayOf(-1f,-1f,0f,1f, 1f,-1f,1f,1f, -1f,1f,0f,0f, 1f,1f,1f,0f)
    private lateinit var buffer: java.nio.FloatBuffer
    private val inputUv = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val outputUv = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val uvCoords = floatArrayOf(0f,1f, 1f,1f, 0f,0f, 1f,0f)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f,0f,0f,1f)
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0); texture = ids[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        buffer = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(vertices).position(0)
        program = link()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1); height = h.coerceAtLeast(1)
        GLES20.glViewport(0,0,width,height)
        geometryDirty = true
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val s = session ?: return
        try {
            s.setCameraTextureNames(intArrayOf(texture))
            if (geometryDirty) {
                s.setDisplayGeometry(displayRotation, width, height)
                geometryDirty = false
            }
            val frame = s.update()
            inputUv.position(0); inputUv.put(uvCoords).position(0)
            outputUv.position(0)
            frame.transformDisplayUvCoords(inputUv, outputUv)
            outputUv.position(0)
            for (i in 0 until 4) {
                buffer.put(i * 4 + 2, outputUv.get(i * 2))
                buffer.put(i * 4 + 3, outputUv.get(i * 2 + 1))
            }
            buffer.position(0)
            drawCamera()
            if (scanning && frameNo++ % 4 == 0) capture(frame)
        } catch (_: Exception) { }
    }

    private fun drawCamera() {
        GLES20.glUseProgram(program)
        val pos = GLES20.glGetAttribLocation(program, "p")
        val uv = GLES20.glGetAttribLocation(program, "t")
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "image"), 0)
        buffer.position(0); GLES20.glEnableVertexAttribArray(pos)
        GLES20.glVertexAttribPointer(pos,2,GLES20.GL_FLOAT,false,16,buffer)
        buffer.position(2); GLES20.glEnableVertexAttribArray(uv)
        GLES20.glVertexAttribPointer(uv,2,GLES20.GL_FLOAT,false,16,buffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4)
        GLES20.glDisableVertexAttribArray(pos); GLES20.glDisableVertexAttribArray(uv)
    }

    private fun capture(frame: com.google.ar.core.Frame) {
        val image = try { frame.acquireDepthImage16Bits() } catch (_: Exception) { return }
        image.use { depth ->
            val plane = depth.planes[0]
            val bytes = plane.buffer.order(ByteOrder.LITTLE_ENDIAN)
            val intr = frame.camera.imageIntrinsics
            val dims = intr.imageDimensions
            val fx = intr.focalLength[0] * depth.width / dims[0]
            val fy = intr.focalLength[1] * depth.height / dims[1]
            val cx = intr.principalPoint[0] * depth.width / dims[0]
            val cy = intr.principalPoint[1] * depth.height / dims[1]
            val pose = frame.camera.pose
            val step = if (mode == "room") 8 else 5
            val limit = if (mode == "room") 85000 else 40000
            val added = ArrayList<Float>()
            var y = 0
            while (y < depth.height && points.size / 6 + added.size / 6 < limit) {
                var x = 0
                while (x < depth.width && points.size / 6 + added.size / 6 < limit) {
                    val offset = y * plane.rowStride + x * plane.pixelStride
                    if (offset + 1 < bytes.limit()) {
                        val mm = bytes.getShort(offset).toInt() and 0xffff
                        if (mm in 150..6000) {
                            val z = mm / 1000f
                            val world = pose.transformPoint(floatArrayOf((x-cx)*z/fx, -(y-cy)*z/fy, -z))
                            added.add(world[0]); added.add(world[1]); added.add(world[2])
                            added.add(0.25f); added.add(0.72f); added.add(0.95f)
                        }
                    }
                    x += step
                }
                y += step
            }
            points.addAll(added)
            if (added.isNotEmpty()) changed(points.size / 6)
        }
    }

    private fun link(): Int {
        val vs = "attribute vec4 p; attribute vec2 t; varying vec2 uv; void main(){gl_Position=p;uv=t;}"
        val fs = "#extension GL_OES_EGL_image_external : require\nprecision mediump float; uniform samplerExternalOES image; varying vec2 uv; void main(){gl_FragColor=texture2D(image,uv);}"
        fun compile(type: Int, source: String): Int {
            val id = GLES20.glCreateShader(type); GLES20.glShaderSource(id,source); GLES20.glCompileShader(id)
            val ok = IntArray(1); GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,ok,0)
            check(ok[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(id) }
            return id
        }
        val id = GLES20.glCreateProgram()
        GLES20.glAttachShader(id,compile(GLES20.GL_VERTEX_SHADER,vs))
        GLES20.glAttachShader(id,compile(GLES20.GL_FRAGMENT_SHADER,fs))
        GLES20.glLinkProgram(id)
        val ok = IntArray(1); GLES20.glGetProgramiv(id,GLES20.GL_LINK_STATUS,ok,0)
        check(ok[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(id) }
        return id
    }
}
