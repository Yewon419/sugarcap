package com.sugarcap.app.manual

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.R
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.AppText
import com.sugarcap.app.design.pressScale
import com.sugarcap.app.design.tapTarget
import com.sugarcap.app.model.Entry
import com.sugarcap.app.shared.L10n
import com.sugarcap.app.today.AppSheet
import com.sugarcap.app.today.CupSide
import com.sugarcap.app.today.LocalTrackedSides
import java.time.Instant

private val MANUAL: String get() = L10n.text(R.string.common_manual_entry)

/** 직접 입력 시트(SPEC §4.2). iOS SugarCap/Sources/Manual/ManualEntrySheet.swift. 이름·당·카페인만 받는다. */
@Composable
fun ManualEntrySheet(onDismiss: () -> Unit, onSave: (Entry) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var sugarText by rememberSaveable { mutableStateOf("") }
    var caffeineText by rememberSaveable { mutableStateOf("") }
    val sugar = ManualAmount.parse(sugarText)
    val caffeine = ManualAmount.parse(caffeineText)
    val canSave = sugar != ManualAmount.Invalid && caffeine != ManualAmount.Invalid
    val tracked = LocalTrackedSides.current

    AppSheet(onDismiss = onDismiss, fullHeight = false) { close ->
        Column(Modifier.imePadding().navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(stringResource(R.string.common_close), enabled = true) { close {} }
                Text(MANUAL, Modifier.weight(1f), style = AppFont.style(17.sp, FontWeight.SemiBold).copy(textAlign = TextAlign.Center))
                TextButton(stringResource(R.string.common_save), enabled = canSave, weight = FontWeight.SemiBold) {
                    val trimmed = name.trim()
                    val entry = Entry(
                        servingId = null,
                        quantity = 1,
                        loggedAt = Instant.now(),
                        sugarG = sugar.number,
                        caffeineMg = caffeine.number,
                        drinkName = trimmed.ifEmpty { MANUAL },
                        brandName = MANUAL,
                        sizeLabel = "",
                    )
                    close { onSave(entry) }
                }
            }
            val shape = RoundedCornerShape(12.dp)
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp).fillMaxWidth().background(Color.White, shape)) {
                Field(name, { name = it }, stringResource(R.string.manual_name), unit = null, isInvalid = false, KeyboardType.Text)
                // 끈 면(설정 "기록할 것")은 칸을 숨긴다. 비워 둔 값이라 "미공개"로 남는다.
                if (CupSide.SUGAR in tracked) {
                    Divider()
                    Field(sugarText, { sugarText = it }, CupSide.SUGAR.label, CupSide.SUGAR.unit, sugar == ManualAmount.Invalid, KeyboardType.Decimal)
                }
                if (CupSide.CAFFEINE in tracked) {
                    Divider()
                    Field(
                        caffeineText, { caffeineText = it }, CupSide.CAFFEINE.label, CupSide.CAFFEINE.unit,
                        caffeine == ManualAmount.Invalid, KeyboardType.Decimal,
                    )
                }
            }
            Text(stringResource(R.string.manual_blank_hint), Modifier.padding(horizontal = 24.dp, vertical = 10.dp), style = AppText.caption)
        }
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = AppColors.separator)
}

@Composable
private fun TextButton(text: String, enabled: Boolean, weight: FontWeight = FontWeight.Normal, onClick: () -> Unit) {
    Box(
        Modifier.tapTarget().pressScale(onClick, enabled).alpha(if (enabled) 1f else 0.35f).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppFont.style(17.sp, weight, color = AppColors.accent))
    }
}

@Composable
private fun Field(
    value: String,
    onValue: (String) -> Unit,
    placeholder: String,
    unit: String?,
    isInvalid: Boolean,
    keyboard: KeyboardType,
) {
    val color = if (isInvalid) AppColors.destructive else AppColors.label
    val style = AppFont.style(17.sp, FontWeight.Normal, color = color)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = value,
            onValueChange = onValue,
            modifier = Modifier.weight(1f),
            textStyle = style,
            singleLine = true,
            cursorBrush = SolidColor(AppColors.accent),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Next),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(placeholder, style = style.copy(color = AppColors.tertiaryLabel))
                    inner()
                }
            },
        )
        if (unit != null) {
            Spacer(Modifier.padding(start = 8.dp))
            Text(unit, style = AppFont.style(17.sp, FontWeight.Normal, color = if (isInvalid) color else AppColors.secondaryLabel))
        }
    }
}
