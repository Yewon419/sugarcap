package com.sugarcap.app.idle

import com.sugarcap.app.today.CupLevel
import com.sugarcap.app.today.CupSide
import java.io.InputStream
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

/** 번들의 그림 정보와 자세 묶음. 앱에서 한 번 읽는다. 읽지 못했으면 비어 있고 캐릭터가 안 보인다. */
class IdleLibrary(val arts: Map<String, Map<String, IdleArt>>, val sets: Map<String, IdlePoseSet>) {
    fun art(character: String, name: String): IdleArt? = arts[character]?.get(name)

    companion object {
        fun load(open: (String) -> InputStream?): IdleLibrary = IdleLibrary(IdleRig.load(open), IdlePoseBook.load(open))
    }
}

/**
 * 구경꾼 자세(iOS IdleCharacterLayer.swift `IdleOnlooker`). 한 면만 켰을 때 꺼진 쪽 캐릭터가 컵 옆에서 구경한다.
 * 카인은 딸기 컵 뒤 가장자리 오른쪽에 걸터앉고, 로슈는 커피 컵 오른쪽에 붙어 들여다본다(둘 다 잔 가운데 기준으로 뒤집음).
 */
object IdleOnlooker {
    data class Look(val pose: String, val acrossCup: Boolean)

    fun look(guest: CupSide): Look = when (guest) {
        CupSide.CAFFEINE -> Look("rim-sit", true)
        CupSide.SUGAR -> Look("watch", true)
    }

    /** 구경꾼과 자리가 겹치는 켜진 쪽 자세. */
    fun hostAvoids(guest: CupSide): Set<String> = when (guest) {
        CupSide.CAFFEINE -> setOf("in-cup", "sulk-back")
        CupSide.SUGAR -> setOf("walk", "lie-right", "bean-balance-right", "cinnamon-stick-right", "floor-sit-right")
    }

    /** 앱을 켤 때 구경꾼이 나올 확률(iOS `TrendEntrance.chance`). */
    const val CHANCE = 0.25
}

/**
 * 한 자세를 화면에 그리는 데 필요한 고정값(iOS `IdleSprite`). 틀 크기·단계가 같으면 매 프레임 같다. 좌표는 사진 칸 px.
 * 그리기는 [IdlePainter]가 한다.
 */
class IdleSprite private constructor(
    val cast: IdleCast,
    val rule: IdlePoseRule,
    val spec: IdlePoseSpec,
    val art: IdleArt,
    val photo: IdlePhoto,
    /** 컵 누끼 이름. 반사를 유리 안으로 자르고, 잔 뒤 자세를 잔으로 가린다. */
    val cutout: String,
    val step: Int,
    /** 캔버스 픽셀 → px. */
    val scale: Double,
    /** 기준점이 놓일 화면 위 자리. */
    val base: Point,
    /** 그림 안 기준점(px). 전체 회전·반전의 중심. */
    val pivot: Point,
    /** 그림 안 발끝 선(px). 몸 층 숨쉬기의 기준. */
    val footY: Double,
    /** 자리와 움직임을 잔 가운데 세로선 기준으로 좌우 뒤집는다(구경꾼). */
    val acrossCup: Boolean,
    private val library: IdleLibrary,
) {
    val poseSet: IdlePoseSet? get() = library.sets[cast.character]

    fun frame(t: Double): IdleFrame {
        val m = IdleMotion.frame(spec, cast, t, photo, base.x)
        return if (acrossCup) m.copy(flip = -m.flip, dx = -m.dx, rot = -m.rot) else m
    }

    /** 그림 틀을 놓인 자리로 옮긴 사각형. */
    fun transformed(m: IdleFrame): Box {
        val box = Box(art.bbox.minX * scale, art.bbox.minY * scale, art.bbox.width * scale, art.bbox.height * scale)
        val transform = Affine.translation(-pivot.x, -pivot.y)
            .then(Affine.scale(m.flip, 1.0))
            .then(Affine.rotation(m.rot * PI / 180))
            .then(Affine.translation(base.x + m.dx, base.y + m.dy))
        return transform.apply(box)
    }

    /** 화면 위 점이 시각 t의 캐릭터 위인지. 손가락 여유 `slop`(px)을 둔다. 잔 뒤 멀리 물러난 자세는 누를 수 없다. */
    fun contains(x: Double, y: Double, t: Double, slop: Double): Boolean {
        if (rule.away != null) return false
        return transformed(frame(t)).inset(-slop, -slop).contains(x, y)
    }

    /**
     * 멈춰 보기 동안의 정면 그림. 움직임 없이 지금 자리(걷던 곳 포함)에 발끝을 맞춰 선다. 그림 가운데가 축인 헤엄은
     * 앞모습도 가운데를 맞추고 반투명도 이어받는다. 그림자·반사는 원래 자세 것. 바꿀 정면 그림이 없으면 그대로.
     */
    fun facingFront(t: Double): IdleSprite {
        val front = IdleFussMath.frontArt(cast.character, spec.rule.art) ?: return this
        val frontArt = library.art(cast.character, front) ?: return this
        val still = IdlePoseSpec(
            rule = IdlePoseRule(art = front, opacity = rule.opacity, reflection = rule.reflection, shadow = rule.shadow),
            unlock = spec.unlock,
            item = spec.item,
            place = spec.place,
            pivot = if (spec.pivot == IdlePivot.CENTER) IdlePivot.CENTER else IdlePivot.FEET,
            motion = IdleMotionSpec.Channels(emptyList()),
        )
        val now = frame(t)
        val frontScale = frontScale(front, frontArt)
        return IdleSprite(
            cast = cast,
            rule = still.rule,
            spec = still,
            art = frontArt,
            photo = photo,
            cutout = cutout,
            step = step,
            scale = frontScale,
            base = Point(base.x + now.dx, base.y + now.dy),
            pivot = pivotPoint(still.pivot, frontArt, frontScale),
            footY = frontArt.bbox.maxY * frontScale,
            acrossCup = acrossCup,
            library = library,
        )
    }

    /** 정면 그림 배율. 대기 자세 그림이면 그대로, 캔버스가 다른 로슈 `stand`는 걷기 그림 키에 맞춘다. */
    private fun frontScale(front: String, frontArt: IdleArt): Double {
        val isIdleArt = poseSet?.poses?.values?.any { it.rule.art == front && it.rule.away == null } == true
        return if (isIdleArt) scale else scale * standingRatio(library, cast.character, frontArt)
    }

    companion object {
        fun of(library: IdleLibrary, side: CupSide, pose: String, step: Int, width: Double, height: Double): IdleSprite? =
            of(library, side.idleCast(), side.defaultCupSetId, pose, step, width, height, acrossCup = false)

        /** 꺼진 쪽 캐릭터를 켜진 쪽 컵 사진에 놓는다. 그림·움직임은 그 캐릭터 것, 잔 치수는 그 컵 것. */
        fun onlooker(library: IdleLibrary, guest: CupSide, host: CupSide, step: Int, width: Double, height: Double): IdleSprite? {
            val cast = guest.idleCast().copy(cup = host.idleCast().cup)
            val look = IdleOnlooker.look(guest)
            return of(library, cast, host.defaultCupSetId, look.pose, step, width, height, look.acrossCup)
        }

        fun of(
            library: IdleLibrary,
            cast: IdleCast,
            cupSetId: String,
            pose: String,
            step: Int,
            width: Double,
            height: Double,
            acrossCup: Boolean,
        ): IdleSprite? {
            if (width <= 0 || height <= 0) return null
            val spec = library.sets[cast.character]?.poses?.get(pose) ?: return null
            val art = library.art(cast.character, spec.rule.art) ?: return null
            val photo = IdlePhoto.slot(width, height)
            var scale = photo.height * cast.scalePerPhotoHeight
            spec.rule.away?.let { scale *= standingRatio(library, cast.character, art) * it.scale }
            val placed = IdleMotion.place(spec, cast, step, photo, art, scale)
            val base = if (acrossCup) {
                val axisX = photo.left + cast.glassAxis(step) * photo.width
                Point(2 * axisX - placed.x, placed.y)
            } else {
                placed
            }
            return IdleSprite(
                cast = cast,
                rule = spec.rule,
                spec = spec,
                art = art,
                photo = photo,
                cutout = CupLevel.cutoutName(cupSetId, step),
                step = step,
                scale = scale,
                base = base,
                pivot = pivotPoint(spec.pivot, art, scale),
                footY = art.bbox.maxY * scale,
                acrossCup = acrossCup,
                library = library,
            )
        }

        /**
         * 단계 상승 무대에 선 정면 그림(iOS LevelUpStage.swift `LevelUpFigure`). 잔 앞 바닥 가운데, 선물 들고 오기와 같은 발 높이.
         * 로슈 `stand`는 캔버스가 작은 그림이라 걷기 그림 키로 맞추고, 카인 `rim-stand`는 대기 배율 그대로. 움직임은 무대가 준다.
         */
        fun standing(library: IdleLibrary, side: CupSide, width: Double, height: Double): IdleSprite? {
            if (width <= 0 || height <= 0) return null
            val cast = side.idleCast()
            val name = if (side == CupSide.SUGAR) "stand" else "rim-stand"
            val art = library.art(cast.character, name) ?: return null
            val photo = IdlePhoto.slot(width, height)
            var scale = photo.height * cast.scalePerPhotoHeight
            if (side == CupSide.SUGAR) scale *= standingRatio(library, cast.character, art)
            val dy = if (side == CupSide.SUGAR) 0.024 else 0.028
            val spec = IdlePoseSpec(
                rule = IdlePoseRule(art = name),
                unlock = 0,
                item = null,
                place = IdlePlace(IdlePlace.Horizontal.Photo(0.5), IdlePlace.Vertical.BOTTOM, dy),
                pivot = IdlePivot.FEET,
                motion = IdleMotionSpec.Channels(emptyList()),
            )
            return IdleSprite(
                cast = cast,
                rule = spec.rule,
                spec = spec,
                art = art,
                photo = photo,
                cutout = CupLevel.cutoutName(side.defaultCupSetId, 100),
                step = 100,
                scale = scale,
                base = photo.point(0.5, cast.bottom + dy),
                pivot = pivotPoint(IdlePivot.FEET, art, scale),
                footY = art.bbox.maxY * scale,
                acrossCup = false,
                library = library,
            )
        }

        private fun pivotPoint(kind: IdlePivot, art: IdleArt, scale: Double): Point {
            val y = when (kind) {
                IdlePivot.FEET -> art.bbox.maxY
                IdlePivot.RIM_LINE -> art.rimLineY ?: art.bbox.maxY
                IdlePivot.CENTER -> art.bbox.midY
            }
            return Point(art.bbox.midX * scale, y * scale)
        }

        /** 걷기 그림 키 ÷ 이 그림 키. 캔버스가 다른 그림(로슈 `stand`)을 서 있는 키에 맞춘다. 걷기 그림이 없으면 1. */
        private fun standingRatio(library: IdleLibrary, character: String, art: IdleArt): Double {
            val walk = library.art(character, "walk") ?: return 1.0
            if (art.bbox.height <= 0) return 1.0
            return walk.bbox.height / art.bbox.height
        }
    }
}

/** 0 ~ 1로 자른다. */
internal fun unitClamp(x: Double): Double = min(1.0, max(0.0, x))
