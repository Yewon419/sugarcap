package com.sugarcap.app.settlement

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.day.DayKey
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.Amount
import com.sugarcap.app.today.CupLevel
import com.sugarcap.app.today.CupPhoto
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.LocalTrackedSides
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 어젯밤 마감을 못 한 날 앱을 열면 가장 먼저 뜨는 전체 화면(iOS YesterdayGateView).
 * 닫기는 없다. 먹이거나("먹이러 가기"·"안 마셨어요"), 마셨다고 답해야("마셨어요") 오늘 화면으로 간다.
 * 먹이기를 도중에 닫으면 다시 이 화면이 보인다(먹이기는 앱이 이 화면 대신 띄운다).
 *
 * @param onStart 먹이기를 연다. 건너뛰기면 [FeedingOpening.SKIPPED].
 */
@Composable
fun YesterdayGateScreen(
    gate: YesterdayGate,
    opening: FeedingOpening,
    onStart: (FeedingRequest, FeedingOpening) -> Unit,
    onDrank: () -> Unit,
) {
    val sides = LocalTrackedSides.current
    val firstSide = sides.firstOrNull() ?: CupSide.SUGAR
    val isFeed = gate.kind == YesterdayGate.Kind.FEED
    val date = remember(gate.day) { gateDateText(gate.day) }
    val secondary = AppColors.secondaryLabel
    val density = LocalDensity.current.density
    var skipWidth by remember { mutableIntStateOf(0) }

    Box(Modifier.fillMaxSize().background(AppColors.cupWall)) {
        CupPhoto(
            firstSide.defaultCupSetId,
            CupLevel.step(gate.left(firstSide), firstSide.limit(gate.limits)),
            Modifier.fillMaxSize(),
        )
        // 글자 자리는 벽 색으로 받쳐 읽히게 한다(번짐 없이 위에서 아래로 한 번).
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to AppColors.cupWall,
                    0.34f to AppColors.cupWall.copy(alpha = 0.9f),
                    0.52f to AppColors.cupWall.copy(alpha = 0f),
                ),
            ),
        )

        Column(Modifier.statusBarsPadding().padding(horizontal = 24.dp)) {
            Text(
                stringResource(R.string.gate_yesterday_date, date),
                // 큰 글자에서 오른쪽 위 건너뛰기와 겹치지 않게 그 너비만큼 비운다.
                Modifier.padding(top = 8.dp, end = (skipWidth / density - 24f).coerceAtLeast(0f).dp),
                style = AppFont.style(11.sp, FontWeight.Medium, 1.5.sp, secondary),
            )
            Text(
                if (isFeed) stringResource(R.string.gate_not_fed_yet) else stringResource(R.string.gate_no_record),
                Modifier.padding(top = 28.dp),
                style = AppText.kicker,
            )
            Text(
                if (isFeed) stringResource(R.string.gate_last_night_close) else stringResource(R.string.gate_ask_no_drink),
                Modifier.padding(top = 12.dp).semantics { heading() },
                style = AppFont.style(34.sp, FontWeight.Bold, (-0.02).em, AppColors.label).copy(lineHeight = 43.sp),
            )
            Text(
                if (isFeed) stringResource(R.string.gate_feed_body) else stringResource(R.string.gate_no_drink_body),
                Modifier.padding(top = 10.dp),
                style = AppFont.style(13.sp, FontWeight.Normal, color = secondary).copy(lineHeight = 19.sp),
            )
            if (isFeed) {
                Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    for (side in sides) GateAmount(gate.left(side), side)
                }
            }
        }

        // 먹이기 화면과 같은 자리의 건너뛰기. 먹이는 모션 없이 저장하고 요약으로 간다. 첫 먹이기(소개 영상 뒤 튜토리얼)에는 없다.
        if (isFeed && opening != FeedingOpening.COMPANION_INTRO) {
            Text(
                stringResource(R.string.common_skip),
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .onSizeChanged { skipWidth = it.width }
                    .padding(end = 16.dp)
                    .tapTarget()
                    .pressScale({ onStart(gate.request(asNoDrink = false), FeedingOpening.SKIPPED) })
                    .padding(horizontal = 4.dp, vertical = 12.dp),
                style = AppFont.style(15.sp, FontWeight.Normal, color = AppColors.ink.copy(alpha = 0.72f)),
            )
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isFeed) {
                GateButton(stringResource(R.string.common_go_feed)) { onStart(gate.request(asNoDrink = false), opening) }
            } else {
                GateButton(stringResource(R.string.common_no_drink)) { onStart(gate.request(asNoDrink = true), opening) }
                Box(
                    Modifier.tapTarget().pressScale(onDrank).padding(horizontal = 12.dp).semantics { role = Role.Button },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.common_drank), style = AppFont.style(15.sp, FontWeight.SemiBold, color = AppColors.accent))
                }
            }
        }
    }
}

@Composable
private fun GateAmount(value: Double, side: CupSide) {
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                Amount.number(value),
                Modifier.alignByBaseline(),
                style = AppFont.style(28.sp, FontWeight.Bold, (-1).sp, AppColors.label).copy(fontFeatureSettings = AppFont.TABULAR),
            )
            Text(side.unit, Modifier.alignByBaseline(), style = AppFont.style(13.sp, FontWeight.Medium, color = AppColors.label))
        }
        Text(stringResource(R.string.feeding_left, side.label), style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel))
    }
}

@Composable
private fun GateButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .pressScale(onClick)
            .background(AppColors.accent, CircleShape)
            .semantics(mergeDescendants = true) { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppText.cta.copy(color = Color.White), maxLines = 1)
    }
}

/** "11월 27일 금요일". 순서·꼴은 앱 문구 언어를 따른다. */
private fun gateDateText(day: DayKey): String {
    val locale = L10n.locale
    val pattern = DateFormat.getBestDateTimePattern(locale, "MMMMdEEEE")
    return LocalDate.of(day.year, day.month, day.day).format(DateTimeFormatter.ofPattern(pattern, locale))
}
