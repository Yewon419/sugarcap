package com.sugarcap.app.idle

import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream

/** 사각형(캔버스 픽셀 또는 pt). iOS CGRect. */
data class Box(val x: Double, val y: Double, val width: Double, val height: Double) {
    val minX: Double get() = x
    val minY: Double get() = y
    val maxX: Double get() = x + width
    val maxY: Double get() = y + height
    val midX: Double get() = x + width / 2
    val midY: Double get() = y + height / 2

    fun contains(px: Double, py: Double): Boolean = px >= minX && px < maxX && py >= minY && py < maxY

    fun inset(dx: Double, dy: Double): Box = Box(x + dx, y + dy, width - 2 * dx, height - 2 * dy)
}

data class Point(val x: Double, val y: Double) {
    fun applying(t: Affine): Point = t.apply(this)

    companion object {
        val ZERO = Point(0.0, 0.0)
    }
}

data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3): Vec3 = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun times(k: Double): Vec3 = Vec3(x * k, y * k, z * k)
    operator fun unaryMinus(): Vec3 = Vec3(-x, -y, -z)
    infix fun dot(o: Vec3): Double = x * o.x + y * o.y + z * o.z

    fun normalized(): Vec3 {
        val length = kotlin.math.sqrt(this dot this)
        return Vec3(x / length, y / length, z / length)
    }

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)
    }
}

/**
 * 2D 아핀 변환(iOS CGAffineTransform과 같은 뜻). x' = a·x + c·y + tx, y' = b·x + d·y + ty.
 * `then(other)`는 이 변환 다음에 other(iOS `concatenating`).
 */
data class Affine(
    val a: Double = 1.0,
    val b: Double = 0.0,
    val c: Double = 0.0,
    val d: Double = 1.0,
    val tx: Double = 0.0,
    val ty: Double = 0.0,
) {
    fun apply(p: Point): Point = Point(a * p.x + c * p.y + tx, b * p.x + d * p.y + ty)

    fun then(o: Affine): Affine = Affine(
        a = a * o.a + b * o.c,
        b = a * o.b + b * o.d,
        c = c * o.a + d * o.c,
        d = c * o.b + d * o.d,
        tx = tx * o.a + ty * o.c + o.tx,
        ty = tx * o.b + ty * o.d + o.ty,
    )

    fun inverted(): Affine {
        val det = a * d - b * c
        return Affine(
            a = d / det,
            b = -b / det,
            c = -c / det,
            d = a / det,
            tx = (c * ty - d * tx) / det,
            ty = (b * tx - a * ty) / det,
        )
    }

    /** 사각형 네 꼭짓점을 옮긴 뒤 감싸는 사각형(iOS `CGRect.applying`). */
    fun apply(box: Box): Box {
        val corners = listOf(
            apply(Point(box.minX, box.minY)), apply(Point(box.maxX, box.minY)),
            apply(Point(box.minX, box.maxY)), apply(Point(box.maxX, box.maxY)),
        )
        val left = corners.minOf { it.x }
        val top = corners.minOf { it.y }
        return Box(left, top, corners.maxOf { it.x } - left, corners.maxOf { it.y } - top)
    }

    companion object {
        val IDENTITY = Affine()

        fun translation(x: Double, y: Double): Affine = Affine(tx = x, ty = y)

        fun scale(x: Double, y: Double): Affine = Affine(a = x, d = y)

        fun rotation(radians: Double): Affine {
            val cos = kotlin.math.cos(radians)
            val sin = kotlin.math.sin(radians)
            return Affine(a = cos, b = sin, c = -sin, d = cos)
        }
    }
}

/**
 * 대기 자세 그림 하나(iOS Idle/IdleRig.swift). 조각 PNG는 0.2배로 줄여 두고 `frame` 크기로 늘려 그린다.
 * 좌표는 전부 원본 캔버스 픽셀.
 */
data class IdleArt(
    val bbox: Box,
    val rimLineY: Double?,
    val eyes: List<Eye>,
    val body: Box,
    val parts: List<Part>,
    val cube: IdleCube?,
) {
    data class Eye(val box: Box, val lid: String)

    data class Part(
        val name: String,
        val isFront: Boolean,
        val isOverlay: Boolean,
        val isCube: Boolean,
        /** 잔 앞에 그리는 조각(z `cup`, 로슈 빼꼼 손). 잔 누끼로 지우지 않는다. */
        val isOverCup: Boolean,
        val frame: Box,
        val pivot: Point,
    ) {
        val isFoot: Boolean get() = !isOverlay && !isCube && !isOverCup && name.startsWith("foot")
        val isBack: Boolean get() = !isFront && !isOverlay && !isCube && !isOverCup
    }
}

/** 소품 정육면체(로슈 각설탕). 캔버스 픽셀의 평행 투영: 점 p → origin + p.x·ex + p.y·ey + p.z·ez. */
data class IdleCube(
    val origin: Point,
    val ex: Point,
    val ey: Point,
    val ez: Point,
    val faces: List<Face>,
    /** 올라선 캐릭터가 딛는 윗면 위 자리(x, z). */
    val stand: Pair<Double, Double>,
    /** 기운 만큼에서 캐릭터가 버티는 몫(0 ~ 1). */
    val lean: Double,
) {
    data class Face(val name: String, val corner: Vec3, val u: Vec3, val v: Vec3, val normal: Vec3)
}

class IdleRigException(message: String) : Exception(message)

object IdleRig {
    private const val TAG = "idle"
    private val json = Json { ignoreUnknownKeys = true }

    /** 캐릭터 id → 그림 이름 → 그림. 읽기 실패는 로그만 남기고 비운다(캐릭터가 안 보인다). iOS와 같다. */
    fun load(open: (String) -> InputStream?): Map<String, Map<String, IdleArt>> {
        val stream = open("idle-rig.json")
        if (stream == null) {
            Log.e(TAG, "idle-rig.json이 번들에 없음")
            return emptyMap()
        }
        return try {
            decode(stream.use { it.readBytes().decodeToString() })
        } catch (error: SerializationException) {
            Log.e(TAG, "idle-rig.json 읽기 실패: $error")
            emptyMap()
        } catch (error: IllegalArgumentException) {
            Log.e(TAG, "idle-rig.json 읽기 실패: $error")
            emptyMap()
        } catch (error: IdleRigException) {
            Log.e(TAG, "idle-rig.json 읽기 실패: $error")
            emptyMap()
        }
    }

    fun decode(text: String): Map<String, Map<String, IdleArt>> =
        json.decodeFromString<Map<String, Map<String, RawArt>>>(text).mapValues { (_, arts) -> arts.mapValues { it.value.art() } }

    @Serializable
    internal class RawEye(val box: List<Double>, val lid: String)

    @Serializable
    internal class RawPart(val name: String, val z: String, val frame: List<Double>, val pivot: List<Double>)

    @Serializable
    internal class RawFace(val name: String, val span: List<List<Double>>, val normal: List<Double>)

    @Serializable
    internal class RawCube(
        val origin: List<Double>,
        val ex: List<Double>,
        val ey: List<Double>,
        val ez: List<Double>,
        val faces: List<RawFace>,
        val stand: List<Double>,
        val lean: Double,
    ) {
        fun cube(): IdleCube = IdleCube(
            origin = point(origin),
            ex = point(ex),
            ey = point(ey),
            ez = point(ez),
            faces = faces.map { face ->
                if (face.span.size != 3) throw IdleRigException("각설탕 면 ${face.name}")
                IdleCube.Face(
                    name = face.name,
                    corner = unit(face.span[0], face.name),
                    u = unit(face.span[1], face.name),
                    v = unit(face.span[2], face.name),
                    normal = unit(face.normal, face.name),
                )
            },
            stand = if (stand.size == 2) stand[0] to stand[1] else throw IdleRigException("각설탕 stand"),
            lean = lean,
        )
    }

    @Serializable
    internal class RawArt(
        val bbox: List<Double>,
        val rimLineY: Double? = null,
        val eyes: List<RawEye>,
        val body: List<Double>,
        val parts: List<RawPart>,
        val cube: RawCube? = null,
    ) {
        fun art(): IdleArt = IdleArt(
            bbox = corners(bbox),
            rimLineY = rimLineY,
            eyes = eyes.map { eye ->
                val digits = eye.lid.removePrefix("#")
                if (eye.lid.length != 7 || !eye.lid.startsWith("#") || digits.toLongOrNull(16) == null) {
                    throw IdleRigException("눈꺼풀 색 ${eye.lid}")
                }
                IdleArt.Eye(corners(eye.box), eye.lid)
            },
            body = frame(body),
            parts = parts.map { part ->
                if (part.z !in listOf("back", "front", "overlay", "cube", "cup")) throw IdleRigException("층 ${part.z}")
                IdleArt.Part(
                    name = part.name,
                    isFront = part.z == "front",
                    isOverlay = part.z == "overlay",
                    isCube = part.z == "cube",
                    isOverCup = part.z == "cup",
                    frame = frame(part.frame),
                    pivot = point(part.pivot),
                )
            },
            cube = cube?.cube(),
        )
    }

    private fun corners(v: List<Double>): Box {
        if (v.size != 4) throw IdleRigException("사각형 $v")
        return Box(v[0], v[1], v[2] - v[0], v[3] - v[1])
    }

    private fun frame(v: List<Double>): Box {
        if (v.size != 4) throw IdleRigException("사각형 $v")
        return Box(v[0], v[1], v[2], v[3])
    }

    private fun point(v: List<Double>): Point {
        if (v.size != 2) throw IdleRigException("점 $v")
        return Point(v[0], v[1])
    }

    private fun unit(v: List<Double>, face: String): Vec3 {
        if (v.size != 3) throw IdleRigException("각설탕 면 $face")
        return Vec3(v[0], v[1], v[2])
    }
}
