package com.lemon4ik.vectorar

import android.app.Activity
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.TextView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.sqrt

class MeshPreviewActivity:Activity(){
 private lateinit var gl:GLSurfaceView
 private lateinit var renderer:PreviewRenderer
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  window.statusBarColor=Color.BLACK
  val root=FrameLayout(this).apply{setBackgroundColor(Color.rgb(8,11,16))}
  renderer=PreviewRenderer(MeshStore.mesh?:ScanMesh(floatArrayOf(),intArrayOf()))
  gl=GLSurfaceView(this).apply{
   setEGLContextClientVersion(2)
   setRenderer(renderer)
   renderMode=GLSurfaceView.RENDERMODE_CONTINUOUSLY
  }
  root.addView(gl,FrameLayout.LayoutParams(-1,-1))
  val title=TextView(this).apply{
   text="3D SCAN PREVIEW"
   textSize=14f;letterSpacing=.12f;setTextColor(Color.WHITE)
   setPadding(20,30,20,20)
  }
  root.addView(title,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))
  val hint=TextView(this).apply{
   text="DRAG TO ROTATE  ·  PINCH TO ZOOM"
   textSize=10f;letterSpacing=.08f;setTextColor(0xBFFFFFFF.toInt())
   setPadding(20,0,20,12)
  }
  root.addView(hint,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{bottomMargin=76})
  val back=TextView(this).apply{
   text="DONE";gravity=Gravity.CENTER;textSize=12f;letterSpacing=.1f
   setTextColor(Color.WHITE);setBackgroundColor(0xAA202830.toInt())
   setPadding(28,16,28,16);setOnClickListener{finish()}
  }
  root.addView(back,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{bottomMargin=28})
  var lastX=0f;var lastY=0f;var lastSpan=0f
  gl.setOnTouchListener{_,event->
   when(event.actionMasked){
    MotionEvent.ACTION_DOWN->{lastX=event.x;lastY=event.y;true}
    MotionEvent.ACTION_POINTER_DOWN->{lastSpan=span(event);true}
    MotionEvent.ACTION_MOVE->{
     if(event.pointerCount>=2){
      val now=span(event)
      if(lastSpan>0f&&now>0f)renderer.zoom((lastSpan/now).coerceIn(.85f,1.18f))
      lastSpan=now
     }else{
      renderer.rotate((event.x-lastX)*.006f,(event.y-lastY)*.006f)
     }
     lastX=event.x;lastY=event.y;gl.requestRender();true
    }
    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{lastSpan=0f;true}
    else->true
   }
  }
  setContentView(root)
 }
 private fun span(e:MotionEvent):Float{
  if(e.pointerCount<2)return 0f
  val dx=e.getX(0)-e.getX(1);val dy=e.getY(0)-e.getY(1)
  return sqrt(dx*dx+dy*dy)
 }
 override fun onResume(){super.onResume();if(::gl.isInitialized)gl.onResume()}
 override fun onPause(){if(::gl.isInitialized)gl.onPause();super.onPause()}
}

private class PreviewRenderer(private val mesh:ScanMesh):GLSurfaceView.Renderer{
 private var program=0
 private var buffer:FloatBuffer?=null
 private var vertexCount=0
 private val proj=FloatArray(16)
 private val view=FloatArray(16)
 private val model=FloatArray(16)
 private val mvp=FloatArray(16)
 private val temp=FloatArray(16)
 @Volatile private var yaw=.65f
 @Volatile private var pitch=.28f
 @Volatile private var zoomFactor=1f
 private var centerX=0f;private var centerY=0f;private var centerZ=0f;private var radius=1f
 fun rotate(dx:Float,dy:Float){yaw+=dx;pitch=(pitch+dy).coerceIn(-1.25f,1.25f)}
 fun zoom(factor:Float){zoomFactor=(zoomFactor*factor).coerceIn(.45f,3.5f)}
 override fun onSurfaceCreated(g:GL10?,c:EGLConfig?){
  GLES20.glClearColor(0.025f,0.035f,0.05f,1f)
  GLES20.glEnable(GLES20.GL_DEPTH_TEST)
  GLES20.glDisable(GLES20.GL_CULL_FACE)
  val vs="""
   attribute vec3 position;
   attribute vec3 normal;
   attribute vec3 color;
   uniform mat4 mvp;
   uniform mat4 model;
   varying vec3 vColor;
   varying float light;
   void main(){
    gl_Position=mvp*vec4(position,1.0);
    vec3 n=normalize(mat3(model)*normal);
    vec3 l=normalize(vec3(-0.35,0.75,0.55));
    light=0.38+0.62*max(dot(n,l),0.0);
    vColor=color;
   }
  """.trimIndent()
  val fs="""
   precision mediump float;
   varying vec3 vColor;
   varying float light;
   void main(){gl_FragColor=vec4(vColor*(0.42+0.58*light),1.0);}
  """.trimIndent()
  fun shader(type:Int,source:String):Int{
   val id=GLES20.glCreateShader(type)
   GLES20.glShaderSource(id,source);GLES20.glCompileShader(id)
   val ok=IntArray(1);GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,ok,0)
   check(ok[0]==GLES20.GL_TRUE){GLES20.glGetShaderInfoLog(id)}
   return id
  }
  program=GLES20.glCreateProgram()
  GLES20.glAttachShader(program,shader(GLES20.GL_VERTEX_SHADER,vs))
  GLES20.glAttachShader(program,shader(GLES20.GL_FRAGMENT_SHADER,fs))
  GLES20.glLinkProgram(program)
  val linked=IntArray(1);GLES20.glGetProgramiv(program,GLES20.GL_LINK_STATUS,linked,0)
  check(linked[0]==GLES20.GL_TRUE){GLES20.glGetProgramInfoLog(program)}
  buildSurfaceBuffer()
 }
 private fun buildSurfaceBuffer(){
  val v=mesh.vertices;val ids=mesh.indices
  if(v.size<9||ids.size<3)return
  val normals=FloatArray(v.size)
  val valid=ArrayList<Int>(ids.size)
  for(i in ids.indices step 3){
   if(i+2>=ids.size)break
   val a=ids[i];val b=ids[i+1];val c=ids[i+2]
   if(a<0||b<0||c<0||a*3+2>=v.size||b*3+2>=v.size||c*3+2>=v.size)continue
   val ax=v[a*3];val ay=v[a*3+1];val az=v[a*3+2]
   val ux=v[b*3]-ax;val uy=v[b*3+1]-ay;val uz=v[b*3+2]-az
   val vx=v[c*3]-ax;val vy=v[c*3+1]-ay;val vz=v[c*3+2]-az
   val nx=uy*vz-uz*vy;val ny=uz*vx-ux*vz;val nz=ux*vy-uy*vx
   if(nx*nx+ny*ny+nz*nz<1e-10f)continue
   for(index in intArrayOf(a,b,c)){normals[index*3]+=nx;normals[index*3+1]+=ny;normals[index*3+2]+=nz}
   valid.add(a);valid.add(b);valid.add(c)
  }
  if(valid.isEmpty())return
  var minX=Float.POSITIVE_INFINITY;var minY=minX;var minZ=minX
  var maxX=Float.NEGATIVE_INFINITY;var maxY=maxX;var maxZ=maxX
  for(i in v.indices step 3){
   minX=minOf(minX,v[i]);maxX=max(maxX,v[i])
   minY=minOf(minY,v[i+1]);maxY=max(maxY,v[i+1])
   minZ=minOf(minZ,v[i+2]);maxZ=max(maxZ,v[i+2])
  }
  centerX=(minX+maxX)*.5f;centerY=(minY+maxY)*.5f;centerZ=(minZ+maxZ)*.5f
  radius=max(.15f,sqrt((maxX-minX)*(maxX-minX)+(maxY-minY)*(maxY-minY)+(maxZ-minZ)*(maxZ-minZ))*.5f)
  val height=(maxY-minY).coerceAtLeast(.001f)
  val data=FloatArray(valid.size*9)
  var out=0
  for(index in valid){
   val k=index*3
   val nx=normals[k];val ny=normals[k+1];val nz=normals[k+2]
   val length=sqrt(nx*nx+ny*ny+nz*nz).coerceAtLeast(1e-6f)
   val t=((v[k+1]-minY)/height).coerceIn(0f,1f)
   // Continuous cool-to-warm height palette: blue -> cyan -> green -> amber.
   val red:Float;val green:Float;val blue:Float
   if(t<.33f){val q=t/.33f;red=.10f*(1-q);green=.35f+.55f*q;blue=1f}
   else if(t<.66f){val q=(t-.33f)/.33f;red=.10f+.12f*q;green=.90f;blue=1f-.78f*q}
   else{val q=(t-.66f)/.34f;red=.22f+.78f*q;green=.90f-.38f*q;blue=.22f*(1-q)}
   data[out++]=v[k];data[out++]=v[k+1];data[out++]=v[k+2]
   data[out++]=nx/length;data[out++]=ny/length;data[out++]=nz/length
   data[out++]=red;data[out++]=green;data[out++]=blue
  }
  vertexCount=valid.size
  buffer=ByteBuffer.allocateDirect(data.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply{put(data);position(0)}
 }
 override fun onSurfaceChanged(g:GL10?,w:Int,h:Int){
  GLES20.glViewport(0,0,w,h.coerceAtLeast(1))
  Matrix.perspectiveM(proj,0,48f,w.toFloat()/h.coerceAtLeast(1),max(.005f,radius*.005f),radius*12f+1f)
 }
 override fun onDrawFrame(g:GL10?){
  GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
  val b=buffer?:return
  val distance=radius*2.9f/zoomFactor
  val cp=kotlin.math.cos(pitch);val sp=kotlin.math.sin(pitch)
  val sx=kotlin.math.sin(yaw)*cp;val sy=sp;val sz=kotlin.math.cos(yaw)*cp
  Matrix.setLookAtM(view,0,centerX+sx*distance,centerY+sy*distance,centerZ+sz*distance,centerX,centerY,centerZ,0f,1f,0f)
  Matrix.setIdentityM(model,0)
  Matrix.multiplyMM(temp,0,view,0,model,0)
  Matrix.multiplyMM(mvp,0,proj,0,temp,0)
  GLES20.glUseProgram(program)
  GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program,"mvp"),1,false,mvp,0)
  GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program,"model"),1,false,model,0)
  val stride=9*4
  val p=GLES20.glGetAttribLocation(program,"position")
  val n=GLES20.glGetAttribLocation(program,"normal")
  val c=GLES20.glGetAttribLocation(program,"color")
  b.position(0);GLES20.glEnableVertexAttribArray(p);GLES20.glVertexAttribPointer(p,3,GLES20.GL_FLOAT,false,stride,b)
  b.position(3);GLES20.glEnableVertexAttribArray(n);GLES20.glVertexAttribPointer(n,3,GLES20.GL_FLOAT,false,stride,b)
  b.position(6);GLES20.glEnableVertexAttribArray(c);GLES20.glVertexAttribPointer(c,3,GLES20.GL_FLOAT,false,stride,b)
  GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,vertexCount)
  GLES20.glDisableVertexAttribArray(p);GLES20.glDisableVertexAttribArray(n);GLES20.glDisableVertexAttribArray(c)
 }
}
