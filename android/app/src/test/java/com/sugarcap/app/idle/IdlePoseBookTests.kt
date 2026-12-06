package com.sugarcap.app.idle

import com.sugarcap.app.today.CupSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

// iOS SugarCap/Tests/IdlePoseBookTests.swift. 번들 JSON은 iOS 리소스(SSOT)를 그대로 읽는다.
// 물건 id가 선물 목록에 있는지 보는 검사는 선물(GiftContent)이 붙을 때 옮긴다.
class IdlePoseBookTests {
    private val slotWidth = 393.0
    private val slotHeight = 852 * 0.84
    private val photo = IdlePhoto.slot(slotWidth, slotHeight)
    private val steps = listOf(0, 1, 30, 50, 80, 100)
    private val casts = listOf(IdleCast.ROSHU, IdleCast.KAIN)
    private val library = loadLibrary()

    private fun set(cast: IdleCast): IdlePoseSet = library.sets[cast.character] ?: error("${cast.character} 자세 묶음 없음")

    private fun sprite(side: CupSide, pose: String, step: Int): IdleSprite =
        IdleSprite.of(library, side, pose, step, slotWidth, slotHeight) ?: error("$side $pose 그림 없음")

    @Test
    fun everyPoseNamesExistingArtAndLimbs() {
        for (cast in casts) {
            val set = set(cast)
            assertNotNull("${cast.character} zero", set.poses[set.zero])
            for ((name, spec) in set.poses) {
                val label = "${cast.character}/$name"
                val art = library.art(cast.character, spec.rule.art) ?: error(label)
                val parts = art.parts.map { it.name }.toSet()
                assertTrue(label, parts.containsAll(spec.rule.limbDirection.keys))
                val overlays = art.parts.filter { it.isOverlay }.map { it.name }.toSet()
                for (t in listOf(0.0, 1.7, 4.9, 6.4)) {
                    val frame = IdleMotion.frame(spec, cast, t, photo, 200.0)
                    assertTrue("$label limbs ${frame.limbs.keys}", parts.containsAll(frame.limbs.keys))
                    assertTrue("$label shift", parts.containsAll(frame.shift.keys))
                    assertTrue("$label show ${frame.show.keys}", overlays.containsAll(frame.show.keys))
                }
                if (spec.pivot == IdlePivot.RIM_LINE) assertNotNull("$label pivot rimLine", art.rimLineY)
                assertTrue(label, spec.unlock >= 1)
            }
        }
    }

    @Test
    fun placementAndMotionAreFinite() {
        for (cast in casts) {
            val scale = photo.height * cast.scalePerPhotoHeight
            for ((name, spec) in set(cast).poses) {
                val art = library.art(cast.character, spec.rule.art) ?: error(name)
                for (step in steps) {
                    val point = IdleMotion.place(spec, cast, step, photo, art, scale)
                    assertTrue("$name $step", point.x.isFinite() && point.y.isFinite())
                }
                for (i in 0 until 400) {
                    val t = i * 0.0371
                    val f = IdleMotion.frame(spec, cast, t, photo, 200.0)
                    val values = listOf(f.dx, f.dy, f.rot, f.flip, f.bodyDy, f.sx, f.sy) + f.limbs.values
                    assertTrue("${cast.character}/$name t=$t", values.all { it.isFinite() })
                }
            }
        }
    }

    @Test
    fun pickHonorsStepRules() {
        for (cast in casts) {
            val set = set(cast)
            assertEquals(set.zero, set.pick(0, 1))
            for (step in steps.filter { it > 0 }) {
                for (level in listOf(1, 3, MAX_LEVEL)) {
                    repeat(40) {
                        val pose = set.pick(step, level)
                        assertTrue("${cast.character} $pose at $step Lv$level", set.allows(pose, step, level))
                    }
                }
            }
        }
        val roshu = set(IdleCast.ROSHU)
        assertFalse(roshu.allows("in-cup", 80, MAX_LEVEL))
        assertFalse(roshu.allows("slump", 50, MAX_LEVEL))
        assertTrue(roshu.allows("slump", 0, 1))
        val kain = set(IdleCast.KAIN)
        assertFalse(kain.allows("swim", 30, MAX_LEVEL))
        assertTrue(kain.allows("swim", 50, MAX_LEVEL))
        assertFalse(kain.allows("rim-stand", 0, MAX_LEVEL))
    }

    @Test
    fun unlockGatesPoses() {
        val roshu = set(IdleCast.ROSHU)
        assertTrue(roshu.allows("walk", 30, 1))
        assertTrue(roshu.allows("in-cup", 30, 1))
        assertTrue(roshu.allows("peek", 80, 1))
        assertFalse(roshu.allows("watch", 80, 1))
        assertTrue(roshu.allows("watch", 80, 2))
        assertTrue(roshu.allows("watch-right", 80, 2))
        assertFalse(roshu.allows("wave", 80, 2))
        assertTrue(roshu.allows("wave", 80, 3))
        assertFalse(roshu.allows("sulk-back", 80, 3))
        assertTrue(roshu.allows("sulk-back", 80, 4))
        assertFalse(roshu.allows("doze-lean", 80, 4))
        assertTrue(roshu.allows("doze-lean", 80, 5))
        assertFalse(roshu.allows("guard-cup", 80, 5))
        assertTrue(roshu.allows("guard-cup", 80, 6))
        assertTrue(roshu.allows("guard-cup-left", 80, 6))
        assertFalse(roshu.allows("guard-cup", 0, 10))
        val kain = set(IdleCast.KAIN)
        assertTrue(kain.allows("swim-front", 80, 1))
        assertTrue(kain.allows("peek", 80, 1))
        assertTrue(kain.allows("floor-sit-right", 100, 1))
        assertFalse(kain.allows("rim-sit", 80, 1))
        assertTrue(kain.allows("rim-sit", 80, 2))
        assertFalse(kain.allows("lie-left", 80, 2))
        assertTrue(kain.allows("lie-left", 80, 3))
        assertTrue(kain.allows("lie-right", 1, 3))
        assertFalse(kain.allows("lie-right", 0, 3))
        assertFalse(kain.allows("rim-stand", 80, 3))
        assertTrue(kain.allows("rim-stand", 80, 4))
        assertFalse(kain.allows("swim", 80, 4))
        assertTrue(kain.allows("swim", 80, 5))
        assertFalse(kain.allows("doze-one-leg", 80, 5))
        assertTrue(kain.allows("doze-one-leg", 80, 6))
        assertTrue(kain.allows("floor-sit", 0, 1))
        assertFalse(roshu.allows("hug-strawberry", 80, 10))
        assertFalse(roshu.allows("hug-strawberry", 80, 10, setOf("coffee-bean")))
        assertTrue(roshu.allows("hug-strawberry", 80, 1, setOf("strawberry")))
        assertFalse(roshu.allows("hug-strawberry-left", 80, 10))
        assertTrue(roshu.allows("hug-strawberry-left", 80, 1, setOf("strawberry")))
        assertTrue(roshu.allows("slump-right", 30, 1))
        assertFalse(roshu.allows("slump-right", 0, 1))
        assertFalse(kain.allows("floor-sit-right", 0, 1))
        assertTrue(kain.allows("floor-sit-right", 100, 1))
        assertFalse(roshu.allows("hug-strawberry", 0, 1, setOf("strawberry")))
        assertFalse(kain.allows("bean-balance-left", 80, 10, setOf("strawberry")))
        assertTrue(kain.allows("bean-balance-right", 1, 1, setOf("coffee-bean")))
        assertFalse(roshu.allows("sugar-cube-left", 80, 10, setOf("strawberry")))
        assertTrue(roshu.allows("sugar-cube-left", 1, 1, setOf("sugar-cube")))
        assertTrue(roshu.allows("sugar-cube-right", 100, 1, setOf("sugar-cube")))
        assertFalse(kain.allows("cinnamon-stick-left", 80, 10, setOf("coffee-bean")))
        assertTrue(kain.allows("cinnamon-stick-left", 1, 1, setOf("cinnamon-stick")))
        assertTrue(kain.allows("cinnamon-stick-right", 100, 1, setOf("cinnamon-stick")))
        // Lv1이어도 1% 이상이면 뽑을 자세가 있다(빈 풀이면 0% 자세로 떨어져 엉뚱해진다).
        for (cast in casts) {
            val set = set(cast)
            for (step in steps.filter { it > 0 }) {
                assertTrue("${cast.character} $step", set.poses.keys.any { set.allows(it, step, 1) })
            }
        }
    }

    @Test
    fun cinnamonLiftsOnlyFrontStick() {
        val set = set(IdleCast.KAIN)
        for (name in listOf("cinnamon-stick-left", "cinnamon-stick-right")) {
            val spec = set.poses.getValue(name)
            var t = 0.0
            while (t < 8.0) {
                val m = IdleMotion.frame(spec, IdleCast.KAIN, t, photo, 200.0)
                assertEquals("$name $t", 0.0, m.dy, 0.0)
                assertEquals("$name $t", 0.0, m.rot, 0.0)
                assertEquals("$name $t", Point.ZERO, m.shift["foot_stick_back"] ?: Point.ZERO)
                assertEquals("$name $t", m.bodyDy, m.shift["foot_stick_front"]?.y ?: 0.0, 1e-9)
                t += 0.1
            }
            val up = IdleMotion.frame(spec, IdleCast.KAIN, 3.7, photo, 200.0)
            assertTrue(name, up.bodyDy < -1)
        }
    }

    @Test
    fun dozeSwapsToClosedEyes() {
        val spec = set(IdleCast.KAIN).poses.getValue("doze-one-leg")
        fun at(t: Double) = IdleMotion.frame(spec, IdleCast.KAIN, t, photo, 200.0)
        assertFalse(at(0.5).shows("eye_closed"))
        assertTrue(at(2.5).shows("eye_closed"))
        assertFalse(at(3.3).shows("eye_closed"))
        assertFalse(at(5.0).shows("eye_closed"))
    }

    @Test
    fun sulkBackStandsSmallBehindCup() {
        val set = set(IdleCast.ROSHU)
        assertEquals(setOf("sulk-back"), set.awayPoses)
        assertEquals(emptySet<String>(), set(IdleCast.KAIN).awayPoses)
        val spec = set.poses.getValue("sulk-back")
        assertEquals("stand", spec.rule.art)
        assertEquals(1.0, spec.rule.opacity, 0.0)
        val away = spec.rule.away ?: error("sulk-back away 없음")
        assertTrue(away.fade > 0 && away.fade < 1)
        assertTrue(set.allows("sulk-back", 50, 4))
        assertTrue("가장자리 카인과 겹친다", "sulk-back" in IdleOnlooker.hostAvoids(CupSide.CAFFEINE))
        val sulk = sprite(CupSide.SUGAR, "sulk-back", 50)
        val walk = sprite(CupSide.SUGAR, "walk", 50)
        val sulkHeight = sulk.art.bbox.height * sulk.scale
        val walkHeight = walk.art.bbox.height * walk.scale
        assertEquals(away.scale, sulkHeight / walkHeight, 1e-6)
        assertTrue("잔 앞 바닥보다 뒤(위)에 선다", sulk.base.y < walk.base.y)
        repeat(200) {
            val pose = set.pick(50, 10, setOf("strawberry", "sugar-cube"), set.awayPoses)
            assertNotEquals("sulk-back", pose)
        }
    }

    @Test
    fun peekHidesFullSizeRightBehindCup() {
        for (side in CupSide.entries) {
            val cast = side.idleCast()
            val spec = set(cast).poses.getValue("peek")
            assertTrue("$side", spec.rule.behindCup)
            assertNull("$side", spec.rule.away)
            val sprite = sprite(side, "peek", 50)
            assertEquals("$side", photo.height * cast.scalePerPhotoHeight, sprite.scale, 1e-9)
        }
        val hand = library.art("roshu", "peek")?.parts?.first { it.name == "hand" } ?: error("hand")
        assertTrue(hand.isOverCup)
        assertFalse(hand.isBack)
    }

    @Test
    fun sugarCubeTiltsByComputation() {
        val art = library.art("roshu", "sugar-cube") ?: error("sugar-cube")
        val cube = art.cube ?: error("cube")
        assertEquals(art.parts.filter { it.isCube }.map { it.name }.toSet(), cube.faces.map { it.name }.toSet())
        assertFalse("각설탕 면은 팔다리가 아니다", art.parts.any { it.isCube && (it.isBack || it.isFoot) })
        val rest = IdleCubeMath.pose(cube, 0.0, 0.05)
        assertEquals(3, rest.faces.size)
        for (face in rest.faces) {
            assertTrue(face.face.name, face.transform.isIdentityish())
            assertEquals(1.0, face.shade, 1e-9)
        }
        assertTrue(rest.rider.isIdentityish())
        fun area(pose: IdleCubeMath.Pose, name: String): Double {
            val t = pose.faces.first { it.face.name == name }.transform
            return abs(t.a * t.d - t.b * t.c)
        }
        for (degrees in listOf(5.0, -5.0)) {
            val tilted = IdleCubeMath.pose(cube, degrees, 0.05)
            assertEquals("$degrees", 3, tilted.faces.size)
            val corner = IdleCubeMath.project(cube, Vec3.ZERO, 0.05)
            val moved = corner.applying(tilted.faces.first { it.face.name == "cube_right" }.transform)
            assertEquals("앞 아래 꼭짓점은 바닥에 그대로", corner.x, moved.x, 1e-6)
            assertEquals(corner.y, moved.y, 1e-6)
            assertTrue(area(tilted, "cube_top") > 1)
            assertTrue(area(tilted, if (degrees > 0) "cube_left" else "cube_right") < 1)
            assertEquals(1.0, area(tilted, if (degrees > 0) "cube_right" else "cube_left"), 1e-9)
            assertFalse(tilted.rider.isIdentityish())
        }
    }

    @Test
    fun swimSpinsFullTurnSeamlessly() {
        val spec = set(IdleCast.KAIN).poses.getValue("swim")
        assertEquals(IdlePivot.CENTER, spec.pivot)
        val channels = (spec.motion as IdleMotionSpec.Channels).channels
        val spin = channels.first { it.shape is IdleChannel.Shape.Spin }
        val shape = spin.shape as IdleChannel.Shape.Spin
        assertEquals(360.0, abs(spin.amp), 0.0)
        assertEquals(0.0, spin.value(shape.at - 0.01), 0.0)
        assertEquals(spin.amp / 2, spin.value(shape.at + shape.length / 2), 1e-9)
        assertEquals(spin.amp, spin.value(shape.period - 0.001), 0.0)
        assertEquals(0.0, spin.value(shape.period), 0.0)
    }

    @Test
    fun bubblesArePureAndSparse() {
        val cast = IdleCast.KAIN
        val scale = photo.height * cast.scalePerPhotoHeight
        val base = Point(180.0, 500.0)
        val pivot = Point(40.0, 40.0)
        for ((name, spec) in set(cast).poses) {
            var seen = 0
            for (i in 0 until 300) {
                val t = i * 0.053
                val a = IdleMotion.bubbles(spec, cast, t, photo, base, pivot, scale)
                val b = IdleMotion.bubbles(spec, cast, t, photo, base, pivot, scale)
                assertEquals("$name t=$t", a, b)
                assertTrue("$name t=$t", a.size <= 6)
                for (bubble in a) {
                    assertTrue(name, bubble.center.x.isFinite() && bubble.center.y.isFinite() && bubble.radius > 0)
                    assertTrue(name, bubble.alpha in 0.0..1.0)
                }
                seen += a.size
            }
            assertEquals(name, name in listOf("swim", "swim-front"), seen > 0)
        }
    }

    @Test
    fun flinchRisesThenSettles() {
        assertEquals(0.0, IdleMotion.flinch(-0.1), 0.0)
        assertEquals(0.0, IdleMotion.flinch(0.0), 0.0)
        assertEquals(1.0, IdleMotion.flinch(0.06), 1e-9)
        assertEquals(0.0, IdleMotion.flinch(IdleMotion.FLINCH_DURATION), 0.0)
        var previous = 1.0
        for (i in 1..30) {
            val age = 0.06 + i * (IdleMotion.FLINCH_DURATION - 0.06) / 30
            val value = IdleMotion.flinch(age)
            assertTrue("age $age", value <= previous)
            previous = value
        }
    }

    @Test
    fun spriteHitTest() {
        for (side in CupSide.entries) {
            for (name in set(side.idleCast()).poses.keys) {
                val sprite = sprite(side, name, 50)
                val m = IdleMotion.frame(sprite.spec, sprite.cast, 0.0, photo, sprite.base.x)
                val pokeable = sprite.rule.away == null
                assertEquals("$side $name", pokeable, sprite.contains(sprite.base.x + m.dx, sprite.base.y + m.dy - 4, 0.0, 0.0))
                assertFalse("$side $name", sprite.contains(-100.0, -100.0, 0.0, 0.0))
            }
        }
    }

    @Test
    fun rejectsUnknownTarget() {
        val json = """
            {"x": {"zero": "a", "poses": {"a": {"art": "a", "unlock": 1, "place": {"x": 0.5, "y": "bottom"},
              "motion": [{"to": "nose", "shape": "wave", "amp": 1, "period": 1}]}}}}
        """.trimIndent()
        val error = assertThrows(IdleBookException::class.java) { IdlePoseBook.decode(json) }
        assertEquals(IdleBookException.BadTarget("a", "nose"), error)
    }

    private fun Affine.isIdentityish(): Boolean =
        abs(a - 1) < 1e-9 && abs(b) < 1e-9 && abs(c) < 1e-9 && abs(d - 1) < 1e-9 && abs(tx) < 1e-6 && abs(ty) < 1e-6

    companion object {
        /** iOS `AffinityMath.maxLevel`. */
        private const val MAX_LEVEL = 10

        fun loadLibrary(): IdleLibrary {
            val dir = File(System.getProperty("sugarcap.iosResourcesDir") ?: error("sugarcap.iosResourcesDir 없음"))
            return IdleLibrary(
                IdleRig.decode(dir.resolve("idle-rig.json").readText()),
                IdlePoseBook.decode(dir.resolve("idle-poses.json").readText()),
            )
        }
    }
}
