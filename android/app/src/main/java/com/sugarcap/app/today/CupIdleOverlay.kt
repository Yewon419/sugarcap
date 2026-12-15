package com.sugarcap.app.today

import android.content.res.AssetManager
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.provider.Settings
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import com.sugarcap.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.roundToInt

/**
 * 가만히 있는 컵의 대기 루프(iOS CupIdleOverlay.swift, SPEC §9-10). 단계 사진 위, 얼음이 움직이는 윗부분에만 소리 없는 영상을
 * 끝없이 겹친다. 번들에 `<에셋>-idle.mp4`·`.json`(937×1666 캔버스 좌표 사각형)·`-idle-mask` 그림이 있는 단계만 돈다.
 * 첫 프레임이 뜨기 전엔 그리지 않아 밑의 정지 사진이 그대로 보인다. 동작 줄이기면 정지 사진만.
 *
 * iOS는 영상이 없는 잔(망고·프라페)에 물방울(`CupCondensation`)을 맺히게 하지만, Android가 번들하는 두 잔은 둘 다 영상이 있어 뺐다.
 *
 * @param left 단계 사진 왼쪽 끝(이 칸 px).
 * @param top 단계 사진 위끝(이 칸 px).
 * @param width 단계 사진 폭(px). 캔버스 937px을 이 폭으로 비례 확대한다.
 */
@Composable
fun CupIdleOverlay(setId: String, step: Int, left: Float, top: Float, width: Float) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    if (reduceMotion) return
    val name = CupLevel.assetName(setId, step)
    val maskId = MASKS[name] ?: return
    val resources = context.resources
    val loop by produceState<CupIdleLoop?>(null, name) {
        value = withContext(Dispatchers.IO) { CupIdleLoop.load(context.assets, name, maskId, resources) }
    }
    val shown = loop ?: return
    val scale = width / CANVAS_WIDTH
    val density = LocalDensity.current
    with(density) {
        Box(
            Modifier
                .offset { IntOffset((left + shown.x * scale).roundToInt(), (top + shown.y * scale).roundToInt()) }
                .requiredSize((shown.width * scale).toDp(), (shown.height * scale).toDp())
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawImage(
                        shown.mask,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        filterQuality = FilterQuality.High,
                        blendMode = BlendMode.DstIn,
                    )
                }
                .clearAndSetSemantics {},
        ) {
            LoopingVideo(shown.video)
        }
    }
}

/** 소리 없는 영상을 끝없이 돌린다. 화면이 내려가면 멈추고 돌아오면 다시 튼다. 첫 프레임 전엔 투명. */
@OptIn(UnstableApi::class)
@Composable
private fun LoopingVideo(asset: String) {
    val context = LocalContext.current
    var isRendered by remember(asset) { mutableStateOf(false) }
    val player = remember(asset) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri("asset:///$asset"))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            prepare()
            play()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                isRendered = true
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "대기 루프 재생 실패($asset): ${error.errorCodeName}", error)
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { player.play() }
    PlayerSurface(
        player,
        Modifier.fillMaxSize().graphicsLayer { alpha = if (isRendered) 1f else 0f },
        SURFACE_TYPE_TEXTURE_VIEW,
    )
}

private class CupIdleLoop(val video: String, val mask: ImageBitmap, val x: Float, val y: Float, val width: Float, val height: Float) {
    @Serializable
    private data class Placement(val x: Double, val y: Double, val width: Double, val height: Double)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** 영상·자리·가림 그림 중 하나라도 없으면 null(정지 사진만). 빌드 설정 문제라 크게 남긴다. */
        fun load(assets: AssetManager, name: String, maskId: Int, resources: Resources): CupIdleLoop? {
            val base = "$name-idle"
            return try {
                assets.open("$base.mp4").close()
                val placement = assets.open("$base.json").use { json.decodeFromString<Placement>(it.readBytes().decodeToString()) }
                val mask = BitmapFactory.decodeResource(resources, maskId)
                    ?: throw IOException("가림 그림을 읽지 못함: ${resources.getResourceName(maskId)}")
                CupIdleLoop(
                    "$base.mp4",
                    mask.asImageBitmap(),
                    placement.x.toFloat(),
                    placement.y.toFloat(),
                    placement.width.toFloat(),
                    placement.height.toFloat(),
                )
            } catch (error: FileNotFoundException) {
                Log.e(TAG, "대기 루프 파일이 번들에 없음($base): $error")
                null
            } catch (error: IOException) {
                Log.e(TAG, "대기 루프를 읽지 못함($base): $error", error)
                null
            } catch (error: SerializationException) {
                Log.e(TAG, "대기 루프 자리를 읽지 못함($base.json): $error", error)
                null
            }
        }
    }
}

private const val TAG = "cup-idle"
private const val CANVAS_WIDTH = 937f

private val MASKS: Map<String, Int> = mapOf(
    "cup-strawberry-latte-30" to R.drawable.cup_strawberry_latte_30_idle_mask,
    "cup-strawberry-latte-50" to R.drawable.cup_strawberry_latte_50_idle_mask,
    "cup-strawberry-latte-80" to R.drawable.cup_strawberry_latte_80_idle_mask,
    "cup-strawberry-latte-100" to R.drawable.cup_strawberry_latte_100_idle_mask,
    "cup-iced-americano-30" to R.drawable.cup_iced_americano_30_idle_mask,
    "cup-iced-americano-50" to R.drawable.cup_iced_americano_50_idle_mask,
    "cup-iced-americano-80" to R.drawable.cup_iced_americano_80_idle_mask,
    "cup-iced-americano-100" to R.drawable.cup_iced_americano_100_idle_mask,
)
