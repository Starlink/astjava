# Pure-Java AST: phase 25 report

## Summary

Phase 25 added `Plot3D`, the last class of the C library that was missing, with an interface for 3-D graphics, a module that logs its calls, one that draws on the screen from any viewpoint, and a tab in the plot demo where the cube can be turned.
The plan is [`2026-12-27-pure-java-ast-phase25-plot3d.md`](../superpowers/plans/2026-12-27-pure-java-ast-phase25-plot3d.md) and its design [`2026-12-27-pure-java-ast-phase25-plot3d-design.md`](../superpowers/specs/2026-12-27-pure-java-ast-phase25-plot3d-design.md).
The Rust pin moved to `715f1e21`; C stays at `b8c42f7b` and starjava at `e3eab2b2`.
`mvn verify` passes on JDK 21 with 7,093 tests, none skipped, which pass on the JDK 27 runtime too and with the classes in another order; the demo's build passes with 68.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.

## What was done

| Task | Commit | What |
| --- | --- | --- |
| 1 | Move the Rust pin to 715f1e21 | The sync, with Rust's new tests of attributes by name and of copying a CmpFrame |
| 2 | Add the Grf3D interface and its logging module | `Grf3D` and `LogGrf3D` |
| 3 | Add the Plot3D class and its three Plots | The constructor, the Frames, Norm, RootCorner, equality and copying |
| 4 | Set a Plot3D's attributes by name, and dump and load it | The plane suffixes, and the Native, XML and YAML dumps |
| 5 | Draw the grid, border, text and markers of a Plot3D | The drawing, and what a Plot3D refuses |
| 6 | Draw a Plot3D on the screen from any viewpoint | `Camera3D` and `DefaultGrf3D` |
| 7 | Add a 3-D tab to the plot demo | The tab, and the command `3d` |

## C's public members and Java's

| C | Java |
| --- | --- |
| `astPlot3D` | `Plot3D(Frame, float[], double[])` |
| Norm, RootCorner | a getter and a setter each |
| The functions of `grf3d.h`, given by linking | `Grf3D`, given by `setGrf3D` |
| `grf3d_log.c` | `LogGrf3D`, without its pictures |
| `astBoundingBox`, `astClip`, `astCurve`, `astGenCurve`, `astGridLine`, `astPolyCurve`, which refuse a Plot3D | The same methods, with C's status and message |

`DefaultGrf3D` and `Camera3D` have no counterpart in C, as `DefaultGrf` has none.

### What Java still lacks

The phase 21 report lists 91 functions and macros in C's documentation that have no Java member of the same name, 16 of them because their classes were not ported.
All 16 are now there, and C's headers have gained no public function since.
The other 75 are left out on purpose, for the reasons in [that report](2026-12-25-phase21-report.md): the Java runtime does their work, or Java has them in another form.

## How the results were compared

- C's fixtures, `ast_tester/fixtures/plot3d`: the 28 cases give C's log of graphics calls and C's dump, byte for byte.
- Values captured from C for the constructor, attributes, attribute strings, drawing, dumps and the logging module.
- `Camera3D` puts the ends of the lines in C's SVGs at the same whole pixel, in perspective, orthographic, with another root corner and from behind the box.
- `plot3d_box_probe.c` gives C's drawing in graphics boxes with their corners reversed on one or more axes.
- Text drawn by `DefaultGrf3D` lies in the box it reports for it, for each justification and each way the text can be turned.

## The demo

Each of the 15 cases was looked at beside C's picture from the first view, and `cube` from other sides too.
The lines, ticks and labels are the same, but for the direction of the text, which in Java lies in the planes of the faces and in C's pictures faces the screen.
The window has been driven by tests, and its tab painted into a picture, but not turned by hand.

A paint of `cube` at 1800 by 1600 pixels takes 2.7 ms in the middle of 360 azimuths, 3.1 ms at the 95th percentile and 3.7 ms at worst, on an Apple M1 Ultra with other work running, on JDK 21 after warming up.

## Rulings

- `polyCurve` is refused, as in C's source and log, where the design first said that C draws it.
- `getGrf` and `setGrf` of a Plot3D are refused with `AST__NAXIN`, and their messages name `getGrf3D` and `setGrf3D`; `bBuf` and `eBuf` fail with `AST__GRFER`, since a Grf3D has no buffering.
- The class named in the message about a setting without `=` is now the one C names, for every Frame class.
- `LogGrf3D` counts the characters of text, as `LogGrf` does, where C counts bytes.
- Zooming magnifies the picture and leaves the eye where it is, as in Rust's viewers.
- The picture shows 1.16 times C's window and keeps its proportions, where C stretches the window to the page and can cut labels off.
- Text is turned to read normally by where its plane and its up vector are seen on the screen, where C compares its up vector with the camera's, which turns text seen nearly edge-on the wrong way.
- A point behind the eye is not projected, where C and Rust project it mirrored.
- `DefaultGrf3D` is told the graphics box with `setGraphicsBox`, and also has a constructor that takes the component to repaint.
- A character is a thirtieth of the mean side of the graphics box high, about a fiftieth of the picture; a fiftieth of the side could not be read in the demo.
- Three of the 165 inverse points of the constructor's test are held to the movement that one unit in the last place of the world coordinate makes.
- C's pictures for the demo stay in the output of the library's probe `plot3d_svg_probe`, and the demo's build takes them from there.

## What C and Rust should hear of

Fourteen faults of C, each with an entry in [`c-library-bugs.md`](../c-library-bugs.md), and all but one with a program that shows it:

- The Plot that labels an axis is paired with the other Plot's axis.
- Removing a Frame uses the old index of the pixel Frame.
- The inner Plots are updated before the axes are remapped, and not after.
- A Plot made from a Plot never examines the Domain of its last Frame.
- An unusable RootCorner is reported without its text.
- A plane's suffix is taken out of the value of a setting.
- A Plot3D read from a dump has no graphics box, which is the fault without a program, since what it draws depends on what the memory held.
- The loader does not check `PixFrm`.
- Three edges of the box are drawn after an error.
- A grid that fails leaves tick values in an inner Plot.
- A setting of one plane is lost when a dump is read, if the Plot3D as a whole has that attribute set.
- An outline that fails leaves its Region in the Plot3D as the current Frame.
- There are no values for the attributes a grid works out.
- Labels of a mirrored face are drawn towards the plot, and so over its numbers.

Java does as Rust does in each but the outline, where Rust mends only a failure to draw and Java also one to add the Region: it mends those that use unset memory, accept a bad dump or go on after an error, and keeps the others until the three libraries change together.
[`rust-c-differences.md`](../rust-c-differences.md) has four entries on Plot3D.

## What waits

- The Mapping kernels that carry bad values as NaN, for Rust's pull request 67.
- C's pull requests 140, 142, 144 and 145, for Rust's pull request 75, which pins them.
- Sending the faults of C, and the differences from Rust, to those projects.
