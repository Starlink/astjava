# Pure-Java AST: phase 24 report

## Summary

Phase 24 added `StcsChan`, which reads and writes STC-S descriptions of regions, and a tab in the plot demo that shows them with the cells of their Mocs, by the plan [`2026-12-27-pure-java-ast-phase24-stcschan.md`](../superpowers/plans/2026-12-27-pure-java-ast-phase24-stcschan.md) and its design, [`2026-12-27-pure-java-ast-phase24-stcschan-design.md`](../superpowers/specs/2026-12-27-pure-java-ast-phase24-stcschan-design.md).
The pins did not move: C `b8c42f7b`, Rust `6c9bf0b0` and starjava `e3eab2b2`.
`mvn verify` passes on JDK 21 with 6,987 tests, none skipped, which pass on the JDK 27 runtime too; the demo's build passes with 56.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.
`Plot3D` is now the only class of the C library that is missing.

## What was done

| Task | Commit | What |
| --- | --- | --- |
| 1 | Add the StcsChan class and the reading of its properties | The attributes, the dump, and the words and sub-phrases of a description |
| 2 | Read STC-S descriptions | The Region, the coordinates and the properties of a description |
| 3 | Write STC-S descriptions | The same three, written |
| 4 | Check the Mocs of STC-S regions against C | Every document's Moc at three settings, and the figure of the STC-S paper |
| 5 | Draw STC-S regions and their MOC cells in the plot demo | The pictures, without a window, and the command `moc` |
| 6 | Add an STC-S and MOC tab to the plot demo | The window, with zoom and pan |

## C's public members and Java's

| C | Java |
| --- | --- |
| `astStcsChan` | `StcsChan(InputStream, OutputStream)`, and a protected constructor for a subclass with its own source and sink |
| StcsArea, StcsCoords, StcsProps, StcsLength | a getter and a setter each |
| `astRead`, `astWrite` of a StcsChan | `read`, `write` |

## How the results were compared

- The C library's STC-S corpus, `ast_tester/fixtures/stcs`: each document is read, written with each setting and read back, and compared with what C gives.
- C's readings of further descriptions, in JSON: `stcschan_read`.
- The Mocs that C makes of the corpus, in JSON: `stcs_moc`, 25 regions at three settings each.
  Java's have the same cells, and lie within the limits that the CDS's programs give.
- 300 random descriptions, in `StcsRandomTest`, which `stcs_random_probe.c` makes, reads and writes.
- Two descriptions in one source, sources that say they have no more and then go on, and three long descriptions cut after each word, in `stcs_two_documents_probe.c`.
- The cases of a StcsChan in the tests of dumps, loaders and the XML corpus, which were left out until now.

Every test of Rust's `test_stcschan.rs`, `test_stcschan_corpus.rs` and `test_stcs_moc_oracle.rs` has a counterpart, but for those the design leaves out: the checks that need Rust's own libraries of the CDS, and those of C's example programs.

## The demo

The pictures of `ellipse`, `polygon`, `compound-with-time` and `allsky` were looked at, whole and at zooms of 8 and 30 on the boundary, at orders 8 and 10.
The cells follow the boundary, and those across it are in or out by their centres.
The window itself has been driven by tests and not by hand.

Milliseconds on an Apple M1 Ultra with other work running, on JDK 21 after warming up, for `adass2010-figure1`, the largest document, in an area of 1000 by 800 pixels:

| | Order 8 | Order 10 | Order 12 |
| --- | --- | --- | --- |
| Cells | 2,259 | 9,336 | 37,009 |
| Making the shapes, every cell of the box tested | 240 | 3,194 | 54,000 |
| Making the shapes, following the boundary | 49 | 164 | 636 |
| Drawing at a zoom of 1 | 5 | 7 | 22 |
| Drawing at the highest zoom | 6 | 5 | 7 |
| Painting at a zoom of 1 | 21 | 43 | 115 |
| Painting at the highest zoom | 5 | 5 | 7 |

The 54 seconds are of the search alone.

## Rulings

- `Region` has no `remapFrame`, as Rust has: Java already changes the System and the units in place as C does.
- Units or a type in the properties, with no System to go with them, give C's warning, and nothing is written; C may crash and Rust gives an internal error.
- The uncertainty that an Error gives a StartTime or StopTime is centred at the one limit there is; C gives NaN or refuses the description.
  Java alone does this, by its user's decision, until C and Rust do.
- An Error with a space Region that has no bounding box is refused, as in C.
- `StcsRandomTest` takes angles of an Ellipse half a turn apart as the same, since builds of C differ so among themselves.
- `StcsChan.write` calls `channelize` and `unChannelize`, as the other channels do.
- The demo puts cells and outlines in the picture by its ICRS coordinates and not by the Plot, so that attributes such as `System` change the grid alone.
- The demo makes up to three Mocs at once, each from its own copies of the Region and the coordinates, so that a slow one that is no longer wanted does not hold up the next.

## What C and Rust should hear of

Sixteen faults in C were found or met, each with an entry in [`c-library-bugs.md`](../c-library-bugs.md) and a program that shows it:

- The Moc of a Region that covers the whole sky is empty (issue 116 of Starlink/ast).
- A StcsChan averages a range of Error values with a value it has not set.
- It crashes on a redshift that ends with a unit, with `unit` or with its type.
- It crashes on the flavours it does not support, and after other errors in a space sub-phrase.
- It crashes on a Position without its values.
- It loses the Error of a StartTime or StopTime.
- It writes a time without its TimeOrigin.
- It counts as written what it refuses to write.
- The dump of a StcsChan with StcsCoords or StcsProps set cannot be read back.
- It changes the KeyMaps it writes.
- It writes numbers in the format of another.
- It writes a Position twice.
- It cannot write an AllSky that follows a time.
- It reads a redshift without a Doppler definition as a wavelength.
- It crashes on properties that no System has.
- Its StcsProps attribute cannot be cleared.

Rust's reports do not have the Error of a StartTime or StopTime, which by its source it loses as C does, nor the crash on writing `REDSHIFT RADIO` with a Resolution or PixSize, where it gives an internal error.
The section "StcsChan" of [`rust-c-differences.md`](../rust-c-differences.md) has eight entries.

## What phase 25 needs

- `Plot3D`, from Rust's `plot3d` and C's `plot3d.c`, with a three-dimensional `Grf3D` for Java, and the tests that wait for it in `src/test/resources/deferred`.
- A sync of the Rust pin first, as Rust has changed Plot3D since `6c9bf0b0`: `669cffb9` merges a FrameSet into a Plot or a Plot3D, `f6487b9b` remaps a Frame of a Plot3D as C does, `4734b6ca` reaches a Mapping's attributes by name, and `c5262221` records a fault in how a mirrored face's labels are drawn.
