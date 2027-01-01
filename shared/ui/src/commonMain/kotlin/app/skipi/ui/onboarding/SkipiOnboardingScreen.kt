// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.*
import app.skipi.ui.resources.desktop_home_import_failed
import app.skipi.ui.text.themedFontWeight
import app.skipi.ui.theme.SkipiTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import app.skipi.ui.components.SkipiIcon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Tune

private val TelegramBlue = Color(0xFF2AABEE)
private val PermissionGreen = Color(0xFF10B981)
private val PermissionBlue = Color(0xFF0070F3)
private val PermissionAmber = Color(0xFFF59E0B)
/** The accents to choose from, as opaque ARGB; the choice with index 0 is the system's own accent. Two rows of four. */
val OnboardingAccentColors: List<Long> = listOf(
    0xFF3482FF, 0xFF36D167, 0xFF7C4DFF, 0xFFFFB21D,
    0xFFFF5722, 0xFFE91E63, 0xFF00BCD4, 0xFF9CCC2F,
)

/** The choice to mark for the stored settings; -1 when the accent is neither the system's nor one of the list. */
fun onboardingAccentIndex(systemAccent: Boolean, customAccent: Long?): Int = when {
    systemAccent -> 0
    customAccent == null -> -1
    else -> OnboardingAccentColors.indexOf(customAccent).let { if (it < 0) -1 else it + 1 }
}

internal fun onboardingAccentTag(index: Int): String = "onboarding_accent_$index"

enum class OnboardingStep { Welcome, Telegram, Permissions, Appearance, Import, Complete }

/** Steps shown for [state]; hosts without OS runtime permissions skip the permissions page. */
fun onboardingSteps(state: SkipiOnboardingState): List<OnboardingStep> =
    OnboardingStep.entries.filter { it != OnboardingStep.Permissions || state.showPermissionsStep }

enum class OnboardingLanguage { FollowSystem, English, Chinese, Russian, Persian }
enum class OnboardingAppearance { System, Light, Dark, Amoled, Other }
enum class OnboardingBottomBarSize { Small, Medium, Large }

data class OnboardingPermissionState(
    val vpnGranted: Boolean = false,
    val showNotificationPermission: Boolean = false,
    val notificationsGranted: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
)

data class SkipiOnboardingState(
    val language: OnboardingLanguage = OnboardingLanguage.FollowSystem,
    val appearance: OnboardingAppearance = OnboardingAppearance.System,
    val accentSeedIndex: Int = 0,
    val bottomBarSize: OnboardingBottomBarSize = OnboardingBottomBarSize.Large,
    val proxyServerCount: Int = 0,
    val permissions: OnboardingPermissionState = OnboardingPermissionState(),
    val showPermissionsStep: Boolean = true,
    val qrScanAvailable: Boolean = true,
    val showSystemAppearance: Boolean = true,
)

/** What came of an import on the welcome screen. */
sealed interface OnboardingImportResult {
    data class Subscription(val name: String, val serverCount: Int) : OnboardingImportResult
    data class Servers(val names: List<String>) : OnboardingImportResult
    data class Failed(val message: String) : OnboardingImportResult
}

data class SkipiOnboardingActions(
    val onFinish: () -> Unit,
    val onLanguageSelected: (OnboardingLanguage) -> Unit,
    val onAppearanceSelected: (OnboardingAppearance) -> Unit,
    val onAccentSelected: (Int) -> Unit,
    val onBottomBarSizeSelected: (OnboardingBottomBarSize) -> Unit,
    val onOpenTelegram: (String) -> Unit,
    val onCopyTelegram: (String, String) -> Unit,
    val onRequestVpnPermission: () -> Unit,
    val onRequestNotificationPermission: () -> Unit,
    val onRequestBatteryPermission: () -> Unit,
    val onReadClipboard: suspend () -> String?,
    /** Imports the text; the flag says the user asked for it. Null when there is nothing worth telling. */
    val onImportText: suspend (String, Boolean) -> OnboardingImportResult?,
    val onScanQr: suspend () -> String?,
)

/** Shared onboarding flow. OS interactions and persistence are supplied by platform callbacks. */
@Composable
fun SkipiOnboardingScreen(
    state: SkipiOnboardingState,
    actions: SkipiOnboardingActions,
    modifier: Modifier = Modifier,
) {
    val steps = onboardingSteps(state)
    val pageCount = steps.size
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val colors = SkipiTheme.colors
    val currentPage = pagerState.currentPage
    val isLastPage = currentPage == pageCount - 1

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepProgress(count = pageCount, current = currentPage)
                if (!isLastPage) {
                    Text(
                        text = stringResource(Res.string.onboarding_skip),
                        fontSize = 16.sp,
                        fontWeight = themedFontWeight(FontWeight.Medium),
                        color = colors.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                actions.onFinish()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                } else Spacer(Modifier.width(1.dp))
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                when (steps[page]) {
                    OnboardingStep.Welcome -> WelcomeStep(state, actions)
                    OnboardingStep.Telegram -> SkipiOnboardingTelegramScreen(actions.onOpenTelegram, actions.onCopyTelegram)
                    OnboardingStep.Permissions -> PermissionsStep(state.permissions, actions)
                    OnboardingStep.Appearance -> AppearanceStep(state, actions)
                    OnboardingStep.Import -> ImportStep(state, actions)
                    OnboardingStep.Complete -> CompleteStep(state)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currentPage > 0) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceVariant)
                            .clickable {
                                runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                                scope.launch { pagerState.animateScrollToPage(currentPage - 1) }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SkipiIcon(
                            imageVector = MiuixIcons.Back,
                            contentDescription = stringResource(Res.string.onboarding_back),
                            fallbackTint = colors.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else Spacer(Modifier.size(56.dp))

                Box(
                    modifier = Modifier
                        .height(56.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable {
                            runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            if (isLastPage) actions.onFinish()
                            else scope.launch { pagerState.animateScrollToPage(currentPage + 1) }
                        }
                        .padding(horizontal = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(if (isLastPage) Res.string.onboarding_get_started else Res.string.onboarding_next),
                        color = inkOn(colors.accent),
                        fontWeight = themedFontWeight(FontWeight.Bold),
                        fontSize = 18.sp,
                    )
                }
            }
        }
    }
}

/** Progress as pills: the current step is a long accent pill, the rest are small dots. */
@Composable
private fun StepProgress(count: Int, current: Int) {
    val colors = SkipiTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { index ->
            val selected = current == index
            val width by animateDpAsState(
                targetValue = if (selected) 40.dp else 12.dp,
                animationSpec = spring(dampingRatio = 0.74f, stiffness = Spring.StiffnessMediumLow),
                label = "onboarding_progress_width_$index",
            )
            val color by animateColorAsState(
                targetValue = if (selected) colors.accent else colors.surfaceVariant,
                label = "onboarding_progress_color_$index",
            )
            Box(Modifier.size(width, 12.dp).clip(CircleShape).background(color))
        }
    }
}

/** The logo plate of the welcome card is at most this wide (a phone is narrower, so it is unchanged there). */
private val OnboardingLogoMaxWidth = 300.dp

private val OnboardingLanguageNames = listOf(
    OnboardingLanguage.English to "English",
    OnboardingLanguage.Persian to "فارسی",
    OnboardingLanguage.Russian to "Русский",
    OnboardingLanguage.Chinese to "中文",
)

@Composable
private fun WelcomeStep(state: SkipiOnboardingState, actions: SkipiOnboardingActions) {
    val colors = SkipiTheme.colors
    StepColumn {
        Hero(
            title = stringResource(Res.string.onboarding_welcome_title),
            subtitle = stringResource(Res.string.onboarding_welcome_subtitle),
            icon = null,
            glow = colors.accent,
            large = true,
        )
        Spacer(Modifier.height(28.dp))
        Text(
            text = stringResource(Res.string.onboarding_language_title),
            fontWeight = themedFontWeight(FontWeight.SemiBold),
            fontSize = 15.sp,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        )
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                label = stringResource(Res.string.option_follow_system),
                selected = state.language == OnboardingLanguage.FollowSystem,
                modifier = Modifier.fillMaxWidth(),
                onClick = { actions.onLanguageSelected(OnboardingLanguage.FollowSystem) },
            )
            OnboardingLanguageNames.chunked(2).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { (language, label) ->
                        ChoiceChip(
                            label = label,
                            selected = state.language == language,
                            modifier = Modifier.weight(1f),
                            onClick = { actions.onLanguageSelected(language) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionsStep(state: OnboardingPermissionState, actions: SkipiOnboardingActions) {
    StepColumn {
        Spacer(Modifier.height(8.dp))
        Hero(
            title = stringResource(Res.string.onboarding_permissions_title),
            subtitle = stringResource(Res.string.onboarding_permissions_subtitle),
            icon = MiuixIcons.Tune,
            glow = PermissionBlue,
        )
        Spacer(Modifier.height(24.dp))
        PermissionCard(
            icon = MiuixIcons.Ok,
            iconColor = PermissionBlue,
            title = stringResource(Res.string.onboarding_perm_vpn_title),
            description = stringResource(Res.string.onboarding_perm_vpn_desc),
            granted = state.vpnGranted,
            onGrant = actions.onRequestVpnPermission,
        )
        if (state.showNotificationPermission) {
            Spacer(Modifier.height(12.dp))
            PermissionCard(
                icon = MiuixIcons.Copy,
                iconColor = PermissionAmber,
                title = stringResource(Res.string.onboarding_perm_notifications_title),
                description = stringResource(Res.string.onboarding_perm_notifications_desc),
                granted = state.notificationsGranted,
                onGrant = actions.onRequestNotificationPermission,
            )
        }
        Spacer(Modifier.height(12.dp))
        PermissionCard(
            icon = MiuixIcons.Refresh,
            iconColor = PermissionGreen,
            title = stringResource(Res.string.onboarding_perm_battery_title),
            description = stringResource(Res.string.onboarding_perm_battery_desc),
            granted = state.batteryOptimizationIgnored,
            onGrant = actions.onRequestBatteryPermission,
        )
    }
}

@Composable
private fun AppearanceStep(state: SkipiOnboardingState, actions: SkipiOnboardingActions) {
    StepColumn {
        Spacer(Modifier.height(8.dp))
        Hero(
            title = stringResource(Res.string.onboarding_appearance_title),
            subtitle = stringResource(Res.string.onboarding_appearance_subtitle),
            icon = MiuixIcons.Edit,
            glow = Color(0xFFA855F7),
        )
        Spacer(Modifier.height(24.dp))
        SurfaceCard {
            Column {
                Text(stringResource(Res.string.onboarding_theme_mode), fontWeight = themedFontWeight(FontWeight.Bold), color = SkipiTheme.colors.onSurface)
                Spacer(Modifier.height(12.dp))
                if (state.showSystemAppearance) {
                ChoiceChip(
                    label = stringResource(Res.string.option_follow_system),
                    selected = state.appearance == OnboardingAppearance.System,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { actions.onAppearanceSelected(OnboardingAppearance.System) },
                )
                Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        OnboardingAppearance.Light to stringResource(Res.string.option_light),
                        OnboardingAppearance.Dark to stringResource(Res.string.option_dark),
                        OnboardingAppearance.Amoled to stringResource(Res.string.option_amoled),
                    ).forEach { (mode, label) ->
                        ChoiceChip(label, state.appearance == mode, Modifier.weight(1f), compact = true) { actions.onAppearanceSelected(mode) }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SurfaceCard {
            Column {
                Text(stringResource(Res.string.onboarding_accent_color), fontWeight = themedFontWeight(FontWeight.Bold), color = SkipiTheme.colors.onSurface)
                Spacer(Modifier.height(14.dp))
                // Index 0 is the system accent, the presets follow.
                ChoiceChip(
                    label = stringResource(Res.string.option_follow_system),
                    selected = state.accentSeedIndex == 0,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { actions.onAccentSelected(0) },
                )
                Spacer(Modifier.height(12.dp))
                AccentColors(selectedIndex = state.accentSeedIndex, onSelected = actions.onAccentSelected)
            }
        }
        Spacer(Modifier.height(12.dp))
        SurfaceCard {
            Column {
                Text(stringResource(Res.string.onboarding_bottom_bar_size), fontWeight = themedFontWeight(FontWeight.Bold), color = SkipiTheme.colors.onSurface)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        OnboardingBottomBarSize.Small to Res.string.settings_bottom_bar_size_small,
                        OnboardingBottomBarSize.Medium to Res.string.settings_bottom_bar_size_medium,
                        OnboardingBottomBarSize.Large to Res.string.settings_bottom_bar_size_large,
                    ).forEach { (size, label) ->
                        ChoiceChip(
                            label = stringResource(label),
                            selected = state.bottomBarSize == size,
                            modifier = Modifier.weight(1f),
                            compact = true,
                            onClick = { actions.onBottomBarSizeSelected(size) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportStep(state: SkipiOnboardingState, actions: SkipiOnboardingActions) {
    val scope = rememberCoroutineScope()
    var detectedClipboard by rememberSaveable { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<OnboardingImportResult?>(null) }
    var importing by remember { mutableStateOf(false) }
    fun runImport(explicit: Boolean, read: suspend () -> String?) {
        if (importing) return
        scope.launch {
            val text = read() ?: return@launch
            importing = true
            try {
                result = actions.onImportText(text, explicit) ?: result
                if (result !is OnboardingImportResult.Failed) detectedClipboard = null
            } finally {
                importing = false
            }
        }
    }
    LaunchedEffect(Unit) {
        detectedClipboard = actions.onReadClipboard()?.trim()?.takeIf(::isOnboardingImportCandidate)
    }
    StepColumn {
        Spacer(Modifier.height(8.dp))
        Hero(
            title = stringResource(Res.string.onboarding_import_title),
            subtitle = stringResource(Res.string.onboarding_import_subtitle),
            icon = MiuixIcons.Add,
            glow = SkipiTheme.colors.accent,
        )
        Spacer(Modifier.height(24.dp))
        detectedClipboard?.let { clipboardText ->
            SurfaceCard {
                // The action sits under the text: beside it the title was squeezed to ~100dp on a phone.
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SkipiIcon(MiuixIcons.Copy, null, fallbackTint = SkipiTheme.colors.accent, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(Res.string.onboarding_clipboard_detected_title), fontWeight = themedFontWeight(FontWeight.Bold), color = SkipiTheme.colors.onSurface, maxLines = 2)
                            Text(clipboardText.take(34) + "...", fontSize = 11.sp, color = SkipiTheme.colors.onSurfaceVariant, maxLines = 1)
                        }
                    }
                    ChoiceChip(
                        label = stringResource(Res.string.onboarding_clipboard_import_btn),
                        selected = true,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { runImport(explicit = true) { clipboardText } },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        ImportActionCard(
            icon = MiuixIcons.Copy,
            iconColor = PermissionGreen,
            title = stringResource(Res.string.onboarding_import_clipboard_title),
            description = stringResource(Res.string.onboarding_import_clipboard_desc),
        ) {
            runImport(explicit = true) { actions.onReadClipboard().orEmpty() }
        }
        Spacer(Modifier.height(12.dp))
        if (state.qrScanAvailable) {
        ImportActionCard(
            icon = MiuixIcons.Add,
            iconColor = PermissionBlue,
            title = stringResource(Res.string.onboarding_scan_qr_title),
            description = stringResource(Res.string.onboarding_scan_qr_desc),
        ) {
            runImport(explicit = true) { actions.onScanQr()?.takeIf(String::isNotBlank) }
        }
        }
        Spacer(Modifier.height(18.dp))
        when {
            importing -> CircularProgressIndicator(color = SkipiTheme.colors.accent, modifier = Modifier.size(28.dp))
            result != null -> result?.let { ImportResultCard(it) }
            else -> Text(
                text = onboardingServersText(state),
                fontSize = 12.sp,
                color = SkipiTheme.colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** How many servers there are; groups are not servers and are not counted. */
@Composable
private fun onboardingServersText(state: SkipiOnboardingState): String =
    if (state.proxyServerCount > 0) {
        stringResource(Res.string.onboarding_servers_added_count, state.proxyServerCount)
    } else {
        stringResource(Res.string.onboarding_import_later_hint)
    }

/** What was added, by name, or why nothing was. */
@Composable
private fun ImportResultCard(result: OnboardingImportResult) {
    val failed = result is OnboardingImportResult.Failed
    val tint = if (failed) SkipiTheme.colors.error else PermissionGreen
    val title = when (result) {
        is OnboardingImportResult.Subscription -> result.name
        is OnboardingImportResult.Servers ->
            result.names.filter(String::isNotBlank).let { names ->
                names.take(MaxNamedServers).joinToString() + if (names.size > MaxNamedServers) "…" else ""
            }
        is OnboardingImportResult.Failed -> stringResource(Res.string.desktop_home_import_failed)
    }
    val detail = when (result) {
        is OnboardingImportResult.Subscription -> stringResource(Res.string.onboarding_servers_added_count, result.serverCount)
        is OnboardingImportResult.Servers -> stringResource(Res.string.onboarding_servers_added_count, result.names.size)
        is OnboardingImportResult.Failed -> result.message
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        if (!failed) {
            SkipiIcon(MiuixIcons.Ok, null, fallbackTint = tint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            if (title.isNotBlank()) {
                Text(title, fontWeight = themedFontWeight(FontWeight.Bold), color = SkipiTheme.colors.onSurface, maxLines = 3)
            }
            Text(detail, fontSize = 13.sp, lineHeight = 18.sp, color = SkipiTheme.colors.onSurfaceVariant)
        }
    }
}

private const val MaxNamedServers = 3

internal fun isOnboardingImportCandidate(value: String): Boolean {
    val text = value.trim().lowercase()
    return listOf("skipi://", "vless://", "vmess://", "ss://", "trojan://", "hysteria2://", "hy2://", "masque://", "naive+https://", "naive+quic://", "http://", "https://")
        .any(text::startsWith)
}

@Composable
private fun CompleteStep(state: SkipiOnboardingState) {
    val colors = SkipiTheme.colors
    StepColumn {
        Hero(
            title = stringResource(Res.string.onboarding_complete_title),
            subtitle = stringResource(Res.string.onboarding_complete_subtitle),
            icon = MiuixIcons.Ok,
            glow = PermissionGreen,
        )
        Spacer(Modifier.height(24.dp))
        SurfaceCard {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(PermissionGreen))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(Res.string.onboarding_ready_status_ready), fontWeight = themedFontWeight(FontWeight.Bold), fontSize = 18.sp, color = colors.onSurface)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = onboardingServersText(state),
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StepColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = {
            content()
            Spacer(Modifier.height(16.dp))
        },
    )
}

/**
 * The tonal card every step opens with: [lead] on top, a big title and a line of text. Its tone comes from [tint].
 * Shared with the Telegram step so every page of the flow reads as one family.
 */
@Composable
internal fun OnboardingHeroCard(
    title: String,
    subtitle: String,
    tint: Color,
    large: Boolean = false,
    lead: @Composable () -> Unit,
) {
    val colors = SkipiTheme.colors
    val cardColor = lerp(colors.background, tint, if (colors.isDark) 0.30f else 0.18f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(cardColor)
            .padding(horizontal = 24.dp, vertical = 24.dp),
    ) {
        lead()
        Spacer(Modifier.height(if (large) 28.dp else 20.dp))
        Text(
            text = title,
            fontSize = if (large) 32.sp else 28.sp,
            lineHeight = if (large) 36.sp else 32.sp,
            fontWeight = themedFontWeight(FontWeight.ExtraBold),
            color = colors.onSurface,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = subtitle,
            fontSize = 16.sp,
            lineHeight = 23.sp,
            color = colors.onSurface.copy(alpha = 0.78f),
        )
    }
}

/** A rounded-square tile holding [content], the icon slot of a step card. */
@Composable
internal fun OnboardingIconTile(tint: Color, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(tint),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Hero(title: String, subtitle: String, icon: ImageVector?, glow: Color, large: Boolean = false) {
    OnboardingHeroCard(title = title, subtitle = subtitle, tint = glow, large = large) {
        if (icon != null) {
            OnboardingIconTile(glow) { SkipiIcon(icon, null, tint = inkOn(glow), modifier = Modifier.size(28.dp)) }
        } else {
            // The wide logo plate, as big as the card allows on a phone; on a wide window it stops growing, or it
            // would fill the page and push the language choice below the fold.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Image(
                    painter = painterResource(Res.drawable.ic_about_logo),
                    contentDescription = stringResource(Res.string.onboarding_logo_content_description),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.widthIn(max = OnboardingLogoMaxWidth).fillMaxWidth().aspectRatio(2f),
                )
            }
        }
    }
}

@Composable
private fun SurfaceCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = SkipiTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.surface)
            .padding(20.dp),
        content = content,
    )
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, modifier: Modifier = Modifier, compact: Boolean = false, onClick: () -> Unit) {
    val colors = SkipiTheme.colors
    val background by animateColorAsState(if (selected) colors.accent else colors.surfaceVariant, label = "choice_bg_$label")
    val textColor by animateColorAsState(if (selected) inkOn(colors.accent) else colors.onSurface, label = "choice_text_$label")
    Box(
        modifier = modifier
            .heightIn(min = if (compact) 48.dp else 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 6.dp else 22.dp, vertical = 12.dp),
        contentAlignment = if (compact) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            label,
            color = textColor,
            fontWeight = themedFontWeight(if (selected) FontWeight.Bold else FontWeight.Medium),
            fontSize = if (compact) 15.sp else 17.sp,
            textAlign = if (compact) TextAlign.Center else TextAlign.Start,
            maxLines = 2,
        )
    }
}

/**
 * One row of circles of a fixed size where it fits; on a phone two rows that fill the width, because a single row
 * squeezed the last colour to a sliver.
 */
@Composable
private fun AccentColors(selectedIndex: Int, onSelected: (Int) -> Unit) {
    val colors = OnboardingAccentColors.mapIndexed { index, color -> index + 1 to Color(color) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val oneRow = maxWidth >= AccentDotSize * colors.size + AccentDotSpacing * (colors.size - 1)
        Column(verticalArrangement = Arrangement.spacedBy(AccentDotSpacing)) {
            colors.chunked(if (oneRow) colors.size else 4).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(AccentDotSpacing)) {
                    rowItems.forEach { (index, color) ->
                        AccentDot(
                            color = color,
                            selected = selectedIndex == index,
                            modifier = (if (oneRow) Modifier.size(AccentDotSize) else Modifier.weight(1f)).testTag(onboardingAccentTag(index)),
                        ) { onSelected(index) }
                    }
                }
            }
        }
    }
}

private val AccentDotSize = 48.dp
private val AccentDotSpacing = 12.dp

@Composable
private fun AccentDot(color: Color, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) SkipiIcon(MiuixIcons.Ok, null, tint = inkOn(color), modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun PermissionCard(icon: ImageVector, iconColor: Color, title: String, description: String, granted: Boolean, onGrant: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    SurfaceCard {
        // Icon + text on top, the action on its own full-width row: beside the text it left ~120dp.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(if (granted) PermissionGreen.copy(alpha = 0.16f) else iconColor.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    SkipiIcon(if (granted) MiuixIcons.Ok else icon, null, tint = if (granted) PermissionGreen else iconColor, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontWeight = themedFontWeight(FontWeight.Bold), fontSize = 15.sp, color = SkipiTheme.colors.onSurface)
                    Spacer(Modifier.height(2.dp))
                    Text(description, fontSize = 12.sp, color = SkipiTheme.colors.onSurfaceVariant, lineHeight = 16.sp)
                }
            }
            if (granted) {
                Text("✓ ${stringResource(Res.string.onboarding_perm_granted)}", color = PermissionGreen, fontWeight = themedFontWeight(FontWeight.Bold), fontSize = 12.sp)
            } else {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(iconColor).clickable(onClick = onGrant).padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(Res.string.onboarding_perm_grant), color = Color.White, fontWeight = themedFontWeight(FontWeight.Bold), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ImportActionCard(icon: ImageVector, iconColor: Color, title: String, description: String, onClick: () -> Unit) {
    SurfaceCard {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(iconColor.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                SkipiIcon(icon, null, tint = iconColor, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = themedFontWeight(FontWeight.Bold), fontSize = 15.sp, color = SkipiTheme.colors.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(description, fontSize = 12.sp, color = SkipiTheme.colors.onSurfaceVariant)
            }
        }
    }
}

/** Black or white, whichever reads on [background]: the host's on-accent can be dark on a mid-tone accent. */
private fun inkOn(background: Color): Color = if (background.luminance() > 0.5f) Color(0xFF1B1C1E) else Color.White
