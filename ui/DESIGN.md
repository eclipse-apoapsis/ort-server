---
name: ORT Server
description: A dense review tool for OSS Review Toolkit runs, set in ink on white with hairlines, near square corners and color reserved for meaning.
colors:
  ground: "#f3f3f1"
  background: "#ffffff"
  ink: "#16171b"
  muted-surface: "#f3f3f1"
  muted-text: "#62646b"
  hover-tint: "#ededea"
  hairline: "#e4e4e0"
  field-stroke: "#cfcfc9"
  brand-crimson: "#a72145"
  ok: "#067647"
  ok-soft: "#dcfae6"
  warn: "#b54708"
  warn-soft: "#fef0c7"
  warn-fill: "#ca8504"
  err: "#c4321f"
  err-soft: "#fee4e2"
  live: "#1f5fd1"
  neutral-soft: "#ededea"
  sev-critical: "#8f1d2c"
  sev-high: "#d4421e"
  sev-medium: "#d99a06"
  sev-low: "#8a8d94"
  job-analyzer: "rgb(0, 175, 170)"
  job-advisor: "rgb(153, 123, 183)"
  job-scanner: "rgb(209, 78, 96)"
  job-evaluator: "rgb(51, 153, 204)"
  job-reporter: "rgb(242, 144, 86)"
  dark-background: "#17181d"
  dark-ink: "#e9e9e6"
  dark-muted-surface: "#202127"
  dark-muted-text: "#9c9ea5"
  dark-hairline: "#2d2f36"
  rail: "#16171b"
  rail-text: "#b6b8bf"
  rail-muted: "#8b8e97"
  rail-active: "#24262c"
  rail-hairline: "#2a2c32"
  dark-ground: "#0b0c0e"
  dark-rail: "#0a0a0c"
  dark-brand-crimson: "#e0577b"
  dark-ok: "#47cd89"
  dark-warn: "#f5b041"
  dark-err: "#f0644f"
  dark-live: "#6fa0f5"
typography:
  title:
    fontFamily: "'Hanken Grotesk Variable', ui-sans-serif, system-ui, sans-serif"
    fontSize: "1rem"
    fontWeight: 600
    lineHeight: "1.375rem"
  body:
    fontFamily: "'Hanken Grotesk Variable', ui-sans-serif, system-ui, sans-serif"
    fontSize: "0.875rem"
    fontWeight: 400
    lineHeight: "1.25rem"
    fontFeature: "tnum"
  label:
    fontFamily: "'Hanken Grotesk Variable', ui-sans-serif, system-ui, sans-serif"
    fontSize: "0.75rem"
    fontWeight: 500
    lineHeight: "1rem"
    letterSpacing: "0.06em"
  mark:
    fontFamily: "'Hanken Grotesk Variable', ui-sans-serif, system-ui, sans-serif"
    fontSize: "0.75rem"
    fontWeight: 600
    lineHeight: "1rem"
    letterSpacing: "0.06em"
  identifier:
    fontFamily: "'JetBrains Mono Variable', ui-monospace, SFMono-Regular, Menlo, monospace"
rounded:
  xs: "1px"
  sm: "2px"
  xl: "3px"
  2xl: "4px"
components:
  button-primary:
    backgroundColor: "{colors.ink}"
    textColor: "{colors.background}"
    typography: "{typography.body}"
    rounded: "{rounded.sm}"
    padding: "0 14px"
    height: "32px"
  button-outline:
    backgroundColor: "{colors.background}"
    textColor: "{colors.ink}"
    rounded: "{rounded.sm}"
    padding: "0 14px"
    height: "32px"
  button-outline-hover:
    backgroundColor: "{colors.hover-tint}"
  button-ghost-hover:
    backgroundColor: "{colors.hover-tint}"
    textColor: "{colors.ink}"
  button-destructive:
    backgroundColor: "{colors.err}"
    textColor: "{colors.background}"
    rounded: "{rounded.sm}"
    height: "32px"
  input:
    backgroundColor: "{colors.background}"
    textColor: "{colors.ink}"
    rounded: "{rounded.sm}"
    padding: "4px 10px"
    height: "32px"
  status-mark-finished:
    backgroundColor: "{colors.ok-soft}"
    textColor: "{colors.ok}"
    typography: "{typography.mark}"
    rounded: "{rounded.xs}"
    padding: "0 6px"
    height: "20px"
  status-mark-finished-with-issues:
    backgroundColor: "{colors.warn-soft}"
    textColor: "{colors.warn}"
    rounded: "{rounded.xs}"
    height: "20px"
  status-mark-failed:
    backgroundColor: "{colors.err-soft}"
    textColor: "{colors.err}"
    rounded: "{rounded.xs}"
    height: "20px"
  status-mark-running:
    backgroundColor: "{colors.live}"
    textColor: "{colors.background}"
    rounded: "{rounded.xs}"
    height: "20px"
  status-mark-created:
    backgroundColor: "{colors.neutral-soft}"
    textColor: "{colors.muted-text}"
    rounded: "{rounded.xs}"
    height: "20px"
  tab:
    textColor: "{colors.muted-text}"
    height: "36px"
  tab-active:
    textColor: "{colors.ink}"
  table-head:
    textColor: "{colors.muted-text}"
    typography: "{typography.label}"
    padding: "0 12px"
    height: "32px"
---

# Design System: ORT Server

This document describes the design system of the ORT Server UI as it is built. When a
change to the UI changes the design, it updates the section it changes.

## Overview

ORT Server is a review tool for long desk sessions over large tables of findings, so the
UI is dense and plain. Text is ink on white, 1px hairlines separate everything, corners
are near square, nothing on the page casts a shadow at rest, and numbers are set in
tabular figures so that columns of counts and durations line up. Color is reserved for
meaning.

Color has strict owners. Crimson belongs to the brand and to "where you are now". The
five ORT job colors belong to jobs. Green, amber and red belong to run and job status. A
separate severity ramp belongs to vulnerability ratings. Ecosystems have a palette of their
own, always shown next to their names. Links are ink, not blue.

**Key Characteristics:**

- Every page is a white sheet beside a navigation rail that is ink in both modes.
- Ink on white in light mode, light ink on near black in dark mode.
- 1px hairlines; 2px corners at most on working surfaces, 1px on marks.
- Flat at rest; soft shadows only on layers that float (menus, popovers, dialogs, toasts).
- Hanken Grotesk with tabular figures throughout; JetBrains Mono for identifiers.
- Color is semantic: crimson for position, job colors for jobs, the status family and the
  severity ramp for state.
- Statuses are printed marks: flat uppercase words on a soft tint.

## Colors

A near monochrome ink and paper palette, with one crimson for position and a few tightly
scoped semantic families. Every color is a CSS variable in `ui/src/globals.css`, with one
value for light and one for dark mode, mapped to a Tailwind utility in the `@theme inline`
block.

### Primary

- **Ink** (`foreground`, #16171b; dark #e9e9e6): Text, the primary button fill and the
  avatar fill. Primary actions are ink, not a hue.
- **Brand Crimson** (`brand`, #a72145; dark #e0577b): The brand and the current position
  only: the active tab underline, the inset bar on a selected table row, the focus
  outline, the text caret and the selection tint. In dark mode
  text on crimson is dark, because white on #e0577b is below 4.5:1.

### Secondary

- **ORT Job Colors**: Analyzer teal (rgb 0,175,170), Advisor violet (rgb 153,123,183),
  Scanner rose (rgb 209,78,96), Evaluator blue (rgb 51,153,204), Reporter orange
  (rgb 242,144,86). They color the job segments of the run timeline, jobs in charts and
  legends. They come from the ORT brand and are the same in both modes.

### Tertiary

- **Status family**: OK green (#067647 on #dcfae6), Warning amber (#b54708 on #fef0c7),
  Error red (#c4321f on #fee4e2). Text on tint pairs for status marks and badges; solid
  fills for job status squares. Solid warning fills use a lighter amber (`warn-fill`,
  #ca8504 in light mode) with ink text, because the warning amber and the error red have
  the same lightness and are hard to tell apart as small fills. Destructive actions use
  Error red. Rule violation and issue severities use the status family: error red,
  warning amber and muted grey for hints.
- **Live blue** (`live`, #1f5fd1; dark #6fa0f5): Running runs and jobs, as solid fills
  and as text. It is deeper than the Evaluator blue, so the two are not mistaken for each
  other. In dark mode text on it is dark, because white on #6fa0f5 is below 4.5:1.
- **Switch indigo** (`toggle`, #4f46e5; dark #8b93f8): A switch that is on, and nothing
  else. No job, status or the brand uses indigo, so a switch that is on stands out
  without looking like a status or a warning. Checkboxes and radio buttons stay ink.
- **Severity ramp**: Critical oxblood (#8f1d2c), High vermilion (#d4421e), Medium ochre
  (#d99a06), Low grey (#8a8d94). Vulnerability ratings and health metric criticalities
  only. Medium and low are light in both modes, so text on them is ink in both.

### Neutral

- **Ground** (`ground`, #f3f3f1; dark #0b0c0e): The page body, seen only where the
  browser scrolls past the sheet.
- **Background** (`background`, #ffffff; dark #17181d): The sheet, cards, inputs.
- **Muted Surface** (`muted`, `secondary`, #f3f3f1; dark #202127): Table footers, selected
  rows, secondary buttons, code blocks.
- **Muted Text** (`muted-foreground`, #62646b; dark #9c9ea5): Secondary text, captions,
  table heads.
- **Hover Tint** (`accent`, `neutral-soft`, #ededea): Hover on buttons and ghost controls;
  the created status tint.
- **Hairline** (`border`, #e4e4e0; dark #2d2f36): Every border and divider by default.
- **Field Stroke** (`input`, #cfcfc9): Input and outline button borders.
- **Ecosystems** (`eco-*`): one hue per language family: Java, Kotlin and Scala
  (`eco-jvm`, #4655d4), JavaScript (`eco-js`, #b8378f), Python (`eco-python`, #6b8514),
  Go (`eco-go`, #0b88a0), Rust (`eco-rust`, #9a5a2b), .NET (`eco-dotnet`, #6c3db6), Ruby
  (`eco-ruby`, #b23a4e), Swift and Objective-C (`eco-apple`, #5d7290), PHP (`eco-php`,
  #777bb3), C and C++ (`eco-cpp`, #7d6e62), and Dart, Haskell and Gleam (`eco-other`,
  #5f8a84); lighter in dark mode. The first ecosystem of a family takes the full color,
  the others 80, 65 and 50 percent of it. Ecosystems without a family are field stroke.
- **Rail family**: Rail (`rail`, #16171b; dark #0a0a0c), rail text (`rail-foreground`,
  #b6b8bf), rail muted (`rail-muted`, #8b8e97) for section labels, rail active
  (`rail-active`, #24262c) for the hovered and current item, rail hairline
  (`rail-border`, #2a2c32), and white (`rail-highlight`) for the brand and the current
  item.

### Named Rules

**The One Crimson Rule.** Crimson marks the brand and the current position. It never fills
a button, never colors a link, never decorates a heading.

**The Owned Color Rule.** Every hue has one owner: job colors mark jobs, the status family
marks status, the severity ramp marks severity. Ecosystems have their own palette, which
may come near those hues, so an ecosystem color is only ever shown next to the
ecosystem's name and never means a state. A test fails when a fixed Tailwind palette
color appears in the UI source.

**The Ink Link Rule.** Entity links are ink at medium weight with no underline; a 1px
underline at 45% ink arrives on hover, 3px below the baseline. Use the `link` utility.
A link inside running text keeps that underline at rest, since ink alone does not set
it apart from the words around it; use the `inline-link` utility.

## Typography

**Body Font:** Hanken Grotesk Variable (with ui-sans-serif, system-ui)
**Mono Font:** JetBrains Mono Variable (with ui-monospace, SFMono-Regular, Menlo)

Both fonts are bundled with the UI. The body is a plain, slightly technical grotesk set
small and dense, with tabular figures switched on so that every count, duration and score
aligns. Mono is reserved for things a user would copy: rule names, package identifiers,
revisions, CVE IDs.

The type scale is compact: `sm` is 14px and is the body size, the same as the earlier UI,
so that text reads comfortably; `base` is 15px (inputs on phones), `md` 16px (titles),
`lg` 18px and `2xl` 28px. Below the body sit `xs` (13px, captions), `2xs` (12px, labels,
marks and badges) and `3xs` (11px, the smallest labels), each with its own line height.

Letter spacing has tokens too: `tracking-caps` (0.06em) for uppercase labels and marks,
`tracking-mark` (0.02em) for badges, `tracking-heading` (-0.01em) for the brand and card
titles, and `tracking-figure` (-0.015em) for the page title and large figures.

### Hierarchy

- **Headline** (600, `text-2xl`, `tracking-figure`): The one page title on a sheet, in the page
  header.
- **Title** (600, `text-md`): Section headings on a sheet and card titles, with a
  muted 14px count beside them.
- **Body** (400, `text-sm`, tabular): Default text and table cells.
- **Label** (500, `text-2xs`, `tracking-caps`, uppercase, muted): Captions that name data or a
  control, such as table column heads. Use the `label-caps` utility.
- **Mark** (600, `text-2xs`, `tracking-caps`, uppercase): Status marks.
- **Identifier** (JetBrains Mono, `font-mono`): Rule names, package IDs, CVE IDs,
  revisions. Code, keyboard and sample text are set at 0.92em.

### Named Rules

**The Tabular Figures Rule.** Figures are tabular everywhere, set on the body.

**The Label Earns Its Caps Rule.** Uppercase small labels name a column, a figure, a field
or a group. They are not decorative eyebrows above page headings.

## Layout

The frame is a rail plus a sheet. The ink rail is 232px wide and full height (sticky on
desktop; a drawer below the `md` breakpoint, behind a 40% black scrim). The sheet fills the
rest of the viewport edge to edge, with no border, corners or gap around it. Inside the
sheet a 48px sticky top bar (95% sheet with a backdrop blur, hairline below) carries the
breadcrumb, which starts at the product, the run ID field, the mode toggle and the
avatar. The organization is chosen in the rail's switcher, not the breadcrumb.

Content is capped at 1680px and padded 32px on desktop, 16px on phones, 24px from the top.
Blocks on a sheet stack with 24px gaps.

A list that scrolls within the sheet, such as the run durations, shows that it goes on: its
scrollbar stays in view (`scrollbar-visible`), and it fades out over its last 48px while
more follows below, since Firefox, macOS and phones hide scrollbars until scrolled.

## Elevation & Depth

Working surfaces are flat. Depth comes from 1px hairlines and the muted surface; the `xs`,
`sm` and default shadow tokens draw nothing. Shadows exist only for layers that float
above the page: dropdown menus and popovers use a soft ambient shadow, dialogs, sheets and
toasts a slightly deeper one. Selection is drawn with an inset 2px crimson bar, not
elevation.

### Shadow Vocabulary

- **Float** (`shadow-md`, `0 8px 24px -12px rgb(0 0 0 / 0.18)`): Popovers, dropdown
  menus, select lists.
- **Float High** (`shadow-lg`, `0 16px 40px -16px rgb(0 0 0 / 0.22)`): Dialogs, side
  sheets, toasts.
- **Selected Row** (`inset 2px 0 0 var(--brand)`): The selected row of a table; a position
  mark, not elevation.

### Named Rules

**The Flat Page Rule.** Nothing on the page casts a shadow at rest or on hover. If it does
not float over the page, it is flat.

## Shapes

Corners are near square: 2px (`rounded-sm` to `rounded-lg`) on buttons, inputs, cards,
dialogs and avatars; 1px (`rounded-xs`) on status marks, status squares, badges and
checkboxes. The `xl` (3px) and `2xl` (4px) radius tokens are the ceiling; nothing on a
working surface is pill shaped. Fully round shapes are left to radio buttons and switches.

Borders are 1px hairlines.

## Components

### Buttons

Quiet and ink led; the primary action is the darkest thing on the page.

- **Shape:** 2px corners; 32px high, 14px side padding (12px with an icon); 14px medium
  text; 16px icons. Small buttons are 28px, icon buttons 32px square.
- **Primary:** ink fill, white text; hover drops to 85% ink.
- **Outline:** background fill with a field stroke border; hover fills with the hover
  tint.
- **Ghost:** no fill until the hover tint.
- **Destructive:** error red fill.
- **Link:** ink text with a field stroke underline that darkens to ink on hover.
- **States:** 150ms color transitions, a 0.98 press scale, a 2px crimson focus outline
  offset 2px, 50% opacity when disabled.

### Status Marks and Badges

- **Status mark:** 20px high, 1px corners, 6px padding, 12px semibold uppercase with
  0.06em tracking, the status written out ("Finished with issues"). Finished is green on
  green tint, finished with issues amber on amber tint, failed red on red tint, created
  and scheduled on the neutral tint, running live blue. Use `StatusMark`.
- **Badge:** 20px, 1px corners, 12px semibold, 0.02em tracking; the destructive badge is
  red on red tint.

### Page Header and Sections

- **Page header** (`PageHeader`): the headline, an adornment right after it (a favorite
  star, a status mark), a muted 14px description of at most 75 characters per line, and
  the page's actions on the right; the actions wrap below the title on narrow screens.
- **Run header:** a page header titled "Run 12", with the status mark and the favorite
  star beside the title. Under it, a muted line of details (revision, creator, creation
  time, duration, run ID and the job status squares) puts each value in foreground after its
  term. Its actions always stand on their own line under the details, so that they are in
  the same place on every run page: the run pager first, previous run, "All runs" and next
  run as one group of outline buttons, followed by Rerun.
- **Rerun:** an outline button that opens a 20rem popover, in the runs list as an icon
  button. The popover names the run ("Rerun run 34"), offers the latest commit of the
  run's branch or the same commit as before as radio buttons (or names the one commit
  when there is nothing to choose), and ends with "Change configuration…", an outline link
  to the create run form, and "Start run", which starts the run and opens it.
- **Sections** (`SheetSection`): a 16px semibold title with an optional muted count and
  the section's own actions, then its content: a table straight on the sheet, or a form
  in a card of at most 672px. Sections stack with 24px to 32px gaps; there is no card
  around a page.

### Cards

- **Corners:** 2px. **Background:** background. **Shadow:** none. **Border:** 1px hairline.
- **Padding:** 20px vertical and horizontal, 16px gaps; titles 16px semibold.

### Inputs and Fields

- **Style:** 32px high, background fill, 1px field stroke border, 2px corners, 10px side
  padding, crimson caret. Hover darkens the border toward muted text.
- **Focus:** the border turns crimson with a 3px crimson ring at 15%.
- **Error and disabled:** error red border and a red ring at 15%; disabled at 50%
  opacity.

### Tabs

An underline tab list (36px, 20px gaps, hairline below); tabs are muted text, the active
tab is ink with a 2px crimson underline.

### Tables

- **Head:** 32px, column names as labels (`label-caps`), 12px side padding, hairline
  below. Sort buttons are 24px with 14px chevrons.
- **Rows:** 14px text, hairline dividers, hover at 70% of the muted surface; a selected
  row takes the muted surface and the inset crimson bar.
- **Pagination:** 28px controls and muted 14px captions.
- **Runs list:** the runs of a repository are a list, not a table, so that a run
  rearranges its properties to the width of the list instead of scrolling sideways. From
  75.5rem, each run is one line under a header that names the columns, and the revision
  takes the remaining width. From 42.5rem, a run takes two lines: run, status, jobs,
  findings and actions, then the revision beside the creation time, creator and duration.
  Below that, phones stack them. "Run 12" opens the run; the actions are icon buttons.
  The duration carries a timer icon wherever there is no column header to name it.
- **Count changes:** under a count of findings, how it changed since the previous run, in
  12px figures lined up with the count's icon: "+3" in error red, "−2" (a true minus
  sign) in ok green. Unchanged counts, and counts whose job did not finish in both runs,
  show nothing, so that the changes stand out down a list. The change names the previous
  run on hover and for screen readers ("3 more than run 4").

### Navigation

- **Rail:** always ink, in both modes. The brand (the configurable home icon at 24px and
  the product name, 16px semibold white) heads it at 56px; the organization switcher
  follows (44px, rail hairline border, a tiny uppercase "Organization" label over the
  name). Inside an organization or the administration, a scope block names the current
  product, repository or run under a hairline, then the sections of the page with 12px
  uppercase rail muted labels. Elsewhere the rail holds a general navigation: Home,
  Organizations, Administration for superusers, Profile, Preferences and About.
- **Rail items:** 32px rows, 20px inset, a 16px icon 8px before the 14px rail text, so
  each item can be found by shape too. Hover and current both use rail active; the
  current item turns white, medium weight, with a 2px crimson bar on its left edge.
  An item may end with a muted 12px count, such as the unresolved rule violations of a
  run.
- **Breadcrumb:** in the top bar, on one line, from the product down; each level is a
  switcher among its siblings. The run switcher keeps the open page and its filters, but
  not a marked item or a page number of the run that was open.
- **Repositories** open on their runs, or on the create run form when they have none. The
  last run date in a list of repositories or products links to that run.
- **Mobile:** the rail becomes a drawer opened from a ghost menu button in the header and
  closes on navigation.

### Summary Figures

A row of figures divided by hairlines (`StatisticsRow` of `StatisticsCard`): an uppercase
caption (`label-caps`), the number at 32px with a muted "unresolved of N" note, a 4px
segmented bar of the breakdown (1px gaps, most severe first, hairline color when empty),
and a 13px muted line that spells out the breakdown, joined by middots ("1 error · 2
warnings", "Maven 1160 · NPM 202"); a description replaces that line when there is one. A
value that is a state rather than a figure, such as "Skipped" or a dash, is set muted and
smaller. No icons, no card.

The figures stand in equal columns divided by vertical hairlines, the first flush with
the content edge; below the `md` breakpoint they stack, divided by horizontal hairlines.
When the figures are links, the hovered one takes the muted surface.

### Run Timeline

The jobs of a run on one time axis (`RunTimeline`), the first thing on the run overview.
An ink rule heads it with a caption ("Run timeline · 5 jobs", followed by the jobs that
are not included) and, at the right, the elapsed time and the run status in status color.
Each job is a 6px flat segment in its ORT job color, placed and sized by when it ran, that
draws in from the left with an expo ease (700ms, staggered by position). Jobs that run at
the same time take extra lanes 8px apart over hairline tracks. Labels with the job's
duration stand on 1px ticks in the job's color that reach down to its lane, and step up a
tier, 20px each, for every label they would overlap; near the right end they end at their
segment instead. Failed
segments are hatched in error red at 135°. Muted time axis ticks run below. While the run
is active, a 2px live blue marker stands at its end and pulses. Below `md` the positioned
labels give way to a list of jobs with color squares and durations. In both, a failed job
says "failed" in error red instead of its duration. Labels are spaced by the width of the
axis in pixels and by the way they run, so they clear each other on any screen; a job that
failed before it started sits where it failed.

### Run Comparison

"Compare runs" in the actions of the Runs section, shown from two runs on, opens a dialog
that compares the newest run with the one before it. Two pickers, "Before" and "After",
labelled with `label-caps`, offer the newest 100 runs with their creation time and
revision, and a swap button stands between them. Below, two sections with `text-md`
headings: "Findings", a table of the issues, vulnerabilities, rule violations and
packages of both runs with the change, colored as count changes are, except that a
change in packages stays muted, since more packages are not worse; and "Configuration",
the difference of the resolved job configurations, with a muted summary beside the
heading. A count whose job did not finish in a run is a muted dash. On phones, the
pickers stay side by side and the table narrows its padding, so nothing scrolls
sideways.

### Findings Previews

Below the summary figures, the run overview lists the six most severe unresolved rule
violations and vulnerabilities side by side, stacked below `lg`. Each preview is a section
with its unresolved count and an "All …" link to its page. A row is a link: the severity
or rating as an 8px square and uppercase word, the rule or vulnerability ID in mono over
the package, and for vulnerabilities their EPSS score on the right, the value they are
sorted by after the rating. It opens its page filtered to that finding, with the finding's
row open. A preview says in muted text when its job was not part of the run, has not
finished yet, will not finish because the run failed, or found nothing unresolved.

### Detected Licenses

The Detected Licenses page opens with a row of filter presets for common questions:
licenses that are not open source, copyleft licenses, unclassified licenses, findings
changed by package configurations, and copyrights missing from the NOTICE files. They are
an outline toggle group headed "Presets" in `label-caps`, not summary figures, so they
read as filters rather than as figures of the run. Each preset carries a muted count of
what it shows. The selected one is filled with ink and marked with a check, so it stands
out at a glance without crimson, and following it again removes its filters. A preset of categories the run lacks is left out, and
without the configuration of the run the presets are disabled, with the reason beside
them.

Below the tabs, the filters fit on one line: a "Findings" choice named by purpose, a
categories menu that keeps the `property:` ones apart, and "More filters" for the seldom
used ones. Each filter that is set shows as a badge below that removes it. Right after
"More filters", an outline button with a warning amber border names how many filters are
set and returns all of them to their defaults, the choice of findings included, which has
no badge as its menu shows it. A selected license, expression or package opens a panel beside the table from `xl`
on, and below it under `xl`, with the entries it contains and links to its findings and
copyrights. When the page is opened from a rule violation, a line above the tabs names the
license, the package and the rule, with "Back to rule violations" and "Clear".

### Load Errors and Empty States

- **Load errors** (`LoadError`) stand where the data goes, never as a toast over a blank
  page: "Could not load secrets.", the server's message and cause in a mono block that
  wraps and scrolls on its own, "Try again" and a button that copies the error. When one
  section fails, the error stands in that section and the page header stays; when the
  entity the page is about fails, the error stands in place of the page. Figures and
  table cells, where a block would break the row, show a small "Retry" with the message
  in its tooltip. Failed actions keep their toast.
- **Empty lists** say in muted 14px text what is missing and, when the user may take it,
  the next step in the words of the page's own button: "No secrets yet. Add one with
  "Add secret"." (`EmptyList`). A select with nothing to choose links to the page where
  an item is added.
- **Filters that match nothing** say "Nothing matches the current filters." and offer
  "Clear filters", which returns to the first page without the table's filters.
- **Error pages** ("Something went wrong", "Page not found", "No access") offer "Go back",
  when there is a page to go back to, and "Home"; the error page also offers "Try again"
  and the copy button.

### Confirmations and Unsaved Changes

- **Changes that take effect at once and are hard to take back** ask first in a
  `ConfirmDialog`: the question names the item and the change ("Change jdoe's role from
  Reader to Admin?"), the description says what follows, and the confirming button names
  the change ("Change role"), destructive when it removes or revokes something. The
  dialog stays open while the change is made and when it fails. This holds for roles,
  the superuser role, plugin availability, the global template and removing an
  organization from a template; changes that only widen access and are undone with one
  click, like adding an organization to a template, do not ask.
- **Delete dialogs name the item**: "Delete the secret **db-password**?", or ask for the
  name to be typed for organizations, products, repositories and users.
- **Users cannot change their own access**: their own row has the role, superuser and
  delete actions disabled, with the reason in the tooltip.
- **Settings save in place**: the page stays and shows the saved values; "Reset" undoes
  unsaved changes and is disabled while there are none.
- **Leaving a changed form asks** "Discard unsaved changes?" with "Stay" and "Discard"
  (`UnsavedChangesGuard`) on every page that is a form, and the browser asks before the
  tab is closed. It does not ask while or after the form is saved, when only the search
  parameters change, or when the form only filled in values itself. Filter and search
  forms and forms in dialogs are not guarded.

### Run Form

The run form is a page of sections with `text-md` headings: source and configuration,
parameters, labels, includes and excludes, and one section per job.

- **Summaries:** each section sums up its values in one muted 13px line under its
  heading, such as "2 scope excludes · 1 path include", so the run reads without opening
  anything.
- **Jobs:** a job's heading carries an 8px square in its ORT job color, muted text for the
  notifier, which has none, and its switch on the right. A disabled job collapses to its header with "Not included in this run" and
  "Show settings". Rarely changed settings sit behind a "More options" disclosure, which
  starts open when one of them differs from the default of a new run. It opens by itself
  when one of them has an error, and stays open while the error is fixed unless it is closed;
  each failed start and each error picked from the list of errors opens it again.
- **Modified options:** a plugin option that differs from its default carries a
  "MODIFIED" mark and a button that resets it.
- **Section list:** from `lg` up, a list of the sections stays beside the form. It marks
  the section in view with a crimson bar, shows the job squares with "Off" for jobs that
  are off, and an error red dot on sections with errors.
- **Bar:** "Start run" stays in view in a bar at the bottom of the page, at 95% background
  with a backdrop blur and a hairline above. It also shows the run a rerun is based on and
  "View request", which opens the request as the last section of the form.
- **Errors:** a failed start moves the focus to the first invalid field, and the bar shows
  "2 problems to fix" in error red. It opens the list of the errors above the bar, under
  "Fix 2 problems to start the run", by the names the form shows ("Advisor › OSV ›
  serverUrl"). Each error links to its field.

## Do's and Don'ts

### Do:

- **Do** set every page on a white sheet with the ink rail beside it, in both light and
  dark mode.
- **Do** keep crimson to the brand and the current position (active rail item, active
  tab, selected row).
- **Do** color jobs only with their ORT job colors, and use the status family and the
  severity ramp only for status and severity.
- **Do** separate with 1px hairlines.
- **Do** keep corners at 2px (1px for marks).
- **Do** set identifiers in JetBrains Mono.
- **Do** take every color from a token; never a fixed Tailwind palette color.

### Don't:

- **Don't** put summary figures in stat card tiles or lay content out as card grids.
- **Don't** box a page or a table in a card on the sheet; cards hold forms and grouped
  settings.
- **Don't** color links blue or underline entity links at rest.
- **Don't** add shadows to anything that sits on the page; shadows belong to menus,
  popovers, dialogs and toasts.
- **Don't** spend a job, status or severity color on decoration or on ecosystems, and
  don't show an ecosystem color without the ecosystem's name.
- **Don't** use pill shapes or corners above 4px.
- **Don't** put uppercase eyebrow labels above page headings.
- **Don't** write a color, text size, line height, letter spacing or corner by hand; use
  or add a token. ESLint reports the ones written by hand.
