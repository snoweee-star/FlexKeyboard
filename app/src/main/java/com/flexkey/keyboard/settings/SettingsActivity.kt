package com.flexkey.keyboard.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import com.flexkey.keyboard.editor.LayoutEditorActivity
import com.flexkey.keyboard.layout.LayoutException
import com.flexkey.keyboard.layout.LayoutRepository
import com.flexkey.keyboard.profile.Presets
import com.flexkey.keyboard.profile.ProfileKind
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Settings screen (FR-41). Changes are saved immediately and applied live by the keyboard. */
class SettingsActivity : ComponentActivity() {
    /** Bumped on every resume so sections that mirror files (the layout) refresh after the key editor. */
    private var resumeTick by androidx.compose.runtime.mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = SettingsStore(this)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { SettingsScreen(store, resumeTick) }
            }
        }
    }
}

@Composable
private fun SettingsScreen(store: SettingsStore, resumeTick: Int) {
    var s by remember { mutableStateOf(store.load()) }
    var testText by remember { mutableStateOf("") }
    fun update(new: FlexSettings) {
        s = new
        store.save(new)
    }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("FlexKey settings", style = MaterialTheme.typography.headlineSmall)

        Section("Gestures")
        SliderRow(
            "Drag slop", "%.2f × key width".format(s.slop), s.slop, SettingsRange.slop,
        ) { update(s.copy(slop = (it * 20).roundToInt() / 20f)) }
        SliderRow(
            "Cursor step", "${s.stepDp.roundToInt()} dp per move", s.stepDp, SettingsRange.stepDp,
        ) { update(s.copy(stepDp = it.roundToInt().toFloat())) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Haptic feedback", Modifier.weight(1f))
            Switch(checked = s.haptic, onCheckedChange = { update(s.copy(haptic = it)) })
        }

        Section("Layout")
        SliderRow(
            "Keyboard height", "${s.heightPercent}%", s.heightPercent.toFloat(),
            SettingsRange.heightPercent.first.toFloat()..SettingsRange.heightPercent.last.toFloat(),
        ) { update(s.copy(heightPercent = ((it / 5).roundToInt() * 5))) }
        SliderRow(
            "Side padding", "${s.sidePaddingDp.roundToInt()} dp",
            s.sidePaddingDp, SettingsRange.sidePaddingDp,
            hint = "Touches in the left and right margin hit no key.",
        ) { update(s.copy(sidePaddingDp = it.roundToInt().toFloat())) }

        SliderRow(
            "Bottom padding", "${s.bottomPaddingDp.roundToInt()} dp",
            s.bottomPaddingDp, SettingsRange.bottomPaddingDp,
            hint = "Raise it if the system navigation bar covers the bottom row of the keyboard.",
        ) { update(s.copy(bottomPaddingDp = it.roundToInt().toFloat())) }

        Text("Layout preset (also on the top bar: tap main ▾)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Presets.names.forEach { n ->
                FilterChip(
                    selected = s.layoutName == n,
                    onClick = { update(s.copy(layoutName = n)) },
                    label = { Text(n) },
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Compact mode")
                Text(
                    "Hides the symbol row and the action row (also the compact key on the top bar).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = s.compact, onCheckedChange = { update(s.copy(compact = it)) })
        }

        Section("Editing")
        Text("Indent unit")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IndentUnit.entries.forEach { u ->
                FilterChip(
                    selected = s.indent == u,
                    onClick = { update(s.copy(indent = u)) },
                    label = { Text(u.label) },
                )
            }
        }

        Section("Snippets")
        Text("Hold tab, then slide to a snippet")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SnippetPack.entries.forEach { p ->
                FilterChip(
                    selected = s.snippetPack == p,
                    onClick = { update(s.copy(snippetPack = p)) },
                    label = { Text(p.label) },
                )
            }
        }

        Section("App profiles")
        ProfilesSection(s.profileOverrides) { update(s.copy(profileOverrides = it)) }

        Section("Clipboard history")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Record copies from other apps")
                Text(
                    "Off: only FlexKey's copy key is recorded. On: Android shows a \"pasted from your clipboard\" notice after every copy.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = s.recordOtherApps, onCheckedChange = { update(s.copy(recordOtherApps = it)) })
        }

        Section("Layout file")
        LayoutFileSection(store, resumeTick)

        Section("Theme")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyboardTheme.entries.forEach { t ->
                FilterChip(
                    selected = s.theme == t,
                    onClick = { update(s.copy(theme = t)) },
                    label = { Text(t.label) },
                )
            }
        }

        Button(onClick = { update(FlexSettings()) }) { Text("Reset to defaults") }

        Section("Try it")
        OutlinedTextField(
            value = testText,
            onValueChange = { testText = it },
            modifier = Modifier.fillMaxWidth(),
            minLines = 4,
            placeholder = { Text("Tap here to test the keyboard") },
        )
    }
}

/** Per-app profile overrides (FR-40): the profile normally comes from the app's package name. */
@Composable
private fun ProfilesSection(overrides: Map<String, ProfileKind>, onChange: (Map<String, ProfileKind>) -> Unit) {
    Text(
        "Picked from the app you are typing in. Built in: Termux → Terminal (smart editing off, extra row " +
            "with | ~ \$ and arrow keys); Acode and other code editors → Code editor; everything else → Default.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    overrides.forEach { (pkg, kind) ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(pkg, Modifier.weight(1f))
                TextButton(onClick = { onChange(overrides - pkg) }) { Text("✕", color = MaterialTheme.colorScheme.error) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileKind.entries.forEach { k ->
                    FilterChip(
                        selected = kind == k,
                        onClick = { onChange(overrides + (pkg to k)) },
                        label = { Text(k.label) },
                    )
                }
            }
        }
    }
    var pkg by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(ProfileKind.CODE) }
    OutlinedTextField(
        value = pkg,
        onValueChange = { pkg = it.trim() },
        label = { Text("App package name, e.g. com.termux") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProfileKind.entries.forEach { k ->
            FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) })
        }
    }
    OutlinedButton(
        enabled = pkg.contains('.'),
        onClick = {
            onChange(overrides + (pkg to kind))
            pkg = ""
        },
    ) { Text("Add override") }
}

/** Export the active layout, import an edited one (validated first), or go back to the built-in layout. */
@Composable
private fun LayoutFileSection(store: SettingsStore, refresh: Int) {
    val context = LocalContext.current
    val repo = remember { LayoutRepository(context) }
    var custom by remember { mutableStateOf(repo.hasCustom()) }
    androidx.compose.runtime.LaunchedEffect(refresh) { custom = repo.hasCustom() } // after the key editor saved
    var status by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun report(message: String, error: Boolean) {
        status = message
        isError = error
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(repo.activeText().toByteArray()) }
                report("Exported the current layout.", false)
            } catch (e: Exception) {
                report("Export failed: ${e.message}", true)
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)?.use { readLimited(it, MAX_LAYOUT_BYTES) }
                    ?: throw LayoutException("Could not open the file")
                repo.import(text) // throws if invalid; the current layout stays as it was
                store.bumpLayoutRevision()
                custom = true
                report("Imported. The keyboard now uses this layout.", false)
            } catch (e: LayoutException) {
                report("Not imported: ${e.message}", true)
            } catch (e: Exception) {
                report("Could not read the file: ${e.message}", true)
            }
        }
    }

    Text(
        if (custom) "Using your imported layout." else "Using the built-in layout.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(onClick = { context.startActivity(android.content.Intent(context, LayoutEditorActivity::class.java)) }) {
        Text("Edit keys")
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { exportLauncher.launch("flexkey-layout.json") }) { Text("Export") }
        OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text("Import") }
        OutlinedButton(
            enabled = custom,
            onClick = {
                repo.reset()
                store.bumpLayoutRevision()
                custom = false
                report("Back to the built-in layout.", false)
            },
        ) { Text("Use built-in") }
    }
    status?.let {
        Text(it, color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
    }
}

private const val MAX_LAYOUT_BYTES = 200_000

/** Reads at most [max] bytes as text; a bigger file is rejected instead of loaded into memory. */
private fun readLimited(stream: java.io.InputStream, max: Int): String {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (true) {
        val n = stream.read(buf)
        if (n < 0) break
        out.write(buf, 0, n)
        if (out.size() > max) throw LayoutException("File is too big for a layout (over ${max / 1000} KB)")
    }
    return out.toString(Charsets.UTF_8.name())
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    hint: String? = null,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(title, Modifier.weight(1f))
            Text(valueText, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        // A long explanation goes on its own line: beside the title it squeezed the title into a vertical strip.
        hint?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
