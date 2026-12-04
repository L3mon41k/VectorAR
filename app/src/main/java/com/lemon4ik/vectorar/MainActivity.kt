package com.lemon4ik.vectorar

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.google.ar.core.ArCoreApk
import com.google.ar.core.CameraConfig
import com.google.ar.core.CameraConfigFilter
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.exceptions.UnavailableException
import java.util.EnumSet

object MeshStore { @Volatile var mesh:ScanMesh?=null }

class MainActivity:Activity(){
 private lateinit var gl:GLSurfaceView;private lateinit var scan:ScanRenderer;private lateinit var info:TextView
 private lateinit var capture:CaptureButton;private lateinit var selector:ModeSelector
 private var session:Session?=null;private var installing=false;private var active=false;private var mode="room"
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
  window.statusBarColor=Color.TRANSPARENT;window.navigationBarColor=Color.BLACK
  if(Build.VERSION.SDK_INT>=29)window.isNavigationBarContrastEnforced=false
  gl=GLSurfaceView(this).apply{setEGLContextClientVersion(2);preserveEGLContextOnPause=true}
  scan=ScanRenderer{n->runOnUiThread{if(::info.isInitialized)info.text="SURFACE MESH  ·  %,d VERTICES".format(n)}}
  gl.setRenderer(scan);gl.renderMode=GLSurfaceView.RENDERMODE_CONTINUOUSLY
  val root=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)};root.addView(gl,FrameLayout.LayoutParams(-1,-1))
  val title=TextView(this).apply{text="VECTORAR";textSize=18f;letterSpacing=.12f;setTextColor(Color.WHITE);typeface=android.graphics.Typeface.DEFAULT_BOLD}
  info=TextView(this).apply{text="CONNECTING TO ARCORE";textSize=11f;letterSpacing=.04f;setTextColor(Color.WHITE);setPadding(dp(12),dp(8),dp(12),dp(8));background=glassBg()}
  val top=android.widget.LinearLayout(this).apply{orientation=android.widget.LinearLayout.VERTICAL;addView(title);addView(info)}
  root.addView(top,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.START).apply{setMargins(dp(20),dp(32),dp(12),0)})
  selector=ModeSelector(this){setMode(it)}
  root.addView(selector,FrameLayout.LayoutParams(dp(220),dp(54),Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{bottomMargin=dp(112)})
  capture=CaptureButton(this){toggleScan()}
  root.addView(capture,FrameLayout.LayoutParams(dp(72),dp(72),Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{bottomMargin=dp(24)})
  val view=TextView(this).apply{text="VIEW";textSize=12f;letterSpacing=.12f;gravity=Gravity.CENTER;setTextColor(Color.WHITE);background=glassBg();setPadding(dp(18),0,dp(18),0);setOnClickListener{openPreview()}}
  root.addView(view,FrameLayout.LayoutParams(dp(92),dp(48),Gravity.BOTTOM or Gravity.END).apply{setMargins(0,0,dp(18),dp(36))})
  setContentView(root)
  if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)setupAr()else requestPermissions(arrayOf(Manifest.permission.CAMERA),7)
 }
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun glassBg()=GradientDrawable().apply{shape=GradientDrawable.RECTANGLE;cornerRadius=dp(24).toFloat();setColor(0xB91A1A1D.toInt());setStroke(dp(1),0x66FFFFFF)}
 private fun setMode(value:String){if(active)return;mode=value;scan.mode=value;selector.setMode(value);info.text=if(value=="room")"ROOM RECONSTRUCTION" else "OBJECT RECONSTRUCTION"}
 private fun toggleScan(){
  if(session==null){toast("ARCore is not ready");return}
  active=!active;scan.scanning=active;capture.setRecording(active)
  if(active)info.text="SCANNING  ·  MOVE SLOWLY AROUND THE SURFACE" else info.text="SCAN PAUSED"
 }
 private fun setupAr(){try{
  when(ArCoreApk.getInstance().requestInstall(this,!installing)){ArCoreApk.InstallStatus.INSTALL_REQUESTED->{installing=true;return};ArCoreApk.InstallStatus.INSTALLED->Unit}
  val s=Session(this)
  try{
   val filter=CameraConfigFilter(s).apply{setTargetFps(EnumSet.of(CameraConfig.TargetFps.TARGET_FPS_60))}
   val fast=s.getSupportedCameraConfigs(filter)
   val configs=if(fast.isNotEmpty())fast else s.getSupportedCameraConfigs(CameraConfigFilter(s))
   val best=configs.maxByOrNull{it.imageSize.width*it.imageSize.height}
   if(best!=null)s.cameraConfig=best
  }catch(_:Exception){}
  val config=Config(s);config.depthMode=if(s.isDepthModeSupported(Config.DepthMode.AUTOMATIC))Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
  s.configure(config);session=s;scan.session=s;gl.onResume();s.resume()
  info.text=if(config.depthMode==Config.DepthMode.AUTOMATIC)"ARCORE READY  ·  DEPTH SURFACE SCAN" else "DEPTH API UNAVAILABLE"
 }catch(e:UnavailableException){info.text="ARCORE UNAVAILABLE: ${e.localizedMessage}"}catch(e:Exception){info.text="AR START ERROR: ${e.localizedMessage}"}}
 private fun openPreview(){
  val mesh=scan.snapshot()
  if(mesh.indices.isEmpty()){toast("Scan a surface first");return}
  MeshStore.mesh=mesh
  startActivity(android.content.Intent(this,MeshPreviewActivity::class.java))
 }
 private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
 override fun onResume(){super.onResume();if(::gl.isInitialized){scan.updateDisplayRotation(windowManager.defaultDisplay.rotation);gl.onResume()};try{session?.resume()}catch(_:Exception){if(::info.isInitialized)info.text="CAMERA UNAVAILABLE"}}
 @Suppress("DEPRECATION") override fun onConfigurationChanged(c:android.content.res.Configuration){super.onConfigurationChanged(c);if(::scan.isInitialized)scan.updateDisplayRotation(windowManager.defaultDisplay.rotation)}
 override fun onPause(){session?.pause();if(::gl.isInitialized)gl.onPause();super.onPause()}
 override fun onDestroy(){session?.close();session=null;super.onDestroy()}
 override fun onRequestPermissionsResult(r:Int,p:Array<out String>,g:IntArray){super.onRequestPermissionsResult(r,p,g);if(r==7&&g.firstOrNull()==PackageManager.PERMISSION_GRANTED)setupAr()else{info.text="CAMERA PERMISSION REQUIRED"}}
}

private class CaptureButton(context:android.content.Context,val action:()->Unit):View(context){
 private val paint=Paint(3)
 private var recording=false
 init{setOnClickListener{action()}}
 fun setRecording(v:Boolean){recording=v;invalidate()}
 override fun onDraw(c:Canvas){super.onDraw(c);val x=width/2f;val y=height/2f;paint.color=Color.WHITE;paint.style=Paint.Style.FILL;c.drawCircle(x,y,width*.39f,paint);paint.color=if(recording)Color.rgb(210,35,55)else Color.WHITE;paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(3).toFloat();c.drawCircle(x,y,width*.45f,paint);if(recording){paint.style=Paint.Style.FILL;c.drawRoundRect(x-dp(9),y-dp(9),x+dp(9),y+dp(9),dp(3).toFloat(),dp(3).toFloat(),paint)}}
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}

private class ModeSelector(context:android.content.Context,val changed:(String)->Unit):View(context){
 private val p=Paint(3);private var mode="room";private val room=android.graphics.RectF();private val obj=android.graphics.RectF()
 init{isClickable=true}
 fun setMode(v:String){mode=v;invalidate()}
 override fun onDraw(c:Canvas){super.onDraw(c);val w=width.toFloat();val h=height.toFloat();p.style=Paint.Style.FILL;p.color=0xB91A1A1D.toInt();c.drawRoundRect(0f,0f,w,h,h/2,h/2,p)
  val half=w/2;val active=if(mode=="room")android.graphics.RectF(3f,3f,half-2,h-3)else android.graphics.RectF(half+2,3f,w-3,h-3)
  p.color=0xFF3B4148.toInt();c.drawRoundRect(active,h/2,h/2,p)
  drawRoom(c,half*.45f,h/2);drawObject(c,half+half*.45f,h/2)
  p.color=Color.WHITE;p.textSize=dp(11).toFloat();p.typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL);p.textAlign=Paint.Align.CENTER
  c.drawText("ROOM",half*.95f,h*.58f,p);c.drawText("OBJECT",half+half*.95f,h*.58f,p)
 }
 private fun drawRoom(c:Canvas,x:Float,y:Float){p.color=Color.WHITE;p.style=Paint.Style.STROKE;p.strokeWidth=dp(1.7f);c.drawRect(x-dp(8),y-dp(7),x+dp(8),y+dp(7),p);c.drawLine(x-dp(8),y-dp(2),x+dp(8),y-dp(2),p)}
 private fun drawObject(c:Canvas,x:Float,y:Float){p.color=Color.WHITE;p.style=Paint.Style.STROKE;p.strokeWidth=dp(1.7f);c.drawRoundRect(x-dp(6),y-dp(8),x+dp(6),y+dp(8),dp(2).toFloat(),dp(2).toFloat(),p)}
 override fun onTouchEvent(e:MotionEvent):Boolean{if(e.action==MotionEvent.ACTION_UP){changed(if(e.x<width/2f)"room" else "object");performClick();return true};return true}
 override fun performClick():Boolean{super.performClick();return true}
 private fun dp(v:Int)=v*resources.displayMetrics.density
 private fun dp(v:Float)=v*resources.displayMetrics.density
}