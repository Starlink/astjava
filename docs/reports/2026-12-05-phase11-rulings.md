# Phase 11: rulings

These are the decisions made while executing the phase 11 plan ([`2026-12-04-pure-java-ast-phase11-plot.md`](../superpowers/plans/2026-12-04-pure-java-ast-phase11-plot.md)) where the plan was wrong, unclear or silent, or where the port departs from Rust, C or jniast or keeps a C quirk.
They are copied from the execution ledger (the controller's rulings) and from each task's report (the implementer's rulings), grouped by task; within a task the implementer's come first, in the order of the report, fix rounds included, then the controller's.
Each ruling gives what was decided, why, and what it costs if wrong.
A later ruling can reverse or amend an earlier one; a ruling that a later one replaced carries a bracketed note saying so.
There are 45 rulings: 7 by the controller (3 of them `Ruling:` lines of the ledger, the fourth the resolution of Task 2's warning) and 38 by the implementers of Tasks 1 to 9, fix rounds included; Task 10 made none; the three of the follow-up after the checking tool was viewed are the controller's.
The deferred minor findings of the task reviews follow the rulings, each under its own heading; none was fixed in this phase unless its entry says so.
The phase report is [`2026-12-05-phase11-report.md`](2026-12-05-phase11-report.md).

## Task 1: Frame methods for Plot

### Implementer

- Ruling: clock-dependent `TimeFrame` Gap rows stay in the one captured file and are compared within 8 ulp of the current time with `ntick` exact, as Rust's test does; their ladder step is a fixed number — cost if wrong: a looser comparison than an exact computation from C's rule for those 9 Frame and axis pairs.
- Ruling: `CmpFrame.centre` follows C's literal `astGetFormat( this, axis )` with the component-local axis, not Rust's call with the original axis — cost if wrong: only differs for a CmpFrame whose components' axes at the same index have different Formats and whose TimeFrame component has no Format set. [revised below]
- Ruling: a negative gap in `TimeFrame.centre` is treated as its magnitude (Rust's behaviour) — cost if wrong: a value differs from C only where the window crosses a unit boundary.
- Ruling (revised): `CmpFrame.centre` lends the Format of the axis itself (Rust), not C's `astGetFormat( this, local axis )`, which is a C bug (`docs/c-library-bugs.md`, reproducer `cmpframe_centre_format`) — cost if wrong: Java differs from C where C's wrong Format is lent; one method to revert. [supersedes the second ruling]

### Controller

- Ruling: accept keeping the clock-dependent `TimeFrame` Gap rows in the captured oracle at 8 ulp with `ntick` exact — it is the Rust port's test, sound (UTC only, no gap within about 4 percent of a ladder threshold) — cost if wrong: a flaky row near a threshold.

## Task 2: the logging graphics probes

### Implementer

- Ruling: generated headers need `-I<build>/src` as well as `-I<DIR>/src/src`, so the recipe item `include: src` adds both — cost if wrong: a probe that does not compile.
- Ruling: a `compile` line may name an output, so one probe can run unpatched and patched — cost if wrong: a recipe-syntax change.
- Ruling: no `docs/rust-c-differences.md` entry for the colour rule yet; Java's colour behaviour arrives with `DefaultGrf` and `SvgGrf` (Task 3) — cost if wrong: none (done in Task 3).

### Controller

- Ruling: the patched `grf_plplot.c` was never compiled (no PLplot here) and this is accepted as a stated limit of the upstream patch, to be noted for the C bug report the user sends — cost if wrong: the patch may not compile against PLplot; the user is told.

## Task 3: the graphics layer

### Implementer

- Ruling: `SvgGrf` follows the patched C for out-of-range colours (16 and -1 draw as colour 1) because the probe requires it; ARGB applies to `DefaultGrf` only — cost if wrong: see the controller's ruling below, which reversed it. [reversed in the fix round]
- Ruling: `Escapes` becomes a public class (internal support, listed in `astjava-api.txt`), because `GrfEscape` lives in another package and needs `findEscape` with type and value and the global switch — cost if wrong: one more public name to take away later.
- Ruling: the typed getters (`getTitle`, `getID`, ...) return the value as set, so jniast's `EscapeTest` uses `getC` — cost if wrong: about 7 getters plus an audit of internal callers. [reversed in the fix round]
- Ruling: `GrfEscape.findEscapes` returns C's types (so `%-` gives `GRF__ESPSH`) while `getText` keeps jniast's text for the codes (jniast is inconsistent; recorded in the differences doc) — cost if wrong: a swapped code for a caller that mixes the two.
- Ruling (fix round): enumerated getters (`System`, `Projection`, `SkyRef*` and others) are not wrapped to strip escapes, since they cannot hold one — cost if wrong: wrap about 25 more getters.

### Controller

- Ruling: `SvgGrf` follows the user's colour rule (already decided in the design), so no user question: the probe's out-of-range colour calls become a named exclusion with a still-differs test — cost if wrong: two probe calls compared loosely.

## Task 4: Plot as an object

### Implementer

- Ruling: `AttrStringsOracleTest` defers, besides `plot_used` and `plot_gap0`, the Get operations of unset grid-dependent attributes in `plot_own`, `plot_axis` and `plot_used_frame`, and `gridDependentGetsStillWaitForTheGrid` checks they still fail with `AST__INTER` so that Task 6 must clear `GRID_OPS` — cost if wrong: Task 6 must also clear these (it did).
- Ruling: the `plot_frameset` and `plot_cgi_aitoff` dumps differ from C in the last digit of `SRef1` (libm) and go into `DUMP_DRIFT` like `fs_aitoff` — cost if wrong: a derived 1e-14 tolerance that hides a real difference in that digit.
- Ruling: `Plot.clip` is implemented in Task 4 (not a stub) and takes arrays at least as long as the clipping Frame's axes (`IllegalArgumentException` otherwise), as jniast; Rust requires the exact length — cost if wrong: a caller passing longer arrays is refused.
- Ruling: `Plot.cast` returns a plain FrameSet for a FrameSet target (C's `check_cast` expects the class FrameSet) — cost if wrong: a cast result of the wrong class.

## Task 5: curves, borders and text

### Implementer

- Ruling: Region current-Frame borders (9 border cases) and the grid half of the 3-D test are deferred: `border` throws `AST__INTER` naming Task 7, pinned by a test — cost if wrong: Tasks 6 and 7 must add those comparisons (they did).
- Ruling: one patched capture per probe, not separate unpatched and patched outputs, since the logs are equal (gate F3) — cost if wrong: an unpatched log not committed.
- Ruling: `Tol=1e-30` (clamped to 1e-7) with an invalid-coordinate boundary takes minutes, as in C, and no bound is added (no heuristics) — cost if wrong: a documented limit would be needed. [amended in the fix round: now an open finding, not a differences entry]
- Ruling: Java follows C for an escape character followed by whitespace (`Escapes.findEscape`), not Rust, and for `AXIIN` on a one-axis current Frame in `AxPlot`'s sky-axis check — cost if wrong: two small differences from Rust.
- Ruling: `PlotText.text` uses `Escapes.beginRaw` and `endRaw` (thread-local) in place of C's `astEscapes( 1 )` — cost if wrong: an escape handled differently between threads.
- Ruling (fix round): measured C, Java and Rust on the tiny-`Tol` border; the open finding `border_tiny_tol` replaces the differences entry, and an opt-in test checks the dangerous case — cost if wrong: none (the evidence is in the entry).

## Task 6: grids

### Implementer

- Ruling: the `cobe`, `tsc` and `hpxsky-gal` call logs are named exclusions (the last bits of Java's `Math` against libm decide which face a line along a face edge is drawn on, verified sample by sample, `StrictMath` is worse) — cost if wrong: three grids' logs are not compared exactly (`GridGeomCTest` still checks their geometry).
- Ruling: only `hpxsky-gal` is a label (text-line) exclusion against the macOS capture; Java matches the Linux references for it and for `cobe` — cost if wrong: on another JVM or CPU a tie may break differently, the test fails and needs a per-platform exclusion.
- Ruling: the SVG hash column of `plot_grid.json` is not compared (a `specflux` tick exactly on the top edge differs by the last bit of `log10`); gate 1 compares the text lines as C's `run_grid_test.cmake` does — cost if wrong: a drawing difference that changes no text goes unseen in the hash.
- Ruling: a grid refuses more than 100,000 tick marks on an axis (`AST__ATTIN`), since `MinTick=1000000` exhausted memory — cost if wrong: Java refuses what C draws. [reversed in the fix round: the cap was removed]
- Ruling: a failed grid puts the Plot's attributes back (Rust; C keeps `LogTicks` and `LogLabel`), and `plot_gap0`'s dump is `DUMP_EXCLUDED` with a still-differs test — cost if wrong: one dump compared differently from C.
- Ruling: Rust's `dumps_after_drawing_match_the_c_library` is for curves, markers and outlines (Tasks 7 and 8), deferred and listed; region grids wait for Region tracing, listed and pinned — cost if wrong: none (cleared in Tasks 7 and 8).
- Ruling: tick positions (`SaveTick`) and Unicode minus signs are not ported (Plot3D's, and Java's `Grf` has no Unicode capability) — cost if wrong: Plot3D needs them later.
- Ruling (fix round 1): the cap and its test and entry are removed; `MinTick=1000000` is an open finding with a reproducer and an opt-in check, and the bounds test leaves it out by name — cost if wrong: a huge MinTick exhausts memory in Java as it exhausts time in C.
- Ruling (fix round 2): `PlotCurves.fpoly` hoists its polyline list, uses allocation-free end accessors and resumes its search where it stopped, as C's scan does; Java's constant stays about three times C's — cost if wrong: a possible further port inefficiency in the same search.

### Controller

- Ruling: the user's open-finding rule overrides the plan's Review Focus 2 "refused or bounded" wording: remove the cap, record `MinTick=1000000` as an open finding with a reproducer and a named known-open exclusion in the test — cost if wrong: a huge MinTick exhausts memory in Java as in C.

## Task 7: Region tracing

### Implementer

- Ruling: a NaN position gives `AST__BAD` (Rust's departure from C, which leaves the NaN), and a `CmpRegion`'s untraceable second component gives `AST__BAD` positions (Rust; C reads unfilled arrays) — cost if wrong: Java differs from C for those two inputs, both recorded in the differences doc.
- Ruling: for a Region that does not trace its own boundary (a Prism), the coarse grid covers the Region's graphics bounds as C's `Boundary` does (`RemoveRegions`, `MapRegion`, `GetRegionBounds`, the dimension scaled by the square root of the area ratio); without it `region_prism` differed from C — cost if wrong: a Prism border drawn from a different sampling grid.

## Task 8: the other drawing methods

### Implementer

- Ruling: `boundingBox` returns `Rectangle2D.Float( x, y, w, h )` as jniast does and is compared as corner and size, since `ubnd - lbnd` loses `FLT_MIN` precision — cost if wrong: a box compared more loosely than the corners.
- Ruling (fix round): `aitoff_outline`, whose C log ends in a Moc outline, is a named exclusion: its C log must equal the no-Moc log plus a non-empty tail, `aitoff_outline_no_moc` is compared in full, and a guard fails once a Moc class exists — cost if wrong: the Moc tail of one outline is unchecked.

## Task 9: the checking tool

### Implementer

- Ruling: the full patched C SVGs are not committed (only `<text>` lines and a hash, in `oracle/plot_grid.json`); every C reference uses only colour 1 (`#ff0000`) and `GridCTest` proves the capture differs from the reference only in `fill`, so the C panel's patched view is the committed reference with `#ff0000` replaced by `#ffffff` — cost if wrong: a case with a colour other than 1 would show the wrong colour; none exists.
- Ruling: `DefaultGrf`'s default ink is black (jniast's), so the live panel sets `Colour=1` before the case's attributes to draw PGPLOT's foreground white on a black page like the SVG panels — cost if wrong: the live panel does not show `DefaultGrf`'s unset-colour default.
- Ruling: JSVG's minimum is Java 8 (version 2.2.0, released 2026-09-10, MIT), so the demo is built `--release 8` and no newer Java than the library is needed — cost if wrong: a Java 8 incompatibility found only by the CI demo job.

## Follow-up: after the checking tool was viewed

### Controller

- Ruling: `DefaultGrf` blanks the box under each text with its component's background if built from one, else the colour given to the new `setBackground(Color)`, else not at all (as jniast draws), matching PGPLOT and C's logging module when asked; the `Graphics2D`'s background is never read because a fresh one is black and a set one cannot be told from it (review finding: black boxes on light panels in SPLAT or astgui) — cost if wrong: remove the fill in `drawText`; callers wanting the blanking must call `setBackground`.
- Ruling: `DefaultGrf` blanks the glyphs' visual bounds rather than the logical box `txExt` reports, after the user saw the curve beside the `hpx` case's `-30` and `-60` erased in the live panel: the logical box's descent (3 pixels at 14 points) exceeds the 1% gap `Plot` leaves between a numerical label and its curve on a small panel; `txExt` itself is unchanged, as jniast — cost if wrong: lines stop at the ink with no margin, closer to the text than in C's SVG.
- Ruling: `DefaultGrf`'s glyph box gets a margin of a tenth of the font's height (C's side padding) after the user saw the `hpx` meridian touching its label `180`; `SvgGrf` keeps C's and Rust's box, whose shaving of the curve beside a numerical label is recorded as a C bug (`grf_svg_label_gap`) to fix upstream first, as the user chose — cost if wrong: on a plotting area whose smaller side is under about 200 pixels `DefaultGrf` shaves the curve again.
- Ruling: `SvgGrf` draws with equal aspect by default (the Rust port's `equal_aspect`), keeping PGPLOT's colour table, and `SvgGrf(Writer, int, int, boolean, boolean)` replaces the 4-argument constructor; every comparison with C passes `equalAspect` false — cost if wrong: the default would revert to false and the demo title change; the C-comparing tests need no change.
- Ruling: C's stretched SVG page is recorded as a C bug for upstream (`docs/c-library-bugs.md`, reproducer `grf_svg_aspect`), with the proposal to draw on a centred square — cost if wrong: remove the entry.

## Deferred minor findings

Each is a finding of a review that was recorded and not fixed in this phase.

### Task 1: the quirks doc does not mention `TimeFrame.centre` with a negative gap

Rust's quirks doc does not mention `TimeFrame.centre` taking a negative gap's magnitude, and Java's claim about C there is unchecked.

### Task 1: the `cmpframe_centre_format` reproducer shows only the failing case

It prints the failing case and not the correct 56000.

### Task 1: Rust does not document its `CmpFrame.centre` Format departure

There is no Rust doc to cite; the Java entry says so.

### Task 1: `SkyAxis.java` uses `Math.pow( 10.0, ndp )` where C uses `pow`

The line predates the task (`SkyAxis.java:1213`); `CMath.powTen` is the exact replacement and was not applied there.

### Task 2: `ProbeScriptTest` is syntactic only

It misses a `compile:` without `include: src` or `-DHAVE_CONFIG_H`, `src/grf_log.c` without `grf: log`, and does not check that the patch applies.

### Task 2: the `probes.sh` header splits "A probe is / compiled as" around the new text

A wording problem only.

### Task 2: `c-library-bugs.md` cites `SvgColour` at 155-158

The function starts at 154.

### Task 3: `CmpFrame.getDomain` returns the composed default unstripped

`CmpFrame.java:1862-1866`; the one-line fix is `Escapes.visible( dom1 + "-" + dom2 )` with a one-assert test.

### Task 3: `SkyConvert.java:448` reads `target.getC( "Title" )` in error text

No C counterpart was found.

### Task 3: `DefaultGrf.argb` truncates a fractional colour while `SvgGrf` rounds

`DefaultGrf` keeps jniast's truncation; `SvgGrf.line` and `SvgGrf.mark` departing from C for a null array is not recorded.

### Task 4: the `DUMP_DRIFT` reason says "back to GALACTIC"

Those dumps end in ICRS.

### Task 4: `Plot.prepare` throws at the first `AST__BADBX`

C reports every error and ends with the same status.

### Task 5: the `c-library-bugs.md` header says every reproducer reruns on the sanitiser build

`border_tiny_tol` is a timing entry on the default build.

### Task 6: the libm explanation for the `cobe`, `tsc` and `hpxsky-gal` ties names no function

The fix round says "an unidentified last-bit difference"; `GridTest` takes about 15 s and could run its cases in parallel; `hpxsky-gal` is excluded on every platform, where the design says off Linux.

### Task 7: `PlotBorder.java:64` Javadoc line is 148 columns

Not fixed.

### Task 7: the `RegSplit` entry cites `cmpregion.c:2683`

That is the `astMapRegion` call; the function starts at 2491.

### Task 7: `Ellipse.regTrace` lacks Rust's 2-D axis check

Not read line by line; accepted as a 2-D-only class.

### Task 8: `plot_methods_probe.c` header does not mention the added `aitoff_outline_no_moc` case

A comment only.

### Task 9: the demo's tests are weak

They check a lit pixel; the live panel's tiny-size and resize rebuild are untested, and the Plot is built inside `paintComponent`.
