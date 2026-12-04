package com.lemon4ik.vectorar

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.exceptions.UnavailableException

class MainActivity : Activity() {
    private lateinit var gl: GLSurfaceView
    private lateinit var scan: ScanRenderer
    private lateinit var info: TextView
    private var session: Session? = null
    private var installing = false
    private var active = false
    private var mode = "room"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        gl = GLSurfaceView(this).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
        }
        scan = ScanRenderer { n -> runOnUiThread { info.text = "Captured points: $n" } }
        gl.setRenderer(scan)
        gl.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(16, 12, 16, 20)
            setBackgroundColor(0xD9101010.toInt())
        }
        val heading = TextView(this).apply {
            text = "VECTORAR"
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        info = TextView(this).apply {
            text = "Preparing ARCore…"
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8)
        }
        val modes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modes.addView(button("ROOM") { setMode("room") }, LinearLayout.LayoutParams(0, 48, 1f))
        modes.addView(button("OBJECT") { setMode("object") }, LinearLayout.LayoutParams(0, 48, 1f))
        val start = button("START SCAN") {
            if (session == null) toast("ARCore is not ready") else {
                active = !active
                scan.scanning = active
                (it as Button).text = if (active) "STOP SCAN" else "START SCAN"
            }
        }
        val export = button("EXPORT GLB") { exportGlb() }
        panel.addView(heading); panel.addView(info); panel.addView(modes)
        panel.addView(start); panel.addView(export)
        val root = android.widget.FrameLayout(this)
        root.addView(gl)
        root.addView(panel, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) setupAr()
        else requestPermissions(arrayOf(Manifest.permission.CAMERA), 7)
    }

    private fun button(label: String, action: (android.view.View) -> Unit) =
        Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setBackgroundColor(0xFFCE2538.toInt())
            setOnClickListener(action)
        }

    private fun setMode(value: String) {
        if (active) return
        mode = value
        scan.mode = value
        info.text = if (value == "room") "Room scanning mode" else "Object scanning mode"
    }

    private fun setupAr() {
        try {
            when (ArCoreApk.getInstance().requestInstall(this, !installing)) {
                ArCoreApk.InstallStatus.INSTALL_REQUESTED -> { installing = true; return }
                ArCoreApk.InstallStatus.INSTALLED -> Unit
            }
            val s = Session(this)
            val config = Config(s)
            config.depthMode = if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
            s.configure(config)
            session = s
            scan.session = s
            gl.onResume()
            s.resume()
            info.text = if (config.depthMode == Config.DepthMode.AUTOMATIC)
                "ARCore ready · Depth API enabled" else "ARCore ready · no Depth API support"
        } catch (e: UnavailableException) {
            info.text = "ARCore unavailable: ${e.localizedMessage}"
        } catch (e: Exception) {
            info.text = "AR startup error: ${e.localizedMessage}"
        }
    }

    private fun exportGlb() {
        val data = scan.snapshot()
        if (data.isEmpty()) { toast("Scan a scene first"); return }
        Thread {
            try {
                val name = "VectorAR_${mode}_${System.currentTimeMillis()}.glb"
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "model/gltf-binary")
                    if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Cannot create output file")
                contentResolver.openOutputStream(uri).use { it!!.write(GlbExporter.create(data)) }
                if (Build.VERSION.SDK_INT >= 29) {
                    values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
                    contentResolver.update(uri, values, null, null)
                }
                runOnUiThread { toast("Saved to Downloads: $name") }
            } catch (e: Exception) {
                runOnUiThread { toast("Export failed: ${e.localizedMessage}") }
            }
        }.start()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onResume() {
        super.onResume()
        if (::gl.isInitialized) {
            scan.updateDisplayRotation(windowManager.defaultDisplay.rotation)
            gl.onResume()
        }
        try { session?.resume() } catch (_: Exception) { info.text = "Camera unavailable" }
    }
    @Suppress("DEPRECATION")
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::scan.isInitialized) scan.updateDisplayRotation(windowManager.defaultDisplay.rotation)
    }
    override fun onPause() {
        session?.pause()
        if (::gl.isInitialized) gl.onPause()
        super.onPause()
    }
    override fun onDestroy() {
        session?.close()
        session = null
        super.onDestroy()
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(r, p, g)
        if (r == 7 && g.firstOrNull() == PackageManager.PERMISSION_GRANTED) setupAr()
        else info.text = "Camera permission is required"
    }
}
