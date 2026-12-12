# AGENTS.md — FlexKey

Read `docs/progress.md` first (status, code map, build/test). Specs: `docs/spec.md`, `docs/requirements.md`, `docs/plan.md`.
Do one phase at a time, minimal diff, finish with "how to verify".

## 🔒 Sealed features — do not remove or change behavior

These work and match the spec. When you refactor (e.g. introduce `KeyAction`, settings, profiles),
**every contract below must still hold afterwards**. You may move code or make values configurable,
but keep the defaults and behavior. If a task seems to require breaking one, stop and ask the user.

Before finishing any phase, re-check this list against your diff.

### S1. IME + layout (FR-01, FR-02)
- `FlexKeyService` is the registered IME (`com.flexkey.keyboard/.ime.FlexKeyService`).
- Layout comes from `assets/layouts/main.json` via `LayoutLoader`; top bar + R1–R7 as in spec §2.
- Each row fills the full width (unit = width / sum of `w`); row height 40dp.

### S2. Typing (FR-03, FR-04, FR-05)
- **Typing happens on finger UP, never on DOWN.** Pressed key is highlighted.
- A tap still types if the finger slid off the key but stayed within slop.
- Shift: tap = one-shot, double-tap (< 300 ms) = lock, tap again = off. Letters drawn uppercase when shift is on. Modifiers reset in `onStartInput`.
- `bksp` = KEYCODE_DEL, `enter` = KEYCODE_ENTER, `space` / `tab` commit text.

### S3. Pairs (FR-20)
- `()` `[]` `{}` commit open + close and leave the cursor between them (`typePair`, batch edit).

### S4. Modifiers + action keys (FR-06, FR-07)
- Ctrl/Alt: same one-shot/lock rules as shift (`mods` map). Ctrl/Alt + char → real `KeyEvent` with meta state (Termux Ctrl+C must work). Don't replace with `commitText`.
- `undo` = Ctrl+Z, `redo` = Ctrl+Shift+Z, `copy`/`paste` = `performContextMenuAction`, `hide` = `requestHideSelf`, `esc` = KEYCODE_ESCAPE.
- One-shot modifiers clear after the next non-modifier key; locked ones stay.

### S5. GestureEngine (`gesture/GestureEngine.kt`)
- **Pure Kotlin — must not import `android.*`.** Generic over key type; emits `GestureEvent`s; the view applies them.
- Per-pointer state: `PENDING → TYPE` (up) or `CURSOR` (moved > slop). Each pointer is independent (multitouch).
- Slop = 0.5 × pressed key width. Step = 18dp horizontal, 2 × step vertical.

### S6. Cursor drag — the most important feature (FR-10, FR-11, FR-12, FR-15 part, FR-16)
Do not simplify these away:
- Drag past slop → cursor mode: the key is cancelled (nothing typed), keys dimmed, overlay "◀ cursor ▶" / "◀ select ▶", haptic VIRTUAL_KEY on start.
- Horizontal steps → DPAD L/R, vertical steps → DPAD U/D. Haptic CLOCK_TICK per step that actually moved.
- **Fractional accumulation** (`accX`/`accY`): no sub-step movement is lost.
- **Drift absorption**: horizontal motion absorbs vertical (×0.25 per step), vertical absorbs horizontal (×0.5), so slanted horizontal drags don't change line.
- **Speed acceleration** 1× → 4× (ramp 0.3 → 1.5 dp/ms, smoothed). Slow drags stay 1 char/step.
- **Edge auto-repeat**: finger in the 22dp left/right edge zone keeps moving the cursor (every 45 ms), only toward the side the finger moved to. Driven by `engine.edgeTick()` from the view's `edgeRepeat` runnable.
- **Focus-escape guard** (`atTextEdge` in service): never send an arrow when there is no text in that direction; otherwise Android moves focus out of the editor. Skipped for editors without `getExtractedText` (Termux). `onCursorMove` returns whether anything was sent.
- Selection: shift active (once/locked) **or held by another finger** → arrows sent with SHIFT meta. One-shot shift clears on `CursorEnd`. A shift held as a chord does not toggle on release.

### S7. Backspace repeat (FR-14)
- Hold bksp still → repeat after 400 ms, every 50 ms. Release after repeating does **not** delete one extra.
- Hold bksp + drag past slop → repeat stops, cursor mode instead.
- Mechanism: `suppressTap` in `KeyboardView` turns the pointer's up into `engine.cancel`. Shares this with the shift chord (S6).

## Rules
- `gesture/` and (future) `textops/` must not import `android.*`.
- Env: Windows + PowerShell; Python is not installed. Build/install: `.\gradlew.bat installDebug -q`. Device serial in `docs/progress.md`.
- No git commits unless the user asks.
- When you finish a phase: update `docs/progress.md`. When the user confirms a feature works on device, add it here as a sealed item.
