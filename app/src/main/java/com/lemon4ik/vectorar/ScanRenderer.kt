package com.lemon4ik.vectorar
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Session
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CopyOnWriteArrayList
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class ScanRenderer(private val changed:(Int)->Unit):GLSurfaceView.Renderer {
 @Volatile var session:Session?=null
 @Volatile var scanning=false
 @Volatile var mode="room"
 @Volatile private var rotation=android.view.Surface.ROTATION_0
 @Volatile private var dirty=true
 private var uvReady=false
 fun updateDisplayRotation(value:Int){rotation=value;dirty=true}
 private val points=CopyOnWriteArrayList<Float>()
 fun snapshot()=points.toFloatArray()
 private var texture=0
 private var cameraProgram=0
 private var pointProgram=0
 private var width=1
 private var height=1
 private var frameNo=0
 private val quad=floatArrayOf(-1f,-1f,0f,0f,1f,-1f,1f,0f,-1f,1f,0f,1f,1f,1f,1f,1f)
 private lateinit var quadBuffer:FloatBuffer
 private val inUv=direct(8).asFloatBuffer()
 private val outUv=direct(8).asFloatBuffer()
 private val uv=floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f)
 private val view=FloatArray(16); private val proj=FloatArray(16); private val vp=FloatArray(16)
 private var pointData:FloatBuffer?=null
 private var pointCapacity=0
 private fun direct(n:Int)=ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder())
 override fun onSurfaceCreated(g:GL10?,c:EGLConfig?){
  GLES20.glClearColor(0f,0f,0f,1f)
  val ids=IntArray(1);GLES20.glGenTextures(1,ids,0);texture=ids[0]
  GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture)
  GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR)
  GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR)
  quadBuffer=direct(quad.size).asFloatBuffer().put(quad).apply{position(0)}
  cameraProgram=program("attribute vec4 p;attribute vec2 t;varying vec2 uv;void main(){gl_Position=p;uv=t;}",
   "#extension GL_OES_EGL_image_external : require\nprecision mediump float;uniform samplerExternalOES image;varying vec2 uv;void main(){gl_FragColor=texture2D(image,uv);}")
  pointProgram=program("attribute vec3 p;attribute vec3 c;uniform mat4 mvp;varying vec3 col;void main(){gl_Position=mvp*vec4(p,1.0);gl_PointSize=5.0;col=c;}",
   "precision mediump float;varying vec3 col;void main(){gl_FragColor=vec4(col,1.0);}")
 }
 override fun onSurfaceChanged(g:GL10?,w:Int,h:Int){width=w.coerceAtLeast(1);height=h.coerceAtLeast(1);GLES20.glViewport(0,0,width,height);dirty=true}
 override fun onDrawFrame(g:GL10?){
  GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
  val s=session?:return
  try{
   s.setCameraTextureNames(intArrayOf(texture))
   if(dirty){s.setDisplayGeometry(rotation,width,height);dirty=false;uvReady=false}
   val frame=s.update()
   if(frame.hasDisplayGeometryChanged() || !uvReady){
    inUv.position(0);inUv.put(uv).position(0);outUv.position(0)
    frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,inUv,Coordinates2d.TEXTURE_NORMALIZED,outUv)
    outUv.position(0)
    for(i in 0..3){quadBuffer.put(i*4+2,outUv.get(i*2));quadBuffer.put(i*4+3,outUv.get(i*2+1))}
    uvReady=true
   }
   drawCamera()
   frame.camera.getViewMatrix(view,0);frame.camera.getProjectionMatrix(proj,0,0.1f,100f)
   Matrix.multiplyMM(vp,0,proj,0,view,0);drawPoints()
   if(scanning && frameNo++%4==0)capture(frame)
  }catch(_:Exception){}
 }
 private fun drawCamera(){
  GLES20.glDisable(GLES20.GL_DEPTH_TEST);GLES20.glUseProgram(cameraProgram)
  val p=GLES20.glGetAttribLocation(cameraProgram,"p");val t=GLES20.glGetAttribLocation(cameraProgram,"t")
  GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture)
  GLES20.glUniform1i(GLES20.glGetUniformLocation(cameraProgram,"image"),0)
  quadBuffer.position(0);GLES20.glEnableVertexAttribArray(p);GLES20.glVertexAttribPointer(p,2,GLES20.GL_FLOAT,false,16,quadBuffer)
  quadBuffer.position(2);GLES20.glEnableVertexAttribArray(t);GLES20.glVertexAttribPointer(t,2,GLES20.GL_FLOAT,false,16,quadBuffer)
  GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);GLES20.glDisableVertexAttribArray(p);GLES20.glDisableVertexAttribArray(t)
 }
 private fun drawPoints(){
  val count=points.size/6;if(count==0)return
  val needed=count*6
  if(needed>pointCapacity){pointCapacity=needed;pointData=direct(needed).asFloatBuffer()}
  val data=pointData?:return;data.clear();for(v in points)data.put(v);data.position(0)
  GLES20.glEnable(GLES20.GL_DEPTH_TEST);GLES20.glUseProgram(pointProgram)
  GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(pointProgram,"mvp"),1,false,vp,0)
  val p=GLES20.glGetAttribLocation(pointProgram,"p");val c=GLES20.glGetAttribLocation(pointProgram,"c")
  GLES20.glEnableVertexAttribArray(p);GLES20.glVertexAttribPointer(p,3,GLES20.GL_FLOAT,false,24,data)
  data.position(3);GLES20.glEnableVertexAttribArray(c);GLES20.glVertexAttribPointer(c,3,GLES20.GL_FLOAT,false,24,data)
  GLES20.glDrawArrays(GLES20.GL_POINTS,0,count)
  GLES20.glDisableVertexAttribArray(p);GLES20.glDisableVertexAttribArray(c);GLES20.glDisable(GLES20.GL_DEPTH_TEST)
 }
 private fun capture(frame:com.google.ar.core.Frame){
  val image=try{frame.acquireDepthImage16Bits()}catch(_:Exception){return}
  image.use{depth->
   val plane=depth.planes[0];val bytes=plane.buffer.order(ByteOrder.LITTLE_ENDIAN)
   val intr=frame.camera.imageIntrinsics;val dims=intr.imageDimensions
   val fx=intr.focalLength[0]*depth.width/dims[0];val fy=intr.focalLength[1]*depth.height/dims[1]
   val cx=intr.principalPoint[0]*depth.width/dims[0];val cy=intr.principalPoint[1]*depth.height/dims[1]
   val pose=frame.camera.pose;val step=if(mode=="room")8 else 5;val limit=if(mode=="room")85000 else 40000
   val added=ArrayList<Float>();var y=0
   while(y<depth.height && points.size/6+added.size/6<limit){var x=0
    while(x<depth.width && points.size/6+added.size/6<limit){
     val off=y*plane.rowStride+x*plane.pixelStride
     if(off+1<bytes.limit()){val mm=bytes.getShort(off).toInt() and 0xffff
      if(mm in 150..6000){val z=mm/1000f;val w=pose.transformPoint(floatArrayOf((x-cx)*z/fx,-(y-cy)*z/fy,-z))
       added.add(w[0]);added.add(w[1]);added.add(w[2]);added.add(0.25f);added.add(0.72f);added.add(0.95f)}}
     x+=step
    };y+=step
   }
   points.addAll(added);if(added.isNotEmpty())changed(points.size/6)
  }
 }
 private fun program(vs:String,fs:String):Int{
  fun shader(type:Int,src:String):Int{val id=GLES20.glCreateShader(type);GLES20.glShaderSource(id,src);GLES20.glCompileShader(id);val ok=IntArray(1);GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,ok,0);check(ok[0]==GLES20.GL_TRUE){GLES20.glGetShaderInfoLog(id)};return id}
  val id=GLES20.glCreateProgram();GLES20.glAttachShader(id,shader(GLES20.GL_VERTEX_SHADER,vs));GLES20.glAttachShader(id,shader(GLES20.GL_FRAGMENT_SHADER,fs));GLES20.glLinkProgram(id)
  val ok=IntArray(1);GLES20.glGetProgramiv(id,GLES20.GL_LINK_STATUS,ok,0);check(ok[0]==GLES20.GL_TRUE){GLES20.glGetProgramInfoLog(id)};return id
 }
}