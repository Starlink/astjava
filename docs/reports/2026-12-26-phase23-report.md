# Pure-Java AST: phase 23 report

## Summary

Phase 23 added `Moc` and `MocChan`, by the plan [`2026-12-26-pure-java-ast-phase23-moc.md`](../superpowers/plans/2026-12-26-pure-java-ast-phase23-moc.md) and its design, [`2026-12-26-pure-java-ast-phase23-moc-design.md`](../superpowers/specs/2026-12-26-pure-java-ast-phase23-moc-design.md).
The pins did not move: C `b8c42f7b`, Rust `6c9bf0b0` and starjava `e3eab2b2`.
`mvn verify` passes on JDK 21 with 6,759 tests, none skipped, which pass on the JDK 27 runtime too.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.

## What was done

| Task | Commit | What |
| --- | --- | --- |
| 1 | Add the Moc class and its cells | The ranges of cells, the attributes, `addCell`, `getCell`, `testCell` and the dump |
| 2 | Add the boundary of a Moc | Moc as a Region: its mesh, bounds, trace and default uncertainty; `cellBoundary` |
| 3 | Read and write the text and FITS forms of a Moc | `addMocString`, `getMocString`, `addMocData`, `getMocData` and `getMocHeader` |
| 4 | Make Mocs from Regions and pixel masks | `addRegion`, `addPixelMask` and its six typed forms |
| 5 | Add MocChan | A Channel of the string and JSON forms |

## C's public members and Java's

| C | Java |
| --- | --- |
| `astMoc` | `Moc()` |
| `astAddCell`, `astAddRegion`, `astGetCell`, `astTestCell` | `addCell`, `addRegion`, `getCell`, `testCell` |
| `astAddPixelMask<X>` | `addPixelMask` and `addPixelMask{B,S,I,L,F,D}` |
| `astAddMocData`, `astGetMocData`, `astGetMocHeader` | `addMocData` for `int[]` and `long[]`, `getMocData`, `getMocHeader` |
| `astAddMocString`, `astGetMocString` | `addMocString`, `getMocString` |
| MaxOrder, MinOrder, MaxRes, MinRes | a getter and a setter each |
| MocArea, MocLength, MocType | a getter each |
| `astMocChan` | `MocChan(InputStream, OutputStream)`, and a protected constructor for a subclass with its own source and sink |
| MocFormat, MocLineLen | a getter and a setter each |
| `astRead`, `astWrite` of a MocChan | `read`, `write` |

`Moc.cellBoundary` has no C function behind it: it is Rust's `cell_boundary`.
Left out, as the design says, are the masks of unsigned and `long double` pixels, which Java has no types for, and `astAddPixelMask8<X>`, whose arrays are longer than Java's can be.

## How the results were compared

- The captures of C in Rust's oracle tests, in JSON: `region_moc`, `region_moc_text`, `region_moc_add` and `mocchan`.
- C's `testmoc.c`, `testmocboundary.c`, `testmoccds.c` and `testmocchan.c`, translated.
  `testmoccds.c` holds what the HEALPix and MOC libraries of the CDS give for 120 positions, 65 cones, 12 polygons and a MOC in text.
- The cases of Mocs and MocChans in the tests of dumps, tracing, plotting and loading, which were left out until now.
- A probe of C, `moc_cell_boundary_probe.c`, for `cellBoundary`.
- 4,000 random Circles, Boxes, Ellipses, Intervals, Polygons and pixel masks in four coordinate systems and five projections, at orders 0 to 27 and with MinOrder set and not, some negated or open, made into Mocs by Java and by C.
  Five have no MaxOrder and are too small for any, which Java refuses and C crashes on.
  Of the other 3,995, 3,983 have the cells that C built with `-ffp-contract=off` gives.
  The 12 others are Polygons a fraction of an arc-second across, 11 of which also differ between that build and the default one of C, as 44 more do; the last is one that Java inverts and C does not (see below).
  This comparison is not kept as a test, since it needs the C library.
- 250 more random cases that are kept, in `MocCombineTest`: one to three Regions or masks combined by `AST__AND`, `AST__OR` and `AST__XOR`, a third of them near a pole and a third near RA zero.
  `moc_combine_probe.c` makes them, and leaves out any that moving the areas by 1E-11 radians would change.

## Timings

Milliseconds on an Apple M1 Ultra with other work running, the best of several calls: Java on JDK 21 after warming up, and C at `-O3`.
Both give the same number of cells.

| | Java | C |
| --- | --- | --- |
| `addRegion`, Circle of 1 degree, MaxOrder 10 | 1.4 | 1.9 |
| the same, MaxOrder 12 | 1.8 | 2.9 |
| Circle of 10 degrees, MaxOrder 10 | 3.8 | 5.8 |
| the same, MaxOrder 12 | 13.5 | 22.2 |
| Circle of 60 degrees, MaxOrder 10 | 21.8 | 29.9 |
| the same, MaxOrder 12 | 108 | 166 |
| `addPixelMaskD`, 2000 by 2000 pixels, MaxOrder 17 | 63 | 201 |

## Rulings

- The way of combining is checked before anything else, and a value that is not one of the three is refused, where C may accept it or leave the Moc corrupt.
- The default uncertainty of a Moc is that of the cells it has now; C keeps an old one.
- `MOCTOOL` in the FITS header names AST 9.5.0, the version this library reports.
- A pixel mask over a cube whose first axis is not a sky axis works; C and Rust refuse it.
- MaxOrder is set only when a search has succeeded, so that a call that fails leaves the Moc as it was.
- Cells that are divided are searched in groups, not all those of an order at once, so that memory is bounded; the cells found are the same.
- A box of cells beyond 2^30 is an error, as no HEALPix grid reaches that far.
- The Moc of a PointList covers most of the sky, and that of a very small Polygon may be inverted, as in C.
- `AST__AND` with an empty Moc or an empty area does what C does, which is not always to give an empty Moc.
- The two old MocChan fixtures load but do not come back byte for byte, since C now words a comment differently; C and Rust exclude them for the same reason.

## What C and Rust should hear of

Nine faults in C were found, each with an entry in [`c-library-bugs.md`](../c-library-bugs.md) and a program that shows it:

- A Moc keeps the default uncertainty it had before its cells changed.
- Adding a Moc to itself reads memory that has been freed.
- A pixel mask fails if the first axis of its cube is not a sky axis.
- A Moc of a PointList covers most of the sky.
- A Moc of a very small Region, with MaxOrder not set, writes past an array on the stack.
- The Moc of a small Polygon may hold the rest of the sky.
- The intersection of a Moc with nothing may not be empty.
- The boundary of a Moc with a high MaxOrder may need any amount of memory.
- A Moc keeps the grid of points inside it that it had before its cells changed.

The third is in Rust's source too, and so is the seventh; the sixth and the eighth are probably in Rust, which was not run.
The section "Moc" of [`rust-c-differences.md`](../rust-c-differences.md) has twelve entries.

## What phase 24 needs

- `StcsChan`, with Rust's `Region::remap_frame`, and the tests that wait for it, `check_stcs_figure` of Rust's `test_moc.rs` among them.
- For the demo: `addRegion` for the Moc of an STC-S Region, `getMocLength` and `getCell` for its cells, and `cellBoundary` for the outline of each, as Rust's `ast-plot-demo` draws them.
