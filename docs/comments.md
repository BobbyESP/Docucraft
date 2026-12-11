<!--
  Copyright (C) 2026  Gabriel Fontán (BobbyESP)
-->

# Comments and KDoc

How comments and KDoc are written in Docucraft. Read it before adding or trimming one, because a
comment is read far more often than it is written and every line costs the reader.

## The core rule

**A comment says what the code cannot, and when in doubt it is left out.** If the next line already
tells the reader what happens, a comment only repeats it. A good name and a small function beat a
paragraph.

A comment earns its place when it records something the code cannot show:

- **A platform quirk.** Android 7 crashes in native code when two PDF renderers draw at once, so
  every renderer is opened through `PdfRenderers`.
- **A hidden constraint.** SQLite 3.9 cannot walk a folder's ancestors inside a trigger, so
  `FoldersRepositoryImpl` rejects the longer loops in code.
- **A thread or phase invariant.** `CatalogueFileProvider` asks SQLite directly, not through Room,
  because another app's query arrives on a binder thread while the app's own can arrive on the main
  thread, where Room refuses to run.
- **An ordering that matters.** `ReconcileStorageUseCase` reads the catalogue before it lists the
  files, so a document saved in between is too new to be touched.
- **A choice that looks wrong and is not.** `ThemeTransition` gives Material's effects specs a
  stiff spring while a theme changes, because Compose keeps the spec of an interrupted animation
  only when it is a spring.
- **A gesture decision.** `PdfGestures` answers a tap the handler claims at once, because waiting
  for a second tap only pays off where a double tap means something.

## Style

- **Write fluent, plain English in the third person and the present tense.** Say "Returns the
  pages…", not "This function will return…". No first person, no emphasis (`IMPORTANT`, `NOTE`,
  `!!`), no emojis.
- **Connect clauses with words, not colons.** Use `because`, `so`, `since` and `when`, or two short
  sentences. A colon is for introducing a list, or inside code, identifiers and URLs.
- **Describe what the code is, never what it was.** A comment never contains "previously", "used
  to", "no longer", "now", "after the refactor" or "replaces the old …", a bug or ticket number, or
  a decision of a deleted document. History lives in git.
- **Point to `docs/` instead of retelling a subsystem.** A comment that runs past its limit is
  explaining a subsystem, so the explanation moves to the document that owns it and the comment
  keeps a one-line link.
- **Name a decision by its id, only where it exists.** `D1` to `D5`, `DB1` to `DB11` and `E1` to
  `E6` are listed in [README.md](README.md#decisions-referenced-in-the-code). Never invent one in a
  comment.

## Choosing the right form

| Form | Use it when | Leave it out when |
|---|---|---|
| Inline `//` | A constraint, quirk or ordering is not visible from the code next to it. | It narrates an `if`, a loop or a return, or restates a name. |
| KDoc `/** … */` | The declaration is public API, a port, a use case or a class whose purpose its name does not give. | It would only restate the signature. |
| No comment | The signature, the types and the code already say it. | — |

## KDoc

A KDoc holds only what applies, in this order.

1. **Summary.** One sentence, on the first line, saying what the class or function is or does.
2. **Why it exists.** One or two sentences, only when the summary does not make it obvious. The
   problem it solves, or why it is separate from its neighbours.
3. **`@param`, `@property`, `@return`.** Only for what the name and type do not say, such as units,
   a valid range, what `null` means or who owns the value. Never repeat the name.
4. **Example.** A fenced snippet of at most about ten lines, only when usage is not obvious (a DSL,
   an ordering, a non-trivial contract).
5. **`@throws` and result notes.** Only for what a caller must handle.

KDoc is required for the public API of the engines (`:composepdf`, `:scanner:api`, `:content:api`),
for the ports and use cases of the domains, and for any class whose purpose its name does not give.
It is not wanted on overrides, private members, self-explanatory ViewModel intents, states and
effects, composables whose name and parameters say it all, previews, tests and DI modules.

| Where | Maximum |
|---|---|
| Summary line | One sentence, within the 100-column limit |
| KDoc of a function or property | 5 lines, plus `@param` lines |
| KDoc of a class or interface | 10 lines, plus `@param` and `@property` lines |
| Inline `//` comment | 3 lines |
| Anything longer | A document in `docs/`, and the KDoc links to it |

## Examples

Each row is a real comment of the code, with the same meaning in fluent form.

| Avoid | Prefer |
|---|---|
| `// Asked before consuming: a consumed change reports no movement.` | `// Reads the movement before consuming the change, because a consumed change reports none.` |
| `// Written under another name first: a file with the final name is a whole preview.` | `// Writes to a temporary name first so that any file with the final name is a complete preview.` |
| `// Padded by hand: a format would write the digits of the device's language.` | `// Pads by hand because a format call would write the digits of the device's language.` |
| `// Asked, not assumed from the call above: what counts is whether the grant is held.` | `// Asks for the grant rather than assuming it from the call above, since what counts is whether it is held.` |
| `/** Forgets the travel so far: the next heading takes the whole threshold again. */` | `/** Forgets the travel so far, so the next heading takes the whole threshold again. */` |
| `Decided by whoever owns the container — this used to read the device's orientation…` | `Decided by whoever owns the container, because the device's orientation answers a different question.` |

## Protected comments

- **The license header.** Spotless writes `spotless/copyright.txt` at the top of every Kotlin file
  under `src/` and of every Gradle script. Never edit or remove it by hand, and run
  `./gradlew spotlessApply` to restore it.
- **Section banners in `strings.xml`.** Where a `strings.xml` groups its strings under a banner
  (`app`, `:core:designsystem`, `:feature:settings`, `:feature:widgets`…), keep the banner, and add
  a new string under the section it belongs to. This is the one place banners are wanted.

## Touching code

When a function is edited, its comments are trimmed to these rules if they break them. Comments in
files that are not otherwise changing are not rewritten, so a change stays about its subject.
