# Phase 11: Plot

## Intent

Port AST's two-dimensional Plot, with the graphics layer it draws through, so that astjava provides everything jniast provides.
Once astjava is feature-complete against jniast, the starjava applications that draw with AST (SPLAT, astgui, FROG, treeview and SOG) can stop using JNI.
Plot is the largest class of jniast's public API still missing; the other gap, XmlChan, is a separate piece of work.

Three outputs matter beyond jniast parity:

- **SVG output** is useful in its own right, and an SVG backend is a second worked example of a `Grf` beside the java.awt one.
- **A logging backend**, which records every drawing call as text, is what makes Plot testable against C call for call; it is the backbone of the verification.
- **A checking tool**: a window showing each of C's reference plot grids beside what Java draws, so that a person can see the port looks right, as the Rust port's egui demo does for Rust.

## Goals

1. **Plot**, with jniast's public API: the 119 members of `Plot` in `src/test/resources/jniast-api.txt`, their signatures and behaviour, ported from the Rust port's `plot/` module (`reference/starlink-ast-rs/crates/starlink-ast/src/plot`), which matches C at the pin.
2. **The graphics layer**, with jniast's public API: the `Grf` interface (23 members) and the `uk.ac.starlink.ast.grf` package (`DefaultGrf`, `DefaultGrfContainer`, `DefaultGrfFontManager`, `DefaultGrfMarker`, `DefaultGrfState`, `GrfEscape`; 169 members), drawing onto java.awt graphics as jniast's does.
3. **Two more public backends** in `uk.ac.starlink.ast.grf`: `SvgGrf`, which writes SVG, and `LogGrf`, which writes one line of text per `Grf` call, ported from the Rust port's `grf/svg.rs` and `grf/log.rs`, which reproduce C's `ast_tester/grf_log.c`.
4. **The methods Plot depends on**: the Frame and Axis methods that place labels and choose tick spacing (`Gap`, `Fields`, `Abbrev`, `Centre` and their per-class overrides), and the Region methods that trace outlines (`RegTrace`, its class overrides, and CmpRegion's `RegSplit`).
5. **A demo application** that is a checking tool first (see "The demo").
6. **The Plot-dependent checks already deferred**: every entry marked "needs Plot" in `src/test/resources/deferred/rust-tests.txt` and in the tests (the 21 `testfields.c` checks, CastCTest's Plot cases, AttrStringsOracleTest's Plot cases, the `test_region_trace.rs` tests, HardeningOracleTest's `testloaderhardening#38` to `#44`) becomes a passing test.
   Two of `testfields.c`'s TimeFrame `Centre` checks pass with the Rust port's values, not C's, since Java follows the Rust port's documented departure there.

## Non-goals

- **Plot3D** and its 3-D graphics layer: a later phase, built on this one's graphics layer.
- **Moc**: Java has no Moc, so its `RegTrace` override is not ported.
- **Other graphics backends**: no PGPLOT, PLplot or JavaFX backend.
- **XmlChan** and the other missing Channels.
- **Performance work** on Plot beyond not being out of proportion (the pending transform speed-ups are tracked in `docs/issues/transform-performance.md`).

## Anti-goals

- **A comparison that can pass without comparing.** No skip mode; a case that cannot be compared yet goes in a named exclusion list with a reason and a test that fails when the case starts matching, as the earlier phases' deferred lists do.
- **Changing what `DefaultGrf` draws**, beyond the colour rule the user chose. starjava's applications depend on jniast's `DefaultGrf` behaviour (fonts, markers, line styles, escape sequences, painting from its container); a port that draws differently breaks them however close it is to C.
- **A runtime dependency in the library**, or any part of the demo in the library's JAR.

## Decisions made with the user

- **Plot3D waits** for a later phase.
- **Backends**: `DefaultGrf` (java.awt), `SvgGrf` and `LogGrf`, all three public in `uk.ac.starlink.ast.grf`. `SvgGrf` is public because there is no reason to hide it, it is a second example backend, and SVG plots are useful; `LogGrf` is the backend the tests rest on.
- **Approach**: the Rust port's stages, in its order, with the demo last (see "Stages").
- **Demo toolkit**: Swing, the JDK's own desktop toolkit, so that the demo draws through `DefaultGrf` exactly as starjava's applications will.
- **Demo purpose**: a checking tool first, with the egui demo's attribute editing as well.
- **Demo panels**: for the chosen case, Java's live drawing through `DefaultGrf`, the SVG Java's `SvgGrf` writes, and C's reference SVG, side by side.
- **SVG display in the demo**: a small SVG library, used by the demo only, so that the two SVGs are drawn by code independent of the port.
- **New public API** beyond jniast is allowed; API that only Java would have needs a GitHub issue for discussion first, drafted for the user to file. `SvgGrf` and `LogGrf` are the user's decision and need no separate discussion.
- **Colour values follow PGPLOT, whose plugin came first, where that breaks nothing.**
  1 to 15 are indices into PGPLOT's default table (1 foreground, white; 2 red; 3 green; 4 blue; 5 cyan; 6 magenta; 7 yellow; 8 orange; 9 yellow-green; 10 green-cyan; 11 blue-cyan; 12 blue-magenta; 13 red-magenta; 14 dark grey; 15 light grey) in `DefaultGrf` and `SvgGrf`.
  0 is opaque white in `DefaultGrf`, as in jniast, whose `encodeColor` stores white as 0 and whose astgui stores every colour a user picks that way; in `SvgGrf`, 0 is PGPLOT's background, black, the colour of C's SVG page.
  Any other value is jniast's 32-bit ARGB (`0xAARRGGBB`), except that a value whose top byte is zero is read as an opaque `0xRRGGBB`, so that `0xffbbcc` draws as anyone would expect.
  In jniast, 1 to 15 and every value with a zero top byte draw fully transparent, so the rule changes nothing a working application draws.
  `LogGrf` logs the value as C's logging module does, whatever it is.
  If this proves awkward, the alternative is a palette switch with different defaults per backend (`docs/issues/colour-specification.md`).
- **C's PLplot and logging plugins disagree with PGPLOT, which is a C bug**: `grf_pgplot.c` passes the index to PGPLOT, but `grf_plplot.c` passes it unchanged to PLplot's own colour map and `grf_log.c` copies PLplot's map, so the same `Colour` is white under PGPLOT and red under the other two.
  Stage 2 records it in `docs/c-library-bugs.md` with a reproducer and the proposed fix (both plugins map 0 to 15 through PGPLOT's table), together with a second bug in the same function: `grf_plplot.c`'s `astGAttr` never returns the old value, so Plot's save and restore of attributes reads an uninitialised value under PLplot.
  The colour fix changes no call log, since `grf_log.c` logs the value it is given; every C capture of SVG this phase compares against is made with the fix applied to `grf_log.c`, the patch committed beside the reproducer, as earlier phases built probes against patched C.
  C's committed reference SVGs (`fixtures/plot/expected`) draw everything in colour 1 as red; the phase's own captures from the patched C stand in for them where colours are compared, and the Rust port is to follow the same rule (`docs/issues/colour-specification.md`).
- **Colours by name or `#rrggbb`** (for example `Colour(grid)=#ffbbcc`) are wanted in both ports and are not part of this phase: `docs/issues/colour-specification.md` records the idea for the Rust and Java ports to take up together.

## Constraints

- **Every global constraint of phase 10 applies** (`docs/superpowers/plans/2026-12-03-pure-java-ast-phase10-sync.md`, "Global Constraints"): Java 8 language and API for the library, no runtime dependencies, port from Rust and verify against C at the pin (C `51123135`, Rust `c767069a`), expected values from C, every C behaviour difference in `docs/rust-c-differences.md`, every C bug in `docs/c-library-bugs.md` with a reproducer, hostile input only `AstException`, `default` and final `else` throwing `AST__INTER`, British spelling, one sentence per line in Markdown, no change to the reference submodules, fixups only to the branch's own commits.
- **Plot is a FrameSet**, as in C, jniast and Rust: `Plot extends FrameSet`, its base Frame the graphics Frame.
- **C's extension points are kept at C's granularity** (CLAUDE.md, "Rules that are easy to miss", and the Rust port's "Before porting a class"): Plot's per-class methods and the Frame, Axis and Region methods it calls through C's virtual tables (`Gap`, `Fields`, `Abbrev`, `Centre`, `RegTrace`, `RegSplit`, `Border`, `GetDrawnTicks` and the rest) are methods on the classes C puts them on, not one central switch.
- **Single precision where C has it**: graphics coordinates are `float`, as in C's grf interface, jniast's `Grf` and the Rust port.
- **Plot gets C's constructor as well as jniast's**: besides jniast's `Plot(Frame, Rectangle2D, double[])` and its variant with gaps, which work in screen pixels with y downward, a public constructor taking C's graphics box as four floats (`Plot(Frame frame, float[] graphbox, double[] basebox)`, as C's `astPlot` takes them), so that a Plot can be built in C's convention, y upward, which `SvgGrf` and `LogGrf` use and which the tests and the demo's SVG panel need.
  It mirrors C's API, so it needs no discussion.
- **jniast's `Grf` interface is the contract** every backend implements, unchanged: `line`, `mark`, `text`, `txExt`, `qch`, `scales`, `attr`, `cap`, `flush`, `clear` and `paint`.
  Its constants (`GRF__STYLE` and the rest) take C's values directly rather than through `getAstConstantI`.
- **jniast's `DefaultGrf` family is pure Java already** (starjava, LGPL 2.1 or later, compatible with this project's LGPL 3): it is brought across with its behaviour unchanged, apart from the colours it drew transparent ("Colour values follow PGPLOT"), and its provenance recorded, adapted only where it called native code, and brought up to the project's lint, Javadoc and formatting rules.
- **The demo is a separate build**: its own Maven project under `demo/`, depending on the library and the SVG library, not part of the library's build or JAR.
  It may need a newer Java than 8 (the SVG library's minimum); it is built with JDK 21 like the library.
- **Hostile input**: a Plot read from a dump, or given attributes, may only produce `AstException`, with no out-of-proportion time or memory (the Rust port's `a_plot_of_too_many_tick_marks_is_refused` and its other Plot hardening cases).

## Verification

The gates are the Rust port's (`reference/starlink-ast-rs/docs/superpowers/specs/2026-10-30-plot-design.md`, "The gates for the port"), with expected values from C at the pin.

1. **Labels against C's references.** A port of `ast_tester/testgrid.c` runs every case of `fixtures/plot/cases.txt` and compares the sorted `<text>` lines with C's, as C's own `run_grid_test.cmake` does, including C's `cobe` exception.
   C's lines are taken from `testgrid` at the pin with the colour fix applied (see "Decisions made with the user"); a test also checks that they differ from `fixtures/plot/expected/*.svg` only in the colour of their `fill`, so that the fix is the only change.
   C's references were made on Linux, and `cobe` and `hpxsky-gal` have label ties that another platform breaks differently (C's own check skips them); off Linux these two are a named exclusion with a test that fails when they start matching, as in the Rust port.
2. **Every drawing call against C.** For each case, `testgrid` at the pin writes `grf_log.c`'s call log; `LogGrf`'s log of the same Plot must equal it.
   The colour fix does not change a log, so the Rust port's `grid_oracle`, captured at the pin, may serve once a recapture shows it is current.
   The logs are captured through `tools/probes.sh` (or a companion recipe for `testgrid` itself) from the `-ffp-contract=off` build, so that a fused multiply-add cannot move a coordinate.
3. **The backends alone.** A C program driving `grf_log.c` with a fixed sequence covering every function and attribute (`ast_tester/testgrflog.c`, or a probe built on it); `LogGrf` and `SvgGrf` reproduce its log and SVG byte for byte.
4. **Native round trip.** Plots dumped by C with assorted attributes are read and written again byte for byte, and Java's dumps of the same Plots equal C's.
5. **Methods C's tests do not cover.** `curve`, `genCurve`, `polyCurve`, `text`, `mark`, `border`, `boundingBox`, `clip` and `regionOutline` are drawn call for call against C through probes, as the Rust port's `plot_methods_probe.c` does: every method on a sky and a non-sky Plot, `regionOutline` once per Region class that overrides `RegTrace` and on a disjoint CmpRegion, `clip` with each clipping operation, and more cases where C branches.
6. **The methods Plot depends on, directly.** `Gap`, `Fields`, `Abbrev`, `Centre`, `RegTrace` and `RegSplit` are compared with C through probes before any drawing depends on them.
7. **C's and Rust's tests translated.** The C programs (`testgrid.c`, `testgridgap.c`, `testgridgeom.c`, `testgrflog.c`, `testplotattr.c`, `testplotclip.c`, the Plot parts of `testfields.c` and `testcast.c`, and `testloaderhardening.c`'s Plot cases `#38` to `#44`; not `test_bbox_values.c`, which draws through PLplot and is not built, `testplotcopy.c`, which tests graphics contexts that neither jniast nor Rust has, or `testcorruptinput.c`, whose Plot parts are Plot3D's) and the Rust tests for these classes (`test_grf.rs`, `test_grid.rs`, `test_gridgap.rs`, `test_gridgeom.rs`, `test_plot.rs`, `test_plot_draw.rs`, `test_plot_frame_methods.rs`, `test_plotclip.rs`, `test_region_grid.rs`, `test_region_trace.rs` and the Plot cases of the others), each test translated or listed in `rust-tests.txt` with a reason, as in every earlier phase.
   Rust's captured oracles (`tests/grid_oracle`, `plot_*_oracle`, `grf_log_oracle`, `region_trace_oracle` and the others) may be converted and copied with their source path and commit, as the earlier phases' tables were, where they were captured from C at the pin; otherwise the C capture is redone at the pin.
8. **`DefaultGrf` records what it is given.** A Plot lays out its labels from the text sizes and scales its Grf reports, so the same Plot sends different calls to `DefaultGrf` (AWT fonts, y downward) and to `LogGrf` (C's virtual page); the two are not compared with each other.
   Instead, for every grid case, a test Grf answers the Plot's queries as `LogGrf` does and passes every drawing call to both `LogGrf` and `DefaultGrf`; what `DefaultGrf` records in its container must be exactly the calls it was given (every point of every line and marker, which `LogGrf`'s log abbreviates), and painting the container onto an off-screen image in headless mode must succeed.
   jniast's own tests of the grf package, if any, are translated.

A tolerance, if one is ever needed, is derived from a bound and named per case, never widened globally.

## Stages

Each stage is one task in the plan, reviewed before the next starts, in the Rust port's order.

1. **The Frame, Axis and Region methods Plot needs, other than drawing**: `Gap`, `Fields`, `Abbrev`, `Centre` and their SkyAxis, TimeFrame and other overrides (gate 6); the `testfields.c` checks deferred as "needs Plot" pass here.
2. **The graphics layer**: the `Grf` interface and its constants, `LogGrf`, `SvgGrf`, and the `DefaultGrf` family (gates 3 and 8 for the backends alone).
3. **Plot as an object**: construction from a Frame or FrameSet with a graphics box and a base box, every attribute (with C's element and group resolution), `getC`/`setC` and the attribute-string forms, Native dump and load (gate 4).
4. **Grids**: `grid`, `gridLine`, `border` and `text`, with the curve tracer and the label placement they share (gates 1 and 2, and gate 8 in full).
5. **Region outlines**: `RegTrace` and its class overrides other than Moc's, and CmpRegion's `RegSplit` (gate 6); the `test_region_trace.rs` tests pass here.
6. **The other drawing methods**: `curve`, `genCurve`, `polyCurve`, `mark`, `boundingBox`, `clip` and `regionOutline` (gate 5).
7. **The demo** (below).

## The demo

A Swing application, `demo/plot-demo`, for checking by eye that Java's Plot looks right.

- A list of the cases of `fixtures/plot/cases.txt`, read from the C submodule at run time.
- For the chosen case, three panels side by side, each with the case's graphics box: Java's Plot drawn live through `DefaultGrf`; the SVG that `SvgGrf` writes for the same Plot, drawn by the SVG library; C's reference SVG from `fixtures/plot/expected`, drawn by the same library.
- The case's attributes in an editable field, applied to the Java Plot as `Plot.set` applies a setting string; the two Java panels redraw on every change, and the C panel keeps showing C's reference for the case's own attributes, marked as such once the attributes differ from the case's.
- Resizing the window redraws the live panel for the new size, building a new Plot for the new graphics box, as the egui demo does.
- The live panel's Plot is built with jniast's pixel constructor for the panel's size, as an application builds one; the two SVG panels show `testgrid.c`'s layout (graphics box 0.1 to 0.9 on a 720 by 540 page) for the Java Plot built with C's constructor, and C's reference.
- Colours follow PGPLOT's table in all three panels: the C panel shows the phase's capture from C with the colour fix applied, beside C's committed reference, which a toggle can show instead and which draws colour 1 as red.
- Unit tests that need no window: every case draws through each backend without an exception, and the attribute editor applies and reports a setting error as `Plot.set` does.
- It runs on macOS, Linux and Windows; CI builds it and runs its headless tests, and the window itself is checked by eye.

## Calls made by Claude, not yet reviewed by the user

- **Graphics coordinates**: C's constructor is added (see "Constraints"), and `SvgGrf` and `LogGrf` keep C's page, y upward, so their output is byte for byte C's.
- **`SvgGrf` and `LogGrf` output**: each writes to a `java.io.Writer`; `SvgGrf` takes the page width and height and whether to blank the box under each text (C's `testgrid` `--no-erase`, the Rust port's `erase_under_text`); `SvgGrf.close()` writes the closing tag, as the Rust port's `finish` does, `flush` only flushes the writer, `clear` does nothing (C's logging module has no clear), and `paint` does nothing, since neither draws onto a screen.
- **The Rust port's additions beyond C** that have no C counterpart, its Unicode minus capability (`GrfCap::Unicode`, `Frame::minus_signs`) and its PGPLOT-style SVG layout (`equal_aspect` with its font width tables), are not ported in this phase; they would be Java-only API against C, so a discussion issue is drafted for the user if they are wanted.
- **`GrfEscape.setEscapes`** stays one switch for the whole program, as jniast's public static method is, where C's `astEscapes` and the Rust port keep one per thread: a per-thread switch would break a starjava application that sets it on one thread and draws on Swing's event thread.
  The difference is recorded in `docs/rust-c-differences.md`, and the switch is held so that it is safe to read from any thread.
- **A Plot read from a Channel** draws through a `DefaultGrf` until one is set, as a constructed Plot does; jniast throws `NullPointerException` there, so this is a departure, recorded in `docs/rust-c-differences.md`.
  An exception a Grf throws reaches the caller as an `AstException` naming the Grf call, with the Grf's exception as its cause (jniast's behaviour there is left undefined by JNI).
- **Public API beyond jniast**: C's constructor and `Plot.regionOutline` (C's `astRegionOutline`, which jniast lacks) get rows in `jniast-api-additions.txt`; `SvgGrf` and `LogGrf` get rows in `astjava-api.txt`; `JniastApiTest` learns the `grf` package. `gap`, `fields`, `abbrev` and `centre` stay package-private, as jniast does not expose them.
- **Deferred checks that also need Plot3D or Moc** (the Plot3D casts of `test_cast.rs`, the Moc case of `test_region_trace.rs`) stay deferred with their new reason.
- The demo uses JSVG (`com.github.weisj:jsvg`), a small SVG renderer that draws onto java.awt graphics, at a release at least two weeks old; the builder may choose another small library that does the same.
- The demo is its own Maven project under `demo/plot-demo`, with the library as a dependency built from the same tree, and CI gets a job that builds it and runs its tests.

## Left to the builder

- How the plan splits each stage into tasks, and the order of tests within a stage.
- Whether Rust's captured oracles can be reused or must be recaptured at the pin, case by case.
- The capture recipe for `testgrid`'s call logs within `tools/probes.sh`'s conventions, which do not yet link `grf_log.c`.
- The demo's layout details beyond the three panels, the case list and the attribute field.
