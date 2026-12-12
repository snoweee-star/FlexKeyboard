# FlexKey — Requirements

Priority: **P1** = MVP, **P2** = speed-ups, **P3** = context/polish.
AC = acceptance criteria (verified manually on device or by `./gradlew test`).

## Functional

### Core input
| ID | P | Requirement | AC |
|---|---|---|---|
| FR-01 | P1 | Register as a system IME | Shows in Settings → Keyboards and can be enabled |
| FR-02 | P1 | Render layout from JSON | All 7 rows match spec §2; editing a label in JSON changes it after rebuild |
| FR-03 | P1 | Type on key release | Typing "hello" in Notes gives "hello" |
| FR-04 | P1 | Shift one-shot / lock | "Hello WORLD" can be typed with 1 tap + 1 double-tap |
| FR-05 | P1 | Backspace, Enter, Space, Tab | Delete, new line and tab work in Notes |
| FR-06 | P1 | Esc/Ctrl/Alt in top bar, one-shot/lock | Ctrl+C stops `sleep 100` in Termux |
| FR-07 | P1 | Action row: copy, paste, undo, redo | Copy + paste a selection works; undo works in an editor that supports Ctrl+Z |

### Cursor
| ID | P | Requirement | AC |
|---|---|---|---|
| FR-10 | P1 | Drag from any key moves the cursor; no key is typed | In "abcdef", dragging from `h` moves the cursor and adds no char |
| FR-11 | P1 | Vertical drag changes lines | Multi-line text: drag up/down moves between lines |
| FR-12 | P1 | Shift + drag selects | Text gets highlighted |
| FR-13 | P1 | Each pointer handled independently | Fast two-thumb typing loses no chars; drag while other thumb holds Shift works |
| FR-14 | P1 | Hold bksp repeats delete | Holding still deletes repeatedly; hold + drag moves the cursor instead |
| FR-15 | P2 | Fast drag jumps by word; finger at edge auto-repeats | Visible word jumps; holding at the edge keeps moving |
| FR-16 | P1 | Haptic per cursor step (toggle) | Tick felt on each step; none when disabled |

### Smart editing
| ID | P | Requirement | AC |
|---|---|---|---|
| FR-20 | P1 | Pair insert | `()` → cursor inside |
| FR-21 | P1 | Wrap selection | Select `abc`, tap `[]` → `[abc]` |
| FR-22 | P1 | Skip existing close char | Type `(` then `)` → only `()` |
| FR-23 | P1 | Delete empty pair | Bksp in `(|)` → empty |
| FR-24 | P1 | Auto-indent on Enter | After `if (x) {` + Enter → new line indented 1 level |
| FR-25 | P1 | Smart bksp in indent | One bksp removes one indent level |
| FR-26 | P2 | Operator popups (spec §7) | Hold `-` shows `->`; slide + release commits it; dragging before 300 ms moves the cursor |

### Productivity
| ID | P | Requirement | AC |
|---|---|---|---|
| FR-30 | P2 | Select word/line/all, duplicate line | Each works in Notes |
| FR-31 | P2 | Case convert selection | `user_name` → `userName` |
| FR-32 | P2 | Snippets with `$|` | `for` snippet puts the cursor at `$|` |
| FR-33 | P2 | Clipboard history (20, local) | 3 copies → 3 entries; none recorded in a password field |

### Context & customization
| ID | P | Requirement | AC |
|---|---|---|---|
| FR-40 | P3 | App profiles by package | Opening Termux loads the terminal layout |
| FR-41 | P2 | Settings: slop, step, haptic, height, indent, theme | Values persist across reboot and take effect |
| FR-42 | P2 | Import/export layout JSON | Export → edit a label → import → change shows |
| FR-43 | P2 | Key editor | Changing `#` to snippet `TODO:` works on the real keyboard |
| FR-44 | P2 | Reorder action row | Drag swap shows the new order |
| FR-45 | P3 | Top bar: switch layout, hide, compact | Each button does what it says |
| FR-46 | P3 | Themes + presets | Switching applies instantly |

## Non-functional
| ID | Requirement |
|---|---|
| NFR-01 | Key press → visual feedback < 16 ms; no dropped frames while dragging |
| NFR-02 | IME cold start < 300 ms on a mid-range device |
| NFR-03 | No network permission. No keystroke logging. Clipboard history stays local and is never recorded from password fields |
| NFR-04 | minSdk 26, targetSdk latest; portrait first |
| NFR-05 | Gesture engine and TextOps are Android-free Kotlin with ≥ 90% unit-test coverage |
| NFR-06 | Touch targets ≥ 40dp high at 100% height |
| NFR-07 | A bad layout JSON never crashes the IME: show an error and fall back to the built-in layout |
| NFR-08 | If a TextOps rule cannot read surrounding text, it falls back to plain input |
