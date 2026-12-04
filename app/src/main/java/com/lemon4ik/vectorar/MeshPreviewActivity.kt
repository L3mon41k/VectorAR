package com.lemon4ik.vectorar

import android.app.Activity
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import android.opengl.Matrix

class MeshPreviewActivity:Activity(){
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);window.statusBarColor=Color.BLACK
  val root=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
  val gl=GLSurfaceView(this).apply{setEGLContextClientVersion(2);setRenderer(PreviewRenderer(MeshStore.mesh?:ScanMesh(floatArrayOf(),intArrayOf())));renderMode=GLSurfaceView.RENDERMODE_CONTINUOUSLY}
  root.addView(gl,FrameLayout.LayoutParams(-1,-1))
  val title=TextView(this).apply{text="SCAN PREVIEW";textSize=14f;letterSpacing=.12f;setTextColor(Color.WHITE);setPadding(20,30,20,20)}
  root.addView(title,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))
  val back=TextView(this).apply{text="DONE";gravity=Gravity.CENTER;textSize=12f;setTextColor(Color.WHITE);setBackgroundColor(0xAA202024.toInt());setPadding(28,16,28,16);setOnClickListener{finish()}}
  root.addView(back,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{bottomMargin=32})
  setContentView(root)
 }
}
private class PreviewRenderer(private val mesh:ScanMesh):GLSurfaceView.Renderer{
 private var program=0;private var buffer:java.nio.FloatBuffer?=null;private var count=0;private val mvp=FloatArray(16);private val proj=FloatArray(16);private val view=FloatArray(16);private val model=FloatArray(16);private val temp=FloatArray(16)
 override fun onSurfaceCreated(g:GL10?,c:EGLConfig?){
  GLES20.glClearColor(0.015f,0.02f,0.025f,1f)
  val vs="attribute vec3 p;uniform mat4 mvp;void main(){gl_Position=mvp*vec4(p,1.0);}"
  val fs="precision mediump float;void main(){gl_FragColor=vec4(0.20,0.78,1.0,1.0);}"
  fun sh(t:Int,s:String):Int{val id=GLES20.glCreateShader(t);GLES20.glShaderSource(id,s);GLES20.glCompileShader(id);return id}
  program=GLES20.glCreateProgram();GLES20.glAttachShader(program,sh(GLES20.GL_VERTEX_SHADER,vs));GLES20.glAttachShader(program,sh(GLES20.GL_FRAGMENT_SHADER,fs));GLES20.glLinkProgram(program)
  val edges=ArrayList<Float>();val v=mesh.vertices
  for(i in mesh.indices.indices step 3){val a=mesh.indices[i]*3;val b=mesh.indices[i+1]*3;val d=mesh.indices[i+2]*3
   for(k in 0..2){edges.add(v[a+k]);edges.add(v[b+k]);edges.add(v[b+k]);edges.add(v[d+k]);edges.add(v[d+k]);edges.add(v[a+k])}}
  count=edges.size/3;val bb=ByteBuffer.allocateDirect(edges.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer();for(x in edges)bb.put(x);bb.position(0);buffer=bb
 }
 override fun onSurfaceChanged(g:GL10?,w:Int,h:Int){GLES20.glViewport(0,0,w,h);Matrix.perspectiveM(proj,0,55f,w.toFloat()/h.coerceAtLeast(1),0.01f,100f)}
 override fun onDrawFrame(g:GL10?){GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT);val b=buffer?:return
  val v=mesh.vertices;if(v.isEmpty())return
  var cx=0f;var cy=0f;var cz=0f;for(i in v.indices step 3){cx+=v[i];cy+=v[i+1];cz+=v[i+2]};val n=(v.size/3).toFloat();cx/=n;cy/=n;cz/=n
  var radius=0f;for(i in v.indices step 3){radius=maxOf(radius,kotlin.math.sqrt((v[i]-cx)*(v[i]-cx)+(v[i+1]-cy)*(v[i+1]-cy)+(v[i+2]-cz)*(v[i+2]-cz)))};radius=radius.coerceAtLeast(.2f)
  Matrix.setLookAtM(view,0,cx,cy+radius*.7f,cz+radius*2.7f,cx,cy,cz,0f,1f,0f)
  Matrix.setIdentityM(model,0);Matrix.multiplyMM(temp,0,view,0,model,0);Matrix.multiplyMM(mvp,0,proj,0,temp,0)
  GLES20.glEnable(GLES20.GL_DEPTH_TEST);GLES20.glUseProgram(program);GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program,"mvp"),1,false,mvp,0)
  val p=GLES20.glGetAttribLocation(program,"p");GLES20.glEnableVertexAttribArray(p);GLES20.glVertexAttribPointer(p,3,GLES20.GL_FLOAT,false,12,b);GLES20.glLineWidth(1.5f);GLES20.glDrawArrays(GLES20.GL_LINES,0,count);GLES20.glDisableVertexAttribArray(p)
 }
}