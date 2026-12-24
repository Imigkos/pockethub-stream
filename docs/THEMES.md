# Themes

A theme is a whole look, not only colours. Each one is a `ConsoleLook` in `app/src/main/java/com/pockethub/launcher/ui/ConsoleTheme.kt`:

- **Palette**: background, surface, accent (focus), secondary (selection), glow, text colours and the backdrop drawn behind every page.
- **Type voice**: the typefaces and their scale (see below).
- **Corners**: rounded, pillowed, cut, square or pixel-stepped. Every panel, tile, button and dialog takes its shape from here.
- **Cursor**: how focus is drawn. This is the part you feel most on a controller.

Adding a theme is one enum entry at the end of `ConsoleTheme` in `data/HubSettings.kt` (settings store the name, so never reorder or rename), one `look(...)` entry, a title and a tagline, and a stream style in `res/values/stream_themes.xml` (mapped in `stream/StreamSkin.kt`). `ThemePaletteTest` fails if the colours don't meet the contrast rules below.

| Theme | Background | Surface | Accent (focus) | Secondary (selection) | Backdrop | Type | Corners | Cursor |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Midnight | `#0A1118` | `#18252E` | `#D3F779` | `#6FD8C4` | glow `#247569` | Signage | Rounded | Glow |
| Glacier | `#081326` | `#152A44` | `#88DFFF` | `#C4B5FF` | glow `#366CCF` | Signage | Rounded | Glow |
| Ember | `#1B0E14` | `#34202A` | `#FFBB80` | `#FF8BA0` | glow `#B63F53` | Signage | Rounded | Glow |
| AMOLED | `#000000` | `#141416` | `#F3F1EC` | `#9C8CFF` | none | Signage | Rounded | Glow |
| Neon | `#0E0620` | `#1F1038` | `#FF4FB4` | `#3CE8F0` | synthwave grid | Arcade | Cut | Glow |
| Phosphor | `#030B06` | `#0C1E13` | `#45FF8A` | `#FFC53D` | scanlines, vignette | Terminal | Square | Invert |
| Dot Matrix | `#C9D3A3` | `#B2BE85` | `#1F3A12` | `#8B2C5A` | LCD pixel grid | LCD | Pixel | Block |
| Paper | `#F4F1EA` | `#FFFFFF` | `#2F5BEA` | `#C24414` | glow `#B8C8FF` | Signage | Square | Ink |
| Sakura | `#1C1018` | `#30202A` | `#FFB3D1` | `#9FE6C9` | bokeh | Soft | Pillowed | Glow |
| Moss | `#0B130D` | `#1A281D` | `#EED67A` | `#8ED47F` | glow `#2E6A3A` | Signage | Rounded | Glow |
| Abyss | `#021420` | `#0A2A3D` | `#5CF2DF` | `#FFCF6B` | waves | Signage | Rounded | Glow |
| Sunset | `#1D0E26` | `#32193F` | `#FFC76B` | `#FF6E95` | striped sun | Arcade | Rounded | Glow |
| Crimson | `#0F0A0B` | `#221718` | `#FF4A5A` | `#F2E3C6` | diagonal stripes | Arcade | Cut | Brackets |
| Grape | `#150F26` | `#261C42` | `#D6C8FF` | `#FFD36E` | bokeh | Soft | Pillowed | Glow |
| Mocha | `#17110D` | `#2A201A` | `#F2C894` | `#9ED0B5` | glow `#7A4A2A` | Soft | Pillowed | Ink |
| Volt | `#0C0C0E` | `#1C1C21` | `#F8E71C` | `#2EE6FF` | diagonal stripes | Arcade | Cut | Brackets |
| Prism | `#0B0B12` | `#181824` | `#8EF6FF` | `#FF8AD8` | prism light beams | Arcade | Cut | Prism |
| Blueprint | `#0F3460` | `#184479` | `#FFE27A` | `#9FE7FF` | drafting grid, rings | Signage | Square | Brackets |
| Cartridge | `#D8D5CE` | `#ECEAE5` | `#4B2A86` | `#B3263F` | speaker grille | Soft | Pillowed | Ink |
| Aurora | `#060C16` | `#111D2C` | `#C3A8FF` | `#74F0BE` | northern lights, stars | Signage | Rounded | Glow |
| Wolf School | `#0A0B0D` | `#1A1C20` | `#FF4D4D` | `#C7CDD6` | smoke, ember, ash (until its artwork is downloaded) | Chronicle | Cut | Glow |
| Seaside Town | `#EAF5FC` | `#FFFFFF` | `#C62F2F` | `#0B6E80` | summer sky, clouds, gulls, sea glints | Adventure | Bubble | Pointer |
| Night City | `#090B0C` | `#14181A` | `#FCEE0A` | `#00E5F0` | towers, lit windows, rain, glitch bars | Netrunner | Chamfer | Glitch |
| The One Ring | `#0E0C0B` | `#1C1815` | `#F0B84E` | `#FF7B2E` | ember-lit fissures, sparks, smoke, a faint gold ring | Elvish | Arch | Inscription |
| Hallownest | `#060A17` | `#0F1830` | `#F2F6FF` | `#8EC2FF` | light shaft, dark trunks, undergrowth, glowing motes | Hallowed | Shell | Soul |

Backdrops are drawn by `drawBackdrop` (`ConsoleBackdrops.kt`) only when no background image is set.

## Theme artwork and the theme store

Settings › Appearance › Choose theme is the only theme picker. Built-in themes apply at once and can sit over the custom background (Background artwork). Pictures are locked to game themes: a game theme shows only its own picture, never the custom background, and built-in themes never show a theme picture. Pictures are static, so they cost nothing once a theme has settled.

Game themes (`StoreThemes` in `ConsoleTheme.kt`: Wolf School, Seaside Town, Night City, The One Ring, Hallownest) are built around a picture that never ships in the app or this repository: it lives on hserver's home service (`data/themes/<THEME>/`, see [bridge/README.md](../bridge/README.md#theme-store)). Settings › Appearance › Choose theme lists every theme drawn in its own look; picking a card only previews it (for a game theme with hserver's thumbnail), and the preview's Apply or Download & apply downloads the full picture into `wallpaper/themes/<THEME>` and applies the theme only once it is saved. Without its picture (hserver out of reach) a game theme can't be applied; deleting the applied theme's picture (X) switches to Midnight. Its drawn backdrop only shows in the store's preview and while the picture loads. The look itself (palette, voice, corners, cursor, sounds) is in the app, so a new game theme needs an app release plus its folder on hserver.

## Sounds

Each look names a sound set (`SoundSet`): focus tick, select, back, page, ready and error. Standard is the soft default; Steel (Wolf School) rings like a blade, Seaside chimes, Night City clicks and glitches, Ring strikes gold and plays a harp, Hallownest chimes echo as in a cavern. All are synthesised for PocketHub (`res/raw`).

## Type voices

| Voice | Faces | Used by |
| --- | --- | --- |
| Signage | Barlow Condensed for titles, Barlow for text | most themes |
| Arcade | Barlow Condensed bold, wider tracking | Neon, Sunset, Crimson, Volt, Prism |
| Soft | Nunito, rounded and friendly | Sakura, Grape, Mocha, Cartridge |
| Terminal | VT323 for titles, monospace for text | Phosphor |
| LCD | Pixelify Sans for titles, monospace for text | Dot Matrix |
| Chronicle | Cinzel capitals for titles, Barlow for text | Wolf School |
| Adventure | Fredoka for titles, labels and numbers, Nunito for text | Seaside Town |
| Netrunner | Rajdhani throughout, open tracking | Night City |
| Elvish | Uncial Antiqua for titles, EB Garamond for text | The One Ring |
| Hallowed | Cormorant SC for titles and labels, Cormorant Garamond for text | Hallownest |

Tracking is always set in `em`. Home's bays interpolate between text styles as they open, and Compose cannot interpolate `sp` with `em`.

## Cursors

- **Glow**: a soft halo and a crisp ring in the accent, and the tile grows a little.
- **Brackets**: four crop marks that close in on the target.
- **Prism**: a ring that runs through every hue and turns once when focus lands.
- **Invert**: the focused element fills with the accent and its text flips to the background colour.
- **Block**: a hard offset shadow block, like a sprite on an LCD.
- **Ink**: a thin outline and a lift with a real shadow, like paper on a desk.
- **Pointer**: a thick rounded outline and a bobbing arrow at its left, like a handheld adventure's menu.
- **Glitch**: a hard frame that jumps in with cyan and red ghosts, then holds with a scan bar at its left.
- **Inscription**: a band of heated gold whose script writes itself along the top and bottom edges as focus lands.
- **Soul**: a pale ring of soul-light with curling hooks at either side and motes drifting up around it.

Growth is capped at 12 dp on the longest edge, so large cards never push into their neighbours. Every cursor keeps a visible ring, so focus never depends on colour alone.

## Rules

- **Accent** is where you are: the cursor, the focus wash, the Play button. In code: `Console.palette.accent`.
- **Secondary** is what is chosen: the selected theme, filters, the settings section, the pinned star, progress, charging and the toast outline. In code: `Console.palette.secondary`.
- Both must read on the background and on the surface (accent at least 4.5:1, secondary at least 3:1; body text at least 7:1). Text on a filled accent or secondary uses the background colour.
- Light themes set `light = true` for a light Material scheme; their accent must be dark enough to be used as text.
- `mono = true` switches text to monospace (the Terminal and LCD voices do this).
- AMOLED keeps the backdrop pure black (no glow canvas is drawn) so only content lights pixels.
- Theme changes crossfade over 280 ms. With reduced motion they switch instantly, and focus sheens and the launch screen's growing cover are skipped.

## Fonts

The bundled fonts are under the SIL Open Font License 1.1 (https://openfontlicense.org). Each TTF in `app/src/main/res/font/` carries its copyright and licence in its name table.

- Barlow and Barlow Condensed: Copyright 2017 The Barlow Project Authors (https://github.com/jpt/barlow)
- Nunito: Copyright 2014 The Nunito Project Authors (https://github.com/googlefonts/nunito)
- Pixelify Sans: Copyright 2021 The Pixelify Sans Project Authors (https://github.com/eifetx/Pixelify-Sans)
- VT323: Copyright 2011, The VT323 Project Authors
- Cinzel: Copyright 2020 The Cinzel Project Authors (https://github.com/NDISCOVER/Cinzel)
- Fredoka: Copyright 2016 The Fredoka Project Authors (https://github.com/hafontia/Fredoka-One); static instances of the variable font
- Rajdhani: Copyright 2014 Indian Type Foundry; subset to Latin
- Uncial Antiqua: Copyright (c) 2011 Brian J. Bonislawsky DBA Astigmatic (AOETI), Reserved Font Name "Uncial Antiqua"; subset to Latin
- EB Garamond: Copyright 2017 The EB Garamond Project Authors (https://github.com/octaviopardo/EBGaramond12); static instances, subset to Latin
- Cormorant SC and Cormorant Garamond: Copyright 2015 The Cormorant Project Authors (https://github.com/CatharsisFonts/Cormorant); static instances, subset to Latin
