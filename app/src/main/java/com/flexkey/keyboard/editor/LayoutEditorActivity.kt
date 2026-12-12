package com.flexkey.keyboard.editor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flexkey.keyboard.layout.LayoutException
import com.flexkey.keyboard.layout.LayoutRepository
import com.flexkey.keyboard.model.Key
import com.flexkey.keyboard.model.Layout
import com.flexkey.keyboard.model.PopupItem
import com.flexkey.keyboard.settings.SettingsStore

/**
 * Key editor (FR-43, FR-44): a preview of the keyboard. Tap a key to edit it (label, width, what a tap
 * types or does, hold-popup items); long-press and drag a key sideways to reorder; "+" adds a key to a
 * row. Save validates the layout like an import does and the running keyboard reloads it.
 */
class LayoutEditorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = LayoutRepository(this)
        val store = SettingsStore(this)
        val initial = repo.load().layout
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    EditorScreen(
                        initial = initial,
                        onSave = { layout ->
                            try {
                                repo.save(layout)
                                store.bumpLayoutRevision()
                                finish()
                                null
                            } catch (e: LayoutException) {
                                e.message ?: "Invalid layout"
                            }
                        },
                        onCancel = { finish() },
                    )
                }
            }
        }
    }
}

/** A key plus a stable id, so drag-reordering keeps each key's gesture state. */
private class EKey(val uid: Long, val key: Key)

private var uidCounter = 0L

private val WIDTHS = listOf(1f, 1.5f, 2f, 3f, 4f)

@Composable
private fun EditorScreen(initial: Layout, onSave: (Layout) -> String?, onCancel: () -> Unit) {
    var rows by remember { mutableStateOf(initial.rows.map { r -> r.map { EKey(uidCounter++, it) } }) }
    var editingUid by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun swap(r: Int, a: Int, b: Int) {
        rows = rows.mapIndexed { ri, row ->
            if (ri != r) row else row.toMutableList().also { java.util.Collections.swap(it, a, b) }
        }
    }

    fun replace(uid: Long, newKey: Key) {
        rows = rows.map { row -> row.map { if (it.uid == uid) EKey(uid, newKey) else it } }
    }

    fun delete(uid: Long) {
        rows = rows.map { row -> row.filter { it.uid != uid } }.filter { it.isNotEmpty() }
    }

    fun move(uid: Long, delta: Int) {
        rows = rows.map { row ->
            val i = row.indexOfFirst { it.uid == uid }
            val j = i + delta
            if (i < 0 || j !in row.indices) row else row.toMutableList().also { java.util.Collections.swap(it, i, j) }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(12.dp),
    ) {
        Text("Edit keys", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Tap a key to edit it. Long-press and drag a key sideways to reorder. + adds a key to a row.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            rows.forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    row.forEachIndexed { i, ek ->
                        key(ek.uid) {
                            KeyBox(
                                ek = ek,
                                index = i,
                                rowSize = row.size,
                                modifier = Modifier.weight(ek.key.w),
                                onTap = { editingUid = ek.uid },
                                onSwap = { a, b -> swap(r, a, b) },
                            )
                        }
                    }
                    Box(
                        Modifier
                            .width(30.dp)
                            .height(44.dp)
                            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(6.dp))
                            .clickable {
                                val ek = EKey(uidCounter++, Key(label = "?", text = "?"))
                                rows = rows.mapIndexed { ri, rr -> if (ri == r) rr + ek else rr }
                                editingUid = ek.uid
                            },
                        contentAlignment = Alignment.Center,
                    ) { Text("+") }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 6.dp)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
            Button(onClick = { error = onSave(Layout(initial.name, rows.map { r -> r.map { it.key } })) }) { Text("Save") }
        }
    }

    editingUid?.let { uid ->
        val ek = rows.flatten().firstOrNull { it.uid == uid }
        if (ek == null) editingUid = null
        else KeyDialog(
            key = ek.key,
            onChange = { replace(uid, it) },
            onMove = { move(uid, it) },
            onDelete = { delete(uid); editingUid = null },
            onDone = { editingUid = null },
        )
    }
}

@Composable
private fun KeyBox(
    ek: EKey,
    index: Int,
    rowSize: Int,
    modifier: Modifier,
    onTap: () -> Unit,
    onSwap: (Int, Int) -> Unit,
) {
    val indexNow by rememberUpdatedState(index)
    val sizeNow by rememberUpdatedState(rowSize)
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    Box(
        modifier
            .height(44.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .graphicsLayer { translationX = dragX }
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), RoundedCornerShape(6.dp))
            .clickable { onTap() }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragEnd = { dragX = 0f },
                    onDragCancel = { dragX = 0f },
                    onDrag = { change, amount ->
                        change.consume()
                        dragX += amount.x
                        // Passing 60% of a key's width swaps it with its neighbour.
                        if (dragX > widthPx * 0.6f && indexNow < sizeNow - 1) {
                            onSwap(indexNow, indexNow + 1)
                            dragX -= widthPx
                        } else if (dragX < -widthPx * 0.6f && indexNow > 0) {
                            onSwap(indexNow, indexNow - 1)
                            dragX += widthPx
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(ek.key.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Clip)
    }
}

private enum class TapMode { DEFAULT, TEXT, ACTION }

private fun tapMode(k: Key) = when {
    k.text != null -> TapMode.TEXT
    k.action != null -> TapMode.ACTION
    else -> TapMode.DEFAULT
}

@Composable
private fun KeyDialog(
    key: Key,
    onChange: (Key) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
) {
    // Which action is being picked: null = none, -1 = the key's tap action, >= 0 = popup item index.
    var picking by remember { mutableStateOf<Int?>(null) }
    val mode = tapMode(key)

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Edit key") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = key.label,
                    onValueChange = { onChange(key.copy(label = it.take(12))) },
                    label = { Text("Label (shown on the key)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Width")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WIDTHS.forEach { w ->
                        FilterChip(
                            selected = key.w == w,
                            onClick = { onChange(key.copy(w = w)) },
                            label = { Text(if (w % 1f == 0f) w.toInt().toString() else w.toString(), maxLines = 1) },
                        )
                    }
                }
                Text("When tapped")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == TapMode.DEFAULT,
                        onClick = { onChange(key.copy(text = null, action = null)) },
                        label = { Text("By label") },
                    )
                    FilterChip(
                        selected = mode == TapMode.TEXT,
                        onClick = { onChange(key.copy(text = key.text ?: key.label, action = null)) },
                        label = { Text("Type text") },
                    )
                    FilterChip(
                        selected = mode == TapMode.ACTION,
                        onClick = { picking = -1 },
                        label = { Text("Action") },
                    )
                }
                when (mode) {
                    TapMode.DEFAULT -> Text(
                        "Does what its label implies: a built-in key such as bksp, or the character itself.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TapMode.TEXT -> OutlinedTextField(
                        value = key.text ?: "",
                        onValueChange = { onChange(key.copy(text = it.take(200))) },
                        label = { Text("Text to type") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TapMode.ACTION -> OutlinedButton(onClick = { picking = -1 }) {
                        Text(ActionCatalog.nameOf(key.action ?: ""))
                    }
                }

                if (key.snippets) {
                    Text(
                        "Hold-popup: filled from the snippet pack chosen in Settings.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text("Hold-popup items (hold the key, slide, release)")
                    key.popup.forEachIndexed { i, item ->
                        PopupItemEditor(
                            item = item,
                            onChange = { n -> onChange(key.copy(popup = key.popup.toMutableList().also { it[i] = n })) },
                            onPickAction = { picking = i },
                            onRemove = { onChange(key.copy(popup = key.popup.filterIndexed { j, _ -> j != i })) },
                        )
                    }
                    if (key.popup.size < 8) {
                        TextButton(onClick = { onChange(key.copy(popup = key.popup + PopupItem("x", text = "x"))) }) {
                            Text("+ Add popup item")
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onMove(-1) }) { Text("◀ Move left") }
                    OutlinedButton(onClick = { onMove(1) }) { Text("Move right ▶") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done") } },
        dismissButton = {
            TextButton(onClick = onDelete) { Text("Delete key", color = MaterialTheme.colorScheme.error) }
        },
    )

    picking?.let { target ->
        ActionPicker(
            onPick = { id ->
                if (target == -1) {
                    onChange(key.copy(action = id, text = null))
                } else {
                    val old = key.popup[target]
                    val label = if (old.label == "x" || old.action != null) ActionCatalog.nameOf(id).take(6) else old.label
                    onChange(key.copy(popup = key.popup.toMutableList().also { it[target] = PopupItem(label, action = id) }))
                }
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun PopupItemEditor(
    item: PopupItem,
    onChange: (PopupItem) -> Unit,
    onPickAction: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = item.label,
                onValueChange = { onChange(item.copy(label = it.take(12))) },
                label = { Text("Label") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRemove) { Text("✕", color = MaterialTheme.colorScheme.error) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
                selected = item.action == null,
                onClick = { onChange(PopupItem(item.label, text = item.text ?: item.label)) },
                label = { Text("Type text") },
            )
            FilterChip(selected = item.action != null, onClick = onPickAction, label = { Text("Action") })
        }
        if (item.action == null) {
            OutlinedTextField(
                value = item.text ?: "",
                onValueChange = { onChange(item.copy(text = it.take(200))) },
                label = { Text("Text to type") },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            OutlinedButton(onClick = onPickAction) { Text(ActionCatalog.nameOf(item.action)) }
        }
    }
}

@Composable
private fun ActionPicker(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val matches = ActionCatalog.search(query)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose an action") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                    items(matches) { a ->
                        Text(
                            a.name,
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(a.id) }
                                .padding(vertical = 12.dp),
                        )
                    }
                    if (matches.isEmpty()) item { Text("No matching action", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
