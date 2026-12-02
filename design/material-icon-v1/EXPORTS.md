# FluidCapsule Launcher Icon (Material 3 Expressive · Option B1)

- Selected design direction: Option B1 (Material 3 Expressive pastel tonal container + sculpted S-curve capsule + detached warm coral orb)
- Production adaptive foreground: `../../app/src/main/res/drawable/ic_launcher_foreground.xml` (108×108 Android `<vector>`)
- Production monochrome: `../../app/src/main/res/drawable/ic_launcher_monochrome.xml` (108×108 Android `<vector>`)
- Adaptive background: `#E8EDFF` (`@color/ic_launcher_background`)
- Standalone README preview: `icon-fluidcapsule-b1-preview.png` (512 × 512 RGBA squircle crop)
- Visual verification sheet: `b1-vector-verification.png`
- Canvas & safe zone: 108 × 108 dp viewport; all foreground geometry fits strictly inside the central 66 dp adaptive safe circle (`r <= 29 dp` around `(54, 54)`).
- Palette:
  - Background tile: `#E8EDFF` (soft lavender-blue)
  - Upper capsule lobe: `#86B0FF` (periwinkle-sky)
  - Fluid S-curve wave: `#264EFF` (cobalt-indigo) with soft `#5B86FF` transition edge
  - Live indicator orb: `#FF7849` (warm coral-tangerine)
