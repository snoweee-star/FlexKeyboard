# FlexKey — Spec

Android keyboard (IME) for coding on a phone. Inspired by Unexpected Keyboard. Core ideas: drag from any key to move the cursor, coding-aware editing, easy key customization.

## 1. Goals / Non-goals
**Goals**
- Type code fast without switching layouts (symbols, numbers and modifiers always visible).
- Move the cursor and select text precisely with one finger, starting from any key.
- Customize keys and action rows without editing code.

**Non-goals (v1)**
- Autocorrect, word suggestions, swipe typing, emoji, voice input, cloud sync.

## 2. Layout (`main`)
Width in units (default 1). Labels use a monospace font.

| Row | Keys |
|---|---|
| Top bar | `esc` `ctrl` `alt` · layout name `main ▾` · `hide` `compact` |
| R1 | `! % * - [] + " < > / {}` |
| R2 | `1 2 3 4 5 6 7 8 9 0 =` |
| R3 | `q w e r t y u i o p` |
| R4 | `a s d f g h j k l ()` |
| R5 | `shift:1.5` `z x c v b n m` `bksp:1.5` |
| R6 | `tab:1.5` `_ :` `space:3` `, .` `enter:1.5` |
| R7 | `undo:2 redo:2 #:2 copy:2 paste:2` |

- Compact mode hides R1 and R7.
- Keyboard height is adjustable (60–140%).

## 3. Gestures (per pointer, multitouch)
States: `PENDING → TYPE | CURSOR | POPUP`.

| Input | Result |
|---|---|
| Down | `PENDING`; highlight key |
| Move > `slop` (default 0.5 key width) before popup | `CURSOR`; cancel key; dim keys |
| Hold still ≥ 300 ms (key has popup) | `POPUP`; slide to choose, release to commit |
| Up while `PENDING` | type key (typing happens on UP, not DOWN) |
| `CURSOR` move | each `step` px (default 18dp) horizontally → DPAD L/R; each 2×`step` vertically → DPAD U/D |
| `CURSOR` + fast drag | jump by word (Ctrl+arrow) |
| `CURSOR` + finger at keyboard edge | cursor repeats continuously |
| `CURSOR` + Shift active | extend selection |
| Hold `bksp` without moving | repeat delete |

Haptic tick on each cursor step (toggleable).

## 4. Modifiers
- Shift / Ctrl / Alt: tap = one-shot, double-tap = lock, tap again = off.
- Active modifiers are highlighted.
- Ctrl/Alt combos are sent as `KeyEvent` with meta state (e.g. Ctrl+C in Termux).

## 5. Actions (`KeyAction`, sealed)
`Char(c)`, `Pair(open, close)`, `KeyCode(code, meta)`, `Modifier(type)`, `Text(s)`, `Snippet(template)`, `Macro(list)`, `SwitchLayout(name)`, `Clipboard(op)`, `Select(scope)`, `CaseConvert(style)`.

- copy/paste → `performContextMenuAction`.
- undo/redo → Ctrl+Z / Ctrl+Shift+Z.

## 6. Smart editing (`TextOps`, pure Kotlin)
Each rule can be turned on or off per app profile.

| Rule | Behavior |
|---|---|
| Pair insert | `()` → `(|)` |
| Wrap | with a selection, a pair key wraps it: `abc` → `[abc]` |
| Skip close | typing `)` when the next char is `)` moves past it |
| Pair delete | bksp inside `(|)` deletes both |
| Auto-indent | Enter copies the current line's leading whitespace; adds one level after `{ ( [ :` |
| Smart bksp | inside leading whitespace, deletes one indent level |
| Indent unit | 2 spaces / 4 spaces / tab |

These rules read surrounding text with `getTextBeforeCursor` / `getTextAfterCursor`. If an app returns nothing, the rule is skipped silently.

## 7. Operator popups (default)
| Key | Popup |
|---|---|
| `-` | `->` `--` `-=` |
| `=` | `=>` `==` `===` |
| `!` | `!=` `!==` |
| `<` | `<=` `<<` `</` |
| `>` | `>=` `>>` |
| `/` | `//` `/* */` |
| `+` | `++` `+=` |
| `*` | `**` `*=` |
| `&` (popup on `7`) | `&&` |
| `|` (popup on `\`) | `||` `|>` |

## 8. Productivity
- **Select**: word, line, all; duplicate line.
- **Case convert** (selection): camelCase, snake_case, kebab-case, UPPER.
- **Snippets**: the template uses `$|` to mark where the cursor goes. Packs: JS/TS, Java, Kotlin, Python.
- **Clipboard history**: local only, max 20 items, "clear all" button. Nothing is recorded when the field is a password (`inputType`).

## 9. App profiles
Picked by `EditorInfo.packageName`.

| Profile | Apps | Layout | TextOps |
|---|---|---|---|
| terminal | Termux | adds `\| ~ $` and arrow keys | off |
| code | Acode, code editors | main | on (auto-indent off if the editor already indents) |
| default | others | main | pairs only |

## 10. Customization
- **Layout storage**: layouts are stored as JSON, and can be imported/exported.
- **Editor**: tap a key in the preview, choose a slot (center or popup item), then choose an action from a searchable list.
- **Action row**: add, remove, and drag to reorder.
- **Presets**: Dev, Terminal, Vim, Markdown.

## 11. Settings
`slop`, `step`, haptic, height, indent unit, theme (dark/light), per-app profile overrides.

## 12. Data model (JSON)
```json
{ "name": "main",
  "rows": [[{"label":"-","action":{"type":"char","c":"-"},
             "popup":[{"type":"text","s":"->"}],"w":1}]] }
```

## 13. Later
Vietnamese Telex toggle, landscape split layout, macro recording.
