# Themes

Themes live in `app/src/main/java/com/pockethub/launcher/ui/ConsoleTheme.kt`. Each one is a `ConsolePalette`; adding a theme is one enum entry at the end of `ConsoleTheme` in `HubSettings.kt` (settings store the name, so never reorder or rename), one palette line and one tagline. `ThemePaletteTest` fails if its colours don't meet the contrast rules below.

| Theme | Background | Surface | Accent (focus) | Secondary (selection) | Backdrop | Notes |
| --- | --- | --- | --- | --- | --- | --- |
| Midnight | `#0A1118` | `#18252E` | `#D3F779` | `#6FD8C4` | glow `#247569` | default |
| Glacier | `#081326` | `#152A44` | `#88DFFF` | `#C4B5FF` | glow `#366CCF` | |
| Ember | `#1B0E14` | `#34202A` | `#FFBB80` | `#FF8BA0` | glow `#B63F53` | |
| AMOLED | `#000000` | `#141416` | `#F3F1EC` | `#9C8CFF` | none | pure black |
| Neon | `#0E0620` | `#1F1038` | `#FF4FB4` | `#3CE8F0` | synthwave grid | |
| Phosphor | `#030B06` | `#0C1E13` | `#45FF8A` | `#FFC53D` | scanlines, vignette | monospace |
| Dot Matrix | `#C9D3A3` | `#B2BE85` | `#1F3A12` | `#8B2C5A` | LCD pixel grid | light, monospace |
| Paper | `#F4F1EA` | `#FFFFFF` | `#2F5BEA` | `#C24414` | glow `#B8C8FF` | light |
| Sakura | `#1C1018` | `#30202A` | `#FFB3D1` | `#9FE6C9` | bokeh | |
| Moss | `#0B130D` | `#1A281D` | `#EED67A` | `#8ED47F` | glow `#2E6A3A` | |
| Abyss | `#021420` | `#0A2A3D` | `#5CF2DF` | `#FFCF6B` | waves | |
| Sunset | `#1D0E26` | `#32193F` | `#FFC76B` | `#FF6E95` | striped sun | |
| Crimson | `#0F0A0B` | `#221718` | `#FF4A5A` | `#F2E3C6` | glow `#8E1F2B` | warning is amber, not red |
| Grape | `#150F26` | `#261C42` | `#D6C8FF` | `#FFD36E` | bokeh | |
| Mocha | `#17110D` | `#2A201A` | `#F2C894` | `#9ED0B5` | glow `#7A4A2A` | |
| Volt | `#0C0C0E` | `#1C1C21` | `#F8E71C` | `#2EE6FF` | diagonal stripes | |

Backdrops are drawn by `drawBackdrop` only when no background image is set. They are static, so they cost nothing once a theme has settled.

## Rules

- **Accent** is where you are: focus rings, the focus wash, the Play button. In code: `Lime`.
- **Secondary** is what is chosen: selected theme, filters, the settings category, the pinned star, progress, charging, and the toast outline. In code: `Second`.
- Both must read on the background and on the surface (accent at least 4.5:1, secondary at least 3:1; body text at least 7:1). Text on a filled accent or secondary uses the background colour.
- Light themes set `light = true` for a light Material scheme; their accent must be dark enough to be used as text.
- `mono = true` switches every text style to monospace.
- AMOLED keeps the backdrop pure black (no glow canvas is drawn) so only content lights pixels.
- Theme changes crossfade over 280 ms. With reduced motion they switch instantly.
