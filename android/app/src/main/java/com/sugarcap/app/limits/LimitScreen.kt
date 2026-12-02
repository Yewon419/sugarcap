package com.sugarcap.app.limits

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.BackButton
import com.sugarcap.app.design.Kicker
import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.today.CupSide

/**
 * 하루 기준 화면(iOS Limits/LimitDetailView.swift, SPEC §4.4). 설정의 하루 기준 줄을 누르면 한쪽(당·카페인)만 연다.
 * 고르면 바로 저장한다. 아래 "조금씩 줄이기"(감소 목표)는 추이와 함께 2차에 붙는다.
 */
@Composable
fun LimitScreen(side: CupSide, initial: Double, country: MenuCountry, onLimit: (Double) -> Unit, onBack: () -> Unit) {
    // 끄는 동안 저장이 돌아오기를 기다리지 않게 화면 값은 따로 들고, 바뀔 때마다 저장한다.
    var value by remember(side) { mutableDoubleStateOf(initial) }
    val title = if (side == CupSide.SUGAR) stringResource(R.string.limit_ask_sugar) else stringResource(R.string.limit_ask_caffeine)

    Column(Modifier.fillMaxSize().background(AppColors.wall).windowInsetsPadding(WindowInsets.safeDrawing)) {
        BackButton(onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Kicker(stringResource(R.string.limit_daily))
                Text(
                    title,
                    Modifier.semantics { heading() },
                    style = AppFont.style(30.sp, FontWeight.ExtraBold, (-0.6).sp).copy(lineHeight = 39.sp),
                )
            }
            LimitCupPicker(
                side = side,
                value = value,
                country = country,
                onValue = {
                    value = it
                    onLimit(it)
                },
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            )
        }
    }
}
