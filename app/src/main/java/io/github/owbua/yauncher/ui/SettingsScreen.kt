// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.owbua.yauncher.BuildConfig
import io.github.owbua.yauncher.LauncherState
import io.github.owbua.yauncher.R
import io.github.owbua.yauncher.data.Backgrounds
import io.github.owbua.yauncher.data.InternalTile
import io.github.owbua.yauncher.home.AccessibilityToggle

private enum class Page { MAIN, HIDDEN }

@Composable
fun SettingsScreen(state: LauncherState) {
    val context = LocalContext.current
    var page by remember { mutableStateOf(Page.MAIN) }
    BackHandler {
        if (page != Page.MAIN) page = Page.MAIN else state.settingsOpen = false
    }

    val yauncherTile = state.allApps.firstOrNull { it.internal == InternalTile.YAUNCHER_SETTINGS }

    Box(Modifier.fillMaxSize()) {
        AmbientBackground(
            colors = presetColors(Backgrounds.GRAPHITE)!!,
            dim = 1f,
            animate = false,
        )
        Row(Modifier.fillMaxSize()) {
            // Left: big artwork, like the tvOS settings app.
            Column(
                Modifier
                    .weight(0.42f)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
            ) {
                if (yauncherTile != null) {
                    AppArtwork(
                        yauncherTile,
                        Modifier
                            .size(260.dp, 146.dp)
                            .shadow(26.dp, RoundedCornerShape(18.dp), clip = false)
                            .clip(RoundedCornerShape(18.dp)),
                        iconSize = 70.dp,
                    )
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    if (page == Page.MAIN) stringResource(R.string.settings_title) else stringResource(R.string.hidden_apps),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Y.text,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Yauncher ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Y.textFaint,
                    textAlign = TextAlign.Center,
                )
            }
            Box(
                Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
                    .padding(end = 58.dp)
            ) {
                when (page) {
                    Page.MAIN -> MainPage(state, context) { page = Page.HIDDEN }
                    Page.HIDDEN -> HiddenPage(state)
                }
            }
        }
    }
}

@Composable
private fun MainPage(state: LauncherState, context: Context, openHidden: () -> Unit) {
    val prefs = state.prefs
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    // Re-evaluated on every resume (e.g. after coming back from system settings).
    val tick = state.resumeTick
    val serviceOn = remember(tick, prefs.redirectHome) { AccessibilityToggle.isEnabled(context) }
    val canWrite = remember(tick) { AccessibilityToggle.canWriteSecureSettings(context) }
    var refresh by remember { mutableStateOf(0) }
    val serviceOnNow = remember(serviceOn, refresh) { AccessibilityToggle.isEnabled(context) }

    fun enableService() {
        if (AccessibilityToggle.setEnabled(context, true)) {
            refresh++
            return
        }
        // No WRITE_SECURE_SETTINGS: try the system page (often broken on Fire OS).
        val ok = runCatching {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok) Toast.makeText(context, AccessibilityToggle.adbGrantCommand(context), Toast.LENGTH_LONG).show()
    }

    LazyColumn(
        contentPadding = PaddingValues(top = 48.dp, bottom = 64.dp),
        verticalArrangement = ListSpacing,
    ) {
        item { SectionHeader(stringResource(R.string.section_home_button)) }
        item {
            FocusRow(
                stringResource(R.string.pref_redirect_home),
                subtitle = stringResource(R.string.pref_redirect_home_sub),
                toggle = prefs.redirectHome,
                focusRequester = first,
            ) {
                prefs.redirectHome = !prefs.redirectHome
                if (prefs.redirectHome && !serviceOnNow) enableService()
                refresh++
            }
        }
        item {
            val status = if (serviceOnNow) stringResource(R.string.status_active) else stringResource(R.string.status_inactive)
            val sub = when {
                serviceOnNow -> stringResource(R.string.service_ok)
                canWrite -> stringResource(R.string.service_enable_hint)
                else -> AccessibilityToggle.adbGrantCommand(context)
            }
            FocusRow(stringResource(R.string.pref_service), subtitle = sub, value = status) {
                if (serviceOnNow) {
                    if (!AccessibilityToggle.setEnabled(context, false)) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                } else enableService()
                refresh++
            }
        }
        item {
            FocusRow(
                stringResource(R.string.pref_launch_on_wake),
                subtitle = stringResource(R.string.pref_launch_on_wake_sub),
                toggle = prefs.launchOnWake,
            ) { prefs.launchOnWake = !prefs.launchOnWake }
        }
        item {
            FocusRow(
                stringResource(R.string.pref_back_on_amazon),
                subtitle = stringResource(R.string.pref_back_on_amazon_sub),
                toggle = prefs.backOnAmazonHome,
            ) { prefs.backOnAmazonHome = !prefs.backOnAmazonHome }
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
            FocusRow(
                stringResource(R.string.pref_background),
                value = backgroundName(context, prefs.background),
            ) {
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
            FocusRow(stringResource(R.string.pref_clock), toggle = prefs.showClock) {
                prefs.showClock = !prefs.showClock
            }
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
            FocusRow(
                stringResource(R.string.hidden_apps),
                value = state.hiddenApps.size.toString(),
            ) { openHidden() }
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
        item {
            FocusRow(
                "Yauncher ${BuildConfig.VERSION_NAME}",
                subtitle = stringResource(R.string.about_text),
            ) {}
        }
        item {
            FocusRow(
                stringResource(R.string.about_credits_title),
                subtitle = stringResource(R.string.about_credits),
            ) {}
        }
    }
}

@Composable
private fun HiddenPage(state: LauncherState) {
    val first = remember { FocusRequester() }
    val hidden = state.hiddenApps
    LaunchedEffect(hidden.size) { runCatching { first.requestFocus() } }
    if (hidden.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.no_hidden_apps), style = MaterialTheme.typography.titleMedium, color = Y.textDim)
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(top = 48.dp, bottom = 64.dp),
        verticalArrangement = ListSpacing,
    ) {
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
