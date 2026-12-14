package com.onel.bazooka.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.onel.bazooka.bazooka
import com.onel.bazooka.ui.theme.AppTheme
import com.onel.bazooka.ui.theme.isDark
import com.onel.bazooka.ui.theme.schemeFor

private data class WelcomePage(val icon: ImageVector, val title: String, val body: String)

private val pages = listOf(
    WelcomePage(Icons.Filled.VideoLibrary, "All your movies, one place",
        "Play videos from your phone, or straight from a computer or drive on your Wi-Fi. Pick up exactly where you left off."),
    WelcomePage(Icons.Filled.Groups, "Watch together, no internet",
        "Start a room and friends join in seconds, even with no Wi-Fi at all. Everyone sees the same moment, and everyone's movies are in one list."),
    WelcomePage(Icons.Filled.Palette, "Make it yours",
        "Pick a name friends will see and a look you like. You can change both any time in Settings."),
)

/** Shown once, the first time the app opens. */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val app = LocalContext.current.bazooka
    var page by remember { mutableIntStateOf(0) }
    val nickname by app.profile.nickname.collectAsState()
    val theme by app.themeStore.theme.collectAsState()
    val mode by app.themeStore.mode.collectAsState()
    val dark = isDark(mode)

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (com.onel.bazooka.ui.theme.LocalFancy.current) AmbientBackdrop()
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (page < pages.lastIndex) TextButton(onClick = onDone) { Text("Skip") }
                else Spacer(Modifier.height(48.dp))
            }

            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    (slideInHorizontally(tween(350)) { it / 3 } + fadeIn(tween(350))) togetherWith
                        (slideOutHorizontally(tween(250)) { -it / 3 } + fadeOut(tween(250)))
                },
                modifier = Modifier.weight(1f),
                label = "welcome"
            ) { p ->
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (p == 0) SlashLoader()
                    Box(
                        Modifier.size(110.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(pages[p].icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
                    }
                    Text(pages[p].title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text(
                        pages[p].body, style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center
                    )
                    if (p == pages.lastIndex) {
                        OutlinedTextField(
                            value = nickname, onValueChange = { app.profile.setNickname(it) },
                            singleLine = true, label = { Text("Your name") }, modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppTheme.entries.forEach { option ->
                                val c = schemeFor(option, dark)
                                Box(
                                    Modifier.size(34.dp).clip(CircleShape).background(c.primary)
                                        .border(
                                            if (option == theme) 3.dp else 1.dp,
                                            if (option == theme) MaterialTheme.colorScheme.onBackground else c.outline,
                                            CircleShape
                                        )
                                        .clickable { app.themeStore.set(option) }
                                )
                            }
                        }
                    }
                }
            }

            // page dots
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 16.dp)) {
                pages.indices.forEach { i ->
                    Box(
                        Modifier.size(if (i == page) 22.dp else 8.dp, 8.dp).clip(CircleShape)
                            .background(if (i == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    )
                }
            }
            Button(
                onClick = { if (page < pages.lastIndex) page++ else onDone() },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(if (page < pages.lastIndex) "Next" else "Let's go") }
        }
    }
}
