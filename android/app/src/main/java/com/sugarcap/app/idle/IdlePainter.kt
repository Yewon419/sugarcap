package com.sugarcap.app.idle

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.sugarcap.app.today.CupSide
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 대기 자세 한 장을 안드로이드 캔버스에 그린다(iOS `IdleSprite.draw`). 좌표는 사진 칸 px.
 * 그리는 순서: (숫자 자리 테두리) → 유리 반사 → 바닥 그림자 → 캐릭터 → 기포.
 * 캐릭터는 바닥 층(뒤쪽 발) → 몸 층(뒤쪽 팔다리 → 몸통 → 눈꺼풀 → 바꿔 끼우는 조각 → 앞쪽 팔다리).
 *
 * @param piece 조각 이름(`idle-<캐릭터>-<그림>-<조각>`) → 그림. 아직 못 읽었으면 null이고 그 조각만 빠진다.
 * @param density dp당 px. 테두리 두께처럼 화면 pt로 정한 값에 쓴다.
 */
class IdlePainter(private val piece: (String) -> Bitmap?, private val cutout: Bitmap?, private val density: Float) {
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val layerPaint = Paint()
    private val cutPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val keepPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val tintPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) }
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val facePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val heartPath = Path()
    private val heartPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * @param flinch 눌렸을 때 움찔(0 ~ 1). 기준점을 축으로 아래로 눌렸다 돌아온다.
     * @param jitter 연타 반응 부르르(-1 ~ 1). 그림자·반사까지 같이 가로로 민다.
     * @param halo 이 영역(사진 칸 px) 안에서만 몸 둘레에 벽 색 테두리를 먼저 깐다(같은 색 숫자와 갈라 보이게).
     */
    fun draw(canvas: Canvas, sprite: IdleSprite, t: Double, blink: Double, flinch: Double, jitter: Double, halo: RectF?) {
        val base = sprite.frame(t)
        val m = base.copy(dx = base.dx + jitter * IdleFussMath.SHIVER_WIDTH * sprite.art.bbox.width * sprite.scale)
        sprite.rule.away?.let {
            drawAway(canvas, sprite, it, m, blink)
            return
        }
        if (sprite.rule.behindCup) {
            drawBehindCup(canvas, sprite, m, blink)
            return
        }
        if (halo != null) drawHalo(canvas, sprite, m, blink, flinch, halo)
        sprite.rule.reflection?.let { drawReflection(canvas, sprite, it, m, flinch) }
        sprite.rule.shadow?.let { drawShadow(canvas, sprite, it, m) }
        if (sprite.rule.opacity < 1) {
            // 한 덩어리로 비치게 층으로 묶는다. 조각마다 투명도를 주면 몸 밑 팔다리 뿌리가 비친다.
            layerPaint.reset()
            layerPaint.alpha = (sprite.rule.opacity * 255).toInt()
            canvas.saveLayer(null, layerPaint)
            placed(canvas, sprite, m, flinch) { drawParts(canvas, sprite, m, blink) }
            canvas.restore()
        } else {
            placed(canvas, sprite, m, flinch) { drawParts(canvas, sprite, m, blink) }
        }
        val bubbles = IdleMotion.bubbles(sprite.spec, sprite.cast, t, sprite.photo, sprite.base, sprite.pivot, sprite.scale)
        for (bubble in bubbles) {
            fillPaint.color = android.graphics.Color.WHITE
            fillPaint.alpha = (bubble.alpha * 255).toInt()
            canvas.drawCircle(bubble.center.x.toFloat(), bubble.center.y.toFloat(), bubble.radius.toFloat(), fillPaint)
        }
    }

    /**
     * 호출한 쪽이 정한 자리·자세로 그린다(iOS RigPainter.swift `draw`, 먹이기 캐릭터). 그림 정보·조각·배율은 [sprite] 것을 쓰고
     * 자세의 움직임·자리·반사·그림자는 쓰지 않는다. 발밑 가운데를 [base]에 놓고, [squash] 1이면 세로 8% 줄고 가로 6% 는다.
     */
    fun drawRig(canvas: Canvas, sprite: IdleSprite, base: Point, m: IdleFrame, squash: Double, blink: Double) {
        canvas.save()
        canvas.translate((base.x + m.dx).toFloat(), (base.y + m.dy).toFloat())
        canvas.rotate(m.rot.toFloat())
        canvas.scale((m.flip * (1 + RIG_WIDEN * squash)).toFloat(), (1 - RIG_SQUASH * squash).toFloat())
        canvas.translate(-sprite.pivot.x.toFloat(), -sprite.footY.toFloat())
        drawParts(canvas, sprite, m, blink)
        canvas.restore()
    }

    /**
     * 누르기 반응 하트(iOS `IdleSprite.drawHeart`). 머리 위에 뜬다. 흰 윤곽을 16방향으로 밀어 찍고 그 면 색으로 채운다.
     * 로슈 흰 하트는 흰 윤곽 바깥에 옅은 먹색 한 겹을 더 둘러 벽에서 갈라 보이게 한다. 크기는 몸 폭 비례, 18 ~ 30pt.
     */
    fun drawHeart(canvas: Canvas, sprite: IdleSprite, heart: FussHeart, side: CupSide, t: Double) {
        val m = sprite.frame(t)
        val top = sprite.transformed(m).minY
        val size = (sprite.art.bbox.width * sprite.scale * 0.32).coerceIn(18.0 * density, 30.0 * density)
        val width = size * heart.scale
        val height = width * 0.9
        val left = sprite.base.x + m.dx - width / 2
        val y = top - size * 0.75 - heart.rise * size - height / 2
        heartPath(left.toFloat(), y.toFloat(), width.toFloat(), height.toFloat())
        val outline = (width * 0.1).toFloat()
        layerPaint.reset()
        layerPaint.alpha = (heart.alpha * 255).toInt().coerceIn(0, 255)
        canvas.saveLayer(null, layerPaint)
        if (side == CupSide.SUGAR) {
            // 겹친 조각이 진해지지 않게 한 층에 그려 옅게.
            layerPaint.reset()
            layerPaint.alpha = (0.3 * 255).toInt()
            canvas.saveLayer(null, layerPaint)
            stampHeart(canvas, outline * 1.6f, HEART_INK)
            canvas.restore()
        }
        stampHeart(canvas, outline, android.graphics.Color.WHITE)
        heartPaint.color = if (side == CupSide.SUGAR) android.graphics.Color.WHITE else HEART_AMBER
        canvas.drawPath(heartPath, heartPaint)
        canvas.restore()
    }

    private fun stampHeart(canvas: Canvas, distance: Float, color: Int) {
        heartPaint.color = color
        for (k in 0 until HEART_STEPS) {
            val angle = k.toDouble() / HEART_STEPS * 2 * Math.PI
            canvas.save()
            canvas.translate((distance * cos(angle)).toFloat(), (distance * sin(angle)).toFloat())
            canvas.drawPath(heartPath, heartPaint)
            canvas.restore()
        }
    }

    /** 꽉 찬 하트 모양(SF Symbols `heart.fill` 비슷하게)을 이 사각형에 맞춰 만든다. */
    private fun heartPath(x: Float, y: Float, w: Float, h: Float) {
        fun px(v: Float) = x + v * w
        fun py(v: Float) = y + v * h
        heartPath.reset()
        heartPath.moveTo(px(0.5f), py(0.97f))
        heartPath.cubicTo(px(0.5f), py(0.97f), px(0f), py(0.62f), px(0f), py(0.3f))
        heartPath.cubicTo(px(0f), py(0.12f), px(0.13f), py(0f), px(0.28f), py(0f))
        heartPath.cubicTo(px(0.39f), py(0f), px(0.47f), py(0.07f), px(0.5f), py(0.15f))
        heartPath.cubicTo(px(0.53f), py(0.07f), px(0.61f), py(0f), px(0.72f), py(0f))
        heartPath.cubicTo(px(0.87f), py(0f), px(1f), py(0.12f), px(1f), py(0.3f))
        heartPath.cubicTo(px(1f), py(0.62f), px(0.5f), py(0.97f), px(0.5f), py(0.97f))
        heartPath.close()
    }

    /** 몸 둘레 벽 색 테두리: 몸을 벽 색 한 가지로 칠해 12방향으로 조금씩 밀어 찍는다. 또렷한 단색 선이다. */
    private fun drawHalo(canvas: Canvas, sprite: IdleSprite, m: IdleFrame, blink: Double, flinch: Double, halo: RectF) {
        canvas.save()
        canvas.clipRect(halo)
        layerPaint.reset()
        layerPaint.colorFilter = HALO_FILTER
        canvas.saveLayer(null, layerPaint)
        val width = HALO_WIDTH * density
        for (k in 0 until HALO_STEPS) {
            val angle = k.toDouble() / HALO_STEPS * 2 * Math.PI
            canvas.save()
            canvas.translate((cos(angle) * width).toFloat(), (sin(angle) * width).toFloat())
            placed(canvas, sprite, m, flinch) { drawParts(canvas, sprite, m, blink) }
            canvas.restore()
        }
        canvas.restore()
        canvas.restore()
    }

    /** 잔 뒤 물러난 모습: 그림자와 몸을 한 층에 그려 벽 색으로 덮고, 잔 누끼만큼 지워 잔 뒤에 세운다. */
    private fun drawAway(canvas: Canvas, sprite: IdleSprite, away: IdleAway, m: IdleFrame, blink: Double) {
        canvas.saveLayer(null, null)
        layerPaint.reset()
        layerPaint.colorFilter = ColorMatrixColorFilter(wallMatrix(1 - away.fade))
        canvas.saveLayer(null, layerPaint)
        sprite.rule.shadow?.let { drawShadow(canvas, sprite, it, m) }
        placed(canvas, sprite, m, 0.0) { drawParts(canvas, sprite, m, blink) }
        canvas.restore()
        drawCutout(canvas, sprite, cutPaint)
        canvas.restore()
    }

    /** 잔 바로 뒤에 숨은 모습(빼꼼): 몸을 잔 누끼만큼 지우고, 잔 앞 조각(로슈 손)은 지우지 않고 제자리(dx 무시)에 그린다. */
    private fun drawBehindCup(canvas: Canvas, sprite: IdleSprite, m: IdleFrame, blink: Double) {
        canvas.saveLayer(null, null)
        placed(canvas, sprite, m, 0.0) { drawParts(canvas, sprite, m, blink) }
        drawCutout(canvas, sprite, cutPaint)
        canvas.restore()
        val still = m.copy(dx = 0.0)
        placed(canvas, sprite, still, 0.0) {
            for (part in sprite.art.parts) {
                if (part.isOverCup) drawLimb(canvas, sprite, part, still)
            }
        }
    }

    private fun drawCutout(canvas: Canvas, sprite: IdleSprite, paint: Paint) {
        val image = cutout ?: return
        val photo = sprite.photo
        rect.set(photo.left.toFloat(), photo.top.toFloat(), (photo.left + photo.width).toFloat(), (photo.top + photo.height).toFloat())
        canvas.drawBitmap(image, null, rect, paint)
    }

    /** 화면 좌표 → 그림 좌표(px): 기준점을 자리에 놓고 돌리고 뒤집는다. */
    private inline fun placed(canvas: Canvas, sprite: IdleSprite, m: IdleFrame, flinch: Double, draw: () -> Unit) {
        canvas.save()
        canvas.translate((sprite.base.x + m.dx).toFloat(), (sprite.base.y + m.dy).toFloat())
        if (flinch > 0) canvas.scale((1 + FLINCH_WIDEN * flinch).toFloat(), (1 - FLINCH_SQUASH * flinch).toFloat())
        canvas.rotate(m.rot.toFloat())
        canvas.scale(m.flip.toFloat(), 1f)
        canvas.translate(-sprite.pivot.x.toFloat(), -sprite.pivot.y.toFloat())
        draw()
        canvas.restore()
    }

    // 유리 반사

    /**
     * 캐릭터를 잔 가운데 쪽으로 당겨 옅게 한 번 더 그리고 누끼로 잘라 유리 안에만 남긴다.
     * 가로는 반사 가운데를 축으로 뒤집고(`mirror`) 누른다(`squeeze`).
     */
    private fun drawReflection(canvas: Canvas, sprite: IdleSprite, reflection: IdleReflection, m: IdleFrame, flinch: Double) {
        val image = cutout ?: return
        val look = sprite.cast.reflectionLook
        val photo = sprite.photo
        val cx = sprite.base.x + m.dx
        val axis = photo.left + sprite.cast.glassAxis(sprite.step) * photo.width
        val toX = cx + (axis - cx) * reflection.toward
        val flip = if (reflection.mirror ?: look.mirror) -1.0 else 1.0
        layerPaint.reset()
        layerPaint.alpha = (look.opacity * 255).toInt()
        canvas.saveLayer(null, layerPaint)
        canvas.save()
        canvas.translate(toX.toFloat(), (-reflection.up * photo.unit).toFloat())
        canvas.scale((flip * look.squeeze).toFloat(), 1f)
        canvas.translate(-cx.toFloat(), 0f)
        placed(canvas, sprite, m, flinch) {
            if (look.tint != null) {
                // 로슈: 몸통 조각만 그려 몸 색 한 가지로 칠한다(팔다리·얼굴 없는 윤곽).
                bodyLayer(canvas, sprite, m) { drawImage(canvas, sprite, "body", sprite.art.body, bitmapPaint) }
            } else {
                drawParts(canvas, sprite, m, 0.0)
            }
        }
        canvas.restore()
        look.tint?.let {
            tintPaint.color = color(it)
            canvas.drawPaint(tintPaint)
        }
        rect.set(photo.left.toFloat(), photo.top.toFloat(), (photo.left + photo.width).toFloat(), (photo.top + photo.height).toFloat())
        canvas.drawBitmap(image, null, rect, keepPaint)
        canvas.restore()
    }

    // 그림자

    /** 넓고 옅은 그늘 + 진한 접지. 빛이 왼쪽 앞 위라 그늘은 오른쪽 뒤로 밀린다. 로슈 걷기는 발마다 접지. */
    private fun drawShadow(canvas: Canvas, sprite: IdleSprite, shadow: IdleShadow, m: IdleFrame) {
        val u = sprite.photo.unit
        val cx = sprite.base.x + m.dx
        val baseY = sprite.base.y
        val bw = sprite.art.bbox.width * sprite.scale
        val cube = sprite.art.cube
        if (cube != null) {
            // 각설탕: 앞 아래 꼭짓점에서 오른쪽으로 납작한 띠. 뒤집은 자세도 각설탕은 원화 방향이라 띠는 늘 오른쪽.
            val corner = cx + (cube.origin.x * sprite.scale - sprite.pivot.x) * m.flip
            val y = baseY + bw * shadow.dy
            drawShade(canvas, AMBIENT, corner + bw * (shadow.dx + shadow.w / 2), y, bw * shadow.w, bw * shadow.h, 1.0)
            drawShade(canvas, CONTACT, corner + bw * (shadow.dx + shadow.w / 4), y, bw * shadow.w / 2, bw * shadow.h / 2, 1.0)
            return
        }
        drawShade(canvas, AMBIENT, cx + bw * shadow.dx, baseY + bw * shadow.dy, bw * shadow.w * 1.35, bw * shadow.h, 1.0)
        if (!shadow.feet) {
            drawShade(canvas, CONTACT, cx + bw * shadow.dx * 0.2, baseY - 0.5 * u, bw * shadow.w * 0.9, bw * 0.07, 1.0)
            return
        }
        for (part in sprite.art.parts) {
            if (!part.isFoot) continue
            val shift = m.shift[part.name] ?: Point.ZERO
            val footX = part.frame.midX * sprite.scale
            val x = cx + (footX + shift.x - sprite.pivot.x) * m.flip
            val lifted = unitClamp(-shift.y / (IdleMotion.STEP_LIFT * u))
            drawShade(canvas, CONTACT, x, baseY, part.frame.width * sprite.scale * 1.5, bw * 0.08, 1 - 0.45 * lifted)
        }
    }

    /** 타원 하나를 가운데서 바깥으로 흐려지게 칠한다. `strength`만큼 작고 옅어진다. */
    private fun drawShade(canvas: Canvas, gradient: Shade, x: Double, y: Double, width: Double, height: Double, strength: Double) {
        if (width <= 0 || height <= 0 || strength <= 0) return
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        canvas.scale((width * strength / 2).toFloat(), (height * strength / 2).toFloat())
        shadePaint.shader = gradient.shader
        shadePaint.alpha = (strength * 255).toInt()
        rect.set(-1f, -1f, 1f, 1f)
        canvas.drawOval(rect, shadePaint)
        canvas.restore()
    }

    // 캐릭터

    /** 몸 층: 발끝 선을 기준으로 숨 쉬고 오르내린다. */
    private inline fun bodyLayer(canvas: Canvas, sprite: IdleSprite, m: IdleFrame, draw: () -> Unit) {
        canvas.save()
        canvas.translate(sprite.pivot.x.toFloat(), (sprite.footY + m.bodyDy).toFloat())
        canvas.scale(m.sx.toFloat(), m.sy.toFloat())
        canvas.translate(-sprite.pivot.x.toFloat(), -sprite.footY.toFloat())
        draw()
        canvas.restore()
    }

    private fun drawParts(canvas: Canvas, sprite: IdleSprite, m: IdleFrame, blink: Double) {
        val art = sprite.art
        canvas.save()
        art.cube?.let { drawCube(canvas, sprite, it, m) }
        for (part in art.parts) {
            if (part.isBack && part.isFoot) drawLimb(canvas, sprite, part, m)
        }
        bodyLayer(canvas, sprite, m) {
            for (part in art.parts) {
                if (part.isBack && !part.isFoot) drawLimb(canvas, sprite, part, m)
            }
            drawImage(canvas, sprite, "body", art.body, bitmapPaint)
            if (blink > 0) {
                for (eye in art.eyes) {
                    val w = eye.box.width
                    val h = eye.box.height
                    val pad = sprite.cast.lidPad
                    // 눈꺼풀은 위에서 아래로 내려온다(위 끝 고정, 높이만 줄였다 늘림).
                    val left = (eye.box.minX - w * pad) * sprite.scale
                    val top = (eye.box.minY - h * pad) * sprite.scale
                    rect.set(
                        left.toFloat(), top.toFloat(),
                        (left + w * (1 + pad * 2) * sprite.scale).toFloat(),
                        (top + h * (1 + pad * 2) * sprite.scale * blink).toFloat(),
                    )
                    fillPaint.color = color(eye.lid)
                    canvas.drawOval(rect, fillPaint)
                }
            }
            for (part in art.parts) {
                if (part.isOverlay && m.shows(part.name)) drawImage(canvas, sprite, part.name, part.frame, bitmapPaint)
            }
            for (part in art.parts) {
                if (part.isFront) drawLimb(canvas, sprite, part, m)
            }
        }
        canvas.restore()
    }

    /**
     * 소품 정육면체를 기울기(`m.cube`)대로 면마다 옮겨 그리고, 위에 올라선 캐릭터를 그릴 좌표로 캔버스를 옮긴다.
     * 뒤집은 자세도 각설탕은 원화 방향대로: 앞 아래 꼭짓점 세로선을 축으로 한 번 더 뒤집는다.
     */
    private fun drawCube(canvas: Canvas, sprite: IdleSprite, cube: IdleCube, m: IdleFrame) {
        val pose = IdleCubeMath.pose(cube, m.cube, sprite.scale)
        val axis = cube.origin.x * sprite.scale
        val unflip = if (m.flip < 0) Affine(a = -1.0, tx = 2 * axis) else Affine.IDENTITY
        for (face in pose.faces) {
            val part = sprite.art.parts.firstOrNull { it.isCube && it.name == face.face.name } ?: continue
            canvas.save()
            canvas.concat(matrix(unflip))
            canvas.concat(matrix(face.transform))
            val paint = if (abs(face.shade - 1) > 0.002) {
                val k = face.shade.toFloat()
                facePaint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(k, k, k, 1f) })
                facePaint
            } else {
                bitmapPaint
            }
            drawImage(canvas, sprite, part.name, part.frame, paint)
            canvas.restore()
        }
        // iOS `rider.concatenate(unflip); rider.concatenate(pose.rider); rider.concatenate(unflip)`와 같은 순서.
        canvas.concat(matrix(unflip))
        canvas.concat(matrix(pose.rider))
        canvas.concat(matrix(unflip))
    }

    /** 팔다리 하나: 이음새 한쪽 끝(pivot)을 축으로 돌고, shift만큼 옮긴다. */
    private fun drawLimb(canvas: Canvas, sprite: IdleSprite, part: IdleArt.Part, m: IdleFrame) {
        val amount = m.limbs[part.name] ?: 0.0
        val direction = sprite.rule.limbDirection[part.name]
        val angle = when {
            direction == null -> 0.0
            direction == 0.0 -> amount
            else -> direction * maxOf(0.0, amount)
        }
        val shift = m.shift[part.name] ?: Point.ZERO
        val ox = part.pivot.x * sprite.scale
        val oy = part.pivot.y * sprite.scale
        canvas.save()
        canvas.translate((shift.x + ox).toFloat(), (shift.y + oy).toFloat())
        canvas.rotate(angle.toFloat())
        canvas.translate(-ox.toFloat(), -oy.toFloat())
        drawImage(canvas, sprite, part.name, part.frame, bitmapPaint)
        canvas.restore()
    }

    private fun drawImage(canvas: Canvas, sprite: IdleSprite, part: String, frame: Box, paint: Paint) {
        val image = piece(pieceName(sprite.cast.character, sprite.rule.art, part)) ?: return
        val s = sprite.scale
        rect.set((frame.minX * s).toFloat(), (frame.minY * s).toFloat(), (frame.maxX * s).toFloat(), (frame.maxY * s).toFloat())
        canvas.drawBitmap(image, null, rect, paint)
    }

    /** 그림자 그라데이션. 가장자리에서 0이라 흐림 없이 늘린 좌표계(반지름 1 원)에 바로 칠한다. */
    private class Shade(rgb: Int, alphas: FloatArray, stops: FloatArray) {
        val shader: Shader = RadialGradient(
            0f, 0f, 1f,
            alphas.map { (rgb and 0xFFFFFF) or ((it * 255).toInt() shl 24) }.toIntArray(),
            stops,
            Shader.TileMode.CLAMP,
        )
    }

    companion object {
        /** 테두리 두께(dp)와 둘레를 찍는 방향 수. */
        const val HALO_WIDTH = 2.5f
        const val HALO_STEPS = 12

        /** 하트 윤곽을 찍는 방향 수와 색(먹 #18181B, 카페인 호박 #E3C29F). */
        private const val HEART_STEPS = 16
        private const val HEART_INK = 0xFF18181B.toInt()
        private const val HEART_AMBER = 0xFFE3C29F.toInt()

        /** 움찔할 때 세로로 눌리고 가로로 퍼지는 비율. */
        private const val FLINCH_SQUASH = 0.07
        private const val FLINCH_WIDEN = 0.035

        /** 먹이기 캐릭터가 뛰기 전·착지 때 눌리는 비율. */
        private const val RIG_SQUASH = 0.08
        private const val RIG_WIDEN = 0.06

        /** 벽 색(#F3F5F8, `AppColors.cupWall`). */
        private val WALL = floatArrayOf(0xF3.toFloat(), 0xF5.toFloat(), 0xF8.toFloat())

        private val AMBIENT = Shade(0x78686C, floatArrayOf(0.55f, 0.3f, 0.1f, 0f), floatArrayOf(0f, 0.45f, 0.75f, 1f))
        private val CONTACT = Shade(0x46383C, floatArrayOf(0.8f, 0.45f, 0f), floatArrayOf(0f, 0.4f, 1f))

        private val HALO_FILTER = ColorMatrixColorFilter(wallMatrix(0.0))

        /** 색을 `keep`만 남기고 나머지를 벽 색으로 덮는다. 투명도는 그대로. 안드로이드 색 행렬의 더하는 값은 0~255. */
        fun wallMatrix(keep: Double): ColorMatrix {
            val k = keep.toFloat()
            return ColorMatrix(
                floatArrayOf(
                    k, 0f, 0f, 0f, WALL[0] * (1 - k),
                    0f, k, 0f, 0f, WALL[1] * (1 - k),
                    0f, 0f, k, 0f, WALL[2] * (1 - k),
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
        }

        fun pieceName(character: String, art: String, part: String): String = "idle-$character-$art-$part"

        /** "#RRGGBB". 형식은 그림 정보를 읽을 때(`IdleRig`) 걸렀다. */
        fun color(hex: String): Int = (0xFF000000 or hex.removePrefix("#").toLong(16)).toInt()

        private fun matrix(t: Affine): Matrix = Matrix().apply {
            setValues(floatArrayOf(t.a.toFloat(), t.c.toFloat(), t.tx.toFloat(), t.b.toFloat(), t.d.toFloat(), t.ty.toFloat(), 0f, 0f, 1f))
        }
    }
}
