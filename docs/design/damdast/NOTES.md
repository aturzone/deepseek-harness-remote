# DamDast design reference (from Atur's old project)

Source archive `DamDast_intro_workspace.zip` (screens in `docs/design/damdast/`, landing page HTML, `src/scene.js`, fonts `y400/y600/y700.woff2`). Original material is reference only; all native app code/art must be original Blood.

## Visual language extracted from DeskTool.png / ToolPage.png / BuildResult.png
- Warm paper background (`#F5F4EF`/`#FAF9F5`), white squircle cards with soft radius and hairline/elevation, generous spacing.
- Right-side pill navigation with small monochrome line icons; active row as light rounded pill; mint/bright teal accent (`#16C79A`/`#10B981` range) for primary action and active markers; ink near-black `#1F1E1D`, muted grey `#6B6A68`, secondary surfaces `#F3F4F6`/`#E5E7EB`.
- Rounded Persian typography (Yekan-like weights 400/600/700); numbers bold and tabular; RTL friendly.
- Data widgets: donut/ring chart with thick round segments + bold center percentage; compact bar chart; list rows separated by generous whitespace; pill chips for time ranges/search.
- Shapes: consistently curved-square (squircle) cards/buttons/tiles of modular sizes that tile together; nested squircle groups; icon tiles with simple glyphs; no sharp corners; small circular icon buttons.

## Use in DSH Remote native Blood template
- Shared squircle widget kit: combinable server tiles, summary ring, workspace/session cards, harness widget cards, pill chips, soft cards.
- Support a selectable **DamDast (paper/mint)** appearance alongside current DSH dark (harness themes stay per-server); every palette must pass existing contrast/lint tests.
- Keep all art native Blood canvas/vector (no web assets/JS). Fonts: use system font unless custom font wiring is simple and safe.
