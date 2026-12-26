# Phase 23: Moc and MocChan

## Why

AST in C, Java and Rust should have the same features, so that nobody has to remember which library lacks what.
Moc, MocChan, StcsChan and Plot3D are the classes Java still lacks; this phase adds the first two.
A Moc is an area of sky made of HEALPix cells, as the IVOA's MOC recommendation defines it.
A MocChan reads and writes Mocs as text.

Once StcsChan is ported, the Java plot demo is to show the STC-S and MOC examples the Rust demo shows, with every cell of a Moc drawn and not only its outline.
So this phase also ports the one function the drawing needs that C lacks, Rust's `Moc::cell_boundary`.

## Goals

- Every documented public function and attribute of C's Moc and MocChan can be used from Java, but for those under "What is left out".
- Results, dumps and errors are C's, checked against values captured from C.
- The outline of one cell of the sky can be had from a Moc.
- The deferred tests that wait only for these classes are translated and leave `src/test/resources/deferred`.

## Non-goals

- StcsChan and Plot3D, and the tests that need them.
- The demo itself, which needs StcsChan: it belongs to phase 24.
- C's newer changes to SphMap, FitsChan and the unit parser, which Rust does not have yet.

## Constraints

- `CLAUDE.md` holds: Java 8, no runtime dependency, no heuristic C lacks, expected values from C, British spelling.
- The pins stay at C `b8c42f7b` and Rust `6c9bf0b0`; neither `moc.c` nor `mocchan.c` has changed in C since.
- Code is ported from Rust with C as the final reference.
- A fault found in C goes in `docs/c-library-bugs.md` with a reproducer, and Java follows C unless C reads or writes memory it should not.

## Approaches

1. **Both classes in one phase, in jniast's style** (chosen by the user).
   A MocChan is small, and little of a Moc's text form can be checked against C without one.
2. **Moc first, MocChan later.**
   This gives a smaller first change, but leaves dumps and tests that need both waiting again.
3. **Moc on a third-party HEALPix library.**
   It would save the cell arithmetic, but adds a dependency, and its cells need not be C's where a position is on an edge.

## Moc

`public class Moc extends Region`, whose base Frame is an ICRS SkyFrame.

| Member | Notes |
| --- | --- |
| `Moc()` | an empty Moc with no attribute set |
| `void addCell(int cmode, int order, long npix)` | |
| `void addRegion(int cmode, Region region)` | a Moc is added by its cells, as in C |
| `void addPixelMask<X>(int cmode, FrameSet wcs, <type> value, int oper, boolean usebad, <type> badval, <type>[] array, int[] dims)` | `B`, `S`, `I`, `L`, `F` and `D` |
| `void addPixelMask(int cmode, FrameSet wcs, Number value, int oper, boolean usebad, Number badval, Object array, int[] dims)` | the generic form, as `Region.mask` has |
| `void addMocData(int cmode, boolean negate, int maxorder, int[] data)`, and with `long[]` | |
| `boolean addMocString(int cmode, boolean negate, int maxorder, String text)` | whether the text was JSON |
| `long[] getCell(int icell)` | `{order, npix}`; `icell` counts from zero, as in C |
| `boolean testCell(int order, long npix, boolean parent)` | |
| `Object getMocData()` | an `int[]` where MocType is 4 and a `long[]` where it is 8 |
| `FitsChan getMocHeader()` | |
| `String getMocString(boolean json)` | |
| `double[][] cellBoundary(int order, long npix, int pointsPerEdge)` | see below |
| `getMaxOrder`, `setMaxOrder`, `getMaxRes`, `setMaxRes`, `getMinOrder`, `setMinOrder`, `getMinRes`, `setMinRes` | |
| `getMocArea`, `getMocLength`, `getMocType` | read-only |
| `AST__AND`, `AST__OR`, `AST__XOR` | the values of `cmode`, 1, 2 and 3 |

- `oper` takes the constants `Polygon` has, `AST__LT` and the rest.
- C's `flags` holds only `AST__USEBAD`, which is the boolean here.
- MaxOrder can be set once and not cleared, as in C.
- An array shorter than its use needs, which C reads past, is refused.

### cellBoundary

C has no such function; Rust added it for its demo, and the user has asked for it here.
It gives the sky boundary of any cell, which need not be in the Moc: `{ra, dec}`, each of `4 * pointsPerEdge` values in radians in ICRS, the layout `getRegionMesh` has.
Points go from the west corner to the north, east and south ones, with `pointsPerEdge` points to an edge, the first at a corner.
The corners are a hundred-thousandth of a cell inside the true ones, as those of the boundary mesh are.
RA is at least 0 and less than 2π.

## MocChan

`public class MocChan extends Channel`, with the constructors YamlChan has: a public one taking the streams and a protected one for subclasses that override `source` and `sink`.

- MocFormat is `STRING`, `JSON` or `UNKNOWN`, and MocLineLen is 80 unless set; each has a getter and a setter.
- `read` makes one Moc of all the text left in the source, and sets MocFormat to the form it was in.
  With no text left it throws `AST__INMOC`, where other Channels return null; the Javadoc says so.
- `write` returns 1 for a Moc and 0 for any other Object, for which it writes nothing.
- A dump names its MocFormat the wrong way round, as every version of C does.

## Behaviour that is C's, odd as it is

Each has an entry in Rust's `docs/issues/c-library-quirks.md`, and each is said in the Javadoc where a user would meet it.

- A Moc of a Region that covers the whole sky, or nearly all of it at a low order, is empty.
- A Moc of a point is empty.
- `negate` true combines the cells that the data do not hold; C's documentation says the reverse.
- Cells above `maxorder` in a string are degraded to it, where C's documentation says they are ignored.
- MinOrder is by default five below MaxOrder.

Java does what Rust does in the two places where C goes wrong in memory or arithmetic:

- `RegTrace` for a distance below zero, where C can read before its mesh, gives a bad position.
- Grid bounds too large for an index, or bad, give `AST__NODEF`, where C converts them without a check.

## What is left out

| C | Why |
| --- | --- |
| Unsigned and `long double` pixel masks | Java has no such types |
| `astAddPixelMask8<X>` | a Java array has fewer than 2^31 elements |
| The sweeps of random cases against the CDS library in Rust's `test_moccds.rs` | they call a Rust library, and are not part of its usual test run; C's fixed tables of that library's results are used |

## Tests

- **C's own programs**: `testmoc.c`, `testmocboundary.c`, `testmoccds.c`, with its tables of what the CDS HEALPix library gives, and `testmocchan.c`.
- **C's values**: the captures in Rust's `region_moc`, `region_moc_add`, `region_moc_text` and `mocchan` oracle tests, converted to JSON as earlier ones were.
- **Cases left out until now**: the Moc and MocChan cases in the tests of dumps, tracing, plotting and loader hardening, which each test class lists as excluded.
- **`cellBoundary`**: a probe of the C library that transforms the same grid points through the same Mappings, and C's own mesh of a Moc of one cell.
- **API**: both classes go in `astjava-api.txt`.
- `mvn verify` passes on JDK 21, and the tests on JDK 27.
- **Speed**: `addRegion` and `addPixelMask` are timed against C.
  There is no figure to meet, but a case more than three times as slow as C is looked into and reported.

## Documents

- A report, `docs/reports/2026-12-26-phase23-report.md`.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md` for what the port finds.
- `README.md` and `CLAUDE.md`, where they say what the library lacks.

## Left to the builder

- Private class structure: how the ranges, the search and the mesh are divided among classes.
- The text of the Javadoc, drawn from C's prologues.
