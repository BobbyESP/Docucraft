<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Motion

How Docucraft animates screens, shared elements and theme changes. Read this before adding a
navigation transition, a shared element, a theme-dependent animation or a hand-written duration.

The transitions live in `core/navigation/.../motion/NavigationMotion.kt`, the theme's motion in
`core/designsystem/.../theme/ThemeTransition.kt`, and the shared helpers in `util/Animations.kt` and
`common/ScrollHeading.kt` of `:core:designsystem`. The blur that goes with some of them is in
[blur.md](blur.md).

## Timing model

Components animate with `MaterialTheme.motionScheme`, which is `MotionScheme.expressive()`.
**Spatial** specs move and resize things, and **effects** specs fade and tint them. Effects specs
never overshoot, so a value that must not bounce, such as a blur radius or a halo's strength, uses
them.

A duration is hand-written only where a spring cannot do the job.

| Where | Timing | Why a duration |
|---|---|---|
| `NavigationMotion` (`TRAVEL`) | 250 ms, emphasized easing | The expressive spring bounces and its tail runs long after the movement looks over, while `NavDisplay` holds both destinations composed until it settles. Only a spec that ends fixes that. |
| `SharedElementMotion`, `RisingMotion` | 350 ms, emphasized easing | The shared element's bounds and the destinations' fade share one clock. A shared element is only drawn in flight while the destinations are animating, so one that outlived them would snap to its end. |
| `ThemeTransitionState` | 100 ms linear, cut into 10 steps | It is the clock for the steps of a theme change, not a motion the eye follows. See [Theme transition](#theme-transition). |
| Endless rotations (`ScreenPlaceholderCard`, the sheet's header icon, `AnimatedWavyDivider`) | linear | A constant turn has no easing. |

The emphasized easing is `CubicBezierEasing(0.2f, 0f, 0f, 1f)`, written in each object that uses it.

## Navigation transitions

- **Screens contribute nothing.** `DocucraftNavDisplay` takes every transition from
  `rememberNavigationMotion()`. A destination that must move differently says so in its `entry`
  metadata with `SharedElementMotion.metadata()` or `RisingMotion.metadata()`, which `NavDisplay`
  prefers over the display's own.
- **Forward and backward are one door.** The new destination slides in from the right as the current
  one leaves to the left, at full width, with the same timing and no fade. Going back runs it the
  other way.
- **The outgoing destination travels the whole way.** On a pop `NavDisplay` leaves it on top, and a
  faded-out one is invisible but still full size and hit-testable, so it would swallow the taps
  meant for the screen underneath.
- **Predictive back plays the same motion as back** (`predictiveBack()` is `backward()`), because it
  is the same journey. Mirroring it on the swipe edge makes a right-edge swipe play `forward`.

## Shared elements

`DocucraftNavDisplay` owns the one `SharedTransitionLayout` and hands its scope out through
`LocalNavSharedTransitionScope`. It is not given to `NavDisplay`, which would then wrap every entry in
a shared element and make each destination glide between panes. Only elements that ask travel.

- **`Modifier.sharedBoundsAcrossDestinations(key, shape)`** marks an element as the same as the one
  under `key` on another destination. It is shared bounds rather than a shared element because the
  two ends look different (a button on one, a text field on the other), so each keeps its content
  and only the container travels, clipped to `shape`. Outside a nav display it does nothing.
- **The destination reached through a shared element uses `SharedElementMotion.metadata()`**, a
  cross-fade, and so does its pop. The door slide would drag the whole screen sideways while the
  element morphs upward.
- **`isDestinationSettled()`** is for work that would fight the transition, such as raising the
  keyboard while the element is still in flight. It is always true outside a nav display.

The search bar is the one use. `SearchBarElement` (`:library:ui`) gives both ends, Home's
`DocumentSearchBarButton` and the search screen's field, one key (`KEY`), one shape (`Shape`, a
circle) and one frosted style, so the container that travels does not change material halfway. The
search screen waits for `isDestinationSettled()` before focusing its field, and only the first time.

## Rising

`RisingMotion` is for a destination that interrupts what the user was doing rather than following
from it, such as the review of a scan as the scanner closes. It rises from the bottom edge and sinks
back, where a step forward in the app slides from the side. What is underneath does not move, and its
exit is a fade that goes nowhere (`targetAlpha = 1f`), because with no exit at all it would be gone
on the first frame and the destination would rise over nothing. On a pop the destination leaves the
whole way, for the same reason as the door slide.

## Out of focus behind overlays

`outOfFocusBehindOverlay(overlayShowing)` blurs the whole nav display while a sheet or a dialog
destination is on top, whichever destination opened it, and sharpens it as the overlay leaves. The
radius animates with the scheme's effects spec, because a radius that bounced would sharpen the
screen again for a moment. The blur is only in the modifier chain while its radius is above zero.
See [blur.md](blur.md) for the radius and the fallbacks.

## Theme transition

A change of theme moves every color of the app to its new one, in at most 10 steps over 100 ms
(`ThemeTransitionState`), so its cost is bounded however fast the display refreshes. The rules for
the steps are in [design-system.md](design-system.md#theme-rules). The motion side is this.

- **Components keep up with the theme through the motion scheme.** While a change is running,
  `ThemeTransitionMotionScheme` returns an all but immediate spring for the effects specs, so what
  Material's components animate of their own does not trail the screen. Spatial specs are untouched.
- **It is a spring, not a snap.** Each step moves the target of an animation that is under way, and
  Compose keeps a component's own spec for an interrupted animation only when it is a spring.
- **The same spec object comes back on every call.** Material remembers what a component animates
  by its spec, such as a button's shape morph, so a new spec per call makes a press jump to the
  pressed shape. `ThemeTransitionState.motionScheme(base)` returns the same wrapper for the same
  base, so a recomposition hands Material the same object.

## Shared helpers

| Helper | What it does |
|---|---|
| `MotionScheme.contentRevealTransform()` | New content grows into place (`scaleIn` from `0.92`, with a fade) while what it replaces fades out quickly. Used where a loaded screen replaces its indicator, as in Home's pages and the appearance settings. |
| `LazyItemScope.animateItemWith(motionScheme)` | A lazy item fades in and out as it joins or leaves, and the items around it glide to their places. |
| `ScrollHeadingTracker(thresholdPx)` | Says which way the user is taking a scroll only once content has travelled the threshold the same way, so a finger that settles does not flip what hides on scroll. |
| `ScrollHeadingThreshold` | `56.dp`, the same everywhere, so the viewer's bars and the buttons over a list answer to the same gesture. |

`contentRevealTransform` and `animateItemWith` take the `MotionScheme`, so read it in composition
(`MaterialTheme.motionScheme`) and pass it in, since transition specs and item modifiers are built
outside composition. `ScrollHeadingTracker` is used by the viewer's chrome (`ViewerChromeState`) and
the label of Home's scan button (`FabExpansionState`), each from a nested scroll connection that
only watches the scroll and never consumes it.

## Rules

1. **Use the motion scheme unless a spring cannot do the job.** A hand-written duration belongs in
   the table above, with its reason next to it.
2. **Take the scheme in composition and pass it in** to anything built outside it, such as a
   `transitionSpec` or a lazy item's modifier.
3. **Both ends of a shared element use `SharedElementMotion`**, so the bounds and the cross-fade
   share one clock.
4. **A destination that is left travels the whole way.** A fade-out would leave it invisible and
   still hit-testable.
5. **Never give the shared transition scope to `NavDisplay`.** Elements share it through
   `LocalNavSharedTransitionScope` and ask for it.
6. **Gate work that would fight a transition on `isDestinationSettled()`.**
7. **Effects that must not overshoot use an effects spec**, and what comes into focus (a halo, a
   blur) is animated on its own rather than inside another element's spring.
8. **Animate a fraction, not a theme color.** A component animates its own state and lerps colors
   read from `MaterialTheme`, as `SettingsItemIcon` and `FrostedLargeTopAppBar` do.
9. **A motion scheme never creates a new spec per call.**
