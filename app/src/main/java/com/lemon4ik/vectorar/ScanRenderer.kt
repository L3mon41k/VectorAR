package com.lemon4ik.vectorar

import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.Surface
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Session
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class ScanMesh(val vertices: FloatArray, val indices: IntArray)
private data class VertexKey(val x:Int,val y:Int,val z:Int)
private data class EdgeKey(val a:Int,val b:Int)
private data class TriangleKey(val a:Int,val b:Int,val c:Int)

class ScanRenderer(private val changed:(Int)->Unit):GLSurfaceView.Renderer {
 @Volatile var session:Session?=null
 @Volatile var scanning=false
 @Volatile var mode="room"
 @Volatile private var rotation=Surface.ROTATION_0
 @Volatile private var dirty=true
 @Volatile private var previewOnly=false
 fun updateDisplayRotation(value:Int){rotation=value;dirty=true}
 fun setPreviewOnly(value:Boolean){previewOnly=value}
 private val vertices=ArrayList<Float>()
 private val triangles=ArrayList<Int>()
 private val lineVertices=ArrayList<Float>()
 private val vertexMap=HashMap<VertexKey,Int>()
 private val edgeSet=HashSet<EdgeKey>()
 private val triangleSet=HashSet<TriangleKey>()
 @Synchronized fun snapshot():ScanMesh=ScanMesh(vertices.toFloatArray(),triangles.toIntArray())
 @Synchronized fun clearScan(){vertices.clear();triangles.clear();lineVertices.clear();vertexMap.clear();edgeSet.clear();triangleSet.clear();changed(0)}
 private var texture=0
 private var cameraProgram=0
 private var lineProgram=0
 private var width=1
 private var height=1
 private var frameNo=0
 private val quad=floatArrayOf(-1f,-1f,0f,0f,1f,-1f,1f,0f,-1f,1f,0f,1f,1f,1f,1f,1f)
 private lateinit var quadBuffer:FloatBuffer
 private val inUv=direct(8).asFloatBuffer()
 private val outUv=direct(8).asFloatBuffer()
 private val uv=floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f)
 private val view=FloatArray(16)
 private val proj=FloatArray(16)
 private val vp=FloatArray(16)
 private var gpuLines:FloatBuffer?=null
 private var gpuCapacity=0
 private fun direct(n:Int)=ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder())
 override fun onSurfaceCreated(g:GL10?,c:EGLConfig?){
  GLES20.glClearColor(0f,0f,0f,1f)
  val ids=IntArray(1);GLES20.glGenTextures(1,ids,0);texture=ids[0]
  GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture)
  GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR)
  GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR)
  quadBuffer=direct(quad.size).asFloatBuffer().put(quad).apply{position(0)}
  cameraProgram=program("attribute vec4 p;attribute vec2 t;varying vec2 uv;void main(){gl_Position=p;uv=t;}","#extension GL_OES_EGL_image_external : require\nprecision mediump float;uniform samplerExternalOES image;varying vec2 uv;void main(){gl_FragColor=texture2D(image,uv);}")
  lineProgram=program("attribute vec3 p;uniform mat4 mvp;void main(){gl_Position=mvp*vec4(p,1.0);gl_PointSize=3.5;}","precision mediump float;void main(){gl_FragColor=vec4(1.0,1.0,1.0,0.58);}")
 }
 override fun onSurfaceChanged(g:GL10?,w:Int,h:Int){width=w.coerceAtLeast(1);height=h.coerceAtLeast(1);GLES20.glViewport(0,0,width,height);dirty=true}
 override fun onDrawFrame(g:GL10?){
  GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
  val s=session?:return
  try{
   s.setCameraTextureNames(intArrayOf(texture))
   if(dirty){s.setDisplayGeometry(rotation,width,height);dirty=false}
   val frame=s.update()
   inUv.position(0);inUv.put(uv).position(0);outUv.position(0)
   frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,inUv,Coordinates2d.TEXTURE_NORMALIZED,outUv)
   outUv.position(0)
   for(i in 0..3){quadBuffer.put(i*4+2,outUv.get(i*2));quadBuffer.put(i*4+3,outUv.get(i*2+1))}
   drawCamera()
   frame.camera.getViewMatrix(view,0);frame.camera.getProjectionMatrix(proj,0,0.1f,100f)
   Matrix.multiplyMM(vp,0,proj,0,view,0)
   if(scanning && frameNo++%3==0)capture(frame)
   drawMesh()
  }catch(_:Exception){}
 }
 private fun drawCamera(){
  GLES20.glDisable(GLES20.GL_DEPTH_TEST);GLES20.glUseProgram(cameraProgram)
  val p=GLES20.glGetAttribLocation(cameraProgram,"p");val t=GLES20.glGetAttribLocation(cameraProgram,"t")
  GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture)
  GLES20.glUniform1i(GLES20.glGetUniformLocation(cameraProgram,"image"),0)
  quadBuffer.position(0);GLES20.glEnableVertexAttribArray(p);GLES20.glVertexAttribPointer(p,2,GLES20.GL_FLOAT,false,16,quadBuffer)
  quadBuffer.position(2);GLES20.glEnableVertexAttribArray(t);GLES20.glVertexAttribPointer(t,2,GLES20.GL_FLOAT,false,16,quadBuffer)
  GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4)
  GLES20.glDisableVertexAttribArray(p);GLES20.glDisableVertexAttribArray(t)
 }
 private fun drawMesh(){
  val data=synchronized(this){if(vertices.isEmpty())return;vertices.toFloatArray()}
  if(data.size>gpuCapacity){gpuCapacity=data.size;gpuLines=direct(gpuCapacity).asFloatBuffer()}
  val b=gpuLines?:return
  b.clear();b.put(data);b.position(0)
  GLES20.glEnable(GLES20.GL_DEPTH_TEST)
  GLES20.glEnable(GLES20.GL_BLEND)
  GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA)
  GLES20.glUseProgram(lineProgram)
  GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProgram,"mvp"),1,false,vp,0)
  val p=GLES20.glGetAttribLocation(lineProgram,"p")
  GLES20.glEnableVertexAttribArray(p)
  GLES20.glVertexAttribPointer(p,3,GLES20.GL_FLOAT,false,12,b)
  GLES20.glDrawArrays(GLES20.GL_POINTS,0,data.size/3)
  GLES20.glDisableVertexAttribArray(p)
  GLES20.glDisable(GLES20.GL_BLEND)
  GLES20.glDisable(GLES20.GL_DEPTH_TEST)
 }
 private fun capture(frame:Frame){
  val image=try{frame.acquireDepthImage16Bits()}catch(_:Exception){return}
  image.use{depth->
   val plane=depth.planes[0]
   val bytes=plane.buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
   val intr=frame.camera.imageIntrinsics
   val dims=intr.imageDimensions
   val fx=intr.focalLength[0]*depth.width/dims[0]
   val fy=intr.focalLength[1]*depth.height/dims[1]
   val cx=intr.principalPoint[0]*depth.width/dims[0]
   val cy=intr.principalPoint[1]*depth.height/dims[1]
   if(fx<=0f||fy<=0f)return
   val step=if(mode=="room")8 else 5
   val cols=(depth.width+step-1)/step
   val rows=(depth.height+step-1)/step
   val local=Array(rows){FloatArray(cols){Float.NaN}}
   val world=Array(rows){arrayOfNulls<FloatArray>(cols)}
   val pose=frame.camera.pose
   for(gy in 0 until rows)for(gx in 0 until cols){
    val x=gx*step;val y=gy*step
    if(x>=depth.width||y>=depth.height)continue
    val off=y*plane.rowStride+x*plane.pixelStride
    if(off<0||off+1>=bytes.limit())continue
    val mm=bytes.getShort(off).toInt() and 0xffff
    if(mm !in 250..5000)continue
    val z=mm/1000f
    local[gy][gx]=z
    world[gy][gx]=pose.transformPoint(floatArrayOf((x-cx)*z/fx,-(y-cy)*z/fy,-z))
   }
   synchronized(this){
    if(vertices.size/3>=180000)return
    val map=Array(rows){IntArray(cols){-1}}
    for(y in 0 until rows)for(x in 0 until cols){
     val w=world[y][x]?:continue
     val key=VertexKey((w[0]/0.02f).roundToInt(),(w[1]/0.02f).roundToInt(),(w[2]/0.02f).roundToInt())
     var index=vertexMap[key]
     if(index==null){
      if(vertices.size/3>=180000)continue
      index=vertices.size/3
      vertices.add(w[0]);vertices.add(w[1]);vertices.add(w[2])
      vertexMap[key]=index
     }
     map[y][x]=index
    }
    fun distance(a:Int,b:Int):Float{
     val ax=vertices[a*3];val ay=vertices[a*3+1];val az=vertices[a*3+2]
     val bx=vertices[b*3];val by=vertices[b*3+1];val bz=vertices[b*3+2]
     val dx=ax-bx;val dy=ay-by;val dz=az-bz
     return sqrt(dx*dx+dy*dy+dz*dz)
    }
    fun addEdge(a:Int,b:Int){
     if(a==b)return
     val key=if(a<b)EdgeKey(a,b)else EdgeKey(b,a)
     if(edgeSet.add(key)){
      lineVertices.add(vertices[a*3]);lineVertices.add(vertices[a*3+1]);lineVertices.add(vertices[a*3+2])
      lineVertices.add(vertices[b*3]);lineVertices.add(vertices[b*3+1]);lineVertices.add(vertices[b*3+2])
     }
    }
    fun addTriangle(a:Int,b:Int,c:Int){
     if(a<0||b<0||c<0||a==b||b==c||a==c)return
     if(distance(a,b)>0.11f||distance(b,c)>0.11f||distance(c,a)>0.11f)return
     val sorted=intArrayOf(a,b,c).sorted()
     val key=TriangleKey(sorted[0],sorted[1],sorted[2])
     if(!triangleSet.add(key))return
     triangles.add(a);triangles.add(b);triangles.add(c)
     addEdge(a,b);addEdge(b,c);addEdge(c,a)
    }
    for(y in 0 until rows-1)for(x in 0 until cols-1){
     val z0=local[y][x];val z1=local[y][x+1];val z2=local[y+1][x];val z3=local[y+1][x+1]
     if(z0.isNaN()||z1.isNaN()||z2.isNaN()||z3.isNaN())continue
     val minZ=minOf(z0,z1,z2,z3);val maxZ=maxOf(z0,z1,z2,z3)
     if(maxZ-minZ>maxOf(0.06f,minZ*0.025f))continue
     val a=map[y][x];val b=map[y][x+1];val c=map[y+1][x];val d=map[y+1][x+1]
     addTriangle(a,c,b);addTriangle(b,c,d)
    }
    changed(vertices.size/3)
   }
  }
 }
 private fun program(vs:String,fs:String):Int{
  fun shader(type:Int,src:String):Int{
   val id=GLES20.glCreateShader(type);GLES20.glShaderSource(id,src);GLES20.glCompileShader(id)
   val ok=IntArray(1);GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,ok,0)
   check(ok[0]==GLES20.GL_TRUE){GLES20.glGetShaderInfoLog(id)}
   return id
  }
  val id=GLES20.glCreateProgram();GLES20.glAttachShader(id,shader(GLES20.GL_VERTEX_SHADER,vs));GLES20.glAttachShader(id,shader(GLES20.GL_FRAGMENT_SHADER,fs));GLES20.glLinkProgram(id)
  val ok=IntArray(1);GLES20.glGetProgramiv(id,GLES20.GL_LINK_STATUS,ok,0)
  check(ok[0]==GLES20.GL_TRUE){GLES20.glGetProgramInfoLog(id)}
  return id
 }
}