# Pure-Java AST Phase 24 (StcsChan and the STC-S demo) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add C's StcsChan to the library, and a view of STC-S regions and their MOCs, with zoom and pan, to the plot demo.

**Architecture:** `StcsChan` is a Channel with the attributes and the API; package-private classes split the text into words, turn words into a KeyMap of properties and that into Regions, and do the reverse.
In the demo, classes with no Swing in them read the documents, build the Plot, turn a Moc into polygons and hold the zoom, so that all but the wiring of the window is tested without one.

**Tech Stack:** Java 8 (`--release 8`), Maven, JUnit 5, Error Prone, Checkstyle, PMD, Spotless, Swing and Java2D; JDK 21 to build; the C library at the pin for probes.

**Spec:** `docs/superpowers/specs/2026-12-27-pure-java-ast-phase24-stcschan-design.md`.
Branch `u/timj/phase24-stcschan`, off `main` at `c11d2e33`.

## Global Constraints

- Java 8 language and API; no runtime dependencies, and no new one in the demo; no existing public signature changes.
- The pins stay at C `b8c42f7b` and Rust `6c9bf0b0`; nothing in `reference/` changes.
- Expected values come from C: its corpus, its test programs, Rust's committed captures, or new probes.
  Never from running Rust or Java.
- No tolerance is widened to make a test pass; no heuristic C lacks.
  The corpus is compared by the rule in its own `README.md`.
- Which faults of C are copied and which are not is the spec's list, by its numbers.
- Public and protected members go in `src/test/resources/astjava-api.txt`, with full Javadoc and `@throws`.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md` are updated in the task that finds the matter, a bug with its reproducer.
- A translated test's line leaves `src/test/resources/deferred/` in the same commit.
- British spelling, one sentence per line in Markdown, comments describe the code as it is.
- Tests come first and are watched failing.
  `mvn -B verify` on JDK 21 passes at the end of every task, and in Tasks 5 and 6 the demo's too, after `mvn -B -DskipTests install`.
- Never push; fixups use `git commit --fixup`.

## Review Focus

1. A description that ends too soon, at any word: C's error or C's object, and never a `NullPointerException` (Tasks 1 and 2).
2. An object written and then used again: neither the Region, its Frame's attributes nor a KeyMap given to `write` has changed (Task 3).
3. Two descriptions in one source, and descriptions broken over lines at any space: each `read` takes what C's takes (Task 2).
4. Zooming in at a corner, changing the order, then zooming out: the view stays put, the grid agrees with the cells at every step, and the whole picture comes back centred (Tasks 5 and 6).
5. A MOC of order 12 while the user drags: the window answers, and a slow build for one document never appears over another chosen since (Task 6).

---

### Task 1: The class, its words and its properties

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/StcsChan.java`, `StcsWords.java`, `StcsPropsReader.java`
- Modify: `ObjectRegistry.java`, `src/test/resources/astjava-api.txt`
- Test: create `StcsChanTest.java`, `StcsPropsTest.java`, `MemoryStcsChan.java`; modify `ChannelDumpOracleTest.java`, `LoaderTableTest.java`, `NativeClassesTest.java`

**Interfaces, produced:**

- `StcsChan(InputStream in, OutputStream out)`, `protected StcsChan()`, `StcsChan(NativeNode)`, and the eight members of the spec's table.
- `StcsWords`, C's `WordContext`: `StcsWords(StcsChan chan)`, `String next()`, null at the end of the text, `String fragment()`, `void setDone()`.
- `StcsPropsReader`: `static KeyMap read(StcsChan chan)`, C's `ReadProps`, and `static final int MAX_NESTING = 100`.
- `read` and `write` of `StcsChan` throw `AST__INTER` until Tasks 2 and 3.

- [ ] **Step 1: Write the failing tests.**
  - `StcsChanTest`: the module of `test_stcschan.rs` that holds `defaults_match_the_c_class` to `negative_length_is_stored_as_zero`; each attribute set and got by name, tested and cleared.
  - `ChannelDumpOracleTest`: the four cases of `STCSCHAN_CASES`, whose exclusion goes, and `unreadable_dumps_match_c`.
  - `StcsPropsTest`: the unit tests at the ends of `words.rs` and `read.rs`; the nesting limit's two tests from `test_nesting_limits.rs`; and `a_redshift_unit_at_the_end_of_the_text_is_an_error`.
  - Every document of the corpus cut short after each of its words: a KeyMap or an `AstException`, and nothing else.
- [ ] **Step 2:** Run them.
  Expected: they do not compile for want of the class.
- [ ] **Step 3:** Port `words.rs`, and `read_props`, `read_shape_args` and `read_compound_args` of `read.rs`, checked against `GetNextWord`, `ContextFragment`, `ReadProps` and `ReadSpaceArgs` in `stcschan.c`.
- [ ] **Step 4:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 5:** Commit `Add the StcsChan class and the reading of its properties`.

### Task 2: Reading Regions

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/StcsReader.java`, `src/test/resources/oracle/stcschan_read.json` with `CasesToJson stcschan_read`, `src/test/java/uk/ac/starlink/ast/testsupport/StcsCorpus.java`
- Modify: `StcsChan.java`, `src/test/resources/deferred/{full-dumps,read-warnings}.txt`
- Test: create `StcsChanReadTest.java`, `StcsCorpusTest.java`

**Interfaces, produced:**

- `StcsReader`: `static AstObject read(StcsChan chan)`, C's `Read` below `ReadProps`, and `static double[] boxCorners(..)` and `makeSpaceRegion(..)`, which writing also uses.
- `StcsChan.read()`, returning null when the source is used up.
- `StcsCorpus`, for tests: `static List<Row> rows()`, where `Row` has `name`, `mocOrder` (-1 for none) and `indent`; `static String text(String name)`, `static String file(String name, String suffix)`, null if there is none, and `static void assertSameText(String expected, String got, String what)`, the README's comparison rule.

- [ ] **Step 1: Write the failing tests.**
  - `StcsChanReadTest`: the reading tests of `test_stcschan.rs` (`doc1` to `doc16` but those that write, `exhausted_source_reads_none`, `geocenter_warning_text`, the flavour and redshift ones), `every_read_is_what_c_reads`, and `teststcschan.c`'s reading checks.
  - `StcsCorpusTest`: `every_document_is_indexed_and_every_row_has_a_document`; `every_document_reads_as_its_expectation`, which covers the `.native`, `.props.native`, `.warnings` and `.error` files.
  - `assertSameText` itself refuses a doubled space, a trailing space lost, a word changed, and a number out by a relative 1E-9, and takes one out by 1E-15.
  - Two documents in one source are read by two calls as C reads them, by a small probe of C, `stcs_two_documents_probe.{c,out}`.
  - The deferred `xml/stcschan.native` lines.
- [ ] **Step 2:** Run them.
  Expected: they fail with `AST__INTER`.
- [ ] **Step 3:** Port the rest of `read.rs`, checked against `Read`, `MakeSpaceRegion`, `BoxCorners`, `SetUnc`, `SinglePointList` and `SpaceId`.
- [ ] **Step 4:** The tests pass; `mvn -B verify` passes.
- [ ] **Step 5:** Record faults 7, 16 and 17, and 11 if it is not there already.
- [ ] **Step 6:** Commit `Read STC-S descriptions`.

### Task 3: Writing

**Files:**
- Create: `src/main/java/uk/ac/starlink/ast/StcsWriter.java`, `StcsPropsWriter.java`, `src/test/resources/probes/stcs_random_probe.{c,out}`
- Modify: `StcsChan.java`, `Region.java`, `src/test/resources/deferred/xml-corpus.txt`
- Test: create `StcsChanWriteTest.java`, `StcsPropsWriterTest.java`, `StcsRandomTest.java`; modify `StcsCorpusTest.java`, `RegionsTest.java`, `XmlChanCorpusTest.java`

**Interfaces, produced:**

- `Region.remapFrame(Consumer<Frame> change)`, package-private: makes `change` to the current Frame and remaps the Region, whatever Adaptive is.
- `StcsWriter`: `static int write(StcsChan chan, AstObject obj)`, C's `Write`, `WriteRegion` and `GetRegionProps`.
- `StcsPropsWriter`: `static void write(StcsChan chan, KeyMap props)`, C's `WriteProps`, `PutRegionProps` and `AddItem`.
- `StcsChan.write(AstObject)`.

- [ ] **Step 1: Write the failing tests.**
  - `RegionsTest`: a Circle with Adaptive 0, `remapFrame` to Galactic, holds the same sky; the public `setSystem` on another leaves its numbers alone; copies made before are unchanged.
  - `StcsPropsWriterTest`: the unit tests at the end of `write.rs`.
  - `StcsChanWriteTest`: the writing tests of `test_stcschan.rs` and `teststcschan.c`; a Region and a KeyMap compared before and after `write` by their dumps and by KeyError (faults 5 and 9).
  - `StcsCorpusTest`: `every_document_writes_as_its_out_files`, `documents_that_write_nothing_still_do`, `every_written_document_reads_back_and_writes_the_same_text`, `documents_whose_out_file_cannot_be_read_still_cannot`.
  - `XmlChanCorpusTest`: the deferred `stcschan` row.
- [ ] **Step 2:** Run them.
  Expected: they do not compile for want of the methods.
- [ ] **Step 3:** Port `write.rs`, checked against the C functions named above and `StoreTimeProp`, `GetFmt` and `FormatValue`.
- [ ] **Step 4:** The tests pass.
- [ ] **Step 5:** Write `stcs_random_probe.c`: 300 descriptions from a fixed seed, over every shape, frame, unit, time scale, reference position and nesting, with those that reach a fault Java does not copy left out by construction.
  It prints each text, what it reads to, its warnings and errors, and what it writes at Indent 0 and 1; it runs in under a minute.
  `StcsRandomTest` compares by `StcsCorpus.assertSameText`; a difference is traced to its cause in C or Java before anything else is done.
- [ ] **Step 6:** Record faults 5, 6, 8, 9, 10, 12, 13, 18 and 19.
- [ ] **Step 7:** `mvn -B verify` passes; commit `Write STC-S descriptions`.

### Task 4: The Mocs of STC-S regions

**Files:**
- Create: `src/test/resources/oracle/stcs_moc.json`
- Test: create `StcsMocTest.java`; modify `MocAddTest.java`

- [ ] **Step 1:** Run Rust's `tools/oracle_fixtures/stcs_moc_probe.c` against C at the pin, compare it with Rust's committed capture, and convert it.
  Expected: only the commit's name differs; any other difference is explained before going on.
- [ ] **Step 2: Write the tests.**
  - `StcsMocTest`: for each case, the Moc at that MaxOrder with MinOrder unset, and with MinOrder equal to MaxOrder, has C's string, length and MinOrder; `the_port_refuses_every_no_moc_row_as_c_does`.
  - Every row with a `moc` order: its Moc holds every cell of `.fullin.moc` and none outside `.moc`; the four whole-sky rows are named, and are empty.
  - `MocAddTest`: `check_stcs_figure`, with 37009 cells at MaxOrder 12.
- [ ] **Step 3:** Run them.
  Expected: they pass, since the code exists; then change the search's cell-centre test in a scratch copy of the tree and see them fail.
- [ ] **Step 4:** `mvn -B verify` passes; commit `Check the Mocs of STC-S regions against C`.

### Task 5: The demo's STC-S pictures, without a window

**Files:**
- Create, in `demo/plot-demo/src/main/java/uk/ac/starlink/ast/demo/`: `StcsCase.java`, `StcsCases.java`, `SkyDocument.java`, `SkyPlots.java`, `MocCells.java`, `SkyPicture.java`, `SkyView.java`
- Modify: `PlotDemo.java` (the `moc` command only)
- Test: create `StcsCasesTest.java`, `SkyPlotsTest.java`, `MocCellsTest.java`, `SkyViewTest.java`, `SkyPictureTest.java`

**Interfaces, produced:**

- `StcsCases`: `static List<StcsCase> load(Path fixtures)`; `StcsCase` has `name()`, `text()`, `mocOrder()`, `cdsOverlap()`, `cdsFullin()`.
- `SkyDocument`: `static SkyDocument read(String text)`, null if it is not on the sky; `region()`, `warnings()`.
- `SkyPlots`: `static double[] extent(Region)`, `{ra, dec, degrees}` or null; `static String projection(double[] extent)`; `static String[] header(double[] extent)`; `static Plot plot(SkyDocument doc, String title, String attr, Rectangle2D.Float gbox, double[] pbox)`, where `pbox` is the part in view, in pixels of the image.
- `MocCells`: `static List<MocCells.Cell> of(Plot whole, Moc moc, int order)`, a `Cell` having `order()`, `npix()`, `sky()` and `outline()`, a `Path2D.Double` in image pixels or null when it is not to be filled; `static Moc build(Region, int order, boolean minEqualsMax)`; `static Moc[] outside(Moc ast, Moc fullin, Moc overlap)`, the cells missing and the cells beyond; `static String emptyReason(Region, Moc)`.
- `SkyView`, immutable: `static final SkyView WHOLE`, `double zoom()`, `double[] pbox()`, `SkyView zoomed(double notches, double px, double py)`, `SkyView panned(double dpx, double dpy)`, in image pixels.
- `SkyPicture`: `SkyPicture(StcsCase, SkyDocument)`, `Layers layers(Settings s)`, slow and independent of the view, and `Drawing draw(Layers l, SkyView v, String attr, int width, int height, FontRenderContext frc)`, fast; `Drawing` has `paint(Graphics2D)`, `status()` and `errors()`.

- [ ] **Step 1: Write the failing tests.**
  - `StcsCasesTest`: the 25 names of Rust's `LISTED`, in order; 20 with CDS files; `geo-c` and `time-spectral` are not on the sky; `compound-with-time` gives a two-axis Region; `misspelt-keyword` gives four warnings.
  - `SkyPlotsTest`: Rust's tests in `sky_plot.rs`; every document draws its grid and its outline or markers.
  - `MocCellsTest`: Rust's tests in `moc_layer.rs`, among them 154 cells for `polygon` and 1525 for `adass2010-figure1-nobox` at order 8, and twelve cells, some not filled, for the CDS layer of `allsky`; nothing outside the CDS limits for every document whose Moc is not empty.
  - `SkyViewTest`: a zoom about a point keeps it where it is, twice running at different points; the zoom stops at 1 and 50; zooming out to 1 gives `WHOLE`; a pan stops at the edges; a pan of `WHOLE` does nothing.
  - `SkyPictureTest`, on off-screen images: at zooms of 1, 8 and 50 about a point of the boundary of `ellipse`, the boundary pixel of the outline is where the Plot's own Mapping puts that position; so is a corner of a cell; nothing but labels is painted outside the frame; a grid that cannot be drawn still leaves the cells and gives its message.
  - The command `moc polygon 8` prints `getMocString(false)` of the Moc and gives 0; an unknown name gives 1 and lists the names.
- [ ] **Step 2:** Run them.
  Expected: they do not compile for want of the classes.
- [ ] **Step 3:** Port `cases_stcs.rs`, `sky_plot.rs` and `moc_layer.rs`; write `SkyView` and `SkyPicture`.
- [ ] **Step 4:** Time `layers` at orders 8, 10 and 12 and `draw` at zooms of 1 and 50 for `adass2010-figure1`, for the report.
  Expected: `draw` under 50 ms after warming up; if it is not, cells outside the view are skipped, and their bounds kept, before anything else is tried.
- [ ] **Step 5:** The tests pass; both builds pass; commit `Draw STC-S regions and their MOC cells in the plot demo`.

### Task 6: The demo's window

**Files:**
- Create: `SkyPanel.java`, `StcsTab.java`
- Modify: `PlotDemo.java`, `demo/plot-demo/README.md`
- Test: create `StcsTabTest.java`

**Interfaces:**

- Consumes: Task 5's classes.
- Produces: `SkyPanel`, a `JPanel` that owns a `SkyView` and handles the wheel, drag and double click; `StcsTab`, a `JPanel` with the controls of the spec, which builds `Layers` on a `SwingWorker`.

- [ ] **Step 1: Write the failing tests**, `StcsTabTest`, driving the components without a window, as `PlotDemoTest` drives the panels:
  - a wheel event over a point zooms about it, a drag pans, a double click resets;
  - a change of order, of a layer or of the attributes keeps the view, and another document resets it;
  - the CDS box is disabled, with its reason, at order 9 and for `circle-arcsec`;
  - a result for a document or order no longer chosen is dropped;
  - the copy buttons are enabled only while a Moc is shown;
  - every document paints with every layer on, and has no error.
- [ ] **Step 2:** Run them.
  Expected: they do not compile for want of the classes.
- [ ] **Step 3:** Write the two classes, and put the existing window's contents and the new tab in a `JTabbedPane`.
- [ ] **Step 4:** The tests pass; both builds pass.
- [ ] **Step 5:** Paint `ellipse`, `polygon`, `compound-with-time` and `allsky` to PNG files in the scratchpad, whole and at a zoom of 20 on the boundary at orders 8 and 10, and look at them: cells cover the region, those on the boundary are in or out by their centres, and the grid's labels agree with the region's position.
- [ ] **Step 6:** Describe the tab in the demo's README: the controls, the colours, the gestures, the command, how to compare with Aladin, and why the whole sky's Moc is empty.
- [ ] **Step 7:** Commit `Add an STC-S and MOC tab to the plot demo`.

### Task 7: Check completeness, and report

**Files:** create `docs/reports/2026-12-27-phase24-report.md`; modify `README.md`, `CLAUDE.md` if it says what is missing, `docs/rust-c-differences.md`, the spec if a ruling changed it.

- [ ] **Step 1:** Match every attribute in the prologue of `stcschan.c` to a Java member, and every test of `test_stcschan.rs`, `test_stcschan_corpus.rs` and `test_stcs_moc_oracle.rs` to a Java test or a row of the spec's "What is left out".
  Expected: none is unmatched.
- [ ] **Step 2:** `rg -i stcs src/test/resources/deferred src/test/java`.
  Expected: no line is deferred for want of StcsChan, and no exclusion names it.
- [ ] **Step 3:** Write the report: what was added, captures and probes, timings, rulings, what C and Rust should hear of, and what phase 25 needs, with the fixes to Plot3D that Rust has made since `6c9bf0b0`.
- [ ] **Step 4:** `mvn -B verify` on JDK 21, the tests on JDK 27, the demo's `mvn -B verify`, and `prek run --all-files`.
  Expected: no failure and no skipped test.
- [ ] **Step 5:** Commit `Report phase 24`.
