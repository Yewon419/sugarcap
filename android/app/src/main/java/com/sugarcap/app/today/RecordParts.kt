package com.sugarcap.app.today

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.brand.LiquidBadge
import com.sugarcap.app.catalog.CaffeineRange
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.design.Kicker
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import kotlinx.coroutines.launch

// 기록 시트·브랜드 메뉴·하루 기록 시트가 같이 쓰는 조각. iOS SugarCap/Sources/Today/RecordParts.swift.
// 글자 위계: 이름 16 semibold → 12 보조 메타 / 오른쪽에 대표 면 22 bold 숫자 + 다른 면 12.

/** 기록을 연 컵. 어느 면을 크게 보일지 고른다(`CupSide.shown`). 컵 밖이면 null. */
val LocalRecordCup = compositionLocalOf<CupSide?> { null }

/** 설정 "기록할 것"에서 켠 면. 루트가 넣는다. */
val LocalTrackedSides = compositionLocalOf { CupSide.entries.toList() }

/** 큰 글자(iOS 접근성 크기)에서는 수치를 이름 아래로 내린다. */
@Composable
fun isLargeText(): Boolean = LocalDensity.current.fontScale >= 1.5f

/** 음료 한 줄. 왼쪽 장식(지우기) → 액체 썸네일 → 이름·메타 → 수치. */
@Composable
fun DrinkLine(
    title: String,
    meta: String,
    figure: (@Composable (Alignment.Horizontal) -> Unit)?,
    liquid: Color?,
    modifier: Modifier = Modifier,
    leading: @Composable RowScope.() -> Unit = {},
) {
    val large = isLargeText()
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading()
            if (liquid != null) LiquidBadge(liquid, size = if (large) 56.dp else 44.dp)
            val texts: @Composable ColumnScope.() -> Unit = {
                Text(
                    title,
                    style = AppFont.style(16.sp, FontWeight.SemiBold),
                    maxLines = if (large) 3 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(3.dp))
                Text(meta, style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel))
            }
            if (large) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(content = texts)
                    figure?.invoke(Alignment.Start)
                }
            } else {
                Column(Modifier.weight(1f), content = texts)
                figure?.invoke(Alignment.End)
            }
        }
        HorizontalDivider(Modifier.padding(start = 24.dp), thickness = 0.5.dp, color = AppColors.separator)
    }
}

/**
 * 음료의 대표 면은 크게, 다른 면은 작게. 카페라떼는 카페인이, 딸기라떼는 당이 크다.
 * 카페인 컵에서 연 기록이거나 한 면만 켰으면 그 면이 크다. null은 "미공개"(0으로 적지 않는다, SPEC §9.2).
 */
@Composable
fun DrinkFigure(
    name: String,
    sugarG: Double?,
    caffeineMg: Double?,
    alignment: Alignment.Horizontal,
    caffeineRange: CaffeineRange? = null,
    estimated: Boolean = false,
    /** 한 면만 추정(게시 브랜드의 빈 칸, `Serving.estimatedOnly`). null이면 [estimated]가 두 면 다다. */
    estimatedOnly: CupSide? = null,
) {
    val tracked = LocalTrackedSides.current
    val primary = CupSide.shown(LocalRecordCup.current, CupSide.primary(name, sugarG, caffeineMg), tracked)
    fun amount(side: CupSide) = if (side == CupSide.SUGAR) sugarG else caffeineMg
    fun number(side: CupSide, value: Double) =
        if (side == CupSide.CAFFEINE && caffeineRange != null) caffeineRange.numbers else Amount.number(value)
    Column(horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val value = amount(primary)
        if (value != null) {
            Row(verticalAlignment = Alignment.Bottom) {
                if (estimated && (estimatedOnly ?: primary) == primary) {
                    Text(
                        stringResource(R.string.common_estimate),
                        Modifier.padding(end = 4.dp).alignByBaseline(),
                        style = AppFont.style(12.sp, FontWeight.Medium, color = AppColors.secondaryLabel),
                    )
                }
                Text(
                    number(primary, value),
                    Modifier.alignByBaseline(),
                    style = AppFont.style(22.sp, FontWeight.Bold, (-0.6).sp).copy(fontFeatureSettings = AppFont.TABULAR),
                )
                Text(
                    primary.unit,
                    Modifier.padding(start = 1.dp).alignByBaseline(),
                    style = AppFont.style(13.sp, FontWeight.Medium),
                )
            }
        } else {
            Text(Amount.UNDISCLOSED, style = AppFont.style(13.sp, FontWeight.Normal, color = AppColors.secondaryLabel))
        }
        // 끈 면(설정 "기록할 것")은 작은 줄도 숨긴다.
        val other = primary.other
        if (other in tracked) {
            val otherValue = amount(other)
            val small = if (otherValue == null) Amount.UNDISCLOSED else "${number(other, otherValue)} ${other.unit}"
            // 작은 면만 추정인 잔(게시 브랜드의 빈 칸)은 그 줄에 "추정"을 적는다. 통째 추정은 큰 숫자 앞 하나로 충분하다.
            Text(
                if (estimatedOnly == other && otherValue != null) {
                    stringResource(R.string.drink_figure_other_estimate, other.label, small)
                } else {
                    "${other.label} $small"
                },
                style = AppFont.style(12.sp, FontWeight.Normal, color = AppColors.secondaryLabel).copy(fontFeatureSettings = AppFont.TABULAR),
            )
        }
    }
}

/** 시트 머리글 글자 버튼(편집·닫기). 제목(kicker)과 같은 글자. */
@Composable
fun HeaderAction(text: String, onClick: () -> Unit, color: Color = AppColors.label, modifier: Modifier = Modifier) {
    Box(modifier.tapTarget().pressScale(onClick), contentAlignment = Alignment.Center) {
        Text(text, style = AppFont.style(11.sp, FontWeight.SemiBold, 1.3.sp, color))
    }
}

/** 시트 머리글: 왼쪽 소제목(있으면 누르는 제목 + 꺾쇠), 오른쪽 글자 버튼들. */
@Composable
fun SheetHeader(title: String, onTitle: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit) {
    Row(
        // iOS 위 여백 22는 안드로이드 끌기 손잡이(위아래 22)가 대신한다.
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onTitle != null) {
            Row(
                Modifier.padding(start = 4.dp).heightIn(min = 44.dp).pressScale(onTitle),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Kicker(title)
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, Modifier.size(14.dp), tint = AppColors.secondaryLabel)
            }
        } else {
            Kicker(title, Modifier.padding(start = 4.dp))
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** 소제목 줄(섹션 사이 간격 포함). */
@Composable
fun SectionKicker(title: String, topPadding: Dp = 30.dp) {
    Kicker(title, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = topPadding, bottom = 10.dp))
}

/** 안내 캡션(빈 상태·주의). 13pt 보조색. */
@Composable
fun CaptionNote(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), style = AppText.caption)
}

/** 조용한 보조 동작 알약(iOS glassPill). 액센트는 주 동작 하나에만 쓴다. */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .shadow(8.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.10f))
            .background(Color.White.copy(alpha = 0.85f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
            .pressScale(onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(16.dp), tint = AppColors.label)
        Text(text, style = AppFont.style(15.sp, FontWeight.Medium))
    }
}

/** 검색 칸. 기록 시트는 52 알약(`prominent`), 브랜드 메뉴는 36 둥근 칸. 자동 포커스 안 함(§4.2). */
@Composable
fun SearchField(prompt: String, text: String, onText: (String) -> Unit, modifier: Modifier = Modifier, prominent: Boolean = false) {
    val shape = if (prominent) CircleShape else RoundedCornerShape(10.dp)
    val background = if (prominent) {
        Modifier
            .shadow(8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.06f), spotColor = Color.Black.copy(alpha = 0.06f))
            .background(Color.White.copy(alpha = 0.9f), shape)
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.95f)), shape)
    } else {
        Modifier.background(AppColors.tertiaryFill, shape)
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (prominent) 52.dp else 36.dp)
            .then(background)
            .padding(start = if (prominent) 16.dp else 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (prominent) 10.dp else 6.dp),
    ) {
        Icon(painterResource(R.drawable.ic_search), contentDescription = null, Modifier.size(20.dp), tint = AppColors.secondaryLabel)
        val style = AppFont.style(17.sp, FontWeight.Normal, color = AppColors.label)
        BasicTextField(
            value = text,
            onValueChange = onText,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            textStyle = style,
            singleLine = true,
            cursorBrush = SolidColor(AppColors.accent),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Search,
            ),
            decorationBox = { inner ->
                Box {
                    if (text.isEmpty()) Text(prompt, style = style.copy(color = AppColors.tertiaryLabel))
                    inner()
                }
            },
        )
        if (text.isNotEmpty()) {
            Box(Modifier.tapTarget().pressScale({ onText("") }), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_cancel), contentDescription = stringResource(R.string.record_search_clear), Modifier.size(18.dp), tint = AppColors.secondaryLabel)
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

/**
 * 앱 시트. 바탕은 벽색, 위 모서리 28. `close(then)`은 내리는 애니메이션이 끝난 뒤 `onDismiss`와 `then`을 부른다
 * (다른 시트로 넘어가거나 화면을 밀 때 겹쳐 보이지 않게).
 *
 * @param coach 첫 기록 안내 덮개. 있으면 시트 전체(끌기 손잡이 자리 포함) 위에 덮고, 끌기·바깥 누르기·뒤로로 닫히지 않는다
 *   (iOS `interactiveDismissDisabled`). 덮개가 손잡이까지 어둡게 덮도록 손잡이 대신 같은 높이 빈칸을 둔다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    fullHeight: Boolean,
    coach: (@Composable (close: (then: () -> Unit) -> Unit) -> Unit)? = null,
    content: @Composable ColumnScope.(close: (then: () -> Unit) -> Unit) -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = fullHeight)
    val scope = rememberCoroutineScope()
    val close: (() -> Unit) -> Unit = { then ->
        scope.launch { state.hide() }.invokeOnCompletion {
            onDismiss()
            then()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // 다 펼쳐도 상태 표시줄 아래에서 멈춘다. 기본 inset(위+아래)은 위를 한 번 더 띄워서 아래만 남긴다.
        modifier = Modifier.statusBarsPadding(),
        sheetState = state,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = AppColors.wall,
        contentColor = AppColors.label,
        // 아래 inset은 안쪽에서 띄운다. 덮개가 내비게이션 바 자리까지 덮게.
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        sheetGesturesEnabled = coach == null,
        dragHandle = if (coach == null) ({ BottomSheetDefaults.DragHandle() }) else null,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = coach == null, shouldDismissOnClickOutside = coach == null),
    ) {
        Box {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
                if (coach != null) Spacer(Modifier.height(DRAG_HANDLE_HEIGHT))
                content(close)
            }
            if (coach != null) Box(Modifier.matchParentSize()) { coach(close) }
        }
    }
}

/** M3 끌기 손잡이 높이(막대 4 + 위아래 22). */
private val DRAG_HANDLE_HEIGHT = 48.dp
