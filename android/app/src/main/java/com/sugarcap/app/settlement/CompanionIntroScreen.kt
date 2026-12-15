package com.sugarcap.app.settlement

import android.provider.Settings
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import com.sugarcap.app.R
import com.sugarcap.app.shared.L10n
import java.util.Locale

/**
 * 로슈·카인 소개(iOS CompanionIntroView.swift, SPEC §4.7). 첫 마감(먹이기) 직전에 한 번만 나오는 8.2초 무음 영상.
 * 끝나면 버튼 없이 바로 먹이기로 넘어간다. 건너뛰기는 없다. 두 캐릭터 이름은 첫 먹이기 튜토리얼이 알려 준다.
 * 동작 줄이기면 카메라가 휙휙 움직이는 영상이라 통째로 건너뛴다. 영상을 못 틀면 남기고 넘어간다.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun CompanionIntroScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val currentFinish by rememberUpdatedState(onFinish)
    val finish = remember {
        var didFinish = false
        {
            if (!didFinish) {
                didFinish = true
                currentFinish()
            }
        }
    }
    val modifier = Modifier
        .fillMaxSize()
        .background(Color.Black)
        .clearAndSetSemantics { contentDescription = DESCRIPTION }
    if (reduceMotion) {
        LaunchedEffect(Unit) { finish() }
        Box(modifier)
        return
    }
    val name = introVideoName(L10n.locale)
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri("asset:///$name"))
            volume = 0f
            prepare()
            play()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) finish()
            }

            override fun onPlayerError(error: PlaybackException) {
                // 번들에 영상이 없거나 못 풀면 소개 없이 먹이기로 넘어간다. 빌드 설정 문제라 크게 남긴다.
                Log.e(TAG, "소개 영상 재생 실패($name): ${error.errorCodeName}", error)
                finish()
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
    Box(modifier) {
        ContentFrame(
            player = player,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            shutter = { Box(Modifier.fillMaxSize().background(Color.Black)) },
        )
    }
}

/** iOS `videoName`: 한국어·번체 판이 있고 나머지는 영어 판. */
internal fun introVideoName(locale: Locale): String = when {
    locale.language == "ko" -> "companion-intro-ko.mp4"
    locale.language == "zh" && (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")) -> "companion-intro-zh.mp4"
    else -> "companion-intro-en.mp4"
}

private const val TAG = "intro"
private val DESCRIPTION: String get() = L10n.text(R.string.companion_intro_description)
