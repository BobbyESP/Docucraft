<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Design system

The UI contract of Docucraft. Read this before building or changing a screen, a sheet, a dialog or
a shared composable. `.claude/skills/material-3` is the generic Material 3 reference, and where it
differs from this document, this document wins.

Related documents are [blur.md](blur.md) (frosted surfaces and halos), [motion.md](motion.md)
(transitions, shared elements, the theme's motion) and [navigation.md](navigation.md) (overlays and
the back stack).

## Foundations

- **One theme, Material 3 Expressive.** `DocucraftTheme` (`:core:designsystem`) wraps
  `MaterialExpressiveTheme`, and screens read `MaterialTheme` as usual. Never restyle a Material
  component per screen. Type roles Material has no slot for are fields of `DocucraftTheme.typography`,
  such as `monospace`, the user's monospace font.
- **Colors come from the wallpaper or from a seed.** With dynamic color on and Android 12 or later
  the scheme is the system's. Otherwise MaterialKolor generates it from the user's seed color and
  palette style (`PaletteStyleConfig`, Tonal Spot by default), and high contrast makes the
  surfaces pure black.
- **The default fonts are packaged in `res/font`, never downloaded.** A downloadable font loads
  asynchronously, so the first frames would show a fallback and the text would visibly swap. The
  defaults are DM Serif Display and DM Serif Text for display and titles, Inter for body, DM Sans
  for labels and JetBrains Mono for monospace. Other presets go to Google Fonts and show a packaged
  font of the same kind meanwhile (Inter, or JetBrains Mono for monospace). A new preset must choose
  a path in the exhaustive `FontConfig.toFontFamily()`.
- **A screen about something with a color nests an accent theme.** `DocucraftAccentTheme` takes any
  color, and `LabelColorTheme` (`:library:ui`) takes a palette color. A folder's contents use the
  folder's color, and the rest of the app keeps its own. See [Accent themes](#accent-themes).
- **A color or an icon the user picks is a key of a closed palette**, `LabelColor` or `FolderIcon`,
  never a color value or a resource id. Its tones come from the theme (`LabelColor.tones()`). See
  [organization.md](organization.md#colors-and-icons).
- **Floating surfaces are frosted or haloed, not shadowed.** A bar, field or menu over content that
  scrolls beneath it is frosted, and a floating button is lifted by a blur halo. Material's shadow
  stays only where the blur cannot be drawn. See [blur.md](blur.md).
- **Tonal elevation is for sheets.** `OverlaySheetSkeleton` raises its containers to
  `DocucraftElevationDefaults.Modal`, the only level in use. Hierarchy elsewhere is tonal surface
  roles (`surfaceContainerLow` for grouped rows, `surfaceContainer` for the scrolled app bar).

## Tokens

There are no spacing tokens. Screens write `dp` values, and the margin shared by grouped lists is
`SettingsItemDefaults.HorizontalMargin` (`16.dp`).

| Token | Where | Use |
|---|---|---|
| `DocucraftShapeDefaults.cardShape` | `theme/Shape.kt` | A standalone card, `shapes.largeIncreased`. |
| `DocucraftShapeDefaults.top`, `middle`, `bottom`, `independentListItemShape` | `theme/Shape.kt` | A grouped surface that is not a list item (the details of a document). Outer corners are `largeIncreased`, inner joints `extraSmall`. |
| `segmentedListItemShapes(index, count)` | `theme/Shape.kt` | The shapes of the item at `index` of `count` in a grouped list, with pressed, selected, focused and hovered morphs on top. |
| `SettingsItemDefaults.ContentMaxWidth` | `components/settings` | `640.dp`, how wide a settings screen's content grows. Applied by `Modifier.settingsContentWidth()`. |
| `SettingsItemDefaults.colors()` | `components/settings` | A grouped item's container, kept while disabled so it does not vanish from its group. |
| `ScrollHeadingThreshold` | `common/ScrollHeading.kt` | `56.dp`, how far content travels before what floats over it follows ([motion.md](motion.md#shared-helpers)). |
| `DocucraftBlurDefaults` | `theme/` | Radii, spreads and opacities of every blur ([blur.md](blur.md#tokens-docucraftblurdefaults)). |

- **Use `segmentedListItemShapes`, not `ListItemDefaults.segmentedShapes`.** The list token's outer
  corners are a step smaller than `largeIncreased`, which every grouped surface in the app shares.
- **Grouped items are separated by the segmented gap, never by dividers.** The page showing between
  them is what lets each item morph its own corners when pressed.

## Component selection

Use what the code already has for each need before building a new one.

| UI need | Use | Never use |
|---|---|---|
| App bar of a screen with a scrolling list | `FrostedLargeTopAppBar` with the list as `hazeSource` | A plain `LargeTopAppBar`, which would hide the content scrolling beneath it |
| Section name in a list | `SectionHeader` (48 dp tall, optional leading and trailing) | A hand-laid text row |
| Nothing here, no matches, an error | `ScreenPlaceholderCard` | Loose text and icon |
| Settings screen | `SettingsCategory` holding `SettingSwitch` rows, or `SettingsGroup` of `SettingsItem`, at `settingsContentWidth()` | Dividers between items, a card around a category |
| Row of a grouped list | `SegmentedListItem` with `segmentedListItemShapes` | `ListItemDefaults.segmentedShapes` |
| A document in a list | `ScannedDocumentListItem` (`:library:ui`) | A row of your own |
| A document's summary | `DocumentHeroCard`, with `DocumentHeroFact` | |
| Folder and tag badges, rows and cards | `FolderBadge`, `FolderCard`, `FolderListItem`, `TagDot` (`:library:ui`) | A color value or a resource id for the badge |
| Pick a label color or a folder icon | `LabelColorPicker`, `FolderIconPicker`, under a `FormSectionLabel` | `ColorPickerDialog`, which is for the app's seed color |
| Name a folder or a tag | `NameField` | A bare text field |
| Entry to search | `DocumentSearchBarButton`, one frosted bar | A text field that only looks like one |
| Few exclusive choices | A connected `ButtonGroup` with `toggleableItem` | |
| Filter a list | `FilterChip` with `FilterChipDefaults.shapes()`, `TagFilterChip` | |
| Icon that toggles a mode | `FilledTonalIconToggleButton` | |
| Sort menu over a list | `SortMenu`, a `HaloDropdownMenuPopup` of two `FrostedMenuGroup`s | Material's `DropdownMenu` |
| Menu over the viewer's pages | `DropdownMenuPopup` of `FrostedMenuGroup`s | Material's `DropdownMenu` |
| Floating action | `SmallExtendedFloatingActionButton` lifted by a halo, with the shadow kept where there is none | A shadow beside a halo |
| Act on several documents of a list | `SelectionToolbar`, `SelectionCloseButton`, `SelectAllButton` (`:library:ui`) | A mode of your own |
| Floating toolbar over content | `FrostedFloatingToolbar`, of `TooltipIconButton`s | An icon-only button without a tooltip |
| A question, a form or a confirmation | An overlay destination whose body is `OverlayForm` | A `ModalBottomSheet` or a `NavDisplay` of your own |
| Body of a sheet that is not a form | `OverlaySheetSkeleton`, with `GridMenu` and `AnimatedWavyDivider` for actions | |
| A message to the user | `LocalNotificationsService.current.show(InAppNotification(...))`, drawn by Sonner's `Toaster` | A `Snackbar` |
| Loading a screen | `LoadingIndicator` | |
| A thumbnail or an image | `AsyncImage` and `Placeholder` (`:core:designsystem`) | |

**Text fields follow no single pattern.** The prevailing one is `OutlinedTextField` with
`MaterialTheme.shapes.large` inside an overlay (`NameField`, the tag search, go to page). The
details of a document use `TextField` on a tonal surface with transparent container and indicators,
and the search field is a `TextField` whose container is transparent because the frost is behind it.
The viewer's find bar draws a `BasicTextField`.

All of them take a `TextFieldState`, and a limit or a filter is an `InputTransformation`. Whoever
holds the state reads it when the user confirms, or reports it with `snapshotFlow` where a ViewModel
follows the text as it is typed, as search does.

Some destinations render their sheet and dialog branches by hand, with `OverlaySheetSkeleton` and
`AlertDialog` chosen by `LocalOverlayContext.current.presentation` (document actions, saving a
copy, going to a page). `OverlayForm` does the same once, and is the one to use for a new overlay.

## Adaptive layouts

Docucraft runs on phones, foldables, tablets and resizable windows. A screen is told about its
surroundings and never measures them.

- **Ask the pane, not the window.** `LocalPaneContext` says whether the destination shares the
  window (`isSolePane`) and whether it must offer its own way back (`providesOwnBackAffordance`).
  Home moves its actions into the app bar when it shares the window, and settings and the viewer
  show a back button only when they fill it. The default is a sole pane, which is right for
  `PdfViewerActivity` and previews.
- **Ask the overlay's container.** `LocalOverlayContext` says whether the overlay landed in a sheet
  or a dialog (`presentation`) and whether the container is tall enough to stack content
  (`hasRoomToStack`). A destination declares `OverlayPreference.AlwaysSheet` or `SheetOrDialog`, and
  `OverlaySceneStrategy` picks a dialog from `WIDTH_DP_MEDIUM_LOWER_BOUND` wide and reports room to
  stack from `HEIGHT_DP_MEDIUM_LOWER_BOUND` tall. Check `hasRoomToStack`, never the orientation, because a
  landscape tablet is tall and a landscape phone is short.
- **Reading `currentWindowAdaptiveInfo`, the configuration or the orientation from a screen is a
  bug.** Only `rememberOverlaySceneStrategy` in the shell reads the window, so that two parts of
  the app cannot disagree about it.
- **A wide window shows a list beside its detail.** Home, folders, search and settings are list
  panes of `ListDetailSceneStrategy` (with `NoDocumentOpenPane` as the placeholder where a document
  is the detail), and the viewer and the settings pages are its details. The app wraps the strategy
  in `sharingTheWindow()` so its destinations are told they share the window.
- **A form is written once.** `OverlayForm` shows the same heading, body and two buttons as a sheet
  or as an `AlertDialog` capped at `560.dp`, so a destination writes its body once.
- **Wide content is capped and centered.** A settings screen's rows use `settingsContentWidth()`,
  so across a tablet they stay readable.

## Edge-to-edge and insets

Both activities call `enableEdgeToEdge`, so content draws under the system bars.

- **A list scrolls beneath the app bar and above the navigation bar, padded rather than inset.**
  The list fills the scaffold, carries `hazeSource`, and takes the scaffold's padding as
  `contentPadding`, with a little extra at the top (`8.dp`) and the bottom (`16.dp`, or the
  clearance of a floating button on Home). Padding the list itself would stop its content at the
  bar and leave nothing to frost.
- **Bottom actions clear the keyboard and the navigation bar.** The review of a scan pads its
  action row by `WindowInsets.ime.union(WindowInsets.navigationBars)`.

## Theme rules

- **A color scheme is built only when its inputs change, off the main thread.** MaterialKolor takes
  several milliseconds per scheme, too much for the frame that switches the theme. Only the first
  scheme is built in place, since the first frame needs it, and up to 32 are cached, so switching
  back builds nothing.
- **A theme change moves the scheme itself, in a fixed number of steps** (`ThemeTransition.kt`).
  Material provides the color scheme through a static composition local, so each scheme given to it
  recomposes everything under the theme. The way from one scheme to the next is cut into at most 10
  schemes over 100 ms, whatever the display's refresh rate. Never pass `animate = true` to
  MaterialKolor, which would cost a recomposition per frame, and never fade a picture of the screen,
  which stands still over whatever moves beneath it.
- **An interrupting change continues from what is showing**, so tapping through seed colors never
  jumps back, and colors are mixed in Oklab, so a light theme goes dark through greys of its own hue.
- **Components animate their own state and never a theme color.** Animate a fraction (pressed,
  selected, enabled, scrolled) and `lerp` between colors read from `MaterialTheme` every frame, as
  `SettingsItemIcon` and `FrostedLargeTopAppBar` do. Material's own components still animate their
  colors, and during a change the motion scheme gives them an all but immediate spring so they do
  not trail the screen ([motion.md](motion.md#theme-transition)).
- **A motion scheme returns the same spec object on every call.** Material remembers what a
  component animates by its spec, so a new one per call makes a button restart its shape morph.

### Accent themes

`DocucraftAccentTheme` is for a destination about something the user gave a color to.

- **Only that screen is recomposed, once per color.** Changing the app's theme on the way in and
  back on the way out would recompose every screen twice.
- **Its color is switched to, never stepped towards.** The screen gets its color while the
  navigation animates it in, and stepping would recompose the whole screen during that animation.
  The palette's colors are built ahead of time in the background, a second after each change of the
  app's theme (`PrepareLabelColorThemes`, in `MainActivity`), so a folder's color arrives with its
  contents. Any other color is built in the background under the app's scheme and then swapped in.
  With no color the screen passes the app's scheme through.
- **The color is a hue, not a value.** It is harmonized with the theme's primary and built as Tonal
  Spot (`AccentPaletteStyle`) in the theme's darkness, whatever style the user chose, because a color
  picked to tell things apart should not be loud. A label's tones use the same chroma
  (`accentChroma`), so a badge matches the screen it opens.
- **Black follows the app.** Surfaces are tinted with the screen's color, and pure black only when
  the app's are, since the system's scheme with dynamic color is never black.
- **Overlays opened over that screen stay in the app's theme**, as destinations of their own.

## Accessibility

- **Icon-only buttons have a `contentDescription`**, and an icon beside text passes `null`.
- **Touch targets are at least 48 dp.** `SectionHeader` is 48 dp tall and the footer buttons of an
  overlay have a 48 dp minimum height.
- **A row that is the control reports its role.** `SettingSwitch` makes the whole row a switch
  (`Role.Switch`, `toggleableState`), and its `Switch` only shows the state.
- **A swatch is named.** `LabelColor` and `FolderIcon` carry a label for a screen reader, since a
  color says nothing by itself.
