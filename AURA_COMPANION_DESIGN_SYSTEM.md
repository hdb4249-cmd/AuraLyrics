# 🌌 Aura Design System & Companion Environment Specification

This specification documents the complete design language, multi-color palette, color framing, eye-comfort background algorithms, and dynamic album art extraction rules used in **AuraLyrics**. Use this guide to build matching companion applications (e.g., Music Player, Lockscreen/AOD Widget, Desktop Remote, Smart Display, Wear OS controller).

---

## 1. Core Multi-Color Theme Tokens

The Aura ecosystem uses a four-point vibrant spectral gradient paired with deep obsidian/nocturnal foundations:

| Token Name | Hex Code | RGB | Purpose |
|---|---|---|---|
| **Aura Cyan** | `#00F2FE` | `rgb(0, 242, 254)` | Primary brand glow, leading edge of soundwaves |
| **Electric Blue** | `#4FACFE` | `rgb(79, 172, 254)` | Transition hue, secondary active indicators |
| **Neon Purple** | `#7F00FF` | `rgb(127, 0, 255)` | Core harmonic hue, frequency bars, depth |
| **Hot Magenta** | `#FF007F` | `rgb(255, 0, 127)` | Trailing accent, highlight pulses, crest waves |
| **Obsidian Void** | `#07090E` | `rgb(7, 9, 14)` | Absolute base nocturnal app background |
| **Midnight Surface** | `#0C101A` | `rgb(12, 16, 26)` | Card container base (70%–85% alpha) |
| **Glass Surface** | `#101726` | `rgb(16, 23, 38)` | Frosted glass cards and modal dialogs |

### Core Gradient Definitions (Jetpack Compose / CSS / Flutter)
* **Linear Frame Gradient:**
  `Brush.linearGradient(listOf(Color(0xFF00F2FE), Color(0xFF4FACFE), Color(0xFF7F00FF), Color(0xFFFF007F)))`
* **Sweep Frame Gradient (Circular Borders & Rings):**
  `Brush.sweepGradient(listOf(Color(0xFF00F2FE), Color(0xFF4FACFE), Color(0xFF7F00FF), Color(0xFFFF007F), Color(0xFF00F2FE)))`

---

## 2. Signature Color Framing Architecture

Every prominent UI component in the Aura ecosystem shares the **Color Framing** technique. Rather than a flat border, elements are framed by:
1. **Outer Ambient Aura:** A soft radial/round blur emitting 20%–35% alpha glow from behind the boundary.
2. **Spectral Gradient Stroke:** A 1.2.dp to 2.dp border stroke following the 4-point color spectrum.
3. **Obsidian Glass Interior:** Semi-translucent dark fill (`#0C101A` with 72%–88% alpha) with backdrop blur.

### Jetpack Compose Implementation
```kotlin
fun Modifier.auraColorFraming(
    strokeWidth: Dp = 1.5.dp,
    shape: Shape = RoundedCornerShape(16.dp),
    glowAlpha: Float = 0.35f,
    brush: Brush = Brush.linearGradient(
        listOf(Color(0xFF00F2FE), Color(0xFF4FACFE), Color(0xFF7F00FF), Color(0xFFFF007F))
    )
): Modifier = this
    .drawBehind {
        if (glowAlpha > 0f) {
            drawRoundRect(
                brush = brush,
                size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(24f, 24f),
                style = Stroke(width = strokeWidth.toPx() * 2.5f),
                alpha = glowAlpha
            )
        }
    }
    .border(BorderStroke(strokeWidth, brush), shape)
    .clip(shape)
```

---

## 3. Logo Color Framing & Geometry

The AuraLyrics logo mark consists of:
1. **Outer Multi-Color Framing Ring:** A continuous gradient stroke circle (`Stroke(width = w * 0.045f)`) rendered with `Brush.sweepGradient`.
2. **Left Harmonic Frequency Bars:** Horizontal cyan-to-blue bars (`#00F2FE` $\rightarrow$ `#4FACFE`).
3. **Right Dynamic Frequency Bars:** Horizontal purple-to-magenta bars (`#7F00FF` $\rightarrow$ `#FF007F`).
4. **Central Soundwave S-Curve:** A smooth cubic Bézier spline sweeping across all four spectral colors with round end caps.
5. **Typography Treatment:**
   * Word 1: **"Aura"** (Weight: Bold, Color: Pure White `#FFFFFF`)
   * Word 2: **"Lyrics"** (Weight: ExtraBold, Color: Aura Cyan `#00F2FE` or Gradient)

---

## 4. Dynamic Album Art Color Extraction with Eye-Strain Protection

### The Challenge
When users play songs whose album covers are predominantly white, bright yellow, or high-key pastel (e.g. Taylor Swift *1989*, Beatles *White Album*, Billie Eilish, synthpop releases), standard palette extractors extract high-luminance colors ($L > 0.45$). If rendered as the app background, it emits blinding glare in dimly lit rooms, causing severe eye strain.

### The Aura Eye-Comfort Algorithm
1. **Calculate Perceived Luminance (ITU-R BT.709):**
   $$L = 0.299 \cdot R + 0.587 \cdot G + 0.114 \cdot B$$
2. **Detect High-Glare Risk:**
   * If `dominantLuminance > 0.38` OR `vibrantLuminance > 0.45`, trigger **Eye-Comfort Protection Mode**.
3. **Select the Album's Darker Shade:**
   Instead of using the bright dominant color for backgrounds, inspect the album's dark swatches in strict priority:
   1. `palette.darkVibrantSwatch` (Rich, saturated dark tone)
   2. `palette.darkMutedSwatch` (Subtle, deep tonal dark shade)
   3. `palette.mutedSwatch` (Provided its luminance $\le 0.30$)
   4. **Algorithmic Dark Shade Derivation:** If the cover has no dark pixels (pure high-key photo), calculate the darker shade from the dominant hue:
      * Convert to HSV $(H, S, V)$.
      * Preserve $H$ (keeps the album's musical chromatic identity).
      * Enhance $S \ge 0.55$ (ensures deep saturation rather than muddy gray).
      * Clamp Value $V \in [0.12, 0.26]$ (deep, soothing jewel-tone dark shade).
4. **App Background Formula:**
   Never paint a solid color. Blend the album's darker shade into the **Obsidian Void** (`#07090E`):
   $$R_{bg} = \mathrm{clamp}(darkShade.R \times 0.14 + 0.02, 0.02, 0.16)$$
   $$G_{bg} = \mathrm{clamp}(darkShade.G \times 0.12 + 0.02, 0.02, 0.14)$$
   $$B_{bg} = \mathrm{clamp}(darkShade.B \times 0.16 + 0.03, 0.03, 0.18)$$
   This guarantees the background relative luminance remains strictly between **0.02 and 0.08**, perfect for night viewing and battery efficiency on OLED panels.
5. **Text & Lyric Contrast:**
   * Text highlights (`vibrantPrimary`, active lyric glow) are maintained at $V \in [0.80, 0.98]$ so that lyrics remain crisp and instantly readable against the deep, comfortable nocturnal background.

---

## 5. Summary Checklist for Companion Apps

When building your companion app (e.g., companion remote, car display, desktop HUD, watch app):
- [ ] Set root background to Obsidian Void (`#07090E`) tinted with 14% of the album's darker shade.
- [ ] Apply `auraColorFraming` to all player cards, album art thumbnails, and floating controls.
- [ ] Use the 4-color gradient (`Cyan` $\rightarrow$ `Blue` $\rightarrow$ `Purple` $\rightarrow$ `Magenta`) for primary active states and branding.
- [ ] Always run `calculateRelativeLuminance()` before assigning background tones to automatically engage darker-shade eye-comfort mode.
