package com.lemon4ik.vectorar
import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.exceptions.UnavailableException

class MainActivity:Activity(){
 private lateinit var gl:GLSurfaceView;private lateinit var scan:ScanRenderer;private lateinit var info:TextView;private lateinit var startButton:Button
 private var session:Session?=null;private var installing=false;private var active=false;private var mode="room"
 private val wrap=FrameLayout.LayoutParams.WRAP_CONTENT
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
  window.statusBarColor=Color.TRANSPARENT;window.navigationBarColor=Color.BLACK
  if(Build.VERSION.SDK_INT>=29)window.isNavigationBarContrastEnforced=false
  gl=GLSurfaceView(this).apply{setEGLContextClientVersion(2);preserveEGLContextOnPause=true}
  scan=ScanRenderer{n->runOnUiThread{info.text="POINTS  ·  %,d".format(n)}};gl.setRenderer(scan);gl.renderMode=GLSurfaceView.RENDERMODE_CONTINUOUSLY
  val root=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)};root.addView(gl,FrameLayout.LayoutParams(-1,-1))
  val brand=TextView(this).apply{text="VECTORAR  /  SCANNER";textSize=12f;letterSpacing=.16f;setTextColor(0xFFEDEDED.toInt());gravity=Gravity.CENTER_VERTICAL}
  val modes=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;addView(glass("ROOM"){setMode("room")},LinearLayout.LayoutParams(wrap,dp(42)).apply{rightMargin=dp(7)});addView(glass("OBJECT"){setMode("object")},LinearLayout.LayoutParams(wrap,dp(42)))}
  val top=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;addView(brand,LinearLayout.LayoutParams(wrap,dp(30)));addView(modes)}
  root.addView(top,FrameLayout.LayoutParams(wrap,wrap,Gravity.TOP or Gravity.START).apply{setMargins(dp(18),dp(28),dp(12),dp(12))})
  val status=glass("ⓘ"){info.visibility=if(info.visibility==View.VISIBLE)View.GONE else View.VISIBLE}
  root.addView(status,FrameLayout.LayoutParams(dp(46),dp(46),Gravity.TOP or Gravity.END).apply{setMargins(dp(12),dp(28),dp(18),dp(12))})
  info=TextView(this).apply{text="CONNECTING TO ARCORE";textSize=11f;letterSpacing=.08f;setTextColor(0xFFE7E7E7.toInt());gravity=Gravity.CENTER;setPadding(dp(14),dp(10),dp(14),dp(10));background=glassBg();visibility=View.GONE}
  root.addView(info,FrameLayout.LayoutParams(wrap,wrap,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply{setMargins(dp(12),dp(92),dp(12),0)})
  startButton=glass("START SCAN"){if(session==null)toast("ARCore is not ready")else{active=!active;scan.scanning=active;startButton.text=if(active)"STOP SCAN" else "START SCAN";startButton.setTextColor(if(active)0xFFFF6575.toInt()else Color.WHITE)}}
  val export=glass("EXPORT  ↗"){exportGlb()}
  root.addView(startButton,FrameLayout.LayoutParams(wrap,dp(54),Gravity.BOTTOM or Gravity.START).apply{setMargins(dp(18),dp(12),dp(12),dp(26))})
  root.addView(export,FrameLayout.LayoutParams(wrap,dp(54),Gravity.BOTTOM or Gravity.END).apply{setMargins(dp(12),dp(12),dp(18),dp(26))})
  setContentView(root)
  if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)setupAr()else requestPermissions(arrayOf(Manifest.permission.CAMERA),7)
 }
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun glassBg()=GradientDrawable().apply{shape=GradientDrawable.RECTANGLE;cornerRadius=dp(18).toFloat();setColor(0xA91A1A1D.toInt());setStroke(dp(1),0x66FFFFFF)}
 private fun glass(label:String,action:(View)->Unit)=Button(this).apply{text=label;textSize=11f;letterSpacing=.08f;isAllCaps=false;setTextColor(Color.WHITE);background=glassBg();minHeight=0;minimumHeight=0;minWidth=0;minimumWidth=0;setPadding(dp(16),0,dp(16),0);stateListAnimator=null;elevation=dp(8).toFloat();setOnClickListener(action)}
 private fun setMode(value:String){if(active)return;mode=value;scan.mode=value;info.text=if(value=="room")"ROOM SCAN MODE" else "OBJECT SCAN MODE";info.visibility=View.VISIBLE}
 private fun setupAr(){try{when(ArCoreApk.getInstance().requestInstall(this,!installing)){ArCoreApk.InstallStatus.INSTALL_REQUESTED->{installing=true;return};ArCoreApk.InstallStatus.INSTALLED->Unit}
  val s=Session(this);val config=Config(s);config.depthMode=if(s.isDepthModeSupported(Config.DepthMode.AUTOMATIC))Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED;s.configure(config);session=s;scan.session=s;gl.onResume();s.resume()
  info.text=if(config.depthMode==Config.DepthMode.AUTOMATIC)"ARCORE READY  ·  DEPTH ENABLED" else "ARCORE READY  ·  DEPTH UNAVAILABLE"
 }catch(e:UnavailableException){info.text="ARCORE UNAVAILABLE: ${e.localizedMessage}";info.visibility=View.VISIBLE}catch(e:Exception){info.text="AR START ERROR: ${e.localizedMessage}";info.visibility=View.VISIBLE}}
 private fun exportGlb(){val data=scan.snapshot();if(data.isEmpty()){toast("Scan a scene first");return};Thread{try{
  val name="VectorAR_${mode}_${System.currentTimeMillis()}.glb";val values=ContentValues().apply{put(MediaStore.Downloads.DISPLAY_NAME,name);put(MediaStore.Downloads.MIME_TYPE,"model/gltf-binary");if(Build.VERSION.SDK_INT>=29)put(MediaStore.Downloads.IS_PENDING,1)}
  val uri=contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values)?:error("Cannot create output file");contentResolver.openOutputStream(uri).use{it!!.write(GlbExporter.create(data))}
  if(Build.VERSION.SDK_INT>=29){values.clear();values.put(MediaStore.Downloads.IS_PENDING,0);contentResolver.update(uri,values,null,null)}
  runOnUiThread{toast("Saved to Downloads: $name")}
 }catch(e:Exception){runOnUiThread{toast("Export failed: ${e.localizedMessage}")}}}.start()}
 private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
 override fun onResume(){super.onResume();if(::gl.isInitialized){scan.updateDisplayRotation(windowManager.defaultDisplay.rotation);gl.onResume()};try{session?.resume()}catch(_:Exception){if(::info.isInitialized)info.text="CAMERA UNAVAILABLE"}}
 @Suppress("DEPRECATION") override fun onConfigurationChanged(c:android.content.res.Configuration){super.onConfigurationChanged(c);if(::scan.isInitialized)scan.updateDisplayRotation(windowManager.defaultDisplay.rotation)}
 override fun onPause(){session?.pause();if(::gl.isInitialized)gl.onPause();super.onPause()}
 override fun onDestroy(){session?.close();session=null;super.onDestroy()}
 override fun onRequestPermissionsResult(r:Int,p:Array<out String>,g:IntArray){super.onRequestPermissionsResult(r,p,g);if(r==7&&g.firstOrNull()==PackageManager.PERMISSION_GRANTED)setupAr()else{info.text="CAMERA PERMISSION REQUIRED";info.visibility=View.VISIBLE}}
}