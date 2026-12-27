# Phase 25: Plot3D, and turning it in the plot demo

## Why

AST in C, Java and Rust should have the same features, so that nobody has to remember which library lacks what.
Plot3D, which draws an annotated grid round a three-dimensional coordinate system such as a spectral cube, is the last class Java lacks.

A picture can only be judged by looking at it, so the demo that shows Plot3D is part of the phase.
The user prefers Rust's WebGL view to its SVG one because the text lies in three dimensions and so follows the axes as the view turns; the Java view must do the same.

## Goals

- C's Plot3D can be used from Java, with every attribute it has.
- What it draws, dumps and refuses is C's, held to C's logs of its graphics calls and to values captured from C.
- An application can show a Plot3D on the screen with what the library provides, as it can a Plot.
- The demo shows C's Plot3D test cases, which the user can turn, zoom and compare with C's picture.
- The Rust pin moves to the present `main`, and what changed there is carried over or recorded.

## Non-goals

- The NaN path of the Mappings, which waits for Rust's pull request 67.
- C's pull requests 140, 142, 144 and 145, which wait for Rust to pin them.
- Fixing in Java alone the faults of C that give wrong but repeatable results.
- Hidden surfaces, lighting or filled faces: a Plot3D draws lines, markers and text.

## Constraints

- `CLAUDE.md` holds: Java 8, no runtime dependency, no heuristic C lacks, expected values from C, British spelling.
- The pins become Rust `715f1e21` and C `b8c42f7b`, which that Rust commit still pins.
- Code is ported from Rust with C as the final reference.
- jniast has neither Plot3D nor a 3-D graphics interface, so their Java form is ours; it follows jniast's `Plot` and `Grf`.
- The demo gets no new dependency.

## Approaches

What to provide for drawing:

1. **Plot3D, the interface, a logging module, a module that draws on the screen, and the demo** (chosen by the user).
2. **Plot3D, the interface and a logging module.**
   It can be tested, but nobody can see a picture without writing a graphics module.

How to draw on the screen:

1. **Java 2D, with each letter's outline put through the camera** (chosen by the user from a trial).
   The trial drew Rust's recorded cube in about 2.4 ms a frame at 1800 by 1600, into an image in memory.
   Text lies in its own plane and stays sharp at any zoom, line widths work, and it needs nothing but the JDK.
2. **OpenGL through JOGL.**
   It would add native code, and there are no surfaces or lighting for it to draw.
3. **JavaFX 3D.**
   It has no line primitive, and its current versions need a recent JDK.
4. **Drawing an SVG for each view, as Rust's first demo does.**
   Its text faces the screen and so does not follow the axes.

Where the drawing module lives:

1. **In the library, as `DefaultGrf3D` beside `DefaultGrf`** (this design's choice).
   An application can then show a Plot3D as it shows a Plot.
2. **In the demo.**
   Every application would have to copy it.

## The library

### Plot3D

`public class Plot3D extends Plot`, with one constructor, `Plot3D(Frame frame, float[] graphbox, double[] basebox)`, whose boxes have six elements each.

- `getNorm(int axis)`, `setNorm(int axis, double value)`; `getRootCorner()`, `setRootCorner(String corner)`.
- `getGrf3D()`, `setGrf3D(Grf3D grf)`.
- Every Plot attribute works through `set`, `get`, `test` and `clear` as in C, with the plane suffixes `_XY`, `_XZ` and `_YZ`, and the axis-specific members of `Plot` accept axis 3.
- `grid`, `border`, `mark`, `text` and `regionOutline` draw.
  The up vector given to `text` has three elements.
- The methods C says cannot be used with a Plot3D throw what C reports: `boundingBox`, `clip`, `curve`, `genCurve`, `gridLine` and `polyCurve`.
  `setGrf` and `getGrf` are refused in the same way, as C refuses `astGrfSet`, and their messages name `setGrf3D` and `getGrf3D`.
- `paint(Graphics)` and `clear()` go to the Grf3D, as a Plot's go to its Grf.
- Adding, removing and remapping Frames, and merging a FrameSet, bring the three inner Plots up to date in C's order.
- Its Native, XML and YAML dumps are C's.

### Grf3D

`public interface Grf3D`, in the form of `Grf`, with C's functions `attr`, `cap`, `flush`, `line`, `mark`, `qch`, `text` and `txExt`, and `paint` and `clear` as `Grf` has.
It has no `scales`, since the three axes of the graphics space have the same units.
The constants are those of `Grf`.

### Graphics modules

In `uk.ac.starlink.ast.grf`:

- **`LogGrf3D`** writes the log of C's `grf3d_log.c`, byte for byte, with its text sizes and its millimetres-per-unit scale.
  It draws no picture.
- **`DefaultGrf3D`** records what is drawn and paints it on a `Graphics2D` through a camera.
  Painting again from another viewpoint does not draw the Plot3D again.
- **`Camera3D`** is an immutable viewpoint: azimuth, elevation, zoom, and perspective or orthographic.
  Its automatic viewpoint and the window it fits are C's (`astGrf3DLogAutoCamera`, `astGrf3DLogFitWindow`), and so is its projection.

`DefaultGrf3D` measures text with the font it draws with, in the text's own plane.
Text seen from behind or upside down is turned to read normally and keeps its place, by the rule C's module uses.
Zooming magnifies the picture and leaves the eye where it is, as in Rust's viewers, so the strength of the perspective does not change.
A line that passes behind the eye is cut there: the eye is always outside the box, but what is drawn need not be inside it.
Colours follow PGPLOT's table, as `DefaultGrf`'s do.
The size of its characters in the graphics space can be set.

### Faults of C

Rust's `docs/issues/c-library-quirks.md` lists C's faults in Plot3D.
Each goes in `docs/c-library-bugs.md` with a reproducer, after a check that C has it at the pin.

Java does the right thing, as Rust does, where C uses memory it never set or goes on after an error:

- a Plot3D read from a dump has no graphics box in C; Java recovers it from the inner Plots;
- a dump whose `PixFrm` names no Frame is refused;
- `border` draws nothing after an error;
- tick values and exterior labelling are put back on the inner Plots after a grid that fails.

Java does what C does where the result is wrong but repeatable, until the three libraries are changed together:

- the left and right axis labels of a face seen mirrored are drawn over its tick labels, and text in several pieces reads in the wrong order there;
- the labelling Plot of an axis can be paired with the other Plot's axis index;
- removing a Frame, or permuting the axes, brings the inner Plots up to date too early;
- a plane suffix is removed from the end of a setting, value included;
- the message for an unusable `RootCorner` quotes nothing;
- an unset attribute that a grid works out reads as its unset value.

The Javadoc says so where a user would meet one.

## The Rust sync

Of Rust's 71 commits since `6c9bf0b0`:

- `669cffb9` and `f6487b9b`, which merge a FrameSet into a Plot3D and remap its Frames as C does, are carried over with Plot3D.
- `9c1e3033`, which copies a CmpFrame whole, mends a fault Java does not have, since it already copies the whole Frame; Rust's test of it is translated.
- `4734b6ca` and those after it, which reach a Mapping's attributes by name, are checked against what Java has.
- The NaN kernels (`e6c023e3`, `81800377`) wait, as above.
- The rest is the JavaScript package and Rust's own SVG options, and has no counterpart.

## The demo

The window gets a third tab, "3-D".

- **Cases**: the rows of C's `ast_tester/fixtures/plot3d/cases.txt` whose only action is to draw a grid, and the cube of `skyspec3d.head`, read from the fixtures directory the demo already finds.
- **Live view**: Java's Plot3D through `DefaultGrf3D`.
  Dragging turns it, half a degree a pixel; the wheel zooms; the elevation stops at 89 degrees either way.
- **C's picture**: beside it, the SVG that C's logging module draws of the same case from the automatic viewpoint, by JSVG as in the "Grids" tab.
  C draws text facing the screen, and the panel says so.
- **Controls**: "Perspective", "Reset view", the text size, and the attributes field the first tab has.
- **Status line**: azimuth, elevation, zoom and the time the last frame took.
- If the attributes are refused, the message is shown and the last picture stays.

`PlotDemo 3d <case> <file.png>` writes the picture without a window.

## Tests

- **C's logs**: every row of `cases.txt` through `LogGrf3D`, byte for byte with C's `expected/*.log`, and its dump with `expected/*.dump`.
  A row that goes through a SphMap can differ from C in the last digit written; any such row is listed with its cause, never given a looser comparison.
- **C's values**: Rust's captures of the constructor, attributes, attribute strings, drawing, dumps and logging module, each run again at the pin by its probe.
- **C's programs**: `testplot3dattr.c`, `testgrf3dlog.c`, `testplot3dlog.c`, and the Plot3D parts of `testcorruptinput.c`, `test_plot3d.rs`, `test_grf3d.rs` and the deferred tests of `src/test/resources/deferred`.
- **The camera against C**: the ends of the lines in C's SVGs, in perspective, orthographic and from behind the box, agree with `Camera3D`'s projection to the whole pixel C writes.
- **Text in its plane**: the outline of a drawn string lies in the box `txExt` gives for it, for each justification, and for each of the four ways it can be turned.
- **Thread safety**: as in every phase, two threads each with their own Plot3D give what one does.
- **The demo**, without a window: every case drawn, at several viewpoints, and the command.
- `mvn verify` passes on JDK 21, the tests on JDK 27, and the demo's build on JDK 21.
- **By eye**: the user's check of the 3-D tab, since no test here can say whether a picture is right.

## Documents

- A report, `docs/reports/2026-12-27-phase25-report.md`.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md`.
- `README.md`, which says Plot3D is not ported yet, and `demo/plot-demo/README.md`.

## Left to the builder

- Private class structure, including how `Plot` opens to a subclass whose base Frame has three axes.
- The text of the Javadoc, drawn from C's prologues.
- Colours, sizes and wording in the demo.
