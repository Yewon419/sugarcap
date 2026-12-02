package com.sugarcap.app.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.shared.L10n

// iOS SugarCap/Sources/DesignSystem(AppFont·Typography)와 시스템 색. 라이트 모드만 쓴다(SPEC §5).

object AppColors {
    /** 액센트(먹색). iOS AccentColor. 주 동작 하나와 켜진 상태에만 쓴다. */
    val accent = Color(0xFF18181B)
    val ink = accent

    /** 화면·시트 바탕. */
    val wall = Color(0xFFF4F4F5)

    /** 컵 사진 바탕(오린 컵 미리보기). iOS CupView.wallColor. */
    val cupWall = Color(0xFFF3F5F8)

    // iOS 라이트 모드 시스템 색 값.
    val label = Color(0xFF000000)
    val secondaryLabel = Color(0x993C3C43)
    val tertiaryLabel = Color(0x4D3C3C43)
    val separator = Color(0x4A3C3C43)
    val secondaryFill = Color(0x29787880)
    val tertiaryFill = Color(0x1F767680)
    val gray5 = Color(0xFFE5E5EA)
    val destructive = Color(0xFFFF3B30)
}

object AppFont {
    val pretendard = FontFamily(
        Font(R.font.pretendard_regular, FontWeight.Normal),
        Font(R.font.pretendard_medium, FontWeight.Medium),
        Font(R.font.pretendard_semibold, FontWeight.SemiBold),
        Font(R.font.pretendard_bold, FontWeight.Bold),
        Font(R.font.pretendard_extrabold, FontWeight.ExtraBold),
        Font(R.font.pretendard_black, FontWeight.Black),
    )

    /** 큰 숫자·배지 글자. */
    val numeral = FontFamily(Font(R.font.archivoblack_regular))

    val anton = FontFamily(Font(R.font.anton_regular))

    /** 숫자 자리 폭을 고르게(iOS `monospacedDigit`). */
    const val TABULAR = "tnum"

    fun style(size: TextUnit, weight: FontWeight, tracking: TextUnit = 0.sp, color: Color = Color.Unspecified) =
        TextStyle(
            fontFamily = pretendard,
            fontSize = size,
            fontWeight = weight,
            letterSpacing = tracking,
            color = color,
            localeList = LocaleList(L10n.locale.toLanguageTag()),
            lineBreak = WORD_BREAK,
        )

    // 글꼴 로케일은 기기 언어가 아니라 문구 언어를 따른다. 한글은 기기 언어에 한국어가 없으면 글자마다 줄이 바뀌고
    // ("먹/일"), 번체 한자는 한국어 로케일이면 한국 글리프로 나온다. 한국어는 어절(띄어쓰기) 단위로 끊는다.
    // 구절 끊기는 API 33부터, 그 아래는 글자 단위 그대로다.
    private val WORD_BREAK = LineBreak.Simple.copy(wordBreak = LineBreak.WordBreak.Phrase)
}

object AppText {
    /** 자간을 벌린 11pt 소제목. 액센트 색. */
    val kicker get() = AppFont.style(11.sp, FontWeight.SemiBold, 1.3.sp, AppColors.accent)

    /** 안내 캡션(빈 상태·주의). 13pt 보조색. */
    val caption get() = AppFont.style(13.sp, FontWeight.Normal, color = AppColors.secondaryLabel).copy(lineHeight = 19.sp)

    /** 하단 주 동작 버튼 글자. */
    val cta get() = AppFont.style(17.sp, FontWeight.SemiBold)
}

@Composable
fun SugarCapTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = AppColors.accent,
        onPrimary = Color.White,
        background = AppColors.wall,
        surface = AppColors.wall,
        onSurface = AppColors.label,
        onBackground = AppColors.label,
        surfaceContainerLow = AppColors.wall,
    )
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(
            LocalTextStyle provides AppFont.style(17.sp, FontWeight.Normal, color = AppColors.label),
            content = content,
        )
    }
}

/** 버튼·카드 누름: 누르는 순간 0.97로, 0.12초 ease-out(iOS PressScaleStyle). */
fun Modifier.pressScale(onClick: () -> Unit, enabled: Boolean = true): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(120), label = "press")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

/** 목록 줄 누름: 크기 변화 없이 바탕만 옅게(iOS RowPressStyle). */
fun Modifier.rowPress(onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    background(if (pressed) Color.Black.copy(alpha = 0.04f) else Color.Transparent)
        .clickable(interactionSource = source, indication = null, onClick = onClick)
}

/** 글자만 있는 버튼의 누르는 영역을 44 이상으로. */
fun Modifier.tapTarget(): Modifier = defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)

@Composable
fun Kicker(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = AppText.kicker)
}

/** 밀려 들어온 화면 왼쪽 위 뒤로 버튼(브랜드 메뉴와 같은 모양). */
@Composable
fun BackButton(onBack: () -> Unit) {
    Box(Modifier.padding(start = 8.dp).tapTarget().pressScale(onBack), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = stringResource(R.string.common_back),
            Modifier.size(28.dp).graphicsLayer { scaleX = -1f },
            tint = AppColors.accent,
        )
    }
}
