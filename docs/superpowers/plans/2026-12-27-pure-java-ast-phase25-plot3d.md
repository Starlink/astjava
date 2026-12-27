# Pure-Java AST Phase 25 (Plot3D and the 3-D demo) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add C's Plot3D to the library, with a 3-D graphics interface, a logging module and a module that draws on the screen, and a tab of the plot demo in which a Plot3D can be turned.

**Architecture:** `Plot3D` is a Plot whose base Frame has three axes and which holds three ordinary Plots, one for each face; an adapter for each face is the `Grf` its Plot draws through, and puts the drawing into three dimensions on a `Grf3D`.
`DefaultGrf3D` records those calls and paints them through a `Camera3D`, so turning the view never draws the Plot3D again.

**Tech Stack:** Java 8 (`--release 8`), Maven, JUnit 5, Error Prone, Checkstyle, PMD, Spotless, Swing and Java 2D; JDK 21 to build; the C library at the pin for probes.

**Spec:** `docs/superpowers/specs/2026-12-27-pure-java-ast-phase25-plot3d-design.md`.
Branch `u/timj/phase25-plot3d`, off `main` at `625a2971`.

## Global Constraints

- Java 8 language and API; no runtime dependencies, and no new one in the demo; no existing public signature changes.
- The Rust pin becomes `715f1e21`; C stays at `b8c42f7b`, which it pins; starjava stays.
  Nothing inside `reference/` is edited.
- Expected values come from C: its fixtures, its test programs, Rust's committed captures run again at the pin, or new probes.
  Never from running Rust or Java.
- No tolerance is widened to make a test pass; no heuristic C lacks.
- Which faults of C are copied and which are not is the spec's list.
- Public and protected members go in `src/test/resources/astjava-api.txt`, with full Javadoc and `@throws`.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md` are updated in the task that finds the matter, a bug with its reproducer in `docs/c-library-bugs/` and its row in the README there.
- A translated test's line leaves `src/test/resources/deferred/` in the same commit.
- A test whose C values were made in a new process runs in a `FreshThread`, since a Plot3D of a sky cube can use the sidereal time a test before it left.
- British spelling, one sentence per line in Markdown, comments describe the code as it is.
- Tests come first and are watched failing.
  `mvn -B verify` on JDK 21 passes at the end of every task, and in Task 7 the demo's too, after `mvn -B -DskipTests install`.
  Two whole suites are never run at once.
- Never push; fixups use `git commit --fixup`.

## Review Focus

1. A copy of a Plot3D, then a change to either: the other's inner Plots, attributes and drawing do not change (Task 3).
2. A Plot3D handed to code that takes a Plot: every public method of `Plot` either does what C's Plot3D does or is refused, and none quietly draws in two dimensions (Task 5).
3. The eye close to the box, inside it, or looking straight along a face: lines are cut, not flung across the picture, and no text or line throws or paints at a position that is not a number (Task 6).
4. A graphics box that is not a unit cube, or is given with its corners reversed: the automatic viewpoint, the size of the text and the way the labels read are all still right (Tasks 5 and 6).
5. A drawing that fails half way, or attributes that are refused: the Plot3D can be drawn again, and the demo goes on showing the last good picture (Tasks 5 and 7).

---

### Task 1: The Rust sync

**Files:**
- Modify: the submodule `reference/starlink-ast-rs`, `docs/rust-c-differences.md`
- Create: `src/test/resources/oracle/mapping_attr_strings.json`, `src/test/java/uk/ac/starlink/ast/MappingAttrStringsOracleTest.java`
- Test: modify `CmpFrameTest.java`, `PlotTest.java`

- [ ] **Step 1:** Move the Rust pin to `715f1e21`, and check that `git -C reference/starlink-ast-rs ls-tree HEAD reference/starlink-ast` prints `b8c42f7b`.
- [ ] **Step 2: Write the tests.**
  - `CmpFrameTest`: a CmpFrame with Digits, UseDefs, System and AlignSystem set keeps them when it is put in another CmpFrame and in a FrameSet (Rust's test in `test_cmpframe.rs`).
  - `PlotTest`: the merge of a FrameSet into a Plot, from the probe case `669cffb9` adds.
  - `MappingAttrStringsOracleTest`: every operation of `mapping_attr_strings_oracle`, converted by `CasesToJson` after its probe has been run again at the pin.
- [ ] **Step 3:** Run them.
  Expected: the first two pass, since Java copies the whole Frame and `addFrame` takes a FrameSet; the third passes or shows an attribute Java handles differently from C, which is traced to its cause and corrected here.
- [ ] **Step 4:** `mvn -B verify` passes; commit `Move the Rust pin to 715f1e21`.

### Task 2: Grf3D and its log

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/Grf3D.java`, `grf/LogGrf3D.java`, `grf/TextPlane.java`, `src/test/resources/oracle/grf3d_log.json`
- Modify: `src/test/resources/astjava-api.txt`
- Test: create `src/test/java/uk/ac/starlink/ast/grf/LogGrf3DTest.java`

**Interfaces, produced:**

- `public interface Grf3D`, whose methods throw `Exception` where `Grf`'s do:
  `void line(int n, float[] x, float[] y, float[] z)`;
  `void mark(int n, float[] x, float[] y, float[] z, int type, float[] norm)`;
  `void text(String text, float[] ref, String just, float[] up, float[] norm)`;
  `float[][] txExt(String text, float[] ref, String just, float[] up, float[] norm)`, giving `{xb, yb, zb, bl}`, the four corners anticlockwise from the bottom left and then the left end of the baseline;
  `float qch()`; `double attr(int attr, double value, int prim)`; `int cap(int cap, int value)`; `void flush()`; `void clear()`; `void paint(Graphics g)`.
- `public final class LogGrf3D implements Grf3D, Closeable`: `LogGrf3D(Appendable out)`, `void setScale(double mmPerWorld)`, `double getScale()`, 200 to begin with.
- `TextPlane`, package-private in `grf`: `static float[][] axes(String caller, float[] up, float[] norm)`, `{tx, ty, tz}`, and `static float[][] box(float[] ref, String just, float[][] axes, float width, float above, float below, float worldPerUnit)`, C's `TextAxes` and `TextBox`, in single precision and C's order.

- [ ] **Step 1: Write the failing tests**: the tests of `test_grf3d.rs` from `text_box_bl_puts_the_reference_at_the_left_end_of_the_baseline` to `an_empty_line_logs_n_0`; the checks of `testgrf3dlog.c`; and the call log of `grf3d_log_probe.c`, run again at the pin, byte for byte.
- [ ] **Step 2:** Run them.
  Expected: they do not compile for want of the classes.
- [ ] **Step 3:** Port `log3d.rs` and `model3d.rs`, checked against `grf3d_log.c`.
- [ ] **Step 4:** The tests pass; `mvn -B verify` passes; commit `Add the Grf3D interface and its logging module`.

### Task 3: The Plot3D and its three Plots

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/Plot3D.java`, `Plot3DSplit.java`, `Plot3DFace.java`, `src/test/resources/oracle/plot3d_{construct,attrs}.json`
- Modify: `Plot.java`, `PlotAxes.java`, `PlotDrawState.java`, `FrameSet.java`, `astjava-api.txt`, `src/test/resources/deferred/rust-tests.txt`
- Test: create `Plot3DTest.java`, `Plot3DConstructOracleTest.java`, `Plot3DAttrsOracleTest.java`; modify `CastCTest.java`, `ThreadsTest.java` or the class that holds the thread tests

**Interfaces, consumed:** `Grf3D`, `LogGrf3D`.

**Interfaces, produced:**

- `public class Plot3D extends Plot`: the public constructor `(Frame, float[], double[])` and a package-private one that also takes the `Grf3D` to draw through from the start, so that C's logs of what a construction measures can be compared whole.
- `getNorm(int)`, `setNorm(int, double)`, `getRootCorner()`, `setRootCorner(String)`, `getGrf3D()`, `setGrf3D(Grf3D)`.
- Package-private: `Plot plane(int plane)` with `static final int XY = 1, XZ = 2, YZ = 3`, C's codes; `int pixFrame()`; `double[] graphicsBox()`; `void updatePlots()`; `int baseplot()`.
- `Plot`: a package-private constructor that makes the 3-D part C's `astInitPlot3D_` makes; the per-axis typed accessors become overridable where C's vtab has them overridden.
- `PlotDrawState`: the major and minor tick values the last grid drew on each axis, C's `SaveTick`, read by Task 5.
- `Plot3DSplit`: `static Split split(FrameSet fs, String cls)`, C's `SplitFrameSet`, whose result has the three FrameSets, their axes' labels and world axes, and the base plane; and `static FrameSet fset3D(FrameSet)`.
- `Plot3DFace implements Grf`: `Plot3DFace(Plot3D owner, int plane)`, C's `Plot3DLine`, `Plot3DMark`, `Plot3DText`, `Plot3DTxExt`, `Plot3DQch`, `Plot3DAttr`, `Plot3DCap`, `Plot3DScales` and `Plot3DFlush`.
  It asks the owner for its Grf3D at each call, so `setGrf3D` needs no rebuilding.

- [ ] **Step 1: Write the failing tests.**
  - `Plot3DConstructOracleTest`: every construction, change and refusal of `plot3d_construct_oracle`, whose probe is run again at the pin.
  - `Plot3DAttrsOracleTest`: every case of `plot3d_attrs_oracle`.
  - `Plot3DTest`: the tests of `test_plot3d.rs` from `plot3d_permuting_axes_updates_the_plots_before_the_remap` to `plot3d_forwards_the_frameset_methods_c_inherits`; `plot3d_rejects_axis_4`; the two deferred tests.
  - A copy and its original changed in turn, each compared with its dump before (Review Focus 1).
  - Every case of the construction built with `LogGrf3D` and with the module a new Plot3D has: the inner Plots are the same.
    If they are not, the size of the text decides an edge in C too, and the difference is recorded.
  - Two threads each building, changing and copying their own Plot3D.
- [ ] **Step 2:** Run them.
  Expected: they do not compile for want of the class.
- [ ] **Step 3:** Port `plot3d/mod.rs`, `split.rs`, `face.rs` and `attrs.rs`, checked against `plot3d.c`.
  A new Plot3D draws through a `LogGrf3D` that throws its log away until Task 6 gives it a `DefaultGrf3D`.
- [ ] **Step 4:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 5:** Record the faults of C met here: the axis indices not swapped, the inner Plots brought up to date too early in two ways, and the last Frame's Domain not checked.
- [ ] **Step 6:** Commit `Add the Plot3D class and its three Plots`.

### Task 4: Attribute strings and dumps

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/Plot3DStrings.java`, `Plot3DSerial.java`, `src/test/resources/oracle/plot3d_{attr_strings,native}.json`
- Modify: `Plot3D.java`, `ObjectRegistry.java`
- Test: create `Plot3DStringsOracleTest.java`, `Plot3DDumpTest.java`; modify `LoaderTableTest.java`, `NativeClassesTest.java`, `FrameCorruptInputTest.java`, `LoaderHardeningTest.java`, `HardeningOracleTest.java`

**Interfaces, consumed:** `Plot3D.plane`, `updatePlots`, `Plot3DSplit`.

**Interfaces, produced:** `Plot3D(NativeNode)`; `Plot3DStrings`, with the four static functions `PlotStrings` has; `Plot3DSerial.dump(Plot3D, NativeNode)` and `load(Plot3D, NativeNode)`.

- [ ] **Step 1: Write the failing tests.**
  - `Plot3DStringsOracleTest`: every operation and dump of `plot3d_attr_strings_oracle`, but for the reads of values that a grid works out, which Task 5 adds; the unusable root corners; the suffixes.
  - `Plot3DDumpTest`: every row of `plot3d/cases.txt` whose actions only change the Plot3D gives `expected/<name>.dump` under C's `compare_dumps` rule; every dump of `plot3d_native_oracle`; each read back and written again is the same text; the Norm, the graphics box for each root corner and for reversed corners, and the pixel Frame that is not there.
  - A Plot3D through XmlChan and YamlChan and back is equal to the original.
  - The Plot3D cases the hardening and corrupt-input tests leave out now.
- [ ] **Step 2:** Run them.
  Expected: they fail, a Plot3D being dumped as a Plot and its suffixes not known.
- [ ] **Step 3:** Port `attributes/plot3d.rs` and `plot3d/serial.rs`, checked against `SetAttrib`, `GetAttrib`, `Dump` and `astLoadPlot3D_`.
- [ ] **Step 4:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 5:** Record the root corner's message, the suffix taken from the value, the graphics box not dumped, and `PixFrm` not checked.
- [ ] **Step 6:** Commit `Set a Plot3D's attributes by name, and dump and load it`.

### Task 5: Drawing

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/Plot3DDraw.java`, `src/test/resources/oracle/plot3d_draw.json`
- Modify: `Plot3D.java`
- Test: create `Plot3DDrawTest.java`; modify `Plot3DStringsOracleTest.java`, `Plot3DTest.java`

**Interfaces, consumed:** the ticks of `PlotDrawState`, `Plot3DFace`, `LogGrf3D`.

**Interfaces, produced:** `Plot3D.grid()`, `border()`, `mark(..)`, `text(..)`, `polyCurve(..)` and `regionOutline(..)`, with `Plot`'s signatures; the refusals of the spec.

- [ ] **Step 1: Write the failing tests.**
  - `Plot3DDrawTest`: every row of `cases.txt`, by its actions, gives `expected/<name>.log` byte for byte, with the Grf3D given to the constructor, and its dump afterwards `expected/<name>.dump`.
    A row that differs is traced; if its cause is the last digit of a SphMap's arithmetic, it is listed with that cause, and a second test fails if a listed row comes to match.
  - The errors of `plot3d_draw_oracle`, with their messages; `border` after an error draws nothing.
  - `tick_values_are_cleared_after_a_failed_grid` and `force_exterior_is_restored_after_a_failed_grid`; then the same Plot3D draws the whole grid (Review Focus 5).
  - The reads of values a grid works out, from the attribute-string cases.
  - By reflection, every public method that `Plot` declares is either overridden by `Plot3D`, or named in the test as one that needs no overriding with the reason (Review Focus 2); `boundingBox`, `clip`, `curve`, `genCurve`, `gridLine`, `getGrf` and `setGrf` throw, the first five with C's status and message.
  - A box with its corners reversed draws the log C draws, by a new case in `plot3d_box_probe.c` if no row has one (Review Focus 4).
- [ ] **Step 2:** Run them.
  Expected: they fail, a Plot3D drawing as a Plot does.
- [ ] **Step 3:** Port `plot3d/draw.rs`, checked against `Grid`, `GridExterior`, `Border`, `Text`, `Mark` and `PolyCurve`; `polyCurve` from C, if Rust has none.
- [ ] **Step 4:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 5:** Record the border drawn after an error, the ticks left after one, the unset values read, and the mirrored labels and text in pieces.
  Say in the Javadoc of `Plot3D` what a user would see of them.
- [ ] **Step 6:** Commit `Draw the grid, border, text and markers of a Plot3D`.

### Task 6: Drawing on the screen

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/grf/DefaultGrf3D.java`, `grf/Camera3D.java`; `src/test/resources/probes/plot3d_svg_probe.c` and its output
- Modify: `Plot3D.java`, `astjava-api.txt`
- Test: create `grf/Camera3DTest.java`, `grf/DefaultGrf3DTest.java`

**Interfaces, consumed:** `Grf3D`, `TextPlane`.

**Interfaces, produced:**

- `public final class Camera3D`, immutable: `static Camera3D automatic(double[] graphbox)`; `double getAzimuth()`, `getElevation()`, `getZoom()`, `boolean isPerspective()`; `Camera3D withAzimuth(double)`, `withElevation(double)` held to 89 degrees either way, `withZoom(double)` held to 0.05 to 20, `withPerspective(boolean)`; package-private `double[] window()` and `double[] project(double x, double y, double z)`, null behind the eye.
- `public class DefaultGrf3D implements Grf3D`: `DefaultGrf3D()`; `setCamera(Camera3D)`, `getCamera()`, null meaning the automatic one for what was drawn; `setCharHeight(double)`, `getCharHeight()`, in graphics units, by default a fiftieth of the box's mean side; `setFont(Font)`; `setBackground(Color)`; `paint(Graphics g)`, over the clip's bounds; `paint(Graphics2D g, int width, int height)`; `clear()`.
- A new Plot3D has a `DefaultGrf3D`, which is told the graphics box.

- [ ] **Step 1: Write the failing tests.**
  - `Camera3DTest`: the camera tests of `test_grf3d.rs`; and for `svg_persp`, `svg_ortho`, `svg_rootcorner5` and `svg_behind`, whose SVGs the probe takes from C, every point of every polyline is where the camera puts the logged point, to the whole pixel C writes.
  - `DefaultGrf3DTest`, on off-screen images:
    the outline of a drawn string lies in the box `txExt` gives, for all nine justifications in a tilted plane;
    text seen from behind, upside down and both reads left to right and is on the same side of its reference point;
    a string twice as far away is half as high, and a string along a receding axis lies along the axis's projection, which is what the text facing the screen does not do;
    line widths, styles and colours reach the picture;
    painting from two viewpoints calls the Plot3D once;
    `clear` leaves nothing to paint.
  - The eye inside the box, in the plane of a face, and at 89 degrees, at zooms of 0.05 and 20, for every grid row: nothing throws, nothing painted is not a number, and a line that passes behind the eye is cut at the eye's plane (Review Focus 3).
  - Boxes of 1, 100 and 1 by 2 by 0.1: the whole box is in the automatic picture, and a character is legible (Review Focus 4).
  - `Plot3D.paint` paints what its Grf3D recorded, and a Grf3D's exception becomes `AST__GRFER`.
- [ ] **Step 2:** Run them.
  Expected: they do not compile for want of the classes.
- [ ] **Step 3:** Port `camera.rs`; write `DefaultGrf3D`, with the glyph outlines kept in world coordinates and put through the camera at each paint, and the four boxes of `webgl_grf3d.js` for text that is turned.
- [ ] **Step 4:** Time a paint of `cube` at 1800 by 1600, for the report.
  Expected: under 10 ms after warming up.
- [ ] **Step 5:** The tests pass; `mvn -B verify` passes; commit `Draw a Plot3D on the screen from any viewpoint`.

### Task 7: The demo's 3-D tab

**Files:**
- Create, in `demo/plot-demo/src/main/java/uk/ac/starlink/ast/demo/`: `Case3D.java`, `Cases3D.java`, `Grid3D.java`, `CubePanel.java`, `CubeTab.java`; `demo/plot-demo/src/main/resources/`, C's SVGs of the cases from the automatic viewpoint, by `plot3d_svg_probe.c`
- Modify: `PlotDemo.java`, `demo/plot-demo/README.md`
- Test: create `Cases3DTest.java`, `Grid3DTest.java`, `CubePanelTest.java`

**Interfaces, consumed:** `Plot3D`, `DefaultGrf3D`, `Camera3D`, the demo's `Fixtures` and `ReferenceSvg`.

**Interfaces, produced:**

- `Cases3D`: `static List<Case3D> load(Path fixtures)`; `Case3D` has `name()`, `attributes()`, `graphicsBox()`, `baseBox()`, `Frame frame()` and `String cSvg()`.
- `Grid3D`: `static Grid3D draw(Case3D c, String attributes, double charHeight)`, throwing what the library throws; `paint(Graphics2D, int, int, Camera3D)`; `Camera3D automatic()`.
- `CubePanel`: a component that shows a `Grid3D`; `turn(double dx, double dy)`, `zoom(double notches)`, `reset()`, `setPerspective(boolean)`, `status()`.
- `CubeTab`: a list of the cases, the live panel, C's picture, the controls and the status line.

- [ ] **Step 1: Write the failing tests.**
  - `Cases3DTest`: the names are the rows of `cases.txt` whose only action is `grid`, in its order, and then the unit cube; each has C's SVG.
  - `Grid3DTest`: every case draws and paints something from four viewpoints.
  - `CubePanelTest`, without a window: a drag of 10 pixels right takes 5 degrees from the azimuth; a drag past 89 degrees stops; `reset` brings back the automatic view; attributes that are refused leave the last grid, the viewpoint and a message (Review Focus 5); choosing another case resets the viewpoint.
  - The command `3d cube cube.png` writes a picture and gives 0; an unknown case gives 1 and lists the names.
- [ ] **Step 2:** Run them.
  Expected: they do not compile for want of the classes.
- [ ] **Step 3:** Write the classes and the tab.
- [ ] **Step 4:** Start the window, look at every case from several viewpoints beside C's picture, and correct what is wrong.
- [ ] **Step 5:** Both builds pass; commit `Add a 3-D tab to the plot demo`.

### Task 8: The report

**Files:**
- Create: `docs/reports/2026-12-27-phase25-report.md`
- Modify: `README.md`, `CLAUDE.md` if it says what the library lacks, `docs/rust-c-differences.md`

- [ ] **Step 1:** Search the sources and documents for what still says Plot3D is missing or waits for a later phase, and correct it.
- [ ] **Step 2:** Compare the public classes of `ast.h` with Java's, and list in the report any C class or function Java still lacks, with the reason.
- [ ] **Step 3:** Run the tests on JDK 27, after the JDK 21 `verify` has finished, and the suite in one other class order.
- [ ] **Step 4:** Write the report: what was added, the pins, the counts of tests, the rulings, the timings, the faults of C, what waits for Rust (the NaN kernels, the SphMap speed-ups and C's four newer pull requests).
- [ ] **Step 5:** Commit `Report phase 25`.
