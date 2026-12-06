# Pure-Java AST: phase 11 report

## Summary

Phase 11 ported Plot, with its graphics layer and the Region outlines it draws, on 4 and 5 December 2026, following the plan [`2026-12-04-pure-java-ast-phase11-plot.md`](../superpowers/plans/2026-12-04-pure-java-ast-phase11-plot.md) and its design [`2026-12-04-pure-java-ast-phase11-plot-design.md`](../superpowers/specs/2026-12-04-pure-java-ast-phase11-plot-design.md).
The C reference stays at `51123135` and the Rust reference at `c767069a`; jniast is unchanged.
Java now has jniast's `Plot` and `Grf` and the whole `grf` package (`DefaultGrf` and its family, `GrfEscape`), and adds the public `LogGrf` and `SvgGrf` (C's `grf_log.c`, logging every call and writing an SVG), C's `Plot(Frame, float[], double[])` constructor and `Plot.regionOutline`; the last two are in `jniast-api-additions.txt`.
Plot draws grids, borders, curves, markers, text, Region outlines and clipped Plots as C does: for the 23 cases of C's `testgrid` the sorted label lines equal C's, and for 21 of them every call `LogGrf` logs equals C's `grf_log.c` log (the other 3 are named exclusions, below).
The Frame, Axis and Region methods Plot depends on (`Gap`, `Centre`, `Abbrev`, `Fields`, `RegTrace`, `RegSplit`) were compared with C before any drawing used them.
What stays unported is what needs Plot3D or Moc, with the reasons below.
The phase found 5 C bugs still present at `51123135` (the colour table of the PLplot and logging graphics modules, `CmpFrame` `Centre`, and three in `CmpRegion`) and 2 open findings (a border with a tiny `Tol` and a grid with a huge `MinTick` take time that grows without a limit, in C, in the Rust port and in Java alike); each is in `docs/c-library-bugs.md` with a reproducer.
The user's colour rule for Plot's output (PGPLOT's colour table, not PLplot's) is in "The colour rule".
Against the start of the phase (`5fa9dfb`) the branch adds 15,719 lines of main code and 39,341 of tests and test resources, plus a 1,212-line demo; `mvn verify` passes with 5,511 tests on JDK 21 (5,361 at the end of phase 10), the tests pass on the JDK 27 runtime, and the demo's own `mvn verify` passes with 10 tests.
No probe output differs from the committed ones after a rerun of all 65 probes at the pin.
The CI run on Java 8, 21 and 25 (x86-64 Linux) is the user's to make, and so is a look at the demo window; see "For the user".

## What was done

| Task | Commit (subject) | What |
| --- | --- | --- |
| 1 | Add the label-placement methods Gap, Centre, Abbrev and Fields; Place labels as C does: Gap, Centre, Abbrev and Fields | `Frame`, `Axis`, `SkyAxis`, `SkyFrame`, `TimeFrame`, `CmpFrame`, `FrameSet` and `Region` methods with `FieldSplit`, `CMath.powTen`; `PlotFrameMethodsTest`, the `testfields.c` checks deferred as "needs Plot" in `FieldsCTest` |
| 2 | Probe C's logging graphics, and record its colour bugs | `tools/probes.sh` recipe items `grf`, `include` and `compile`; the `grf_log_probe` captures (unpatched and patched), `docs/c-library-bugs/grf_colours.patch` and its reproducer |
| 3 | Add the graphics layer: Grf, DefaultGrf, LogGrf and SvgGrf | `Grf`, `grf.LogGrf`, `grf.SvgGrf`, `grf.GrfPage`, `grf.PgplotColours`, the `DefaultGrf` family copied from starjava with provenance, `GrfEscape` over a now public `Escapes`; `GrfTest`, `GrfLogTest`, `DefaultGrfTest`, `GrfBackendsTest`, `EscapeTest` (gates 3 and 8 for the backends) |
| 4 | Recapture the Plot construction, attribute and Native probes at the pin; Add Plot: construction, attributes and Native dumps; Test Plot against C's hardening, cast and attribute checks, and record its API and departures | `Plot`, `PlotAttrs`, `PlotElement`, `PlotStrings`, `PlotSerial`, `PlotUsed`; `PlotTest`, `PlotAttrCTest`, the Plot rows of `CastCTest`, `AttrStringsOracleTest`, `SizeLimitsTest`, `HardeningOracleTest`, `LoaderHardeningTest` (gate 4) |
| 5 | Draw curves, borders and text as C does | `PlotDrawState`, `PlotGrfAttrs`, `PlotCurves`, `PlotBorder`, `PlotText`; `PlotDrawTest` against the `plot_curve`, `plot_border` and `plot_text` captures |
| 6 | Draw grids as C does (with the probes, the tests, the bounds and the departures commits) | `PlotTicks`, `PlotAxes`, `PlotLabels`, `PlotGrid`, the grid-dependent getters running a grid with ink off; `GridCTest` (gates 1, 2 and 8), `GridTest`, `GridGapCTest`, `GridGeomCTest`, `GridBoundsTest` |
| 7 | Trace Region outlines as C does; Draw Region borders and grids against C and record the CmpRegion trace bugs | `regTrace` for `Box`, `Circle`, `Ellipse`, `Interval`, `Polygon`, `CmpRegion`, `regSplit`, `PlotCurves.drawRegion`; `RegionTraceTest`, the Region cases of `PlotDrawTest` |
| 8 | Draw curves, markers, Region outlines and clipped Plots as C does | `curve`, `genCurve`, `polyCurve`, `mark`, `boundingBox`, `regionOutline`; `PlotDrawTest.methodsMatchTheCLibrary`, `dumpsAfterDrawingMatchTheCLibrary`, `PlotClipCTest` (gate 5) |
| 9 | Add the Plot checking tool | `demo/plot-demo`: a Swing window with C's reference SVG and Java's live drawing side by side (JSVG 2.2.0, built separately, Java 8 target), its headless tests and a CI job |
| 10 | Report phase 11 | This report and its rulings; the probe rerun, the sweeps and the checks |

Tasks 3, 5, 6 and 8 each had fix rounds (3: two; 5: one; 6: two; 8: one) and Task 9 one; all were committed as fixups (`git commit --fixup`) of the task's commit.
Each task was done by one implementer subagent and reviewed by a second.
The reviews found no Critical problem.
The Important findings, each fixed in its round, were: `SvgGrf` ignoring the ARGB part of the colour rule and the typed getters not stripping escape sequences as jniast's do, with the internal callers then reading stripped text where C reads the raw text (Task 3); the tiny-`Tol` slowness recorded only in the differences doc and a test that never ran the dangerous case (Task 5); a Java-only 100,000-tick limit that C and Rust lack, and then Java's allocation per joined polyline, about seven times C's time and sixty times its memory (Task 6); the `aitoff_outline` check passing a truncated drawing (Task 8); and the demo's recoloured C panel and `Colour=1` live panel not being labelled (Task 9).
The rulings ([phase 11 rulings](2026-12-05-phase11-rulings.md)) give each decision with its cost.

## Departures from the plan

- **Single patched captures, not unpatched and patched pairs** (Task 5 and later): the call log is the same with and without the colour patch, so each probe has one patched output; `grf_log_probe` keeps both because it is the check of the patch.
- **The 21 call logs and 23 label sets are not all exact**: three logs (`cobe`, `tsc`, `hpxsky-gal`) are named exclusions and `hpxsky-gal` is also a label exclusion against the macOS capture; see "Gates".
- **No full patched SVGs are committed**: the demo's C panel shows the committed reference with `#ff0000` replaced by `#ffffff`, which `GridCTest` shows is the whole difference.
- **No Java-only limit on MinTick**: the plan's Review Focus allowed "refused or bounded"; the user's rule for open findings (record, do not invent a limit) decided otherwise.
- **`Escapes` became a public class** (internal support, listed in `astjava-api.txt`), since `GrfEscape` is in another package.
- **Plot3D and Moc are not ported**, as the design says (see "Deferred").

## The account

### Plot and its Frame methods

| Part | Outcome | Shown by |
| --- | --- | --- |
| Construction (Frame, FrameSet, jniast's two `Rectangle2D` constructors, C's float-box constructor), every attribute with C's element and group resolution, `getC`/`setC`, Native dump and load | ported (T4) | `PlotTest`, `PlotAttrCTest`, `AttrStringsOracleTest`, `PlotTest` against `plot_construct`, `plot_attrs`, `plot_native` |
| The 14 grid-dependent getters (`Grid`, `Border`, `Labelling`, `Edge`, `Gap`, `LogGap`, `Centre`, `MinTick`, `LabelAt`, `LogTicks`, `LogLabel`, `TextLab`, `LabelUnits`, `MajTickLen`) | ported (T6): an unset one runs a grid with ink off, as C's `GetUsed*` | `AttrStringsOracleTest` (`plot_used`, `plot_gap0`), `GridTest`, `GridBoundsTest` |
| `grid`, `gridLine`, `border`, `text` | ported (T5, T6) | `GridCTest`, `GridGeomCTest`, `GridGapCTest`, `PlotDrawTest` |
| `curve`, `genCurve`, `polyCurve`, `mark`, `boundingBox`, `clip`, `regionOutline` | ported (T4, T8) | `PlotDrawTest`, `PlotClipCTest` |
| `Gap`, `Centre`, `Abbrev`, `Fields` on every class that overrides them | ported (T1) | `PlotFrameMethodsTest`, `FieldsCTest` |
| `RegTrace` for `Box`, `Circle`, `Ellipse`, `Interval`, `Polygon`, `CmpRegion`; `RegSplit` for `Region` and `CmpRegion` | ported (T7); Moc's `RegTrace` not (needs Moc) | `RegionTraceTest` |
| Casts and loader limits for Plot (`#38` to `#44`) | ported (T4) | `CastCTest`, `LoaderHardeningTest`, `HardeningOracleTest` |
| Graphical escape sequences in label formats, `SkyAxis` `g` separators, the per-thread escape switch | ported (T6) | `GridCTest`, `EscapeTest` |

### jniast API coverage

`JniastApiTest` now covers `Plot`, `Grf` and the `grf` package (`GrfEscape`, `DefaultGrf` and its helpers) in addition to the earlier classes; every public jniast name of them is present with the same signature.
The additions beyond jniast are `LogGrf`, `SvgGrf`, `Escapes` (public, internal support), the C-style `Plot` constructor and `Plot.regionOutline` (rows in `jniast-api-additions.txt` and `astjava-api.txt`).
The classes still outside Java are Plot3D, Moc, MocChan and the other classes the earlier reports name.

## Gates

| Gate | What | Result |
| --- | --- | --- |
| 1 | Labels against C's references: the sorted `<text>` lines of every `cases.txt` case | 23 cases equal C's lines; `hpxsky-gal` is a named label exclusion against the macOS capture (a tie C breaks differently on Linux; Java's lines equal the Linux references for it and for `cobe`); `GridCTest` also shows the capture differs from C's committed SVGs only in `fill` |
| 2 | Every drawing call against C: `LogGrf`'s log of each case equals `grf_log.c`'s | 21 cases equal; `cobe`, `tsc` and `hpxsky-gal` are named exclusions (a line along the edge between two projection faces is drawn on one face or the other by the last bit of `sin`, `cos` or `atan2`; sample by sample verified, `StrictMath` is worse), each with a test that fails when it starts matching, on macOS aarch64 only |
| 3 | The backends alone against C's `grf_log.c` | `LogGrf` and `SvgGrf` reproduce `grf_log_probe.out` and `grf_log_probe_pgplot.out` byte for byte; the colour-16 polyline is a named exclusion |
| 4 | Native round trip and C's dumps | `plot_native`, `plot_attrs`, `plot_construct` pass; `plot_frameset` and `plot_cgi_aitoff` differ from C in the last digit of `SRef1` (libm) within a derived 1e-14 bound; `plot_gap0`'s dump is an excluded dump with a still-differs test (C's failing grid keeps `LogTicks` and `LogLabel`, Java puts the attributes back as Rust does) |
| 5 | Methods C's tests do not cover | `methodsMatchTheCLibrary`: 36 probe cases, 35 compared in full; `aitoff_outline` ends in a Moc outline and is compared as the no-Moc log plus a non-empty tail (`aitoff_outline_no_moc` is compared in full), with a guard that fails once Moc exists |
| 6 | The methods Plot depends on | `PlotFrameMethodsTest` (the clock-dependent `TimeFrame` Gap rows within 8 ulp as Rust, `ntick` exact), `RegionTraceTest` (24 trace cases and 11 CmpRegion cases; Moc ids skipped) |
| 7 | C's and Rust's tests translated | C: `testgrid.c`, `testgridgap.c`, `testgridgeom.c` (146 rows), `testgrflog.c`, `testplotattr.c`, `testplotclip.c`, the Plot parts of `testfields.c` and `testcast.c`, `#38` to `#44`; Rust: each test translated or listed in `rust-tests.txt` with its reason |
| 8 | `DefaultGrf` records what it is given | 24 grid cases in `GridCTest.defaultGrfRecordsWhatItIsGiven`: every call recorded, painted off screen in headless mode |
| Probes | All 65 probes rerun at `51123135` with `tools/probes.sh run ... --all` | `tools/probes.sh diff` reports nothing: every output equals the committed one, including `plot_frame_methods_probe.out` (whose 20 clock-dependent `time_unit_h_iso` rows did not change in this run) |

## Open findings

Two inputs that are slow in C, in the Rust port and in Java alike, recorded with measurements and reproducers in `docs/c-library-bugs.md` and checked, when run with `-Dast.fuzz.open=true`, by `OpenFindingsTest`:

- **`border_tiny_tol`**: the border of a Plot with an invalid-coordinate boundary takes time proportional to `1/Tol`; the aitoff header takes 0.09, 5.9 and 92 s in C at `Tol` 1e-3, 1e-5 and 1e-6 (Java 0.13, 3.0 and 44 s), and `Tol=1e-7`, which any smaller value is clamped to, about 25 minutes.
- **`grid_huge_mintick`**: a grid takes time quadratic in `MinTick`; C takes 0.23 s at 1000 and 20.9 s at 10,000 (15 MB), and `MinTick=1000000` about 58 hours; Java takes 0.7 s and 66 s with a 61 MB heap, about three times C's time (the same quadratic search of `Fpoly`), and `1000000` is out of reach.
  `GridBoundsTest.KNOWN_OPEN` names the MinTick rows its bounds test leaves out.

## C bugs for upstream

For the user to send; none is sent.
Each has an entry in `docs/c-library-bugs.md` and a reproducer under `docs/c-library-bugs/` (listed in its README).

1. **The PLplot and logging graphics modules draw a `Colour` index in PLplot's table, not PGPLOT's** (`grf_plplot.c` `astGAttr`, `grf_log.c` `cmap0` and `SvgColour`); `grf_plplot.c` `astGAttr` also never sets `old_value`.
   Reproducer `grf_colours` with `grf_colours.patch`.
   The patched `grf_plplot.c` was never compiled: PLplot is not installed here, so the patch is checked only to apply.
   The `grf_log.c` half was run (the patched logging module is what the probes and tests use).
2. **`CmpFrame` `Centre` lends the Format of the wrong axis** (`cmpframe.c` 1445); reproducer `cmpframe_centre_format`.
3. **`CmpRegion` `RegTrace` tests its first component twice** (`cmpregion.c` 2815); reproducer `cmpregion_regtrace`.
4. **`CmpRegion` `RegSplit` maps an unsplit CmpRegion into its own Frame again** (`cmpregion.c` 2683).
5. **`CmpRegion` `RegSplit` ignores the CmpRegion's own `Negated`** (`cmpregion.c` 2571).
6. The two open findings above, as one issue each.

`docs/rust-c-differences.md` carries the Java entries: the colour rule, the escape switch, U+FFFD, character counting (the "Graphics" section), the "Plot" section (default Grf, the exception wrapper, `clip` bounds, an inverted Plot's third axis, negative axis numbers, polylines and text, the one-axis sky check, a failed grid putting attributes back, grid lines along a face edge, what a grid does not do), and the `TimeFrame` and `CmpFrame` `Centre`, unnice-gap, `CmpRegion` and NaN-distance entries.

## The colour rule

AST's `Colour` attribute is an index into PGPLOT's default table (1 white on the page, 2 red, 3 green and so on to 15, 0 the background).
C's PLplot and logging graphics modules look it up in PLplot's different table, so the default colour 1 is red there and C's committed reference SVGs are red.
The user ruled in the design that Java follows PGPLOT's table: `DefaultGrf` and `SvgGrf` use it; an index outside 0 to 15 is not an index, and a value with a non-zero top byte is read as ARGB, with `fill-opacity` and `stroke-opacity` in the SVG.
History: Task 2 patched a copy of `grf_log.c` (and `grf_plplot.c`) to PGPLOT's table and captured the probes with it; Task 3 first made `SvgGrf` draw indices above 15 as colour 1 to match the patched probe, the review found this contradicted the ARGB part of the rule, and the fix made the ARGB rule apply to `SvgGrf` too, leaving the probe's two out-of-range calls (colour 16 polyline, colour -1) as a named exclusion with a still-differs test; Task 9's demo shows C's reference recoloured from `#ff0000` to `#ffffff`, and its live panel sets `Colour=1` first because `DefaultGrf`'s unset ink is black as jniast's is.
`GridCTest` proves the patched capture differs from C's committed SVGs only in `fill`, so the rule changes nothing else.

## Changes after the checking tool was viewed

Two decisions of the user, made on seeing the live and SVG panels:

- `DefaultGrf` blanks the box each text's glyphs cover (their visual bounds, rotation included, with a margin of a tenth of the font's height) with the background before drawing the text, as PGPLOT does and as C's logging module and `SvgGrf` do, so grid lines no longer run through labels.
  The background is the component's if the `DefaultGrf` was built from one, else the colour given to the new `setBackground(Color)`; with neither nothing is blanked, as jniast draws, because a `Graphics2D`'s own background is black by default and cannot be told from a set one, so reading it would give black boxes on any light panel.
  The box is the glyphs' rather than the logical box `txExt` reports, whose full descent below the baseline is more than the gap `Plot` leaves between a numerical label and its curve on a small panel, and so erased the curve beside the `hpx` case's `-30` and `-60`.
  It departs from jniast, which drew text over whatever was there (`docs/rust-c-differences.md`, "`DefaultGrf` blanks the box under each text").
- `SvgGrf` draws with the Rust port's equal-aspect mode by default: graphics coordinates 0 to 1 span the largest centred square inside a margin of four character heights, text is Helvetica-measured, turned to a tenth of a degree and 1/40 of the shorter side high.
  The constructor `SvgGrf(Writer, int, int, boolean, boolean)` takes an `equalAspect` flag and replaces the 4-argument one; every test that compares with C's SVG passes false, so those stay byte-identical.
  The default departs from C's `grf_log.c`, recorded in `docs/rust-c-differences.md` ("`SvgGrf` draws on a centred square by default").
  The demo's Java SVG panel uses the default and says so; its C panel keeps C's stretched reference.

C's stretching of the SVG page (every circle an ellipse) is a further C bug for upstream, entered in `docs/c-library-bugs.md` with the reproducer `grf_svg_aspect`.

## Deferred

- **Plot3D**: the Plot3D class and its tests (`test_cast.rs::casts` and `test_corruptinput.rs::attributes` in part, the `testcorruptinput.c` Plot parts, `testloaderhardening.c` cases for Plot3D); it is a separate class with 3-D graphics of its own, outside this phase by design.
- **Moc**: Moc, MocChan and the Moc outline of `Plot.regionOutline` (`aitoff_outline`'s tail, `region_moc` borders, `test_moc*.rs` and the Moc oracles), with Plot's use of `RegTrace` for a Moc; needs the Moc class, a phase of its own.
- **Tick positions (`SaveTick`) and Unicode minus signs**: used only by Plot3D, and Java's `Grf` has no Unicode capability, as C's has none.
- **`testplotcopy.c`**: tests graphics contexts that neither jniast nor Rust has.
- Rust's second `clipping_survives_an_error` failure (a function that reports a message of its own before failing): an IntraMap transformer can only throw, so the message order has no Java counterpart (listed in `rust-tests.txt`).

## Checks run

Before each, `target/surefire-reports` was cleared.

| Check | Result |
| --- | --- |
| `mvn verify` on JDK 21 (compile with Error Prone, Checkstyle, PMD, tests, Spotless) | BUILD SUCCESS, 5,511 tests, 0 failures, 0 errors, 0 skipped |
| `mvn test -Djvm=<JDK 27 java>` | BUILD SUCCESS, 5,511 tests, 0 failures, 0 errors, 0 skipped |
| `cd demo/plot-demo && mvn verify` | BUILD SUCCESS, 10 tests, 0 failures |
| `tools/probes.sh run <pin builds> --all` then `diff` | 65 outputs, no difference |
| `rg 'Task [0-9]' src/main` | no match: no `AST__INTER` stub names a task |
| `rg -i 'needs plot' src/test` | only Plot3D deferrals (`HardeningOracleTest`, `rust-tests.txt`) |
| Java 8 | not run locally (no Java 8 runtime); the library is compiled `--release 8`, and the demo's dependency JSVG is Java 8 bytecode |

## For the user

### The CI run

Please run CI on Java 8, 21 and 25 on x86-64 Linux and tell me what fails; the tests were run here on macOS aarch64 only (JDK 21, and JDK 27 for the tests).
Things that can differ:

- **`GridCTest.theLabelTiesMatchTheReferences` is unconditional.**
  It expects Java's tie-break of the labels of `hpxsky-gal` and `cobe` to equal C's Linux references, which Java matched on macOS aarch64; on x86 Linux and on Java 8 the last bits of `Math.sin` and friends may break a tie differently, and then the test fails and needs a per-platform exclusion (as in the Rust port).
- **The grid logs and label sets were captured on macOS aarch64.**
  A line along a projection face edge (the `cobe`, `tsc` and `hpxsky-gal` cases) is drawn on one face or the other by the last bit of the libm result; the three logs are named exclusions with a still-differs test that runs on macOS aarch64 only, so they should be skipped on CI.
  Other logs, which equal C's here, depend on last bits too: `-Djvm=` on another runtime shows what moves.
- **The `plot_frameset` and `plot_cgi_aitoff` dumps** are compared within the derived 1e-14 bound in the last digit of `SRef1`, and `TimeFrame` Gap rows within 8 ulp of the clock; neither should differ on CI.
- **The demo job** is new (`.github/workflows/ci.yml`, `demo`): it installs the library and runs the demo's headless tests; the other jobs are unchanged.
- **Java 8 was not run locally.**
  The code uses Java 8 language and API only (checked by `--release 8`), but behaviour on a Java 8 runtime, such as `Math` last bits, is unobserved.
- **Open-finding checks** (`-Dast.fuzz.open=true`) are off in CI; they take minutes.

### The demo window has not been seen

No one has looked at the Swing window: it was written without a display, and only its headless tests have run (they paint every case off screen and check lit pixels and the attribute error path).
Please run it and check by eye that the C reference panel (the committed reference SVG, recoloured to PGPLOT colour 1) and the live panel (Java's `DefaultGrf` drawing, with `Colour=1` set first) look alike for each of the 24 cases, that editing an attribute redraws, and that resizing rebuilds the Plot:

```
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
mvn -DskipTests install                  # at the repository root
cd demo/plot-demo
mvn -q dependency:build-classpath -Dmdep.outputFile=target/cp.txt
mvn -q compile
java -cp target/classes:$(cat target/cp.txt) uk.ac.starlink.ast.demo.PlotDemo
```

### To send upstream

The five C bugs and two open findings above, with the note that the patched `grf_plplot.c` was never compiled.
The Rust port already records the CmpRegion `RegTrace`, `RegSplit` and NaN-distance quirks in its own quirks file but not the colour, `CmpFrame` `Centre` or the two open findings.

## Gaps and risks

- The grid tests are slow (`GridTest` about 15 s, `GridGeomCTest` about 20 s), since C draws a grid for each used-value read.
- `PlotBorder` and `PlotCurves` are large ports whose gate is C's logs; code C's cases do not reach is covered by the probe cases of `plot_methods` and by Review Focus tests only.
- `Ellipse.regTrace` lacks Rust's 2-D axis check (a 2-D-only class), accepted by the review.
- The demo's tests are weak (a lit pixel); the live panel builds its Plot inside `paintComponent`.

## Rulings

[Phase 11 rulings](2026-12-05-phase11-rulings.md) give every decision with its cost, and the deferred minor findings of the task reviews, each under its own heading.
