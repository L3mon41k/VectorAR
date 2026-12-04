package com.lemon4ik.vectorar

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

object GlbExporter {
    private fun align4(n: Int) = (n + 3) and -4
    fun create(points: FloatArray): ByteArray {
        require(points.size >= 6 && points.size % 6 == 0)
        val count = points.size / 6
        val posBytes = count * 12
        val colorBytes = count * 3
        val binLen = align4(posBytes + colorBytes)
        val bin = ByteBuffer.allocate(binLen).order(ByteOrder.LITTLE_ENDIAN)
        var minX = Float.POSITIVE_INFINITY; var minY = minX; var minZ = minX
        var maxX = Float.NEGATIVE_INFINITY; var maxY = maxX; var maxZ = maxX
        for (i in 0 until count) {
            val k = i * 6; val x = points[k]; val y = points[k+1]; val z = points[k+2]
            bin.putFloat(x); bin.putFloat(y); bin.putFloat(z)
            minX = min(minX,x); minY = min(minY,y); minZ = min(minZ,z)
            maxX = max(maxX,x); maxY = max(maxY,y); maxZ = max(maxZ,z)
        }
        for (i in 0 until count) {
            val k = i * 6
            for (j in 3..5) bin.put((points[k+j].coerceIn(0f,1f)*255).toInt().toByte())
        }
        while (bin.position() < binLen) bin.put(0)
        val json = JSONObject().apply {
            put("asset",JSONObject().put("version","2.0").put("generator","VectorAR"))
            put("scene",0)
            put("scenes",JSONArray().put(JSONObject().put("nodes",JSONArray().put(0))))
            put("nodes",JSONArray().put(JSONObject().put("mesh",0).put("name","VectorAR point cloud")))
            put("meshes",JSONArray().put(JSONObject().put("primitives",JSONArray().put(
                JSONObject().put("attributes",JSONObject().put("POSITION",0).put("COLOR_0",1)).put("mode",0)))))
            put("buffers",JSONArray().put(JSONObject().put("byteLength",binLen)))
            put("bufferViews",JSONArray()
                .put(JSONObject().put("buffer",0).put("byteOffset",0).put("byteLength",posBytes).put("target",34962))
                .put(JSONObject().put("buffer",0).put("byteOffset",posBytes).put("byteLength",colorBytes).put("target",34962)))
            put("accessors",JSONArray()
                .put(JSONObject().put("bufferView",0).put("componentType",5126).put("count",count).put("type","VEC3")
                    .put("min",JSONArray().put(minX).put(minY).put(minZ)).put("max",JSONArray().put(maxX).put(maxY).put(maxZ)))
                .put(JSONObject().put("bufferView",1).put("componentType",5121).put("normalized",true).put("count",count).put("type","VEC3")))
        }
        val raw = json.toString().toByteArray(Charsets.UTF_8)
        val jsonLen = align4(raw.size)
        val jsonBytes = ByteArray(jsonLen) { 0x20 }.also { raw.copyInto(it) }
        val total = 12 + 8 + jsonLen + 8 + binLen
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67); out.putInt(2); out.putInt(total)
        out.putInt(jsonLen); out.putInt(0x4E4F534A); out.put(jsonBytes)
        out.putInt(binLen); out.putInt(0x004E4942); out.put(bin.array())
        return out.array()
    }
}
