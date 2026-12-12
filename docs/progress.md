# FlexKey — Progress Notes (for agents)

Read this first instead of re-exploring the repo. **Sealed features (must not break): see `AGENTS.md`.** Specs: `docs/spec.md`, `docs/requirements.md`, `docs/plan.md` (phases table). Do one phase at a time.

## Status
| Phase | Covers | State |
|---|---|---|
| 0 | FR-01 empty IME registered | done, verified on device |
| 1+2 | FR-02 layout JSON → 8 rows (top bar + R1–R7) | done, verified on device |
| 3 | FR-03 tap-on-release typing + highlight | done, built/installed; "hello" check reported by user pending |
| 4 | FR-04 shift, FR-05 bksp/enter/space/tab | done, built/installed; user device check pending |
| 5 | FR-20 pair keys `() [] {}` (`typePair` in FlexKeyService: commit open, then close with cursor pos 0) | done, built/installed; user device check pending |
| 6 | FR-06/07 esc/ctrl/alt (one-shot/lock like shift, `mods` map in service; ctrl/alt+char → real KeyEvent with meta), undo=Ctrl+Z, redo=Ctrl+Shift+Z, copy/paste=`performContextMenuAction`, `hide`=`requestHideSelf` | done, built/installed; user device check pending (Termux Ctrl+C) |
| 7 | GestureEngine (`gesture/GestureEngine.kt`, pure Kotlin, generic over key type, per-pointer PENDING→TYPE/CURSOR, emits `GestureEvent`s). User chose **no unit tests** (tests manually). | done |
| 8 | FR-10/16 horizontal cursor drag: slop = 0.5 key width, step = 18dp → DPAD L/R (`onCursorMove` in service), haptic CLOCK_TICK per step (no toggle yet), keys dimmed while dragging. View is multi-pointer already. Typing now fires if release is within slop even if finger left the key. | done, built/installed; user device check pending |
| 9 | FR-11/12 vertical drag (2×step → DPAD U/D); shift (once or locked) + drag sends arrows with SHIFT meta = select; one-shot shift cleared on `CursorEnd` (`onCursorEnd`). `GestureEvent.CursorMove(dx, dy)`. | done, built/installed; user device check pending |
| 10 | FR-14 bksp hold-repeat (view: 400 ms delay, 50 ms interval via `postDelayed`; stopped on Release, so drag past slop → cursor). FR-13 shift chord: while a finger holds shift, other finger's drag gets SHIFT meta (`onCursorMove(dx, dy, shiftHeld)`). `suppressTap` set in view: pointers whose up is turned into `engine.cancel` (bksp that repeated, shift used as chord). | done, built/installed; user device check pending |
| 10b | Cursor polish (user request). Engine now: fractional accumulators (`accX/accY`), drift absorption (horizontal motion eats vertical acc ×0.25/step, vertical eats horizontal ×0.5 → lines change only above ~27° slope), speed accel 1×→4× (0.3→1.5 dp/ms, EMA), `edgeTick()` (22dp edge zones, only toward the side the finger moved; view calls every 45 ms while `cursorActive`). `down/move` take event time. View: VIRTUAL_KEY haptic on CursorStart, "◀ cursor ▶"/"◀ select ▶" overlay. Covers phase 15's edge repeat; **word jump (Ctrl+arrow) replaced by acceleration** (works in all apps) — revisit at 15. Constants hardcoded; expose at phase 13. | done, built/installed; user device check pending |
| 10c | Focus-escape guard: an unused DPAD at text start/end moves focus out of the field. `atTextEdge` in service checks `getTextBefore/AfterCursor(1)` before each arrow; skipped for editors with no `getExtractedText` (Termux), checked once per field (`editorHasText`, reset in `onStartInput`). `onCursorMove` returns Boolean; view ticks haptic only if something was sent. Known gap: shrinking a backward selection with right-arrow when the selection end is at text end is blocked. | done, built/installed; user device check pending |
| 11 | TextOps + tests: wrap, skip, pair delete (FR-21..23) | **next** |

## Code map (`app/src/main/`)
- `java/com/flexkey/keyboard/ime/FlexKeyService.kt` — InputMethodService. `onKeyTap(key)` dispatches by `key.label`. Holds shift state (`ShiftState` OFF/ONCE/LOCKED; double-tap < 300 ms = lock; resets in `onStartInput`).
- `ime/KeyboardView.kt` — Canvas `View`. Fixed row height 40dp, each row fills the width (unit = width / sum of `w`). Multi-pointer touch fed to `GestureEngine`; applies its events (highlight, type, cursor), plus bksp repeat timers. Draws letters uppercase when shift active; shift key tinted by state.
- `ime/ShiftState.kt` — enum.
- `model/Layout.kt` — `Key(label, w)`, `Layout(name, rows)`. No `action` field yet.
- `layout/LayoutLoader.kt` — parses `assets/layouts/main.json` with `org.json`.
- `assets/layouts/main.json` — the layout; rows match spec §2. Labels double as action ids for now (`space`, `bksp`, `[]`...).

## Decisions / deviations from plan
- JSON via Android `org.json`, not kotlinx.serialization (AGP 9.0.0 built-in Kotlin; avoids plugin version mismatch). Revisit at phase 19 if needed.
- Behavior is keyed off `key.label` strings. Introduce `KeyAction` (spec §5) when phase 5/6 needs it.
- `enter` uses `sendDownUpKeyEvents(KEYCODE_ENTER)`; does not call `performEditorAction` (search/go fields won't trigger action).
- Typing cancels if the finger leaves the key before release (placeholder until GestureEngine, phase 7).
- Not done yet: multitouch (ph 10), bksp hold-repeat (ph 10), compact/height (ph 22), `esc/ctrl/alt/hide/compact/undo/redo/copy/paste` keys are drawn but inert (ph 6).

## Build / test on device
- Env: Windows, PowerShell. **Python is not installed** — don't use it for edits. adb: `C:\Users\Admin\AppData\Local\Android\Sdk\platform-tools\adb.exe` (on PATH).
- Phone: MEIZU Lucky 08, Android 14, serial `431QHFHF228LX`. A WSA emulator entry `127.0.0.1:58526` may also appear in `adb devices`; set `$env:ANDROID_SERIAL="431QHFHF228LX"` or pass `-s`.
- Install: `.\gradlew.bat installDebug -q` (from repo root).
- Select IME: `adb -s 431QHFHF228LX shell ime set com.flexkey.keyboard/.ime.FlexKeyService` (already enabled in settings).
- Logs: `adb -s 431QHFHF228LX logcat *:E`.
- Package: `com.flexkey.keyboard`. minSdk 26, compileSdk/targetSdk 36, AGP 9.0.0.

## Working style
- User prefers: do exactly the named phase, minimal diff, finish with "how to verify". Keep replies short.
- No git commits made yet (repo has no commits; spec/plan files staged as added/deleted oddly — ask before committing).
