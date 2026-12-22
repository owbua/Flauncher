// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.owbua.flauncher.BuildConfig
import io.github.owbua.flauncher.LauncherState
import io.github.owbua.flauncher.R
import io.github.owbua.flauncher.data.Backgrounds
import io.github.owbua.flauncher.data.InternalTile
import io.github.owbua.flauncher.data.Prefs
import io.github.owbua.flauncher.home.AccessibilityHelper
import io.github.owbua.flauncher.home.ButtonLearning
import io.github.owbua.flauncher.home.RedirectPrefs
import io.github.owbua.flauncher.home.Slot
import androidx.profileinstaller.ProfileVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed class Page {
    data object Main : Page()
    data object Hidden : Page()
    data object Home : Page()
    data object Buttons : Page()
    data class Mapping(val index: Int) : Page()
    /** Pick an app for a new mapping (index = null) or for an existing one. */
    data class PickApp(val index: Int?) : Page()
    data object Loader : Page()
    data object Log : Page()
}

private fun Page.parent(): Page? = when (this) {
    Page.Main -> null
    Page.Hidden, Page.Home -> Page.Main
    Page.Buttons, Page.Loader, Page.Log -> Page.Home
    is Page.Mapping -> Page.Buttons
    is Page.PickApp -> if (index == null) Page.Buttons else Page.Mapping(index)
}

/** Compose-observable view of the redirect settings (stored by [RedirectPrefs]). */
private class RedirectSettings(ctx: Context) {
    private val p = RedirectPrefs(ctx)
    var hijack by Prefs.Backed(p.isHijackEnabled) { p.isHijackEnabled = it }
    var launchOnBoot by Prefs.Backed(p.launchOnBoot) { p.launchOnBoot = it }
    var escapeLongPress by Prefs.Backed(p.isEscapeLongPress) { p.isEscapeLongPress = it }
    var escapeDoublePress by Prefs.Backed(p.isEscapeDoublePress) { p.isEscapeDoublePress = it }
    var menuLongPress by Prefs.Backed(p.isMenuLongPressLaunch) { p.isMenuLongPressLaunch = it }
    var buttonsEnabled by Prefs.Backed(p.isLaunchKeyEnabled) { p.isLaunchKeyEnabled = it }
    var verbose by Prefs.Backed(p.isVerboseLogging) { p.isVerboseLogging = it }
    var maskBlack by Prefs.Backed(p.isMaskBlackScreen) { p.isMaskBlackScreen = it }
    var maskHold by Prefs.Backed(p.maskHoldMs) { p.maskHoldMs = it }
    var maskFade by Prefs.Backed(p.maskFadeMs) { p.maskFadeMs = it }
    var maskGrace by Prefs.Backed(p.maskGraceMs) { p.maskGraceMs = it }
}

private val FIRE_OS_7_OR_OLDER = Build.VERSION.SDK_INT <= 28

@Composable
fun SettingsScreen(state: LauncherState) {
    val context = LocalContext.current
    var page by remember { mutableStateOf<Page>(Page.Main) }
    val rs = remember { RedirectSettings(context) }

    BackHandler {
        when {
            ButtonLearning.learning != null -> ButtonLearning.cancel()
            ButtonLearning.pendingWarning != null -> ButtonLearning.dismissWarning()
            else -> page.parent()?.let { page = it } ?: run { state.settingsOpen = false }
        }
    }

    val flauncherTile = state.allApps.firstOrNull { it.internal == InternalTile.FLAUNCHER_SETTINGS }
    val title = when (page) {
        Page.Main -> stringResource(R.string.settings_title)
        Page.Hidden -> stringResource(R.string.hidden_apps)
        Page.Home -> stringResource(R.string.section_home_button)
        Page.Buttons, is Page.Mapping -> stringResource(R.string.page_buttons)
        is Page.PickApp -> stringResource(R.string.page_pick_app)
        Page.Loader -> stringResource(R.string.page_loader)
        Page.Log -> stringResource(R.string.page_log)
    }

    Box(Modifier.fillMaxSize()) {
        StaticBackdrop()
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(0.38f)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (flauncherTile != null) {
                    AppArtwork(flauncherTile, Modifier.size(240.dp, 135.dp))
                }
                Spacer(Modifier.height(22.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, color = Tones.text, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Flauncher ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Tones.textFaint,
                )
            }
            Box(
                Modifier
                    .weight(0.62f)
                    .fillMaxHeight()
                    .padding(end = 58.dp)
            ) {
                val go: (Page) -> Unit = { page = it }
                when (val p = page) {
                    Page.Main -> MainPage(state, rs, go)
                    Page.Hidden -> HiddenPage(state)
                    Page.Home -> HomePage(state, rs, go)
                    Page.Buttons -> ButtonsPage(rs, go)
                    is Page.Mapping -> MappingPage(p.index, go)
                    is Page.PickApp -> PickAppPage(state, p.index, go)
                    Page.Loader -> LoaderPage(rs)
                    Page.Log -> LogPage(rs)
                }
            }
        }
        ButtonLearning.pendingWarning?.let { (_, pkg) -> ContentAppWarning(pkg) }
    }
}

/** A settings list whose first row gets focus when the page opens. */
@Composable
private fun SettingsList(key: Any, content: LazyListScope.(first: FocusRequester) -> Unit) {
    val first = remember(key) { FocusRequester() }
    LaunchedEffect(key) { focusWhenReady(first) }
    LazyColumn(
        contentPadding = PaddingValues(top = 48.dp, bottom = 64.dp),
        verticalArrangement = ListSpacing,
    ) { content(first) }
}

// ---------------------------------------------------------------------------

@Composable
private fun MainPage(state: LauncherState, rs: RedirectSettings, go: (Page) -> Unit) {
    val context = LocalContext.current
    val prefs = state.prefs
    val serviceOn = rememberServiceOn(state)

    SettingsList(Page.Main) { first ->
        item { SectionHeader(stringResource(R.string.section_home_button)) }
        item {
            FocusRow(
                stringResource(R.string.section_home_button),
                subtitle = when {
                    !rs.hijack -> stringResource(R.string.status_inactive)
                    serviceOn -> stringResource(R.string.service_ok)
                    else -> stringResource(R.string.service_off_hint)
                },
                value = if (rs.hijack && serviceOn) stringResource(R.string.status_active) else stringResource(R.string.status_inactive),
                focusRequester = first,
            ) { go(Page.Home) }
        }
        item {
            FocusRow(
                stringResource(R.string.action_open_amazon_home),
                subtitle = stringResource(R.string.action_open_amazon_home_sub),
            ) {
                state.settingsOpen = false
                state.openAmazonHome()
            }
        }

        item { SectionHeader(stringResource(R.string.section_appearance)) }
        item {
            FocusRow(stringResource(R.string.pref_background), value = backgroundName(context, prefs.background)) {
                val all = Backgrounds.ALL
                prefs.background = all[(all.indexOf(prefs.background) + 1).mod(all.size)]
            }
        }
        item {
            FocusRow(stringResource(R.string.pref_columns), value = prefs.columns.toString()) {
                prefs.columns = if (prefs.columns >= 6) 4 else prefs.columns + 1
            }
        }
        item {
            FocusRow(stringResource(R.string.pref_labels_always), toggle = prefs.labelsAlways) {
                prefs.labelsAlways = !prefs.labelsAlways
            }
        }
        item {
            FocusRow(stringResource(R.string.pref_clock), toggle = prefs.showClock) { prefs.showClock = !prefs.showClock }
        }
        item {
            FocusRow(
                stringResource(R.string.pref_reduce_motion),
                subtitle = stringResource(R.string.pref_reduce_motion_sub),
                toggle = prefs.reduceMotion,
            ) { prefs.reduceMotion = !prefs.reduceMotion }
        }

        item { SectionHeader(stringResource(R.string.section_apps)) }
        item {
            FocusRow(stringResource(R.string.hidden_apps), value = state.hiddenApps.size.toString()) { go(Page.Hidden) }
        }
        item {
            FocusRow(
                stringResource(R.string.action_reset_order),
                subtitle = stringResource(R.string.action_reset_order_sub),
            ) {
                state.resetOrder()
                Toast.makeText(context, R.string.done, Toast.LENGTH_SHORT).show()
            }
        }

        item { SectionHeader(stringResource(R.string.section_about)) }
        item { FocusRow("Flauncher ${BuildConfig.VERSION_NAME}", subtitle = stringResource(R.string.about_text)) {} }
        item {
            val compiled = rememberCompiledState()
            FocusRow(
                stringResource(R.string.opt_title),
                subtitle = stringResource(R.string.opt_sub),
                value = when (compiled) {
                    true -> stringResource(R.string.opt_done)
                    false -> stringResource(R.string.opt_pending)
                    null -> "…"
                },
            ) {}
        }
        item { FocusRow(stringResource(R.string.about_credits_title), subtitle = stringResource(R.string.about_credits)) {} }
    }
}

/**
 * Whether ART has compiled Flauncher with its baseline profile yet. Fire OS does
 * that by itself in standby after install/update; nothing to do for the user.
 */
@Composable
private fun rememberCompiledState(): Boolean? {
    val state by produceState<Boolean?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            runCatching { ProfileVerifier.getCompilationStatusAsync().get().isCompiledWithProfile }.getOrNull()
        }
    }
    return state
}

@Composable
private fun rememberServiceOn(state: LauncherState): Boolean {
    val context = LocalContext.current
    val tick = state.resumeTick
    return remember(tick, ButtonLearning.version) { AccessibilityHelper.isOurServiceEnabled(context) }
}

@Composable
private fun HomePage(state: LauncherState, rs: RedirectSettings, go: (Page) -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val tick = state.resumeTick
    val serviceOn = remember(tick, refresh) { AccessibilityHelper.isOurServiceEnabled(context) }
    val canWrite = remember(tick) { AccessibilityHelper.hasWriteSecureSettings(context) }

    fun openA11ySettings() {
        val ok = runCatching {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok) Toast.makeText(context, adbGrant(context), Toast.LENGTH_LONG).show()
    }
    fun enableService() {
        if (!AccessibilityHelper.enableOurService(context)) openA11ySettings()
        refresh++
    }

    SettingsList(Page.Home) { first ->
        item {
            FocusRow(
                stringResource(R.string.pref_redirect_home),
                subtitle = stringResource(R.string.pref_redirect_home_sub),
                toggle = rs.hijack,
                focusRequester = first,
            ) {
                rs.hijack = !rs.hijack
                if (rs.hijack && !serviceOn) enableService()
            }
        }
        item {
            FocusRow(
                stringResource(R.string.pref_service),
                subtitle = when {
                    serviceOn -> stringResource(R.string.service_ok)
                    canWrite -> stringResource(R.string.service_enable_hint)
                    else -> adbGrant(context)
                },
                value = if (serviceOn) stringResource(R.string.status_active) else stringResource(R.string.status_inactive),
            ) {
                if (serviceOn) {
                    if (!AccessibilityHelper.disableOurService(context)) openA11ySettings()
                    refresh++
                } else enableService()
            }
        }
        item {
            FocusRow(
                stringResource(R.string.pref_launch_on_wake),
                subtitle = stringResource(R.string.pref_launch_on_wake_sub),
                toggle = rs.launchOnBoot,
                enabled = rs.hijack,
            ) { rs.launchOnBoot = !rs.launchOnBoot }
        }

        item { SectionHeader(stringResource(R.string.section_escape)) }
        item {
            FocusRow(
                stringResource(R.string.pref_escape_long),
                subtitle = stringResource(R.string.pref_escape_long_sub),
                toggle = rs.escapeLongPress,
                enabled = rs.hijack,
            ) { rs.escapeLongPress = !rs.escapeLongPress }
        }
        item {
            FocusRow(
                stringResource(R.string.pref_escape_double),
                subtitle = stringResource(R.string.pref_escape_double_sub),
                toggle = rs.escapeDoublePress,
                enabled = rs.hijack,
            ) { rs.escapeDoublePress = !rs.escapeDoublePress }
        }
        item {
            FocusRow(
                stringResource(R.string.pref_menu_lp),
                subtitle = stringResource(R.string.pref_menu_lp_sub),
                toggle = rs.menuLongPress,
            ) { rs.menuLongPress = !rs.menuLongPress }
        }

        item { SectionHeader(stringResource(R.string.section_more)) }
        item {
            FocusRow(
                stringResource(R.string.page_buttons),
                subtitle = stringResource(R.string.page_buttons_sub),
                value = if (rs.buttonsEnabled) stringResource(R.string.status_active) else stringResource(R.string.status_inactive),
            ) { go(Page.Buttons) }
        }
        if (FIRE_OS_7_OR_OLDER) {
            item {
                FocusRow(stringResource(R.string.page_loader), subtitle = stringResource(R.string.page_loader_sub)) {
                    go(Page.Loader)
                }
            }
        }
        item {
            FocusRow(stringResource(R.string.page_log), subtitle = stringResource(R.string.page_log_sub)) { go(Page.Log) }
        }
    }
}

@Composable
private fun ButtonsPage(rs: RedirectSettings, go: (Page) -> Unit) {
    val context = LocalContext.current
    val v = ButtonLearning.version // re-read bindings when they change
    val learning = ButtonLearning.learning
    val maps = remember(v) { ButtonLearning.customMaps(context) }

    SettingsList(Page.Buttons) { first ->
        item {
            FocusRow(
                stringResource(R.string.pref_buttons_enabled),
                subtitle = stringResource(R.string.pref_buttons_enabled_sub),
                toggle = rs.buttonsEnabled,
                focusRequester = first,
            ) { rs.buttonsEnabled = !rs.buttonsEnabled }
        }
        item { SectionHeader(stringResource(R.string.section_fixed_buttons)) }
        item {
            FocusRow(
                stringResource(R.string.slot_launcher),
                subtitle = stringResource(R.string.slot_hint),
                value = remember(v, learning) { ButtonLearning.describe(context, Slot.Launcher) },
                onMenu = { ButtonLearning.clear(context, Slot.Launcher) },
            ) { ButtonLearning.start(context, Slot.Launcher) }
        }
        item {
            FocusRow(
                stringResource(R.string.slot_amazon),
                subtitle = stringResource(R.string.slot_hint),
                value = remember(v, learning) { ButtonLearning.describe(context, Slot.Amazon) },
                onMenu = { ButtonLearning.clear(context, Slot.Amazon) },
            ) { ButtonLearning.start(context, Slot.Amazon) }
        }
        item { SectionHeader(stringResource(R.string.section_custom_buttons)) }
        maps.forEachIndexed { i, m ->
            if (m.app.isEmpty()) return@forEachIndexed
            item(key = "map$i") {
                FocusRow(
                    stringResource(R.string.mapping_title, ButtonLearning.appLabel(context, m.app)),
                    value = remember(v, learning) { ButtonLearning.describe(context, Slot.Custom(i)) },
                ) { go(Page.Mapping(i)) }
            }
        }
        item {
            FocusRow(
                stringResource(R.string.mapping_add),
                subtitle = stringResource(R.string.mapping_add_sub),
            ) { go(Page.PickApp(null)) }
        }
        item {
            Text(
                stringResource(R.string.buttons_explainer),
                style = MaterialTheme.typography.bodyMedium,
                color = Tones.textFaint,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun MappingPage(index: Int, go: (Page) -> Unit) {
    val context = LocalContext.current
    val v = ButtonLearning.version
    val learning = ButtonLearning.learning
    val map = remember(v) { ButtonLearning.customMaps(context).getOrNull(index) }
    if (map == null) {
        LaunchedEffect(Unit) { go(Page.Buttons) }
        return
    }
    val slot = Slot.Custom(index)
    SettingsList(Page.Mapping(index)) { first ->
        item {
            FocusRow(
                stringResource(R.string.mapping_button),
                subtitle = stringResource(R.string.mapping_button_sub),
                value = remember(v, learning) { ButtonLearning.describe(context, slot) },
                focusRequester = first,
            ) { ButtonLearning.start(context, slot) }
        }
        item {
            FocusRow(
                stringResource(R.string.mapping_app),
                value = ButtonLearning.appLabel(context, map.app),
            ) { go(Page.PickApp(index)) }
        }
        item {
            FocusRow(stringResource(R.string.mapping_remove), destructive = true) {
                ButtonLearning.removeCustom(context, index)
                go(Page.Buttons)
            }
        }
    }
}

@Composable
private fun PickAppPage(state: LauncherState, index: Int?, go: (Page) -> Unit) {
    val context = LocalContext.current
    val apps = remember(state.allApps) {
        state.allApps.filter { it.packageName != null }.sortedBy { it.label.lowercase() }
    }
    SettingsList(Page.PickApp(index)) { first ->
        items(apps, key = { it.key }) { app ->
            FocusRow(app.label, focusRequester = if (app == apps.first()) first else null) {
                val pkg = app.packageName ?: return@FocusRow
                if (index == null) {
                    val slot = ButtonLearning.addCustom(context, pkg)
                    if (slot != null) {
                        go(Page.Mapping(slot.index))
                        ButtonLearning.start(context, slot)
                    } else go(Page.Buttons)
                } else {
                    ButtonLearning.changeCustomApp(context, index, pkg)
                    go(Page.Mapping(index))
                }
            }
        }
    }
}

@Composable
private fun LoaderPage(rs: RedirectSettings) {
    fun next(cur: Int, steps: List<Int>) = steps.firstOrNull { it > cur } ?: steps.first()
    SettingsList(Page.Loader) { first ->
        item {
            Text(
                stringResource(R.string.page_loader_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = Tones.textFaint,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        item {
            FocusRow(stringResource(R.string.loader_black), toggle = rs.maskBlack, focusRequester = first) {
                rs.maskBlack = !rs.maskBlack
            }
        }
        item {
            FocusRow(stringResource(R.string.loader_hold), value = "${rs.maskHold} ms") {
                rs.maskHold = next(rs.maskHold, listOf(0, 300, 500, 700, 1000, 1500, 2000))
            }
        }
        item {
            FocusRow(stringResource(R.string.loader_fade), value = "${rs.maskFade} ms") {
                rs.maskFade = next(rs.maskFade, listOf(0, 100, 200, 300, 500))
            }
        }
        item {
            FocusRow(stringResource(R.string.loader_grace), value = "${rs.maskGrace} ms") {
                rs.maskGrace = next(rs.maskGrace, listOf(0, 100, 250, 500, 1000))
            }
        }
        item {
            FocusRow(stringResource(R.string.loader_reset)) {
                rs.maskHold = RedirectPrefs.DEFAULT_MASK_HOLD
                rs.maskFade = RedirectPrefs.DEFAULT_MASK_FADE
                rs.maskGrace = RedirectPrefs.DEFAULT_MASK_GRACE
            }
        }
    }
}

@Composable
private fun LogPage(rs: RedirectSettings) {
    var reload by remember { mutableIntStateOf(0) }
    val lines by produceState(initialValue = emptyList<String>(), reload) {
        value = withContext(Dispatchers.IO) { readOwnLog() }
    }
    SettingsList(Page.Log) { first ->
        item {
            FocusRow(
                stringResource(R.string.log_verbose),
                subtitle = stringResource(R.string.log_verbose_sub),
                toggle = rs.verbose,
                focusRequester = first,
            ) { rs.verbose = !rs.verbose }
        }
        item { FocusRow(stringResource(R.string.log_reload)) { reload++ } }
        // Chunks of lines, each focusable so the D-pad can scroll through the log.
        val chunks = lines.asReversed().chunked(8)
        items(chunks.size) { i ->
            Text(
                chunks[i].joinToString("\n"),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = Tones.textDim,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x14FFFFFF))
                    .focusable()
                    .padding(10.dp),
            )
        }
    }
}

/** Tail of our own log (own-UID lines need no permission). Nothing leaves the device. */
private fun readOwnLog(): List<String> = try {
    val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "Flauncher:V", "*:S"))
    p.inputStream.bufferedReader().readLines()
        .filter { !it.startsWith("---------") }
        .takeLast(400)
} catch (e: Exception) {
    listOf("logcat: ${e.message}")
}

@Composable
private fun ContentAppWarning(pkg: String) {
    val context = LocalContext.current
    val label = remember(pkg) { ButtonLearning.windowName(context, pkg) }
    val first = remember { FocusRequester() }
    LaunchedEffect(pkg) { focusWhenReady(first) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.75f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF1C1C1E))
                .padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.warn_title), style = MaterialTheme.typography.headlineMedium, color = Tones.text)
            Text(stringResource(R.string.warn_msg, label), style = MaterialTheme.typography.bodyLarge, color = Tones.textDim)
            Spacer(Modifier.height(8.dp))
            FocusRow(stringResource(R.string.warn_add), focusRequester = first) { ButtonLearning.confirmWarning(context) }
            FocusRow(stringResource(R.string.action_cancel)) { ButtonLearning.dismissWarning() }
        }
    }
}

@Composable
private fun HiddenPage(state: LauncherState) {
    val hidden = state.hiddenApps
    if (hidden.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.no_hidden_apps), style = MaterialTheme.typography.titleMedium, color = Tones.textDim)
        }
        return
    }
    SettingsList(hidden.size) { first ->
        item { SectionHeader(stringResource(R.string.hidden_apps_hint)) }
        items(hidden, key = { it.key }) { app ->
            FocusRow(
                app.label,
                value = stringResource(R.string.action_show),
                focusRequester = if (app == hidden.first()) first else null,
            ) { state.unhide(app.key) }
        }
    }
}

private fun adbGrant(ctx: Context) =
    "adb shell pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS"

private fun backgroundName(context: Context, key: String): String = context.getString(
    when (key) {
        Backgrounds.AURORA -> R.string.bg_aurora
        Backgrounds.MIDNIGHT -> R.string.bg_midnight
        Backgrounds.GRAPHITE -> R.string.bg_graphite
        Backgrounds.OCEAN -> R.string.bg_ocean
        Backgrounds.SUNSET -> R.string.bg_sunset
        else -> R.string.bg_dynamic
    }
)
