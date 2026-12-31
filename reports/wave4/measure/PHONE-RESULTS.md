# M0 measurement tools on the phone — 2027-01-01

Xiaomi 2209116AG (`sweet`), Android 13, release-mode probe APKs from wave 4, 60 Hz (`miui_refresh_rate = 60`), font_scale 0.86. All runs are **provisional** under PERFORMANCE §7 because Agent Phone needed the phone on a cable and the phone was 44–45 °C (saver off, battery 100%). Not acceptance; one run each.

| Point | Command | Result | State |
| --- | --- | --- | --- |
| P-7 idle | `tools/measure/frames idle` on `calm` probe (Hub, Settings, session) | 0 frames, 0 ticks in 14.0 / 13.0 / 14.0 s windows | within target, provisional; Connect not run |
| P-3 tap | `tools/measure/frames tap --at 970 1541 --count 20 --back` on `needs_you` probe (Hub "Open session" row + Back) | finger up to present: median 23.5 ms / p95 34.0 / worst 62.6; Back: median 38.6 / p95 53.5 / worst 55.2 | within target, provisional; panel adds up to ~33 ms at 60 Hz |
| P-1 start | `tools/measure/start --runs 3` on `needs_you` probe | first frame median 1,533 ms / p95 1,591 / worst 1,591 (resolution 10 ms) | OVER 700 ms target (information only until M1) |
| P-9 size | `tools/measure/size` host | release 5,219,439; sample 5,342,319 (limit 6,000,000) | within target, host (D-129) |

P-5 scroll was not run with the probe; S-6b covers the D-33 shader question for now. Raw JSON reports: `reports/wave4/measure/phone/`.
