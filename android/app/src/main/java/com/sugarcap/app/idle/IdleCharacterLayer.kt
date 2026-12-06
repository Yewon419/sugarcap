package com.sugarcap.app.idle

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.sugarcap.app.today.CupSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import kotlin.random.Random

/**
 * 오늘 화면 컵 하나의 대기 캐릭터 상태(iOS IdleCharacterLayer.swift의 `@State`들). 화면을 오가도 자세가 다시 뽑히지 않게
 * 오늘 화면 바깥(앱 전체)에서 들고 있다. 시각은 `System.nanoTime` 기준 ns.
 *
 * 규칙: 앱을 열 때마다 허용된 자세 중 하나를 뽑고, 자세 사이 전환 동작은 없다. 단계·구경꾼이 바뀌어 지금 자세가
 * 허용되지 않게 되면 그때만 다시 뽑는다. 0%면 로슈는 철푸덕, 카인은 바닥에 앉기. 잔 뒤 물러난 자세는 앱을 켜고 처음
 * 뽑을 때만 나오고 앱을 다시 켤 때까지 그대로다. 백그라운드에서 돌아오면 새로 뽑는다.
 */
@Stable
class IdleStage(val side: CupSide, private val random: Random = Random) {
    var pose by mutableStateOf<String?>(null)
        private set

    /** 마지막 프레임 시각. 그리는 쪽이 이 값을 읽어 매 프레임 다시 그린다. */
    var clock by mutableLongStateOf(System.nanoTime())

    private var start = System.nanoTime()

    /** 멈춘 시각. 다시 움직일 때 멈춘 만큼 `start`를 미뤄 동작이 이어지게 한다(걷던 자리에서 튀지 않게). */
    private var pausedAt: Long? = null
    val seed: Long = random.nextLong()

    var flinchAt by mutableStateOf<Long?>(null)
        private set
    var guestFlinchAt by mutableStateOf<Long?>(null)
        private set
    var hostFuss by mutableStateOf(IdleFussState())
        private set
    var guestFuss by mutableStateOf(IdleFussState())
        private set

    /** 피하기(`IdleFuss.DODGE`)를 시작할 때마다 하나 올린다. 레이어가 부르르 뒤에 자세를 옮긴다. */
    var dodgeRequest by mutableIntStateOf(0)
        private set

    private var step = -1
    private var guest: CupSide? = null
    private var unlockedLevel = BASE_LEVEL
    private var items: Set<String> = emptySet()
    private var wasStopped = false

    /** 자세를 뽑은 뒤 초. */
    fun seconds(now: Long): Double = ((pausedAt ?: now) - start) / 1e9

    fun pause(now: Long) {
        if (pausedAt == null) pausedAt = now
    }

    fun resume(now: Long) {
        pausedAt?.let { start += now - it }
        pausedAt = null
    }

    fun stopped() {
        wasStopped = true
    }

    fun started(library: IdleLibrary) {
        if (!wasStopped) return
        wasStopped = false
        if (!isAway(library)) repick(library, awayPoses(library))
    }

    /**
     * 그 면 단계·구경꾼·해금이 바뀌면 지금 자세가 안 되는 경우만 다시 뽑는다. 처음이면 잔 뒤 물러난 자세까지 넣고 뽑는다.
     * 물건은 선물(2차)이 붙기 전까지 비어 있다.
     */
    fun sync(library: IdleLibrary, step: Int, guest: CupSide?, unlockedLevel: Int = BASE_LEVEL, items: Set<String> = emptySet()) {
        val changed = step != this.step || guest != this.guest || unlockedLevel != this.unlockedLevel || items != this.items
        this.step = step
        this.guest = guest
        this.unlockedLevel = unlockedLevel
        this.items = items
        if (pose == null) {
            repick(library, emptySet())
            return
        }
        if (!changed || isAway(library) || isAllowed(library)) return
        repick(library, awayPoses(library))
    }

    private fun poseSet(library: IdleLibrary): IdlePoseSet? = library.sets[side.idleCast().character]

    private fun isAway(library: IdleLibrary): Boolean {
        val pose = pose ?: return false
        return poseSet(library)?.poses?.get(pose)?.rule?.away != null
    }

    private fun awayPoses(library: IdleLibrary): Set<String> = poseSet(library)?.awayPoses.orEmpty()

    /** 구경꾼과 겹치는 자세는 뽑지 않는다. */
    private val avoiding: Set<String> get() = guest?.let { IdleOnlooker.hostAvoids(it) }.orEmpty()

    private fun isAllowed(library: IdleLibrary): Boolean {
        val pose = pose ?: return false
        if (pose in avoiding) return false
        return poseSet(library)?.allows(pose, step, unlockedLevel, items) == true
    }

    private fun repick(library: IdleLibrary, extra: Set<String>) {
        hostFuss = IdleFussState()
        guestFuss = IdleFussState()
        start = System.nanoTime()
        if (pausedAt != null) pausedAt = start
        pose = poseSet(library)?.pick(step, unlockedLevel, items, avoiding + extra, random)
    }

    /** 피하기로 옮겨 갈 자세. 지금 자세 말고 고를 게 없으면 null(그땐 피하기를 안 뽑는다). */
    private fun dodgeTarget(library: IdleLibrary): String? {
        val pose = pose ?: return null
        val set = poseSet(library) ?: return null
        val next = set.pick(step, unlockedLevel, items, avoiding + pose + set.awayPoses, random)
        return if (next == pose) null else next
    }

    /**
     * 부르르 떤 뒤 다른 자세로 옮긴다. 걷기로 옮기면 걷기 주기를 앞당겨 직전 자세 자리에서 걷기 시작한다.
     * @param photo 지금 사진 틀(걷기 시작 자리 계산).
     */
    fun dodge(library: IdleLibrary, photo: IdlePhoto) {
        val next = dodgeTarget(library) ?: return
        val set = poseSet(library)
        val cast = side.idleCast()
        var lead = 0.0
        val from = pose?.let { set?.poses?.get(it)?.place?.photoX }
        if (from != null && set?.poses?.get(next)?.motion is IdleMotionSpec.Walk) {
            lead = IdleMotion.walkStart(from, cast.gait, photo)
        }
        hostFuss = IdleFussState()
        guestFuss = IdleFussState()
        val now = System.nanoTime()
        start = now - (lead * 1e9).toLong()
        if (pausedAt != null) pausedAt = now
        pose = next
    }

    /**
     * 사진 칸 위 (x, y) px를 눌렀다. 캐릭터(또는 구경꾼) 위면 움찔하고 연타를 세고 true, 아니면 false(컵 누르기로 넘긴다).
     * @param slop 손가락 여유(px).
     * @param hostLevel 이 면 캐릭터의 사이 단계. @param guestLevel 구경꾼의 사이 단계. 높을수록 하트가 잘 뜬다.
     */
    fun poke(library: IdleLibrary, host: IdleSprite?, visitor: IdleSprite?, x: Double, y: Double, slop: Double, hostLevel: Int, guestLevel: Int): Boolean {
        val pose = pose ?: return false
        val now = System.nanoTime()
        val t = seconds(now)
        val character = side.idleCast().character
        if (host != null && IdleFussMath.canPoke(character, pose) && host.contains(x, y, hostFuss.stare.time(t), slop)) {
            flinchAt = now
            // 잔 뒤 빼꼼은 잘린 원화라 피하기·쳐다보기 없이 움찔만.
            val isHidden = host.rule.behindCup
            val candidate = IdleFussMath.pick(
                canDodge = !isHidden && dodgeTarget(library) != null,
                canStare = !isHidden && IdleFussMath.canStare(character, pose),
                level = hostLevel,
                heartRoll = random.nextDouble(),
                otherRoll = random.nextDouble(),
            )
            val poked = hostFuss.poked(now / 1e9, t, candidate)
            hostFuss = poked
            if (poked.fuss == IdleFuss.DODGE && poked.startedAt == t) dodgeRequest += 1
            return true
        }
        val guest = guest
        if (visitor != null && guest != null && visitor.contains(x, y, guestFuss.stare.time(t), slop)) {
            guestFlinchAt = now
            val candidate = IdleFussMath.pick(
                canDodge = false,
                canStare = IdleFussMath.canStare(guest.idleCast().character, IdleOnlooker.look(guest).pose),
                level = guestLevel,
                heartRoll = random.nextDouble(),
                otherRoll = random.nextDouble(),
            )
            guestFuss = guestFuss.poked(now / 1e9, t, candidate)
            return true
        }
        return false
    }

    companion object {
        /** 호감도가 없을 때의 사이 단계(iOS `AffinityMath.level(points: 0)`). */
        const val BASE_LEVEL = 1
    }
}

/**
 * 대기 자세 조각 그림(`res/drawable-nodpi/idle_*`). 이름은 빌드가 iOS xcassets에서 가져올 때 정한 규칙(소문자·밑줄)이라
 * 이름으로 찾는다. 필요한 그림의 조각만 IO 스레드에서 읽어 둔다.
 */
@Stable
class IdlePieces(private val resources: Resources, private val packageName: String) {
    private val bitmaps = mutableStateMapOf<String, Bitmap>()

    operator fun get(name: String): Bitmap? = bitmaps[name]

    suspend fun load(sprite: IdleSprite) {
        val names = sprite.art.parts.map { it.name }.plus("body").map { IdlePainter.pieceName(sprite.cast.character, sprite.rule.art, it) }
        val missing = names.filter { it !in bitmaps }
        if (missing.isEmpty()) return
        val loaded = withContext(Dispatchers.IO) {
            missing.mapNotNull { name ->
                @Suppress("DiscouragedApi")
                val id = resources.getIdentifier(name.lowercase().replace('-', '_'), "drawable", packageName)
                if (id == 0) {
                    Log.e("idle", "조각 그림이 번들에 없음: $name")
                    return@mapNotNull null
                }
                val bitmap = BitmapFactory.decodeResource(resources, id)
                if (bitmap == null) {
                    Log.e("idle", "조각 그림을 읽지 못함: $name")
                    return@mapNotNull null
                }
                bitmap.prepareToDraw()
                name to bitmap
            }
        }
        bitmaps.putAll(loaded)
    }
}

/** 오늘 화면 대기 캐릭터 전체(앱에서 하나). 면마다 상태, 조각 그림, 구경꾼이 나올지(앱을 켤 때 한 번 정한다). */
@Stable
class IdleCompanions(val library: IdleLibrary, val pieces: IdlePieces, random: Random = Random) {
    private val stages = CupSide.entries.associateWith { IdleStage(it, random) }
    val hasOnlooker: Boolean = random.nextDouble() < IdleOnlooker.CHANCE

    fun stage(side: CupSide): IdleStage = stages.getValue(side)
}

/** 대기 캐릭터 묶음을 앱 전체에서 하나 만든다. 그림 정보는 IO 스레드에서 읽고, 다 읽기 전에는 null(캐릭터가 안 보인다). */
@Composable
fun rememberIdleCompanions(): IdleCompanions? {
    val context = LocalContext.current
    val pieces = remember(context) { IdlePieces(context.resources, context.packageName) }
    val library by produceState<IdleLibrary?>(null, context) {
        value = withContext(Dispatchers.IO) {
            IdleLibrary.load { name ->
                try {
                    context.assets.open(name)
                } catch (_: FileNotFoundException) {
                    null
                }
            }
        }
    }
    return remember(library, pieces) { library?.let { IdleCompanions(it, pieces) } }
}

/**
 * 컵 장면 사진 칸 안의 대기 캐릭터(iOS `IdleCharacterLayer`). 사진과 한 칸에 그려 컵을 넘길 때 같이 밀린다.
 * 누르기는 오늘 화면이 받아 [IdleStage.poke]로 넘긴다(컵 누르기와 한 곳에서 가른다).
 *
 * @param active 움직여도 되는지. 옆 면이거나 컵을 넘기는 중이면 멈춘다(넘기는 동안 매 프레임 다시 그리면 무겁다).
 * @param reduceMotion 동작 줄이기면 자세는 그대로 두고 움직임·깜빡임을 멈춘다.
 * @param guest 한 면만 켰을 때 컵 옆에서 구경하는 꺼진 쪽 캐릭터.
 * @param halo 큰 숫자 자리(사진 칸 px). 이 안에서만 캐릭터 둘레에 벽 색 테두리를 둘러 같은 색 숫자와 갈라 보이게 한다.
 * @param cutout 지금 단계의 컵 누끼(반사·잔 뒤 자세).
 * @param onSprites 지금 그리는 켜진 쪽·구경꾼 그림. 누르기 판정에 쓴다.
 * @param unlockedLevel 이 면 캐릭터의 사이 단계. 그 단계까지 풀린 자세만 뽑는다.
 */
@Composable
fun IdleCharacterLayer(
    companions: IdleCompanions,
    side: CupSide,
    step: Int,
    active: Boolean,
    reduceMotion: Boolean,
    guest: CupSide?,
    halo: Rect?,
    cutout: ImageBitmap?,
    width: Float,
    height: Float,
    unlockedLevel: Int,
    onSprites: (IdleSprite?, IdleSprite?) -> Unit,
) {
    val library = companions.library
    val stage = companions.stage(side)
    val density = LocalDensity.current.density
    stage.sync(library, step, guest, unlockedLevel)
    val pose = stage.pose ?: return
    val sprite = remember(library, side, pose, step, width, height) {
        IdleSprite.of(library, side, pose, step, width.toDouble(), height.toDouble())
    } ?: return
    val guestSprite = remember(library, guest, side, step, width, height) {
        guest?.let { IdleSprite.onlooker(library, it, side, step, width.toDouble(), height.toDouble()) }
    }
    onSprites(sprite, guestSprite)
    val frozen = reduceMotion

    LaunchedEffect(sprite, guestSprite) {
        companions.pieces.load(sprite)
        IdleFussMath.frontArt(sprite.cast.character, sprite.rule.art)?.let { companions.pieces.load(sprite.facingFront(0.0)) }
        guestSprite?.let {
            companions.pieces.load(it)
            companions.pieces.load(it.facingFront(0.0))
        }
    }
    LaunchedEffect(stage.dodgeRequest) {
        if (stage.dodgeRequest == 0) return@LaunchedEffect
        delay((IdleFussMath.SHIVER_LENGTH * 1000).toLong())
        stage.dodge(library, sprite.photo)
    }
    // 움직일 때만 프레임마다 시계를 돌린다. 멈추면 멈춘 시각을 적어 다시 움직일 때 이어 간다.
    LaunchedEffect(active, frozen) {
        if (!active || frozen) {
            stage.pause(System.nanoTime())
            return@LaunchedEffect
        }
        stage.resume(System.nanoTime())
        while (true) withFrameNanos { stage.clock = it }
    }
    DisposableEffect(stage) { onDispose { stage.pause(System.nanoTime()) } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stage.stopped() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { stage.started(library) }

    val painter = remember(cutout, density) { IdlePainter({ companions.pieces[it] }, cutout?.asAndroidBitmap(), density) }
    val ring = remember(halo) { halo?.let { RectF(it.left, it.top, it.right, it.bottom) } }

    Canvas(Modifier.fillMaxSize()) {
        val now = stage.clock
        val t = if (frozen) 0.0 else stage.seconds(now)
        val host = stage.hostFuss
        val visitor = stage.guestFuss
        val hostT = host.stare.time(t)
        val guestT = visitor.stare.time(t)
        val blink = if (!frozen && !host.stare.isStaring(t)) IdleMotion.blink(hostT, stage.seed) else 0.0
        val guestBlink = if (!frozen && !visitor.stare.isStaring(t)) IdleMotion.blink(guestT, stage.seed + 1) else 0.0
        val flinch = stage.flinchAt?.let { IdleMotion.flinch((now - it) / 1e9) } ?: 0.0
        val guestFlinch = stage.guestFlinchAt?.let { IdleMotion.flinch((now - it) / 1e9) } ?: 0.0
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            guestSprite?.let {
                val shown = if (visitor.stare.isStaring(t)) it.facingFront(guestT) else it
                painter.draw(native, shown, guestT, guestBlink, guestFlinch, visitor.jitter(t), ring)
            }
            val shown = if (host.stare.isStaring(t)) sprite.facingFront(hostT) else sprite
            painter.draw(native, shown, hostT, blink, flinch, host.jitter(t), ring)
            if (guestSprite != null && guest != null) visitor.heart(t)?.let { painter.drawHeart(native, guestSprite, it, guest, guestT) }
            host.heart(t)?.let { painter.drawHeart(native, sprite, it, side, hostT) }
        }
    }
}
