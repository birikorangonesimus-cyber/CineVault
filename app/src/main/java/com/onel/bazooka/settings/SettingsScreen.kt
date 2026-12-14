package com.onel.bazooka.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.onel.bazooka.bazooka
import com.onel.bazooka.ui.theme.AppTheme
import com.onel.bazooka.ui.theme.AppearanceMode
import com.onel.bazooka.ui.theme.isDark
import com.onel.bazooka.ui.theme.schemeFor

@Composable
fun SettingsScreen() {
    val app = LocalContext.current.bazooka
    val haptics = app.haptics
    val level by haptics.level.collectAsState()
    val theme by app.themeStore.theme.collectAsState()
    val mode by app.themeStore.mode.collectAsState()
    val ambient by app.themeStore.ambient.collectAsState()
    val dark = isDark(mode)
    val nickname by app.profile.nickname.collectAsState()
    val showInfo by app.playerPrefs.showInfo.collectAsState()
    val view = LocalView.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))

        // ---------- Appearance ----------
        SectionHeader("Appearance")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppearanceMode.entries.forEach { m ->
                FilterChip(
                    selected = m == mode,
                    onClick = {
                        app.themeStore.setMode(m)
                        haptics.perform(view, HapticEvent.TAP)
                    },
                    label = { Text(m.label) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Animated backdrop", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Soft colored glows that drift behind the screens. Turn off to save battery.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = ambient, onCheckedChange = { app.themeStore.setAmbient(it) })
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppTheme.entries.forEach { option ->
                ThemeCard(
                    option = option,
                    dark = dark,
                    selected = option == theme,
                    onClick = {
                        app.themeStore.set(option)
                        haptics.perform(view, HapticEvent.PLAY_PAUSE)
                    }
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // ---------- Profile ----------
        SectionHeader("Your name")
        Text(
            "No account needed. This is the name friends see in a room. It stays on your phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = nickname,
            onValueChange = { app.profile.setNickname(it) },
            singleLine = true,
            label = { Text("Nickname") },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(24.dp))

        // ---------- Playback ----------
        SectionHeader("Playback")
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Show playback info", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Data read and start-up time over the video. Handy for checking network speed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = showInfo, onCheckedChange = { app.playerPrefs.setShowInfo(it) })
        }

        Spacer(Modifier.height(24.dp))

        // ---------- Haptics ----------
        SectionHeader("Haptics")
        Text(
            "If touch feedback is off in your phone's settings, CineVault stays quiet regardless.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))

        HapticsLevel.entries.forEach { option ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = option == level,
                        role = Role.RadioButton,
                        onClick = {
                            haptics.setLevel(option)
                            haptics.perform(view, HapticEvent.PLAY_PAUSE) // preview the new level
                        }
                    )
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = option == level, onClick = null)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        option.blurb, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) = Text(
    text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary
)

/** A card painted in the option's own colors, so each design previews itself. */
@Composable
private fun ThemeCard(option: AppTheme, dark: Boolean, selected: Boolean, onClick: () -> Unit) {
    val scheme = schemeFor(option, dark)
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(option.label, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                    Text(option.blurb, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                RadioButton(selected = selected, onClick = null)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(scheme.background, scheme.surfaceVariant, scheme.secondary, scheme.primary).forEach { c ->
                    Spacer(
                        Modifier.size(28.dp).clip(CircleShape).background(c)
                    )
                }
            }
        }
    }
}
