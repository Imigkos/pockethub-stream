# Themes

Themes live in `app/src/main/java/com/pockethub/launcher/ui/ConsoleTheme.kt`. Each one is a `ConsolePalette`; adding a theme is one enum entry in `HubSettings.kt` and one palette line.

| Theme | Background | Surface | Accent (focus) | Secondary (selection) | Backdrop glow |
| --- | --- | --- | --- | --- | --- |
| Midnight | `#0A1118` | `#18252E` | `#D3F779` | `#6FD8C4` | `#247569` |
| Glacier | `#081326` | `#152A44` | `#88DFFF` | `#C4B5FF` | `#366CCF` |
| Ember | `#1B0E14` | `#34202A` | `#FFBB80` | `#FF8BA0` | `#B63F53` |
| AMOLED | `#000000` | `#141416` | `#F3F1EC` | `#9C8CFF` | none |

## Rules

- **Accent** is where you are: focus rings, the focus wash, the Play button. In code: `Lime`.
- **Secondary** is what is chosen: selected theme, filters, the settings category, the pinned star, progress, charging, and the toast outline. In code: `Second`.
- Both must read on the background and on the surface. Text on a filled accent or secondary uses the background colour.
- AMOLED keeps the backdrop pure black (no glow canvas is drawn) so only content lights pixels.
- Theme changes crossfade over 280 ms. With reduced motion they switch instantly.
