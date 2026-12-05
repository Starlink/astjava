# Pure-Java AST Phase 11 (Plot) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Port AST's two-dimensional Plot with jniast's public API, its graphics layer (`Grf`, the `DefaultGrf` family, and new public `SvgGrf` and `LogGrf`), the Frame, Axis and Region methods it needs, and a Swing checking tool, verified call for call against C at the pin.

**Architecture:** The Rust port's Plot stages in its order (`reference/starlink-ast-rs/docs/superpowers/specs/2026-10-30-plot-design.md`, "Stages"): label-placement methods, the graphics layer, Plot as an object, grids, Region outlines, the other drawing methods, the demo.
Each stage ports from the Rust port (`crates/starlink-ast/src/plot`, `src/grf`) and is checked against C at `51123135` through `LogGrf`'s call log, C's SVGs and Native dumps; the Rust port's captured oracles are recaptured at the pin through `tools/probes.sh` before they are converted.
Two infrastructure tasks come first where a stage needs them: drawing probes (linking `grf_log.c`, including a patched copy for C's colour bug) in Task 2, and `testgrid` captures in Task 6.

**Tech Stack:** as phases 1 to 10: Java 8 (`--release 8`), Maven, JUnit 5, Jackson (test scope), Error Prone, Checkstyle, PMD, Spotless; JDK 21 to build.
The demo alone adds Swing (JDK) and JSVG (`com.github.weisj:jsvg`).

**Spec:** `docs/superpowers/specs/2026-12-04-pure-java-ast-phase11-plot-design.md` (approved 2026-12-04, with the colour rule settled afterwards in the same file); the phase 1 spec `docs/superpowers/specs/2026-11-02-pure-java-ast-design.md` still applies where this design does not change it.
Branch `u/timj/phase11-plot`, off `main` at `35c92f1`.
The survey this plan was written from is `.superpowers/sdd/2026-12-04-pure-java-ast-phase11-plot/survey.md`: section 0 (findings F1 to F15), 1 (jniast API with C and Rust locations), 2 (graphics layer), 3 (Rust's Plot modules and the methods Plot reaches through other classes), 4 (tests and oracles, with the C pin each oracle was captured at), 5 (what Java defers for Plot), 6 (probe infrastructure), 7 (the colour bug), 8 (demo), 9 (sizes).
Each task's brief names the survey sections it owns; check each against the source before acting on it.

## Global Constraints

- Every Global Constraint of the phase 10 plan applies unchanged (`docs/superpowers/plans/2026-12-03-pure-java-ast-phase10-sync.md`): C pin `51123135`, Rust pin `c767069a`, Java 8 language and API for the library, no runtime dependencies, jniast signatures, `default` and final `else` throw `AST__INTER`, `MODERN-JAVA` tags, no heuristics the original lacks, share where C calls `astClone` and copy where C calls `astCopy`, British spelling, one sentence per line in Markdown, expected values from C at the pin, every C behaviour difference in `docs/rust-c-differences.md`, every C bug in `docs/c-library-bugs.md` with a reproducer, hostile input only `AstException` with no out-of-proportion time or memory and no unbounded recursion, no change to the reference submodules, fixups only to this branch's commits, no pushing.
- Java follows the Rust port where it deliberately departs from C (its `docs/issues/c-library-quirks.md`), except the Rust-only API the design leaves out: `GrfCap::Unicode`, `Frame::minus_signs`, `SvgOptions::equal_aspect` and `unicode`, `Grf::fill_polygon`, `Plot::used_values`.
- `Plot extends FrameSet`; C's virtual-table seams stay at C's granularity: `gap`, `centre`, `abbrev`, `fields` on Frame and its subclasses, `axisGap`, `axisCentre`, `axisAbbrev`, `axisFields` on Axis and SkyAxis, `regTrace` on Region and its subclasses, `regSplit` on Region and CmpRegion, and Plot's own `border`, `getDrawnTicks` and the rest as Plot methods.
- jniast's `Grf` interface is the contract, unchanged in signature: `paint(Graphics)`, `clear()`, `flush()`, `line(int, float[], float[])`, `mark(int, float[], float[], int)`, `text(String, float, float, String, float, float)`, `attr(int, double, int)`, `qch()`, `txExt(String, float, float, String, float, float)`, `scales()`, `cap(int, int)`; its constants are literals with C's values (`grf.h`: `GRF__STYLE` 0, `GRF__WIDTH` 1, `GRF__SIZE` 2, `GRF__FONT` 3, `GRF__COLOUR` 4, `GRF__TEXT` 0, `GRF__LINE` 1, `GRF__MARK` 2, `GRF__ESC` 0, `GRF__MJUST` 1, `GRF__SCALES` 2).
- Colour values (spec, "Colour values follow PGPLOT"): in `DefaultGrf` and `SvgGrf`, 1 to 15 index PGPLOT's table (Shared Design, "PGPLOT colours"); 0 is opaque white in `DefaultGrf` and black in `SvgGrf`; any other value is ARGB, a zero top byte meaning opaque `0xRRGGBB`; `LogGrf` logs the value as `grf_log.c` does.
- SVG captures from C are made with `grf_log.c` patched to PGPLOT's colours (Shared Design, "Patched grf_log"); call logs need no patch.
- New public API: `Plot(Frame, float[], double[])` and `Plot.regionOutline(Region)` in `jniast-api-additions.txt`; `SvgGrf` and `LogGrf` in `astjava-api.txt`; the `grf` package in `JniastApiTest`; `gap`, `centre`, `abbrev` and `fields` stay package-private.
- The demo is a separate Maven project, `demo/plot-demo`, never part of the library's build, JAR or dependencies.

## Review Focus

1. A grid over a Mapping that is bad across most of the plot box (an all-sky projection, a TAN header far from its tangent point): the grid finishes in bounded time, draws only valid parts, and fails only with `AstException` (Task 6, `aGridOverAMostlyBadMappingFinishes`).
2. Extreme attributes, such as `Tol=1e-30`, `MinTick=1000000`, `Gap(1)=1e-300` or `Size=1e10`: refused or drawn with bounded time and memory, never hanging or running out of memory (Task 5 for `Tol`, `aTinyTolStaysBounded`; Task 6 for the others, `extremeAttributesStayBounded`).
3. Text that holds non-ASCII characters, AST escape sequences or an unterminated escape, drawn through each backend: `SvgGrf` writes well-formed XML, `LogGrf` C's log, `DefaultGrf` draws without an exception (Task 3, `awkwardTextThroughEveryBackend`).
4. Two Plots drawn at once on two threads through `DefaultGrf` and `SvgGrf` (the font manager is a process-wide singleton and `GrfEscape.setEscapes` is global): no exception, and each output equal to the same drawing done alone (Task 3, `twoThreadsDrawIndependently`).
5. A degenerate or non-finite graphics box or base box (zero width, NaN, infinite) given to either constructor: `AstException` with C's message, as C refuses it (Task 4, `aDegenerateBoxIsRefused`).

---

## Shared Design

### File structure

| File | Responsibility |
| --- | --- |
| `src/main/java/uk/ac/starlink/ast/Grf.java` | jniast's interface, constants as literals |
| `src/main/java/uk/ac/starlink/ast/grf/DefaultGrf.java`, `DefaultGrfContainer.java`, `DefaultGrfFontManager.java`, `DefaultGrfMarker.java`, `DefaultGrfState.java`, `GrfEscape.java` | jniast's grf package, carried over (provenance comment naming starjava and its licence), adapted for the colour rule and for `GrfEscape`'s natives |
| `src/main/java/uk/ac/starlink/ast/grf/LogGrf.java`, `SvgGrf.java` | the new public backends (ports of Rust's `grf/log.rs`, `grf/svg.rs`) |
| `src/main/java/uk/ac/starlink/ast/grf/GrfPage.java` | package-private: C's 200 mm virtual page both backends answer queries from (Rust's `grf/page.rs`) |
| `src/main/java/uk/ac/starlink/ast/Plot.java` | jniast's public API, construction, attributes, Native dump and load, drawing entry points |
| `src/main/java/uk/ac/starlink/ast/PlotElement.java` | package-private enum of C's 20 elements and 5 groups (Rust's `elements.rs`) |
| `PlotCurves.java`, `PlotTicks.java`, `PlotGrid.java`, `PlotAxes.java`, `PlotLabels.java`, `PlotText.java`, `PlotBorder.java`, `PlotGrfAttrs.java` (all package-private, in `uk.ac.starlink.ast`) | the drawing code, one file per Rust module (`curve.rs`, `ticks.rs`, `grid.rs`, `axes.rs`, `labels.rs`, `text.rs`, `border.rs`, `draw.rs`'s attribute save and restore) |
| `Frame.java`, `SkyFrame.java`, `TimeFrame.java`, `CmpFrame.java`, `SpecFluxFrame.java`, `FrameSet.java`, `Region.java`, `Axis.java`, `SkyAxis.java` | the label-placement methods (Task 1) |
| `Region.java`, `Box.java`, `Circle.java`, `Ellipse.java`, `Interval.java`, `Polygon.java`, `CmpRegion.java` | `regTrace`, `regSplit` (Task 7) |
| `Escapes.java` | `findEscape` gains C's escape type and value beside the length, for `GrfEscape` |
| `demo/plot-demo/` | the demo (Task 9) |

The split of the drawing code is the builder's to refine where a Rust module is too large for one Java file, keeping one responsibility per file.

### PGPLOT colours

PGPLOT's default table, as the Rust egui demo encodes it (`reference/starlink-ast-rs/crates/ast-plot-demo/src/grf.rs:37-51`): 1 `#FFFFFF`, 2 `#FF0000`, 3 `#00FF00`, 4 `#0000FF`, 5 `#00FFFF`, 6 `#FF00FF`, 7 `#FFFF00`, 8 `#FF8000`, 9 `#80FF00`, 10 `#00FF80`, 11 `#0080FF`, 12 `#8000FF`, 13 `#FF0080`, 14 `#555555`, 15 `#AAAAAA`; 0 is `#000000` where it means the background (`SvgGrf`).
The patch to `grf_log.c` uses the same bytes, so Java's SVG and the patched C's are identical.

### Patched grf_log

`docs/c-library-bugs/grf_colours.patch` replaces `grf_log.c`'s `cmap0` with the table above (the fix proposed upstream; Task 2).
A probe that needs C's SVG compiles `src/grf_log.c` into itself from a patched copy, as the Rust port's `tools/oracle_fixtures/grf_log_probe.c` compiles the unpatched file in; a probe that needs only the call log may link `libast_grf_log.a` unpatched.
`tools/probes.sh` gains recipe items for both (Task 2), checked by `ProbeScriptTest`.

### Rust oracles

A Rust captured oracle (`reference/starlink-ast-rs/crates/starlink-ast/tests/<x>_oracle/cases.rs`) is used only after its probe, copied into `src/test/resources/probes/` with its source path and Rust commit in the header and the recipe at the end, has been run at `51123135` through `tools/probes.sh` and `tools/probes.sh diff` shows the committed output current; where C changed, the probe's new output is converted instead.
Conversion is by `CasesToJson` into `src/test/resources/oracle/<x>.json` with its README entry.
A probe whose output depends on the clock (`plot_frame_methods_probe`, TimeFrame `Gap` and `Centre`) is run with the clock-dependent cases separated, and the tests of those cases compute the expectation from C's rule rather than a captured value, as the Rust port's tests do.

### Naming

Java method names follow jniast where jniast has the member and the Rust port's names in Java style otherwise (`draw_grid` is jniast's `grid()`; `draw_region_outline` is `regionOutline`).
Test classes are named after the C program or Rust test file they translate (`GridCTest` for `testgrid.c`, `PlotDrawTest` for `test_plot_draw.rs`), as earlier phases named theirs.

---

### Task 1: Label-placement methods

**Survey:** section 3.2 rows `Gap`, `AxisGap`, `Centre`, `AxisCentre`, `Abbrev`, `AxisAbbrev`, `Fields`, `AxisFields`; section 3.3 (Rust stage 1, its review-focus rules); F9, F10; section 5 rows for stage 1.
**Tests:** `PlotFrameMethodsTest` (Rust's `test_plot_frame_methods.rs`, its 13 tests that are not about `minus_signs`, with the recaptured `plot_frame_methods` oracle); `FieldsCTest`'s 21 deferred `testfields.c` checks and Rust's `test_fields.rs` `sky`, `simple`, `centre` and the deferred part of `formats`.

- [ ] Recapture `plot_frame_methods` at the pin (Shared Design, "Rust oracles"), convert it, write the tests; RED.
- [ ] Port `fieldSplit`, the Frame-layer `gap`, `centre`, `abbrev`, `fields` and the Axis-layer `axisGap`, `axisCentre`, `axisAbbrev`, `axisFields` from the Rust port's `frames/mod.rs`, `axis.rs`, `skyaxis.rs`, `timeframe.rs` and `frame_attrs.rs`, with the overrides on SkyAxis, SkyFrame, TimeFrame, CmpFrame (lending Digits as `cmpframe.c:2967` does), SpecFluxFrame, FrameSet and Region; all package-private.
- [ ] The two TimeFrame `Centre` checks of F9 pass with the Rust port's values, recorded as following its documented departure in `docs/rust-c-differences.md`.
- [ ] GREEN; remove the cleared lines from `rust-tests.txt` and the in-test deferrals; commit `Place labels as C does: Gap, Centre, Abbrev and Fields`.

### Task 2: Drawing probes and C's colour bugs

**Survey:** section 6; section 7; F3, F13.
**Tests:** `ProbeScriptTest` for the new recipe items; the reproducer.

- [ ] Add recipe items to `tools/probes.sh` for linking `libast_grf_log.a` in place of `grf_2.0`, `grf_3.2` and `grf_5.6`, for the C source include directory (`-I<src>/src`), and for compiling a patched copy of a C source file into a probe (the patch named in the recipe, applied to a copy in the scratch directory, never to the submodule); extend `ProbeScriptTest` to check them; document them in the script's header.
- [ ] Write `docs/c-library-bugs/grf_colours.patch` (Shared Design, "Patched grf_log", with the same mapping for `grf_plplot.c`) and a reproducer `docs/c-library-bugs/grf_colours.c` that draws one line in colour 1 through `grf_log` and prints its SVG stroke (`#ff0000` at the pin, white under PGPLOT); add the `docs/c-library-bugs.md` entry covering both C bugs: `grf_plplot.c` and `grf_log.c` reading an index through PLplot's map, and `grf_plplot.c`'s `astGAttr` never returning the old value (`grf_plplot.c:473`); extend `docs/c-library-bugs/build.sh` to link `grf_log` for this reproducer.
- [ ] Copy the Rust port's `grf_log_probe.c` as a probe, run it at the pin unpatched and patched, and commit both outputs (the call log is the same in both; the SVG differs only in colour).
- [ ] Commit `Probe C's logging graphics, and record its colour bugs`.

### Task 3: The graphics layer

**Survey:** sections 2.1 to 2.3; F1, F2, F15; section 1.1 (jniast's `EscapeTest`).
**Interfaces produced:** `public interface Grf` (Global Constraints); `public final class LogGrf implements Grf, java.io.Closeable` with `LogGrf(java.io.Writer out)` and `close()`; `public final class SvgGrf implements Grf, java.io.Closeable` with `SvgGrf(java.io.Writer out)` (720 by 540, erasing under text), `SvgGrf(java.io.Writer out, int width, int height, boolean eraseUnderText)` and `close()` writing `</svg>\n`; `flush()` flushes the writer only, `clear()` and `paint(Graphics)` do nothing on both; the `DefaultGrf` family with jniast's API.
**Tests:** `GrfLogTest` (C's `testgrflog.c`) and `GrfTest` (Rust's `test_grf.rs`, its 14 tests that are not Rust-only API) against Task 2's `grf_log_probe` outputs, byte for byte, the SVG against the patched output; `DefaultGrfTest` (jniast's `AstTest.testPlot` parts that need no Plot, made headless, and the colour rule: 0 opaque white, 1 to 15 PGPLOT, `0xffbbcc` opaque, `0x80ff0000` half-transparent red); `EscapeTest` (jniast's, with `GrfEscape.setEscapes` global and safe across threads); Review Focus 3 `awkwardTextThroughEveryBackend` and 4 `twoThreadsDrawIndependently`.

- [ ] Write the tests; RED.
- [ ] Add `Grf`; port `GrfPage`, `LogGrf` and `SvgGrf` from the Rust port, following `grf_log.c` exactly (formats, rounding, the empty-text and zero-up-vector cases, escaping), with the PGPLOT colour table in `SvgGrf`.
- [ ] Carry the `DefaultGrf` family over from starjava with a provenance comment, the colour rule in `DefaultGrf.attr`, `GrfEscape`'s natives replaced by `Escapes` (gaining C's escape type and value) and a global switch held in a `static final AtomicBoolean`; bring each file up to Javadoc, Checkstyle, PMD and Error Prone, suppressing only with a reason beside the line.
- [ ] Add the `grf` package to `JniastApiTest` and the new rows to `astjava-api.txt`; record in `docs/rust-c-differences.md` the colour rule, the global escape switch and Rust's two backend departures Java follows (U+FFFD for characters XML forbids; counting characters, not bytes).
- [ ] GREEN; commit `Add the graphics layer: Grf, DefaultGrf, LogGrf and SvgGrf`.

### Task 4: Plot as an object

**Survey:** sections 1.2, 1.4, 1.5; section 3.1 rows `mod.rs`, `attrs.rs`, `elements.rs`, `serial.rs`; section 5 rows for stage 3; F8, F11, F12.
**Interfaces produced:** `public class Plot extends FrameSet` with jniast's constructors, `Plot(Frame frame, float[] graphbox, double[] basebox)`, `getGrf()`, `setGrf(Grf)`, `paint(Graphics)`, `clear()`, every attribute accessor of survey section 1.4, `getC`/`setC`/`set`/`test` overrides, and the drawing methods as stubs that throw `AstException` with status `AST__INTER` naming the later task until it lands.
**Tests:** `PlotTest` (Rust's `test_plot.rs`, 18 tests) against recaptured `plot_construct`, `plot_attrs` and `plot_native` oracles; `PlotAttrCTest` (C's `testplotattr.c`); HardeningOracleTest's `testloaderhardening#38` to `#44` and LoaderHardeningTest's Plot cases; CastCTest's two Plot casts; AttrStringsOracleTest's `plot_` cases other than `plot_used` and `plot_gap0`; SizeLimitsTest's tick limit (Rust's `a_plot_of_too_many_tick_marks_is_refused`); `aPlotReadFromAChannelDrawsThroughADefaultGrf`; Review Focus 5 `aDegenerateBoxIsRefused`.

- [ ] Recapture and convert the three oracles; write the tests; RED.
- [ ] Port construction (both conventions, the pixel one converting `Rectangle2D` and gaps as jniast does, survey 1.2), the clipped `Trans`, frame add, select and remove as C's Plot overrides them, `PlotElement` with C's group resolution, every attribute with C's defaults and string forms, and Native dump and load with C's loader checks; a Plot read from a Channel gets a `DefaultGrf`, and a Grf's exception becomes an `AstException` naming the Grf call with it as the cause (spec, "Calls made by Claude").
- [ ] Add the `jniast-api-additions.txt` rows for the C-style constructor and `regionOutline`; `docs/rust-c-differences.md` entries for the departures (the default Grf, the exception).
- [ ] GREEN; clear this task's deferred entries; commit `Add Plot: construction, attributes and Native dumps`.

### Task 5: Curves, borders and text

**Survey:** section 3.1 rows `curve.rs`, `border.rs`, `text.rs`, `draw.rs`; section 4.4 rows `plot_curve`, `plot_border`, `plot_text`.
**Interfaces produced:** `Plot.gridLine(int, double[], double)`, `Plot.border()`, `Plot.text(String, double[], float[], String)`, and the package-private curve tracer and text layer `grid` uses.
**Tests:** `PlotDrawTest`'s `gridLinesMatchTheCLibrary`, `bordersMatchTheCLibrary`, `textMatchesTheCLibrary`, `aFailedDrawingDoesNotChangeTheNext`, `aCopiedPlotStartsWithNoPushedTextAttributes`, `drawGridLineRejectsAnInvalidAxis`, `aThreeDimensionalCurrentFrameIsDrawnThroughTwoAxes` (from Rust's `test_plot_draw.rs`), against the recaptured `plot_curve`, `plot_border` and `plot_text` oracles (logs; SVG from the patched capture); Review Focus 2's `Tol` case, `aTinyTolStaysBounded`.

- [ ] Recapture and convert the three oracles; write the tests; RED.
- [ ] Port the curve tracer, `GridLine`, `Border` and `TraceBorder`, and the text layer (`Text`, escapes, `GText`, `GTxExt`, `GQch`, attribute push and pop) from the Rust port, keeping its stable sort where C's `qsort` breaks ties (recorded in `docs/rust-c-differences.md`).
- [ ] GREEN; commit `Draw curves, borders and text as C does`.

### Task 6: Grids

**Survey:** section 3.1 rows `ticks.rs`, `grid.rs`, `axes.rs`, `labels.rs`, `sample.rs`; section 4.1 rows `testgrid.c`, `testgridgap.c`, `testgridgeom.c`; section 4.2; section 4.4 rows `grid_oracle`, `plot_grid_values`, `plot_tick_values`; F4, F14.
**Tests:** `GridCTest` (C's `testgrid.c` over the 24 cases of `fixtures/plot/cases.txt`: gate 1, sorted `<text>` lines against the patched capture, and a test that those differ from `fixtures/plot/expected/*.svg` only in `fill`, `cobe` and `hpxsky-gal` a named exclusion off Linux with a test that fails when they match; gate 2, `LogGrf`'s log against `testgrid`'s); `GridTest` (Rust's `test_grid.rs`, 13 tests); `GridGapCTest` (`testgridgap.c`) and `GridGeomCTest` (`testgridgeom.c`, its 148 rows, with the Rust port's two off-Linux exclusions if they reproduce); `PlotDrawTest`'s `tickValuesMatchTheCLibrary`, `regionGridsMatchTheCLibrary`, `dumpsAfterDrawingMatchTheCLibrary`; AttrStringsOracleTest's `plot_used` and `plot_gap0`; gate 8, `defaultGrfRecordsWhatItIsGiven` (spec, gate 8); Review Focus 1 `aGridOverAMostlyBadMappingFinishes` and 2 `extremeAttributesStayBounded`.

- [ ] Build `testgrid` at the pin as a probe-like program with a recipe (Task 2's items), capture every case's call log unpatched and its SVG patched; recapture and convert `grid_oracle`, `plot_grid_values` and `plot_tick_values`; write the tests; RED.
- [ ] Port `Grid`, the tick finding and labelling, axes, numerical and text labels, the title, and getting an unset used value by drawing a grid with Ink off (`plot.c:1270-1295`) from the Rust port.
- [ ] GREEN; clear this task's deferred entries; commit `Draw grids as C does`.

### Task 7: Region outlines

**Survey:** section 3.2 rows `RegTrace`, `RegSplit`; section 4.4 row `region_trace`; section 5 rows `rust-tests.txt:166` to `:171`.
**Tests:** `RegionTraceTest` (Rust's `test_region_trace.rs`, its 6 tests that are not about Moc) against the recaptured `region_trace` oracle.

- [ ] Recapture and convert `region_trace` (its probe calls protected functions; keep its recipe); write the tests; RED.
- [ ] Port `regTrace` on Region (the base answering "not supported" as C's does) and its overrides on Box, Circle, Ellipse, Interval, Polygon and CmpRegion, and `regSplit` on Region and CmpRegion, package-private, from the Rust port; with them a Plot whose current Frame is a Region draws its border and grid as C does.
- [ ] GREEN; remove `rust-tests.txt:166` to `:171` (the Moc line stays, its reason updated); commit `Trace Region outlines as C does`.

### Task 8: The other drawing methods

**Survey:** section 1.3; section 4.1 row `testplotclip.c`; section 4.4 row `plot_methods`.
**Interfaces produced:** `Plot.curve`, `genCurve`, `polyCurve`, `mark`, `boundingBox`, `clip` with jniast's signatures (survey 1.3, array layouts as survey 1.2), and `public void regionOutline(Region region)`.
**Tests:** `PlotDrawTest`'s remaining tests from Rust's `test_plot_draw.rs` (`methodsMatchTheCLibrary` against the recaptured `plot_methods` oracle, and the argument checks); `PlotClipCTest` (C's `testplotclip.c`) and Rust's `test_plotclip.rs`; every method on a sky and a non-sky Plot, `regionOutline` once per Region class with a `regTrace` and on a disjoint CmpRegion, `clip` with each clipping operation.

- [ ] Recapture and convert `plot_methods`, extending the probe where the spec's gate 5 minimum coverage needs a case it lacks; write the tests; RED.
- [ ] Port the methods from the Rust port.
- [ ] GREEN; commit `Draw curves, markers, Region outlines and clipped Plots as C does`.

### Task 9: The demo

**Survey:** section 8.
**Tests (headless, in the demo's own build):** every case draws through each of `DefaultGrf`, `SvgGrf` and `LogGrf` without an exception; the graphics box keeps the aspect ratio; a bad attribute is reported as `Plot.set` reports it; a tiny panel is refused with a message.

- [ ] Create `demo/plot-demo` (its own `pom.xml` depending on the library built from this tree and on JSVG at a release at least two weeks old; Java version the SVG library's minimum, built with JDK 21), with a `README.md` saying how to run it.
- [ ] Port the case parsing, `plot_box`, `graphics_box`, the FitsChan rule (`carlin=1` only), the Title and the settings application from the Rust port's `ast-plot-demo`; build the window: case list, attribute field, three panels (live `DefaultGrf` with jniast's pixel constructor for the panel's size, rebuilt on resize; Java's `SvgGrf` output in `testgrid.c`'s layout; C's patched capture, with a toggle to C's committed reference), drawn with JSVG.
- [ ] Add a CI job that builds the demo and runs its headless tests.
- [ ] Commit `Add the Plot checking tool`.

### Task 10: Report

- [ ] Run `tools/probes.sh run <the pin builds> --all` and confirm no committed probe output changes.
- [ ] Sweep `docs/rust-c-differences.md` and `docs/c-library-bugs.md` for this phase's C behaviour, and `src/test/resources/deferred/` for any "needs Plot" left (the Plot3D and Moc ones stay with their reasons).
- [ ] Write `docs/reports/<date>-phase11-report.md` and `-rulings.md` (what was ported, the verification gates and their results, the C bugs for upstream, the colour rule, open items), run `mvn verify` on JDK 21 and the tests on the JDK 27 runtime, and give the CI run on Java 8, 21 and 25 to the user to confirm.
- [ ] Commit `Report phase 11`.
