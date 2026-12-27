# Phase 24: StcsChan, and STC-S regions and MOCs in the plot demo

## Why

AST in C, Java and Rust should have the same features, so that nobody has to remember which library lacks what.
StcsChan and Plot3D are the classes Java still lacks; this phase adds StcsChan, which reads and writes the IVOA's STC-S descriptions of areas of sky, time and spectrum.

With it the Java plot demo can show what Rust's shows: the region of an STC-S document, and every cell of the MOC that AST makes of it.
The user checks a MOC by zooming in and seeing how its cells follow the region's boundary at different orders, so zooming and panning are part of the demo and not an extra.

## Goals

- C's StcsChan can be used from Java, with every attribute it has.
- What it reads, writes, warns of and refuses is C's, checked against C's own corpus of 54 documents and against values captured from C.
- The Moc of each document's region has exactly C's cells.
- The demo draws a document's region and every cell of its Moc, at an order the user chooses, and can be zoomed and panned.
- The deferred tests that wait only for StcsChan are translated and leave `src/test/resources/deferred`.

## Non-goals

- Plot3D, which is phase 25.
- C's five example programs (`stcschan-demo1.c` to `stcschan-demo5.c`).
- Fixing in Java alone the faults of C that give wrong but repeatable results, but for the Error of a StartTime or StopTime and the clearing of StcsProps, below.

## Constraints

- `CLAUDE.md` holds: Java 8, no runtime dependency, no heuristic C lacks, expected values from C, British spelling.
- The pins stay at C `b8c42f7b` and Rust `6c9bf0b0`; Rust's main still pins the same C commit.
- Code is ported from Rust with C as the final reference.
- The demo draws only AST's own cells and uses only the library's public API.
- The demo gets no new dependency.

## Approaches

1. **StcsChan and the demo in one phase, with the demo's view a second tab of the existing window** (chosen by the user).
2. **A separate demo program.**
   It would repeat the build, the CI job and the plotting code.
3. **StcsChan alone, and the demo later.**
   It would leave nothing to look at until another phase.

For the zoom:

1. **Magnify the finished region and cells, and draw the grid afresh for the part in view** (chosen).
   A Plot's outline of a Circle of 10 degrees, drawn 700 pixels across and magnified 50 times, is at most 1.8 pixels from the true curve, so magnifying it does not mislead.
   Drawing the grid afresh takes about 10 ms, and keeps its labels in view and right.
2. **Magnify everything, as Rust does.**
   The grid's labels drift out of view, so the user cannot see where they are.
3. **Draw everything afresh.**
   The cells of a high order take much longer than the grid, and the user would wait at each turn of the wheel.

## StcsChan

`public class StcsChan extends Channel`, with the constructors MocChan and YamlChan have: a public one taking the streams, and a protected one for subclasses that override `source` and `sink`.

| Attribute | Default | Members |
| --- | --- | --- |
| StcsArea | true | `getStcsArea`, `setStcsArea` |
| StcsCoords | false | `getStcsCoords`, `setStcsCoords` |
| StcsProps | false | `getStcsProps`, `setStcsProps` |
| StcsLength | 70 | `getStcsLength`, `setStcsLength`; a negative value is stored as 0 |

- `read` gives a Region, a PointList or a KeyMap as the attributes ask, or a KeyMap of those that were asked for if more than one was.
- `write` takes a Region or a KeyMap.
- Compound regions nested more than 100 deep are refused with `AST__BADIN`, as Rust does; C has no limit and can use up its stack.

C's protected `astSet<Attribute>` functions change a Region's Frame and always remap the Region, where the public `astSet` does so only if Adaptive is set.
Writing needs that, and the package-private methods of `Region` and `Frame` that Java has for C's do it, so Rust's `remap_frame` has no counterpart.

### Faults of C

Rust's `docs/reports/2026-12-02-stcschan-c-defects.md` lists them, and 13 that matter here are still in C at the pin.
Each that C's public API can reach goes in `docs/c-library-bugs.md` with a reproducer.

Java does the right thing, as Rust does, where C crashes, uses memory it never set, or changes an object that is the caller's:

- a redshift sub-phrase that ends at `unit` or at its type (16);
- the `SPHER3` and `UNITSPHER` flavours (17);
- an Error range with fewer than two values to an axis (7);
- KeyError cleared in the caller's KeyMap (9);
- the TimeOrigin of a Region's TimeFrame cleared while a time is written, so that the text is wrong (5).

The Error of a StartTime or StopTime, which is valid STC-S, is kept, where C gives an uncertainty that is not a number or refuses the description; and the StcsProps attribute is cleared by its own name.

Java does what C does where the result is wrong but repeatable in any other way, until the three libraries are changed together:

- `write` returns 1 for an object it refuses (6);
- a dump with StcsCoords or StcsProps set cannot be read back (8);
- the last of several numbers, and every vertex of a Polygon, take the first one's format (10 and 19);
- the Moc of a Region that covers the whole sky is empty (11);
- a Position is written twice (12);
- AllSky after a time reads to a Region that cannot be written (13);
- a redshift with no Doppler definition cannot be written properly (18).

The Javadoc says so where a user would meet one.

## The demo

The window gets two tabs: "Grids", which is what it shows now, and "STC-S and MOC".

- **Documents**: a list of the corpus's documents that read to a Region on the sky, 25 of the 54, in the corpus's order.
  They are read from the fixtures directory the demo already finds, so the list cannot drift from the corpus.
- **Picture**: a grid in ICRS centred on the region, with its outline, or a marker at each point of a PointList.
  The projection is TAN for an extent under 30 degrees, ZEA under 150, and AIT otherwise, by Rust's rules for the centre and extent.
- **MOC**: a check box that draws every cell, filled and outlined, and an order from 3 to 12, taken when the slider is released.
  Cells come from `getCell` and `cellBoundary`, with points along their edges so that large cells are curved.
  A cell that cannot be filled, being cut by the edge of the projection or of the picture, is outlined through the Plot.
- **MinOrder = MaxOrder**: a check box, on at the start, as in Rust.
- **CDS bracket**: a check box that draws, in a second colour, the cells the CDS library finds wholly inside the region (filled) and those it finds the region only touches (outlined).
  Cells of AST's Moc outside those limits get a heavier outline.
  It is disabled, with the reason in its tooltip, when the corpus has no such files for the document at that order.
- **Copy MOC** and **Copy JSON** put AST's Moc on the clipboard, for Aladin or MOCPy.
- **STC-S text and warnings** are shown beside the picture.
- **Status line**: the order, the numbers of cells drawn and not filled, the counts outside the CDS limits, the time `addRegion` took, why a Moc is empty if it is, and the zoom.
- **Attributes**: the field the first tab has, applied to this Plot.

A layer the library refuses is left out and its message is shown; the others are still drawn.

`PlotDemo moc <document> <order>` prints the string MOC and opens no window.

### Zoom and pan

- The wheel zooms about the pointer, from 1 to 50 times, by 1.1 for each notch; dragging pans; a double click shows the whole picture.
- The frame of the picture stays where it is, and what is inside it is magnified and clipped to it.
- The grid is drawn afresh for the part in view, so its labels are always on the frame and right for it.
- The region's outline and the cells are magnified as shapes, so lines keep their width.
- A pan stops at the edge of the picture.
- The view is kept when the order, a layer or the attributes change, so that the same piece of boundary can be seen at one order after another; choosing another document resets it.
- If the grid of a view cannot be drawn, the region and cells still are, and the message is shown.

## What is left out

| Rust | Why |
| --- | --- |
| Its centre-rule and CDS-crate checks of Mocs | they need Rust libraries; Java's cells are held to C's exactly, and Rust has checked those |
| Zoom and pan of the plain grids | that tab compares three pictures of fixed size |
| The tests of C's example programs | the programs are not ported |

## Tests

- **C's program**: `teststcschan.c`, and the documents of Rust's `test_stcschan.rs` but for the example programs.
- **C's corpus**: every document read, written at each setting, read back and written again, with its warnings and errors, by the comparison rule its `README.md` gives.
- **C's values**: Rust's `stcschan_read` capture; the Mocs of the corpus at orders 8, 10 and 12, captured afresh at the pin, compared cell for cell at both settings of MinOrder.
- **CDS limits**: every document with CDS files has its Moc between the two sets, but for the four that cover the whole sky.
- **Random descriptions**: a probe of C that reads and writes a few hundred, compared with Java.
- **Cases left out until now**: StcsChan's in the tests of dumps, loaders and the XML corpus, and `check_stcs_figure`.
- **The demo**, without a window: every document drawn, every cell accounted for, the zoom's arithmetic, and the command.
- `mvn verify` passes on JDK 21, the tests on JDK 27, and the demo's build on JDK 21.
- **By eye**: the user's check, since no test here can say whether a picture is right.

## Documents

- A report, `docs/reports/2026-12-27-phase24-report.md`.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md`.
- `README.md`, `demo/plot-demo/README.md`, and `CLAUDE.md` if it says what the library lacks.

## Left to the builder

- Private class structure, and the text of the Javadoc, drawn from C's prologues.
- Colours, sizes and wording in the demo.
