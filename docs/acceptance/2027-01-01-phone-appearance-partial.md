# Phone appearance checks — partial — 2027-01-01

On Xiaomi 2209116AG (`sweet`), Android 13, release `0.0.15` (built 11:25) installed with cleared data:

- Fresh install (system UI night mode set via settings): **dark** (background rgb 12,12,12). Pass for the "new install is dark" criterion.
- Tap Settings → Appearance → Light: **applies immediately** (rgb 251,251,251) without restart. **Survives force-stop/start** (light again). Pass.
- Appearance → System selected (screenshot shows System chip selected). Changing `secure ui_night_mode` and MIUI `system dark_mode_enable` via settings did not change the app's resolved theme live or on restart in this run; need a real system theme toggle by hand (or UI quick settings) to verify System live-follow. **Open.**
- Accent: Settings shows Colour per mode (Dark/Light) and a palette; only default neutral seen; custom accent per mode, live apply, survive restart and reset **not tested**. Open.
- Locale, widget, password, etc. unchanged.

Phone restored: `dark_mode_enable 0`, `ui_night_mode` deleted, font scale 0.86, refresh 60, app data cleared/reinstalled later with final release.

Evidence: `reports/wave10/theme-qa/1-fresh-dark.png`, `2-light-immediate.png`, `3-light-after-restart.png`, `13-settings.png`, `14-after-dark-colour.png`.
