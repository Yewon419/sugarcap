package com.sugarcap.app.settings

import android.text.format.DateFormat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sugarcap.app.BuildConfig
import com.sugarcap.app.R
import com.sugarcap.app.catalog.Catalog
import com.sugarcap.app.catalog.CatalogIndex
import com.sugarcap.app.design.AppColors
import com.sugarcap.app.design.AppFont
import com.sugarcap.app.design.BackButton
import com.sugarcap.app.design.rowPress
import com.sugarcap.app.model.AppSettings
import com.sugarcap.app.model.MenuCountry
import com.sugarcap.app.shared.Nickname
import com.sugarcap.app.today.Amount
import com.sugarcap.app.today.CupSide
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 설정(iOS Settings/SettingsView.swift, SPEC §4.4). 오늘 화면 오른쪽 위 버튼으로 밀려 들어온다.
 * 벽 색 위 흰 그룹 목록 하나: 기록할 것 → 하루 기준 → 메뉴 국가 → 버전·출처 각주.
 * 하루 경계·마감 시각은 iOS처럼 고정이라 줄이 없다(2026-11-03). 그 아래 알림, 별명(Lv7부터), 사용설명서, 앱 소개 다시 보기.
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    country: MenuCountry,
    catalog: Catalog,
    onTracks: (CupSide, Boolean) -> Unit,
    onLimit: (CupSide) -> Unit,
    onMenuCountry: (MenuCountry) -> Unit,
    reminderOn: Boolean,
    onReminder: (Boolean) -> Unit,
    affinityLevels: Map<CupSide, Int>,
    onNickname: (CupSide, String) -> Unit,
    onReplayOnboarding: () -> Unit,
    onDrinkGuide: () -> Unit,
    hasClosedDay: Boolean,
    onCloseGuide: () -> Unit,
    onBack: () -> Unit,
) {
    var namingSide by remember { mutableStateOf<CupSide?>(null) }
    var showsManual by rememberSaveable { mutableStateOf(false) }
    // 별명을 붙일 수 있는 캐릭터(호감도 Lv7 이상).
    val nameableSides = CupSide.entries.filter { (affinityLevels[it] ?: 1) >= Nickname.UNLOCK_LEVEL }
    Column(Modifier.fillMaxSize().background(AppColors.wall).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Box(Modifier.fillMaxWidth()) {
            BackButton(onBack)
            Text(
                "설정",
                Modifier.align(Alignment.Center).semantics { heading() },
                style = AppFont.style(17.sp, FontWeight.SemiBold, color = AppColors.label),
            )
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Section(header = "기록할 것", footer = "끈 쪽도 음료 값은 계속 저장돼요. 다시 켜면 지난 기록이 그대로 보여요.") {
                CupSide.entries.forEachIndexed { index, side ->
                    if (index > 0) RowDivider()
                    val isOn = settings.tracks(side)
                    // 마지막 하나는 끌 수 없다. 둘 다 끄면 기록할 게 없다.
                    SwitchRow(side.label, isOn, enabled = !(isOn && !settings.tracks(side.other))) { onTracks(side, it) }
                }
            }
            Section(header = "하루 기준") {
                settings.trackedSides.forEachIndexed { index, side ->
                    if (index > 0) RowDivider()
                    LinkRow(side.label, "${Amount.number(side.limit(settings.limits))} ${side.unit}") { onLimit(side) }
                }
            }
            Section(footer = "브랜드와 메뉴가 이 나라 것으로 바뀌어요. 지난 기록은 그대로예요.") {
                CountryRow(country, onMenuCountry)
            }
            Section(footer = "아침 8시 30분과 오후 2시엔 기록을, 저녁 8시엔 마감을, 밤 10시엔 아직 안 먹였으면 먹이기를 알려 줘요.") {
                SwitchRow("알림", reminderOn, enabled = true, onChange = onReminder)
            }
            if (nameableSides.isNotEmpty()) {
                Section(header = "별명") {
                    nameableSides.forEachIndexed { index, side ->
                        if (index > 0) RowDivider()
                        LinkRow(side.defaultCharacterName, Nickname.stored(side.characterId) ?: "별명 붙이기") { namingSide = side }
                    }
                }
            }
            // 사용설명서(iOS DisclosureGroup). 펼치면 안내를 연습 음료로 다시 본다. "하루 마감법"은 첫 마감 뒤에 붙는다.
            Section {
                DisclosureRow("사용설명서", showsManual) { showsManual = !showsManual }
                if (showsManual) {
                    RowDivider()
                    LinkRow("음료 기록법", "", onDrinkGuide)
                    if (hasClosedDay) {
                        RowDivider()
                        LinkRow("하루 마감법", "", onCloseGuide)
                    }
                }
            }
            Section {
                LinkRow("앱 소개 다시 보기", "", onReplayOnboarding)
            }
            VersionNote(catalog)
        }
    }
    namingSide?.let { side ->
        NicknameDialog(side, onSave = { onNickname(side, it) }, onDismiss = { namingSide = null })
    }
}

/** 별명 입력(iOS 설정 "별명" 알림창). [Nickname.MAX_LENGTH]자 넘게 치면 저장할 때 자른다. */
@Composable
private fun NicknameDialog(side: CupSide, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    // 고칠 때 바로 이어 쓰게 커서를 끝에 둔다(iOS와 같음).
    var draft by remember(side) {
        val stored = Nickname.stored(side.characterId).orEmpty()
        mutableStateOf(TextFieldValue(stored, selection = TextRange(stored.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val fieldStyle = AppFont.style(17.sp, FontWeight.Normal, color = AppColors.label)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("별명", style = AppFont.style(17.sp, FontWeight.SemiBold, color = AppColors.label)) },
        text = {
            Column {
                Text(
                    "${Nickname.MAX_LENGTH}자까지예요. 비워 두면 원래 이름(${side.defaultCharacterName})으로 돌아가요.",
                    style = AppFont.style(14.sp, FontWeight.Normal, color = AppColors.secondaryLabel).copy(lineHeight = 20.sp),
                )
                Spacer(Modifier.height(16.dp))
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .background(AppColors.wall, RoundedCornerShape(10.dp))
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    textStyle = fieldStyle,
                    singleLine = true,
                    cursorBrush = SolidColor(AppColors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        onSave(draft.text)
                        onDismiss()
                    }),
                    decorationBox = { inner ->
                        Box {
                            if (draft.text.isEmpty()) Text(side.defaultCharacterName, style = fieldStyle.copy(color = AppColors.tertiaryLabel))
                            inner()
                        }
                    },
                )
            }
        },
        confirmButton = {
            TextButton({
                onSave(draft.text)
                onDismiss()
            }) { Text("저장", style = AppFont.style(16.sp, FontWeight.SemiBold, color = AppColors.accent)) }
        },
        dismissButton = {
            TextButton(onDismiss) { Text("취소", style = AppFont.style(16.sp, FontWeight.Normal, color = AppColors.accent)) }
        },
    )
}

@Composable
private fun Section(header: String? = null, footer: String? = null, rows: @Composable ColumnScope.() -> Unit) {
    Column {
        header?.let {
            Text(
                it,
                Modifier.padding(start = 16.dp, bottom = 7.dp).semantics { heading() },
                style = AppFont.style(13.sp, FontWeight.Normal, color = AppColors.secondaryLabel),
            )
        }
        Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)), content = rows)
        footer?.let {
            Text(
                it,
                Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp),
                style = AppFont.style(13.sp, FontWeight.Normal, color = AppColors.secondaryLabel).copy(lineHeight = 18.sp),
            )
        }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = AppColors.separator)
}

private val rowText = AppFont.style(16.sp, FontWeight.Normal, color = AppColors.ink)

@Composable
private fun SwitchRow(label: String, isOn: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(value = isOn, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = rowText)
        Switch(
            checked = isOn,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AppColors.accent,
                checkedBorderColor = AppColors.accent,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = AppColors.secondaryFill,
                uncheckedBorderColor = Color.Transparent,
                disabledCheckedThumbColor = Color.White,
                disabledCheckedTrackColor = AppColors.accent.copy(alpha = 0.3f),
                disabledCheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun LinkRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).rowPress(onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = rowText)
        Text(value, style = rowText.copy(color = AppColors.secondaryLabel, fontFeatureSettings = AppFont.TABULAR))
        Spacer(Modifier.width(6.dp))
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, Modifier.size(18.dp), tint = AppColors.tertiaryLabel)
    }
}

/** 펼치는 줄. 꺾쇠가 펼치면 아래로 돈다. */
@Composable
private fun DisclosureRow(label: String, isExpanded: Boolean, onToggle: () -> Unit) {
    val turn by animateFloatAsState(if (isExpanded) 90f else 0f, tween(200), label = "disclosure")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .rowPress(onToggle)
            .semantics { stateDescription = if (isExpanded) "펼침" else "접힘" }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = rowText)
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            Modifier.size(18.dp).graphicsLayer { rotationZ = turn },
            tint = AppColors.accent,
        )
    }
}

/** 메뉴 국가(SPEC §9.9). 처음엔 기기 지역을 따르고, 여기서 고르면 그 값으로 굳는다. */
@Composable
private fun CountryRow(country: MenuCountry, onPick: (MenuCountry) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).rowPress { expanded = true }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("메뉴 국가", Modifier.weight(1f), style = rowText)
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(country.label, style = rowText.copy(color = AppColors.secondaryLabel))
                Spacer(Modifier.width(4.dp))
                Icon(
                    painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    Modifier.size(18.dp).graphicsLayer { rotationZ = 90f },
                    tint = AppColors.tertiaryLabel,
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, containerColor = Color.White) {
                for (option in MenuCountry.entries) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                option.label,
                                style = AppFont.style(16.sp, if (option == country) FontWeight.SemiBold else FontWeight.Normal, color = AppColors.ink),
                            )
                        },
                        onClick = {
                            expanded = false
                            if (option != country) onPick(option)
                        },
                    )
                }
            }
        }
    }
}

/** 편의점 음료 출처 표기는 필수다(SPEC §2, 식약처 공공데이터). 편의점이 든 카탈로그(한국)에서만 보인다. */
@Composable
private fun VersionNote(catalog: Catalog) {
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "yMMMd")
    val built = catalog.builtAtDate?.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())) ?: catalog.builtAt
    val style = AppFont.style(11.sp, FontWeight.Normal, color = AppColors.secondaryLabel).copy(textAlign = TextAlign.Center)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("슈가캡 ${BuildConfig.VERSION_NAME} · 메뉴 데이터 $built", style = style)
        if (catalog.brands.any { it.id == CatalogIndex.CONVENIENCE_STORE_ID }) {
            Spacer(Modifier.height(4.dp))
            Text("편의점 음료: 식품의약품안전처 식품영양성분 데이터베이스", style = style)
        }
    }
}
