package com.lemon4ik.vectorar

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

object GlbExporter {
 private fun align4(n:Int)=(n+3) and -4
 fun create(mesh:ScanMesh):ByteArray {
  val vertices=mesh.vertices;val indices=mesh.indices
  require(vertices.size>=9 && vertices.size%3==0 && indices.size>=3 && indices.size%3==0)
  val count=vertices.size/3;val posBytes=count*12;val indexOffset=align4(posBytes);val indexBytes=indices.size*4
  val binLen=align4(indexOffset+indexBytes);val bin=ByteBuffer.allocate(binLen).order(ByteOrder.LITTLE_ENDIAN)
  var minX=Float.POSITIVE_INFINITY;var minY=minX;var minZ=minX;var maxX=Float.NEGATIVE_INFINITY;var maxY=maxX;var maxZ=maxX
  for(i in 0 until count){val x=vertices[i*3];val y=vertices[i*3+1];val z=vertices[i*3+2];bin.putFloat(x);bin.putFloat(y);bin.putFloat(z);minX=min(minX,x);minY=min(minY,y);minZ=min(minZ,z);maxX=max(maxX,x);maxY=max(maxY,y);maxZ=max(maxZ,z)}
  while(bin.position()<indexOffset)bin.put(0)
  for(i in indices)bin.putInt(i)
  val json=JSONObject().apply{
   put("asset",JSONObject().put("version","2.0").put("generator","VectorAR surface reconstruction"))
   put("scene",0);put("scenes",JSONArray().put(JSONObject().put("nodes",JSONArray().put(0))))
   put("nodes",JSONArray().put(JSONObject().put("mesh",0).put("name","VectorAR reconstructed surface")))
   put("meshes",JSONArray().put(JSONObject().put("primitives",JSONArray().put(JSONObject().put("attributes",JSONObject().put("POSITION",0)).put("indices",1).put("mode",4)))))
   put("buffers",JSONArray().put(JSONObject().put("byteLength",binLen)))
   put("bufferViews",JSONArray().put(JSONObject().put("buffer",0).put("byteOffset",0).put("byteLength",posBytes).put("target",34962)).put(JSONObject().put("buffer",0).put("byteOffset",indexOffset).put("byteLength",indexBytes).put("target",34963)))
   put("accessors",JSONArray().put(JSONObject().put("bufferView",0).put("componentType",5126).put("count",count).put("type","VEC3").put("min",JSONArray().put(minX).put(minY).put(minZ)).put("max",JSONArray().put(maxX).put(maxY).put(maxZ))).put(JSONObject().put("bufferView",1).put("componentType",5125).put("count",indices.size).put("type","SCALAR")))
  }
  val raw=json.toString().toByteArray(Charsets.UTF_8);val jl=align4(raw.size);val jb=ByteArray(jl){0x20}.also{raw.copyInto(it)}
  val total=12+8+jl+8+binLen;val out=ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
  out.putInt(0x46546C67);out.putInt(2);out.putInt(total);out.putInt(jl);out.putInt(0x4E4F534A);out.put(jb);out.putInt(binLen);out.putInt(0x004E4942);out.put(bin.array());return out.array()
 }
}