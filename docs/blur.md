<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Blur

How Docucraft frosts, haloes and defocuses. Read this before adding a surface that floats over
scrolling content, a floating button or menu, or anything that should go out of focus.

Material has no blur tokens, so `DocucraftBlurDefaults`
(`core/designsystem/.../theme/DocucraftBlurDefaults.kt`) stands in for elevation wherever a surface
floats over content that moves beneath it. The surface keeps its Material color role, only
translucent, and shadows remain only where the blur cannot be drawn.

[Haze](https://github.com/chrisbanes/haze) does the frosting and the halo. It is an `implementation`
dependency of `:core:designsystem`, of `:library:ui` and, through `docucraft.android.feature`, of
every feature. Features therefore record their content with Haze's own `rememberHazeState` and
`Modifier.hazeSource`, and pass the `HazeState` to the app's modifiers. Drawing a blur always goes
through `frosted` and `blurHalo`, never through Haze's modifiers directly.

## APIs

| API | Engine | Purpose and key rule |
|---|---|---|
| `Modifier.hazeSource(state)` | Haze | Records the content that scrolls beneath floating surfaces. It is a sibling of what frosts it, never an ancestor. |
| `Modifier.frosted(state, style, shape)` | Haze | Frosts a surface over what `state` records. Pass `DocucraftBlurDefaults.surfaceStyle(containerColor)` with the color role the surface would have had as a solid, and make the surface's own container transparent with no shadow. |
| `Modifier.blurHalo(state, shape, spread, strength, reserveSpace)` | Haze, with a `RuntimeShader` | Lifts a floating element by softening the content around it, instead of a shadow. Does nothing where `isHaloSupported` is false. |
| `HaloDropdownMenuPopup` | Haze | A dropdown menu with a halo. A popup's window ends at its content, so the halo takes room inside it. |
| `FrostedMenuGroup` | Haze | A menu group frosted over the list it opened from. It casts Material's shadow only where there is no halo. |
| `FrostedLargeTopAppBar` | Haze | The app bar of every screen with a scrolling list. It is frosted over the list once the content scrolls beneath it. |
| `Modifier.blur` with `BlurRadiusSpec` | Compose 1.13 | Takes content itself out of focus, with a radius that may vary across the layer (`BlurRadiusSpec.verticalGradient`). |
| `Modifier.outOfFocusBehindOverlay(overlayShowing)` | `Modifier.blur` | Blurs what is behind a sheet or a dialog destination as it opens (`:core:navigation`, applied by `DocucraftNavDisplay`). |

Parameter documentation is in `DocucraftBlurDefaults.kt`, `BlurHalo.kt` and the components' KDoc.
Home's app bar, search bar and sort menu, the search field, the viewer's top bar and floating
toolbar, and the review of a scan are the places to copy from.

## Tokens (`DocucraftBlurDefaults`)

| Token | Value | Use |
|---|---|---|
| `SurfaceRadius` | `24.dp` | Blur behind a frosted surface: enough that text beneath cannot be read, not so much that its colors turn to mud. |
| `BehindOverlayRadius` | `12.dp` | The screen behind a sheet or a dialog: out of focus but still recognizable. |
| `BehindTitleRadius` | `16.dp` | A recent document's thumbnail at its bottom edge, under its title. |
| `HaloSpread` | `32.dp` | How far a halo reaches past its element. Wider than the shadow it replaces, because a blur only shows over detail. |
| `MenuHaloSpread` | `36.dp` | A menu's halo, wider because a menu opens over more of the content. |
| `HaloRadius` | `12.dp` | The halo's blur at the element's edge, easing to none at the end of the spread. |
| `haloDrop(spread)`, `haloMargin(spread)` | a quarter of the spread, and spread plus drop | How much further below than above the halo reaches, and the room it needs on every side. |
| Container opacity | `0.76` for a light container, `0.82` for a dark one | The container color over the blur. A dark container needs more because light content shows through it more. |

Noise and the halo's veil (`0.18`) are internal to the defaults and not read by screens.

## Fallbacks

There is no blur setting and no capability level. Each modifier checks what it needs, so a screen
only asks `isHaloSupported` when it has a shadow to keep.

| Android | What happens |
|---|---|
| Below 12 | Nothing blurs. A frosted surface falls back to its nearly opaque container color, content that would go out of focus stays sharp, and `outOfFocusBehindOverlay` does nothing, so the scrim alone sets an overlay apart. |
| 12 and up | Frosted surfaces blur. |
| 13 and up | Haze can vary the radius, so halos draw (`isHaloSupported`, which also needs Haze's blur enabled) and so does the thumbnail's progressive blur. |

- **Keep the shadow where the halo is not drawn.** The scan button, the search bar, the menu groups
  and the review's buttons choose their elevation by `isHaloSupported`, because a floating element
  with neither halo nor shadow melts into the page.

## The halo

- **The radius decreases with distance.** A shader gives Haze the intensity at each point from the
  signed distance to the element's rounded shape. A blurred copy fading over a sharp one would show
  a double image between.
- **The decay is exponential.** Text only visibly changes while the blur is a few pixels wide, so a
  curve that stays high and drops at the end reads as a cut, while a decay spends the same distance
  on each halving.
- **It reaches further below than above.** Material's key light casts shadows downwards, so the
  halo is moved down by `haloDrop`, and blurs less of whatever the element opened from.
- **A faint veil of the surface color fades with the blur**, so the element keeps a soft rim over a
  flat area where blur alone changes nothing.

## Rules

1. **The source is a sibling of what frosts it, never an ancestor**, or the surface would blur
   itself. A popup is the exception that works, since it is another window, so the sort menu frosts
   the list it opened from, because `frosted` uses `HazeInput.Sources`, which reaches across
   windows.
2. **Content scrolls beneath the surface, padded rather than inset**, or there is nothing to frost.
   A list under an app bar takes the scaffold's padding as `contentPadding` (see
   [design-system.md](design-system.md#edge-to-edge-and-insets)).
3. **Keep the halo out of an element's enter and exit animation.** There it would be scaled by the
   element's spring and cut to its bounds while fading. Animate `strength` instead, with the
   scheme's effects spec, which never overshoots (`HaloDropdownMenuPopup`, Home's bottom actions).
4. **Draw one halo around elements that sit side by side.** Two would each blur over the other's
   button, and one follows the pair as the button changes width (Home's search bar and scan button).
5. **A halo goes outside the shared bounds, a frost inside.** The search field's halo stays with its
   screen while the field flies back to Home, instead of being cut to the field's shape in flight.
6. **Read animated values in the draw phase.** `Modifier.blur { blurRadiusSpec = … }` takes a lambda, so the
   radius animates without recomposing, and `outOfFocusBehindOverlay` only adds the blur while its
   radius is above zero because a blur puts everything under it in a layer of its own.
7. **A frosted surface has a transparent container and no shadow of its own.** Where Material's
   shadow must stay, as for a menu group without a halo, `FrostedMenuGroup` casts it from outside
   the frost, which is clipped to the group and would cut a shadow of its own.
