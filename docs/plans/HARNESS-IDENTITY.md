# Harness identity and startup speed (2026-12-29)

The native client is a shared Blood template with a small per-server identity profile. Adapters and screens stay harness-agnostic; a profile only changes native art, motion and labels.

## Implemented in 0.0.5 preview

- `Server.theme` (u8) persisted in the Book JSON: `0` DeepSeek Harness, `1` Claude Code, `2` OpenCode. `Book.set_theme` stores a change; `CycleTheme` in the native Home bar cycles and saves it (button appears when the bar has room, e.g. normal text on a phone; narrow/large-text layouts hide it so nothing is cut).
- `core/identity.blood` draws all marks natively in Blood canvas, compiled into the binary (no runtime image/JS download):
  - **DSH:** quiet monochrome five-dot constellation with a slow hairline orbit while the screen is active.
  - **Claude Code:** original 10×10 warm-pixel companion (warm white/terracotta) with an orbiting caret while active; rests under reduced motion and when the breath sleeps.
  - **OpenCode:** geometric terminal frame with a mint prompt glyph and a thin rotating sweep while active.
- Motion uses the existing `Motion` breath/reduce-motion state; `Model.advance` keeps the icon breath active on the native Home while a native server is open. No per-frame JS, DOM or WebView; idle frames stop after the existing breath rest timer.
- Native Home already renders cache-first from SQLite before the network answers (0.0.4); identity marks are compiled constants, so theme switching and first native frame need no asset load or network.

## Next steps

- Preconnect/prewarm the active native server at app start on a worker (without blocking first frame), and preload cached rows into memory before opening native.
- Add profile preview in Sign-in/Connect screens and a proper settings sheet (theme + motion level + mascot on/off) rather than a cycle button.
- Adapter factory supplies the default profile id for future Claude Code/OpenCode adapters; branded assets require an originality/licensing note (these marks are original).
