# Pure-Java AST Phase 23 (Moc and MocChan) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add C's Moc and MocChan to the library, and Rust's `cell_boundary` with them.

**Architecture:** `Moc` is a Region that holds sorted ranges of nested HEALPix indices at MaxOrder, with what is derived from them (normal form, boundary mesh, bounds, area) cached until they change.
The arithmetic on cells and ranges, the boundary mesh, the text forms and the search over the sky each get a package-private class, so that `Moc` itself is the API and the overrides of Region.
`MocChan` is a Channel that hands its text to the same code.

**Tech Stack:** Java 8 (`--release 8`), Maven, JUnit 5, Error Prone, Checkstyle, PMD, Spotless; JDK 21 to build; the C library at the pin for probes.

**Spec:** `docs/superpowers/specs/2026-12-26-pure-java-ast-phase23-moc-design.md`.
Branch `u/timj/phase23-moc`, off `main` at `e6bcbb42`.

## Global Constraints

- Java 8 language and API; no runtime dependencies; no existing public signature changes.
- The pins stay at C `b8c42f7b` and Rust `6c9bf0b0`; nothing in `reference/` changes.
- Expected values come from C: Rust's committed captures, C's test programs, or new probes.
  Never from running Rust or Java.
- No tolerance is widened to make a test pass; no heuristic C lacks.
- Java follows C's code, even where its prologue disagrees, but for the two faults the spec names and any other place where C reads or writes memory it should not.
- Elementary functions go through the class the library already uses for them, so that results agree with C's.
- Both classes' public and protected members go in `src/test/resources/astjava-api.txt`, with full Javadoc and `@throws`.
- A public method given a null or short array never throws `ArrayIndexOutOfBoundsException`.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md` are updated in the task that finds the matter.
- A translated test's line leaves `src/test/resources/deferred/` in the same commit.
- British spelling, one sentence per line in Markdown, comments describe the code as it is.
- Tests come first and are watched failing.
  `mvn -B verify` on JDK 21 passes at the end of every task.
- Never push; fixups use `git commit --fixup`.

## Review Focus

1. A Moc changed after its mesh, bounds, area or normal form has been used: every later answer is for the new cells (Tasks 1 and 2).
2. A Moc whose System or SkyRef is changed, or that is mapped into another Frame: it covers the same sky, and `getMocString` still gives ICRS cells (Task 2).
3. Text that is wrong part of the way through, in a string or from a MocChan: the error is C's, and the Moc is as it was (Tasks 3 and 5).
4. A Region or pixel mask across RA zero, over a pole, or in a projection with parts of the grid off the sky: the cells are C's (Task 4).
5. A high MaxOrder, up to 27: no index overflows an `int`, and memory stays bounded as C's does (Tasks 1 and 4).

---

### Task 1: The cells of a Moc

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/Moc.java`, `MocCells.java`
- Modify: `ObjectRegistry.java`, `src/test/resources/astjava-api.txt`
- Create: `src/test/resources/oracle/region_moc.json`, from `CasesToJson region_moc`
- Test: create `MocTest.java`, `MocOracleTest.java`

**Interfaces, produced:**

- `MocCells`, static, package-private: `long maxNpix(int order)`, `double orderToRes(int order)`, `int resToOrder(double res)`, `int[] nestedToXy(long nested, int order)`, `long xyToNested(int order, int ix, int iy)`, `long posToNested(int order, double x, double y)`, `Mapping hpx12Mapping(int order)` (ICRS to grid).
- `Moc`: the constructors `Moc()` and `Moc(NativeNode)`; `addCell`, `testCell`, `getCell`; every attribute; `AST__AND`, `AST__OR`, `AST__XOR`.
- For later tasks, in `Moc`: `void mocNorm(boolean negate, int cmode, int nold, int maxorder, String method)`, `void appendRange(long lo, long hi)`, `int rangeCount()`, `void storeMaxOrder(int value)`, `long[] norm(String method)`, `Mapping cachedMapping(int order)`.

The mesh is Task 2, so until then `regBaseMesh` and `regBaseBox` throw `AST__INTER`, and nothing in this task's tests uses them.

- [ ] **Step 1:** Convert the captures: `region_moc`.
- [ ] **Step 2: Write the failing tests.**
  - `MocTest`, the parts of `testmoc.c` and `test_moc.rs` that use only cells and attributes: `normalisation_at_each_maxorder`, and the cells of `mocs_of_mocs_and_cells`.
  - `nestedToXy` and `xyToNested` undo each other for the first, last and two middle cells of each facet at orders 0, 1, 13 and 27.
  - MaxOrder set twice gives `AST__NOWRT`; cleared once set gives `AST__NOWRT`; 28 and -1 give `AST__INVAR`; `MinOrder=40` gives 27.
  - `addCell` with order 28, order above MaxOrder, `npix` -1 and `npix` of `12 * 4^order` give `AST__INVAR`; the last cell at order 27 can be added, found by `testCell`, and got back by `getCell`.
  - `getCell(-1)` and `getCell(MocLength)` give `AST__INVAR`.
  - After MocLength and MocArea have been read, `addCell` changes both.
  - `copy()` of a Moc, then a cell added to the copy, leaves the original's cells alone.
  - `MocOracleTest`: for every case of `CASES`, MocLength, MocType, MocArea and cells, bit for bit; `test_cell_matches_c`; `errors_match_c`; and the dump, `full_dumps_match_c` and `c_dumps_read_back_as_c_reads_them`.
- [ ] **Step 3:** `mvn -B test -Dtest='Moc*Test'`.
  Expected: they do not compile for want of the class.
- [ ] **Step 4:** Port the ranges (`MergeRanges`, `NegateRanges`, `CombineRanges`, `GetNorm`), the attributes, `Equal`, `Copy`, `Dump` and the loader from `moc.rs`, checked against `moc.c`.
  Port `hpx12Mapping` from `GetHPX12FrameSet`.
- [ ] **Step 5:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 6:** Commit `Add the Moc class and its cells`.

### Task 2: The boundary of a Moc, and Moc as a Region

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/MocMesh.java`, `src/test/resources/probes/moc_cell_boundary_probe.{c,out}`
- Modify: `Moc.java`, `astjava-api.txt`
- Test: create `MocCellBoundaryTest.java`; modify `MocOracleTest.java`, `RegionTraceTest.java`, `PlotDrawTest.java`, and any other test that names Moc as missing

**Interfaces, produced:**

- `MocMesh`: `double[][] mesh` (`{ra, dec}`, sorted by Dec then RA) and `int[] dist` (C's `meshdist`), made from a Moc.
- `Moc.cellBoundary(int order, long npix, int pointsPerEdge)`, returning `{ra, dec}`.
- `Moc` overrides `regBaseInside`, `regBaseBox`, `regBaseMesh`, `regTrace`, `regPins` and `getDefUnc`.

- [ ] **Step 1:** Write and run the probe on the pinned C library.
  It builds the Mapping of `GetHPX12FrameSet` from public functions and transforms the points of `cell_boundary` for cells 0, 5 and 11 at order 0, the first and last cells and one on each polar cap at orders 4 and 12, with 1 and 4 points per edge; and it prints `astGetRegionMesh` of a Moc of each of those cells.
- [ ] **Step 2: Write the failing tests.**
  - `MocOracleTest`: the grid of positions transformed, plain and negated; the mesh and bounds; `overlap_with_a_circle_matches_c`; `reg_pins_flags_each_point_in_place`.
  - `check_empty_bounds`, `check_pins_mask`, `check_mesh_tie_break` and `check_empty_transform` from `test_moc.rs`.
  - `MocCellBoundaryTest`: the probe's values, compared as the probe's other users compare transformed positions; RA is in [0, 2π); entry `k * n` of the result for `n` points per edge is entry `k` of that for 1; the corners are those of the mesh of a Moc of that cell alone; order 28, `npix` out of range and 0 points per edge give `AST__INVAR`; the Moc's own cells are unchanged.
  - The Moc cases of `RegionTraceTest` and `PlotDrawTest`, whose exclusions go; `a_huge_distance_on_a_moc_does_not_overflow`; a distance below zero on a Moc of one isolated cell gives a bad position.
  - After the mesh and bounds have been used, `addCell` changes both.
  - A Moc set to `System=Galactic`: positions in Galactic coordinates are inside where C's capture says, and the cells are as before.
- [ ] **Step 3:** Run them.
  Expected: the oracle tests fail with `AST__INTER`, and `MocCellBoundaryTest` does not compile.
- [ ] **Step 4:** Port `Mesh`, `make_corners`, `trace_perimeters` and the overrides from `moc.rs`, checked against `MakeCorners`, `RegBaseMesh`, `RegBaseBox`, `RegTrace`, `RegPins`, `GetDefUnc` and `Transform` in `moc.c`.
  Sort with a stable sort where C's comparison can tie, as C's does since `c95aa801`.
- [ ] **Step 5:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 6:** Record `RegTrace`'s read before its mesh in `docs/c-library-bugs.md` if a public call reaches it, and otherwise in `docs/rust-c-differences.md`.
- [ ] **Step 7:** Commit `Add the boundary of a Moc`.

### Task 3: The FITS and text forms

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/MocText.java`, `src/test/resources/oracle/region_moc_text.json`
- Modify: `Moc.java`, `astjava-api.txt`
- Test: create `MocTextTest.java`

**Interfaces, produced:**

- `MocText`, package-private: `static boolean read(Moc moc, int maxorder, Supplier<String> source, String method)`, which returns whether the text was JSON and takes null as the end; `static void write(Moc moc, boolean json, int buflen, Consumer<String> sink, String method)`.
- `Moc`: `addMocData(int, boolean, int, int[])` and with `long[]`, `getMocData()`, `getMocHeader()`, `addMocString(int, boolean, int, String)`, `getMocString(boolean)`.

- [ ] **Step 1: Write the failing tests**, `MocTextTest`:
  - every test of `test_region_moc_text_oracle.rs`, `pieces_match_c` and the small buffer through `MocText.write`;
  - `string_round_trip`, `json_round_trip`, `check_moc_string_errors`, `check_empty_json`, `check_parse_error_leaves_moc` and `check_bad_nuniq` from `test_moc.rs`;
  - text given one character at a time gives the same Moc as text given whole;
  - `addMocData` of `getMocData()` into a new Moc gives an equal Moc, for a Moc of each MocType;
  - an empty array with `AST__AND` empties the Moc, and with `AST__OR` changes nothing;
  - null data and null text give the exception the library's other methods give for a null argument.
- [ ] **Step 2:** Run them.
  Expected: they do not compile for want of the methods.
- [ ] **Step 3:** Port `add_moc_data`, `add_moc_text`, `get_moc_text_for` and `get_moc_header`, checked against `AddMocData`, `astAddMocText_`, `astGetMocText_` and `GetMocHeader`.
- [ ] **Step 4:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 5:** Commit `Read and write the text and FITS forms of a Moc`.

### Task 4: Mocs of Regions and pixel masks

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/MocSearch.java`, `src/test/resources/oracle/region_moc_add.json`, `src/test/resources/oracle/moc_cds.json`
- Modify: `Moc.java`, `PixelArray.java` if it lacks a comparison, `astjava-api.txt`
- Test: create `MocAddTest.java`, `MocBoundaryTest.java`, `MocCdsTest.java`, `MocSearchTest.java`

**Interfaces, produced:**

- `Moc.addRegion(int cmode, Region region)`, `addPixelMask` and `addPixelMask{B,S,I,L,F,D}` with the spec's signatures.
- `MocSearch`, package-private: C's `CellList` with `BoundaryKeys`, `InBoundary`, `MeshScale`, `BoundaryMesh`, `PutBox`, `PutCell`, `UsedChildren` and `RegionBeyondBox`.

- [ ] **Step 1:** Convert `region_moc_add`, and copy the tables of `testmoccds.c` into `moc_cds.json` with a script kept in the scratchpad, naming their source in the file as `CasesToJson` does.
- [ ] **Step 2: Write the failing tests.**
  - `MocAddTest`: `added_mocs_match_c` and `errors_match_c`; `small_circle`, `larger_circle`, `annulus`, `pixel_mask`, `mocs_of_mocs_and_cells`, `check_add_region_order_zero` and `check_oversample_negate` from `test_moc.rs`.
  - Pixel masks: `dims` of `{0, 5}` and an array one short give `AST__INVAR`; an `oper` of 1 gives `AST__OPRIN`; `long` values either side of 2^53 are told apart; NaN is selected as C's comparison selects it; the six typed forms and the generic form give the same Moc for the same small mask.
  - `MocBoundaryTest`: the five tests of `test_mocboundary.rs`.
  - `MocCdsTest`: C's positions, cones, polygons and text.
  - `MocSearchTest`: the 13 unit tests at the end of `moc.rs`, with `bounds_beyond_any_grid_index_are_an_error`.
  - A Circle of the whole sky gives an empty Moc, as C does.
  - The Region added is unchanged afterwards, its MeshSize, Negated and Closed included.
- [ ] **Step 3:** Run them.
  Expected: they do not compile for want of the methods.
- [ ] **Step 4:** Port `add_region`, `add_moc`, `add_pixel_mask` and the search, checked against `AddRegion`, the `AddPixelMask` macro and the functions named above in `moc.c`.
- [ ] **Step 5:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 6:** Time `addRegion` for Circles of 1, 10 and 60 degrees at MaxOrder 10 and 12, and `addPixelMaskD` for a mask of 2000 by 2000 pixels, in Java after warming up and in optimised C.
  Look into any case more than three times as slow as C, and put the table in the report.
- [ ] **Step 7:** Commit `Make Mocs from Regions and pixel masks`.

### Task 5: MocChan

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/MocChan.java`, `src/test/resources/oracle/mocchan.json`
- Modify: `ObjectRegistry.java`, `astjava-api.txt`, `src/test/resources/deferred/*.txt`
- Test: create `MocChanTest.java`, `MocChanOracleTest.java`; modify `ChannelDumpOracleTest.java`, `HardeningOracleTest.java`, `LoaderHardeningTest.java`, `SerialisationCorpusTest.java`

**Interfaces, produced:** `MocChan(InputStream in, OutputStream out)`, `protected MocChan()`, `MocChan(NativeNode)`, `getMocFormat()`, `setMocFormat(String)`, `getMocLineLen()`, `setMocLineLen(int)`.

- [ ] **Step 1:** Convert `mocchan`.
- [ ] **Step 2: Write the failing tests.**
  - The four tests of `test_mocchan_oracle.rs` and the 14 of `test_mocchan.rs`; those of source and sink ownership take the form YamlChan's tests have.
  - The MocChan cases of `ChannelDumpOracleTest` and the Moc cases of the loader tests, whose exclusions go.
  - The two `testmocchan/backcompat` fixtures, whose lines leave `serialisation.txt`, `read-warnings.txt` and `full-dumps.txt`.
  - A second `read` after the text has been used gives `AST__INMOC`.
- [ ] **Step 3:** Run them.
  Expected: they do not compile for want of the class.
- [ ] **Step 4:** Port `mocchan.rs`, checked against `mocchan.c`.
- [ ] **Step 5:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 6:** Commit `Add MocChan`.

### Task 6: Check completeness, and report

**Files:** create `docs/reports/2026-12-26-phase23-report.md`; modify `README.md`, `CLAUDE.md` if it says what is missing, `docs/rust-c-differences.md`, the spec if a ruling changed it.

- [ ] **Step 1:** List every public function and attribute in the prologues of `moc.c` and `mocchan.c`, and match each to a Java member or to a row of the spec's "What is left out".
  Expected: none is unmatched.
  Put the table in the report.
- [ ] **Step 2:** `rg -i moc src/test/resources/deferred src/test/java`.
  Expected: the only deferred lines and exclusions left also need StcsChan or Plot3D, or, for `test_huge.rs`, arrays longer than Java allows; their reasons say so.
- [ ] **Step 3:** Write the report: what was added, the captures and probes, the timings, rulings, what C and Rust should hear of, and what phase 24 needs for the demo.
- [ ] **Step 4:** `mvn -B verify` on JDK 21, then the tests on JDK 27, then `prek run --all-files`.
  Expected: no failure and no skipped test.
- [ ] **Step 5:** Commit `Report phase 23`.
