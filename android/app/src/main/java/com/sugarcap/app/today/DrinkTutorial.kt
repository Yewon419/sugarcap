package com.sugarcap.app.today

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.catalog.Brand
import com.sugarcap.app.catalog.Catalog
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.catalog.CatalogStore
import com.sugarcap.app.catalog.Drink
import com.sugarcap.app.catalog.Serving
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.CoachDim
import com.sugarcap.app.design.CoachHole
import com.sugarcap.app.design.rememberCoachReveal
import com.sugarcap.app.shared.L10n
import kotlin.math.roundToInt

/**
 * 첫 기록 안내 단계(iOS Today/DrinkTutorial.swift, SPEC §4.1). 온보딩을 마친 첫 오늘 화면에서 한 번, 설정 사용설명서 "음료 기록법"에서 다시.
 * 컵 넘겨 보이기 → 컵 누르기 → 브랜드 → 맨 위 음료 → 추가 → 줄어든 컵 → 큰 숫자 → 편집 → 지우기 → 닫기.
 * 연습 음료는 저장하지 않는다. 브랜드도 연습용 하나뿐이라 실제 카페가 나오지 않는다.
 */
enum class DrinkTutorialStep {
    /** 당 → 카페인 → 당으로 저절로 넘겨 컵이 둘인 걸 보여 준다. 카페인을 끈 사용자는 건너뛴다. */
    SLIDE,
    CUP,

    /** 기록 시트(브랜드) → 브랜드 메뉴(맨 위 음료) → 패널(추가). 어느 화면이 떠 있는지로 구멍 자리가 갈린다. */
    RECORD,

    /** 추가한 만큼 줄어든 컵을 잠깐 보여 준다. */
    DROP,
    NUMBER,

    /** 하루 기록 시트: 편집 → 지우기. */
    LOG,
    CLOSE,
}

object DrinkTutorial {
    /** 온보딩을 마치면 켠다. 안내를 끝까지 보면 끈다. iOS `DrinkTutorial.pendingKey`와 같은 이름. */
    const val PENDING_KEY = "drinkTutorialPending"

    const val BRAND_ID = "sugarcap-tutorial"

    /** 연습용 카탈로그: 브랜드 하나, 음료 하나(당 20 g, 카페인 0 mg). */
    val catalog: CatalogIndex by lazy {
        val brand = Brand(id = BRAND_ID, name = L10n.text(R.string.tutorial_brand), servingNote = L10n.text(R.string.tutorial_brand_note), hasSizeChoice = false)
        val serving = Serving(
            id = "$BRAND_ID:strawberry-latte:iced:regular",
            sizeLabel = "기본",
            sugarG = 20.0,
            caffeineMg = 0.0,
            caffeineVariants = emptyList(),
        )
        val drink = Drink(
            id = "$BRAND_ID:strawberry-latte:iced",
            brandId = BRAND_ID,
            name = L10n.text(R.string.tutorial_drink),
            category = L10n.text(R.string.tutorial_category),
            temperature = Drink.Temperature.ICED,
            liquidColor = "#F2A9BB",
            servings = listOf(serving),
        )
        CatalogIndex(Catalog(schemaVersion = CatalogStore.supportedSchemaVersion, builtAt = "", brands = listOf(brand), drinks = listOf(drink)))
    }
}

/** 진행 중인 첫 기록 안내 단계. 기록 시트·브랜드 메뉴·패널·하루 기록 시트가 제 화면 위에 덮개를 띄운다. */
val LocalDrinkTutorial = compositionLocalOf<DrinkTutorialStep?> { null }

/**
 * 안내 한 단계의 덮개(iOS `CoachMark`). [hole](창 좌표 px)만 밝게 두고 나머지는 어둡게 막는다. 구멍을 누르면 [onTap].
 * 덮개가 누르기를 전부 받는다(아래 화면에 맡기면 캐릭터·끌기가 먼저 가로챈다). [onTap]이 없으면 보여 주기만 한다.
 * 글은 기본으로 구멍 위·아래 40dp에 둔다. 그 자리에 숫자·글이 있으면 [textTop](창 좌표 px, 글 윗변)으로 빈 자리를 준다.
 * [hole]이 [Rect.Zero]면 아직 자리를 못 잰 것이라 어둡게만 덮는다.
 */
@Composable
fun CoachMark(
    hole: Rect,
    text: String,
    onTap: (() -> Unit)?,
    modifier: Modifier = Modifier,
    radius: Dp = 18.dp,
    textTop: Float? = null,
) {
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val local = if (hole == Rect.Zero) Rect.Zero else hole.translate(-origin)
    val currentLocal by rememberUpdatedState(local)
    val currentTap by rememberUpdatedState(onTap)
    val reveal = rememberCoachReveal(text)
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInWindow() }
            .pointerInput(Unit) {
                detectTapGestures { point ->
                    if (currentLocal != Rect.Zero && currentLocal.contains(point)) currentTap?.invoke()
                }
            },
    ) {
        val height = constraints.maxHeight.toFloat()
        CoachDim(
            if (local == Rect.Zero) emptyList() else listOf(CoachHole(local, with(density) { radius.toPx() })),
            text,
            Modifier.fillMaxSize(),
        )
        if (local != Rect.Zero) {
            onTap?.let { tap ->
                Box(
                    Modifier
                        .offset { IntOffset(local.left.roundToInt(), local.top.roundToInt()) }
                        .size(with(density) { local.width.toDp() }, with(density) { local.height.toDp() })
                        .clearAndSetSemantics {
                            contentDescription = text
                            role = Role.Button
                            onClick { tap(); true }
                        },
                )
            }
            // 구멍이 위쪽이면 글은 아래, 아래쪽이면 위. 기본 자리는 글 가운데 기준이다(iOS `.position`).
            val gap = with(density) { TEXT_GAP.toPx() }
            val below = local.center.y < height * 0.5f
            Text(
                text,
                Modifier
                    .width((maxWidth - 48.dp).coerceAtLeast(0.dp))
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) {
                            val top = textTop?.let { (it - origin.y).coerceAtLeast(0f) }
                                ?: ((if (below) local.bottom + gap else local.top - gap) - placeable.height / 2f)
                            val left = (this@BoxWithConstraints.constraints.maxWidth - placeable.width) / 2
                            placeable.place(left, top.roundToInt())
                        }
                    }
                    .graphicsLayer { alpha = reveal.value }
                    .then(if (onTap != null) Modifier.clearAndSetSemantics {} else Modifier),
                style = AppFont.style(18.sp, FontWeight.SemiBold, color = Color.White).copy(textAlign = TextAlign.Center),
            )
        }
    }
}

private val TEXT_GAP = 40.dp
