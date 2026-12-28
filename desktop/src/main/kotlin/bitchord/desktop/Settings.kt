package bitchord.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(title.uppercase(), 11.sp, C.faint, FontWeight.SemiBold, Modifier.padding(start = 4.dp))
        Panel(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() } }
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Label(title, 14.sp, C.text, FontWeight.Medium)
            Label(sub, 11.sp, C.muted, maxLines = 2)
        }
        Toggle(on, onChange)
    }
}

@Composable
private fun SliderRow(title: String, valueText: String, fraction: Float, onChange: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Label(title, 14.sp, C.text, FontWeight.Medium, Modifier.weight(1f))
            Label(valueText, 12.sp, C.accent)
        }
        ProgressBar(fraction.coerceIn(0f, 1f), onSeek = onChange, height = 5.dp)
    }
}

@Composable
fun SettingsScreen(app: App, onCheckUpdate: () -> Unit = {}) {
    val d = app.store.data
    val p = app.player
    LazyColumn(
        Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { PageHeader(app, "Settings") }
        item { Label("Settings", 32.sp, C.text, FontWeight.SemiBold) }

        item {
            Group("Appearance") {
                Label("Theme", 14.sp, C.text, FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Follow Windows", "Light", "Dark").forEachIndexed { i, n -> Chip(n, Theme.mode == i) { Theme.mode = i; app.store.edit { it.copy(themeMode = i) } } }
                }
            }
        }

        item {
            Group("Playback") {
                ToggleRow("AutoPlay", "Keeps similar music playing when the queue ends.", p.autoplay) { p.changeAutoplay(it) }
                ToggleRow("Shuffle", "Play the queue in random order.", p.shuffle) { if (it != p.shuffle) p.toggleShuffle() }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("Repeat", 14.sp, C.text, FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Off", "All", "One").forEachIndexed { i, n -> Chip(n, p.repeat == i) { while (p.repeat != i) p.cycleRepeat() } }
                    }
                }
                SliderRow(
                    "Crossfade",
                    if (d.crossfadeSec == 0) "Off" else "${d.crossfadeSec} s",
                    d.crossfadeSec / 12f,
                ) { f -> app.store.edit { it.copy(crossfadeSec = (f * 12).toInt().coerceIn(0, 12)) } }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("Speed", 14.sp, C.text, FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { sp -> Chip("${sp}x", d.speed == sp) { app.store.edit { it.copy(speed = sp) } } }
                    }
                }
                ToggleRow("Auto Mix", "Blends into the next song on a beat, found in the song itself. Works offline.", d.autoMix) { v ->
                    app.store.edit { it.copy(autoMix = v) }
                }
                if (p.transitionNote.isNotEmpty()) Label(p.transitionNote, 12.sp, C.accent, maxLines = 2)
                ToggleRow("Skip silence", "Cuts silent gaps longer than a third of a second.", d.skipSilence) { v -> app.store.edit { it.copy(skipSilence = v) } }
            }
        }

        item {
            Group("Sleep timer") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Chip("Off", p.sleepRemainingMs == 0L) { p.setSleepTimer(null) }
                    listOf(15, 30, 45, 60, 90).forEach { m -> Chip("$m min", false) { p.setSleepTimer(m) } }
                }
                if (p.sleepRemainingMs > 0) Label("Stops in ${formatTime(p.sleepRemainingMs)}", 12.sp, C.accent)
                ToggleRow("Fade out", "Fade the volume down over the last 20 seconds.", d.sleepFade) { v -> app.store.edit { it.copy(sleepFade = v) } }
            }
        }

        item {
            Group("Equalizer") {
                ToggleRow("Equalizer", "Shape the sound with 10 bands.", d.eqEnabled) { v -> app.store.edit { it.copy(eqEnabled = v) } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EQ_PRESETS.keys.take(4).forEach { n -> Chip(n, d.eqPreset == n) { app.store.edit { it.copy(eqPreset = n, eqBands = EQ_PRESETS.getValue(n), eqEnabled = true) } } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EQ_PRESETS.keys.drop(4).forEach { n -> Chip(n, d.eqPreset == n) { app.store.edit { it.copy(eqPreset = n, eqBands = EQ_PRESETS.getValue(n), eqEnabled = true) } } }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EQ_FREQS.forEachIndexed { i, f ->
                        val g = d.eqBands.getOrElse(i) { 0f }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Label(if (g > 0) "+${g.toInt()}" else g.toInt().toString(), 11.sp, C.accent)
                            ProgressBar((g + 12f) / 24f, onSeek = { fr ->
                                val nv = ((fr * 24f) - 12f).let { Math.round(it).toFloat() }.coerceIn(-12f, 12f)
                                app.store.edit { s -> s.copy(eqBands = s.eqBands.toMutableList().also { l -> l[i] = nv }, eqPreset = "Custom") }
                            }, height = 5.dp)
                            Label(if (f >= 1000) "${(f / 1000).toInt()}k" else f.toInt().toString(), 10.sp, C.faint)
                        }
                    }
                }
            }
        }

        item {
            Group("Glass look") {
                SliderRow("Glass opacity", "${Glass.opacity}%", Glass.opacity / 100f) { f ->
                    val v = (f * 100).toInt().coerceIn(0, 100); Glass.opacity = v; app.store.edit { it.copy(glassOpacity = v) }
                }
                ToggleRow("Glass border", "A thin light edge around panels.", Glass.border) { v -> Glass.border = v; app.store.edit { it.copy(glassBorder = v) } }
                PrimaryButton("Reset to default", onClick = {
                    Glass.opacity = 45; Glass.border = true
                    app.store.edit { it.copy(glassOpacity = 45, glassBorder = true) }
                })
            }
        }

        item {
            Group("Account") {
                Label(if (app.signedIn) (app.account?.email ?: "Signed in to YouTube Music") else "Not signed in (guest session)", 13.sp, C.muted)
                if (app.signedIn) PrimaryButton("Sign out", Ic.Back, onClick = { app.signOut() })
                else PrimaryButton("Sign in with Google", Ic.Heart, onClick = { app.signIn() })
            }
        }
        item {
            Group("About") {
                // Tapping the version asks GitHub whether there is a newer one; the
                // banner that answers it is drawn over the whole window (see Root).
                Clickable(onClick = onCheckUpdate) {
                    Label("Vexa ${AppVersion.VERSION}", 14.sp, C.text, FontWeight.Medium)
                }
                Label("Windows build. The same version number as the Android app.", 11.sp, C.muted, maxLines = 2)
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}
