package com.sugarcap.app.idle

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * 소품 정육면체(로슈 각설탕)를 기울인 모습(iOS Idle/IdleCubeMath.swift). 3D로 돌린 정육면체를 같은 평행 투영으로 다시 비추므로
 * 면마다 아핀 변환 하나로 정확히 옮겨진다. 기울기 0이면 변환은 항등이다. 좌표는 그림 px(캔버스 픽셀 × scale).
 */
object IdleCubeMath {
    data class FaceDraw(
        val face: IdleCube.Face,
        /** 쉬는 자리의 면을 기운 자리로 옮기는 변환. */
        val transform: Affine,
        /** 면 밝기 배율(기운 방향으로 다시 계산한 밝기 ÷ 원화 밝기). */
        val shade: Double,
    )

    data class Pose(
        /** 화면 쪽을 보는 면만, 원화 순서대로. */
        val faces: List<FaceDraw>,
        /** 올라선 캐릭터를 옮기는 변환. */
        val rider: Affine,
    )

    /**
     * 기울기(도)만큼 돌린다. 양수면 앞 왼쪽 아래 모서리(x축)를, 음수면 앞 오른쪽 아래 모서리(z축)를 딛고 뒤가 들린다.
     * iOS `simd_quatd(angle: -a, axis:)`와 같은 회전.
     */
    fun rotate(degrees: Double, p: Vec3): Vec3 {
        val a = degrees * PI / 180
        val angle = -a
        val c = cos(angle)
        val s = sin(angle)
        return if (a >= 0) {
            Vec3(p.x, p.y * c - p.z * s, p.y * s + p.z * c)
        } else {
            Vec3(p.x * c - p.y * s, p.x * s + p.y * c, p.z)
        }
    }

    fun pose(cube: IdleCube, degrees: Double, scale: Double): Pose {
        val view = viewer(cube)
        val light = light(cube, view)
        val faces = cube.faces.mapNotNull { face ->
            val normal = rotate(degrees, face.normal)
            if (normal dot view <= 0) return@mapNotNull null
            val rest = frame(cube, face.corner, face.u, face.v, scale)
            val moved = frame(cube, rotate(degrees, face.corner), rotate(degrees, face.u), rotate(degrees, face.v), scale)
            FaceDraw(face, rest.inverted().then(moved), brightness(normal, light) / brightness(face.normal, light))
        }
        val stand = Vec3(cube.stand.first, 1.0, cube.stand.second)
        val from = project(cube, stand, scale)
        val to = project(cube, rotate(degrees, stand), scale)
        val up0 = project(cube, Vec3(0.0, 1.0, 0.0), scale)
        val up1 = project(cube, rotate(degrees, Vec3(0.0, 1.0, 0.0)), scale)
        val base = project(cube, Vec3.ZERO, scale)
        val tilt = (atan2(up1.y - base.y, up1.x - base.x) - atan2(up0.y - base.y, up0.x - base.x)) * (1 - cube.lean)
        val rider = Affine.translation(-from.x, -from.y).then(Affine.rotation(tilt)).then(Affine.translation(to.x, to.y))
        return Pose(faces, rider)
    }

    /** 정육면체 점 → 그림 px. */
    fun project(cube: IdleCube, p: Vec3, scale: Double): Point = Point(
        (cube.origin.x + p.x * cube.ex.x + p.y * cube.ey.x + p.z * cube.ez.x) * scale,
        (cube.origin.y + p.x * cube.ex.y + p.y * cube.ey.y + p.z * cube.ez.y) * scale,
    )

    /** 면 좌표(u, v ∈ 0…1) → 그림 px. */
    private fun frame(cube: IdleCube, corner: Vec3, u: Vec3, v: Vec3, scale: Double): Affine {
        val o = project(cube, corner, scale)
        val pu = project(cube, corner + u, scale)
        val pv = project(cube, corner + v, scale)
        return Affine(a = pu.x - o.x, b = pu.y - o.y, c = pv.x - o.x, d = pv.y - o.y, tx = o.x, ty = o.y)
    }

    /** 보는 사람 쪽 방향(정육면체 단위): 화면 한 점으로 겹치는 3D 방향, 윗면이 보이는 쪽. */
    fun viewer(cube: IdleCube): Vec3 {
        val ey = cube.ey
        val ez = cube.ez
        val det = ey.x * ez.y - ez.x * ey.y
        if (abs(det) <= 1e-9) return Vec3(0.0, 1.0, 0.0)
        // x = 1일 때 ex + y·ey + z·ez = 0을 푼다.
        val bx = -cube.ex.x
        val by = -cube.ex.y
        val y = (bx * ez.y - ez.x * by) / det
        val z = (ey.x * by - bx * ey.y) / det
        val view = Vec3(1.0, y, z).normalized()
        return if (view.y < 0) -view else view
    }

    /** 빛은 왼쪽 앞 위(그림자 규칙과 같다). */
    private fun light(cube: IdleCube, view: Vec3): Vec3 {
        val left = Vec3(if (cube.ex.x < 0) 1.0 else -1.0, 0.0, if (cube.ez.x > 0) -1.0 else 1.0).normalized()
        return (view + left * 0.6 + Vec3(0.0, 1.2, 0.0)).normalized()
    }

    private fun brightness(normal: Vec3, light: Vec3): Double = 0.62 + 0.38 * max(0.0, normal dot light)
}
