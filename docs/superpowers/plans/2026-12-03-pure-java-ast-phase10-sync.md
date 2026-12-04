# Pure-Java AST Phase 10 (sync with upstream C and Rust) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move `reference/starlink-ast` to `51123135` and `reference/starlink-ast-rs` to `c767069a`, and bring every class Java has up to the fixed C and the current Rust, including Rust's hostile-input limits and a fuzz harness, so that the Plot phase starts from a baseline where Java, Rust and C agree.

**Architecture:** One pin move (Task 1), after which every test the move breaks is on a deferred list with a `pin 51123135` reason.
Then one task per area, each porting the C commits and Rust changes that the surveys assign to it and clearing its deferred entries, then the fuzz harness, then the report.
The Rust port's sync records (`docs/superpowers/specs/2026-11-2*-upstream-sync-*`, `docs/superpowers/plans/*sync*`, the `RESOLVED` entries of `docs/issues/c-library-quirks.md`, and `PLAN.md` lines 593 to 658 at `c767069a`, which list the entries of this repository's `docs/rust-c-differences.md` each Rust stage resolved) are the checklist; the C commits are the authority.

**Tech Stack:** as phases 1 to 9: Java 8 (`--release 8`), Maven, JUnit 5, Jackson (test scope), Error Prone, Checkstyle, PMD, Spotless; JDK 21 to build.

**Spec:** `docs/superpowers/specs/2026-12-03-pure-java-ast-phase10-sync-design.md` (approved 2026-12-03); the phase 1 spec `docs/superpowers/specs/2026-11-02-pure-java-ast-design.md` still applies where the phase 10 design does not change it.
Branch `u/timj/phase10-sync`, off `main` at `ea94bcc`.
The surveys this plan was written from are in the plan's workspace, `.superpowers/sdd/2026-12-03-pure-java-ast-phase10-sync/`: `survey-c.md` (every C fix in the range as a numbered row, `2.1` to `7.6`, by area), `survey-rust.md` (Rust's own changes, departures, limits, fuzz inputs and tests) and `survey-java.md` (what in Java depends on the pins).
Each task's brief names the survey rows it owns; check each row against the source before acting on it.

## Global Constraints

- Every Global Constraint of the phase 1 plan applies unchanged except the C pin, which becomes `51123135` (Java 8, no runtime dependencies, jniast signatures, `default` and final `else` throw `AST__INTER`, `MODERN-JAVA` tags, no heuristics the original lacks, share where C calls `astClone` and copy where C calls `astCopy`, British spelling, one sentence per line in Markdown).
- Expected values come from C at `51123135`: the fixtures, the C test programs' own assertions, probes rebuilt at the pin, and Rust tests whose values were taken from C. Where Rust deliberately departs from C (design, "Decisions already made"), the expected value is C's with Rust's documented departure applied.
- Java follows the fixed C; Java follows Rust where Rust deliberately departs from C, including in FITS (lenient on read, compliant on write); simplification never changes away from both C and Rust; a C bug still present at `51123135` stays as C and stays recorded.
- Port-only limits mirror Rust's exactly (name in Java style, value, status code, message text); no Java-only limit; nothing catches `StackOverflowError` or `OutOfMemoryError`.
- No new public API: every limit and helper is package-private, and `jniast-api.txt` and `astjava-api.txt` do not change.
- No change to the reference submodules except the pin move in Task 1; tests read the C fixtures from `reference/` as now, and anything taken from the Rust repository (converted tables, fuzz inputs, token lists) is copied into `src/test/resources` with its source path and commit in a header or README.
- A deferred entry that exists because of the pin move has a reason starting `pin 51123135:` and naming the task that clears it; at the end of Task 9 there are none.
- C builds at `51123135` live in the session scratchpad (`build-ast`, unoptimised; `build-ast-o3`, default flags, contracts multiply-adds; `build-ast-nofma`, `-ffp-contract=off`; `build-ast-san`, AddressSanitizer); probes are run only through the Task 1 script.
- Tolerances for values passing through `java.lang.Math` come from a derived error bound, never from drift seen on AArch64; a row differing because C contracted a multiply-add goes on `oracle-rows.txt` with that reason, shown by the two builds.
- A C bug found goes in `docs/c-library-bugs.md` with a reproducer; every C behaviour that changes is updated in `docs/rust-c-differences.md` in the same task, with the upstream commit.
- Each task also translates the new and changed Rust tests for its classes (`survey-rust.md` section 5), or adds them to `rust-tests.txt` with a reason.
- Each task's report has the rows of its survey area with an outcome each (ported, already so in Java, not applicable with the reason, or deferred with the task that takes it); Task 10 assembles them into the account table.
- No pushing; fixups to this branch's commits use `git commit --fixup`.

## Review Focus

1. A dump nested 130 deep through each container class, read on a thread with a small stack, and the same dump embedded in a FitsChan's Native encoding: it loads; 131 levels give `AST__LDERR` with Rust's message, never `StackOverflowError` (Task 3, `aDumpNestedToTheLimitLoadsOnASmallStack`, `aNativeFitsHeaderNestedBeyondTheLimitIsRefused`).
2. A Frame whose Title, Label or Unit holds `µ` written through each encoding Java writes: the write fails with `AST__BDFTS` and leaves the FitsChan as it was, as Rust's does; the same text read from a header is accepted (Task 6, `aWriteOfANonAsciiTitleFailsAndLeavesTheChanUnchanged`, `aHeaderHoldingNonAsciiTextIsRead`).
3. A unit string holding `µ`, `μ`, `Å` or `Å`: parsed as Rust parses it (micro, Angstrom), converted against its ASCII spelling, and normalised to the ASCII spelling (Task 7, `micronAndAngstromSignsReadAsRustReadsThem`).
4. Two Mappings whose parameters are NaN or infinite: they compare equal and cancel in simplification as C's new `astEQUAL` makes them (Task 4, `nanAndInfiniteParametersCompareEqual`).
5. Two FitsChans written alternately in one thread: each keeps its own replaced-card list, as Rust's does (Task 6, `eachFitsChanKeepsItsOwnReplacedCards`).

---

## Shared Design

### Deferred lists during the phase

Task 1 runs the whole suite at the new pins with `-Dast.writeDeferred=true`, then writes by hand a reason for each new entry: `pin 51123135: Task <N> (<survey row or commit>)`.
A test that does not read a deferred list and fails at the new pins (a hard-coded count such as `FixtureReadWarningsOracleTest.NFIXTURES`, or a probe-backed assertion) is not deferred: its count is updated to C's new value in Task 1, or, for a probe, the probe output is regenerated only in the task that ports the behaviour behind it (below), so the test keeps passing against the old output until then.

### Probes

Task 1 commits `tools/probes.sh`: given a C build directory and a probe name (or `--all`), it builds each probe in `src/test/resources/probes/` with the recipe in its header and writes its output beside the source; the `_nocontract` outputs come from `build-ast-nofma`, the others from `build-ast-o3`, as the headers say.
The three probes that needed a patched C (`ellipse.c`, `pointlist.c`, `region.c`; `survey-java.md` item 3) are built unpatched, since `51123135` fixes all three.
Task 1 runs `--all` into a scratch directory and records in the ledger which outputs change; each later task regenerates, in its own commit, the outputs whose change it ports.

### Converted Rust tables

`CasesToJson` reconverts the seven changed tables (`fitschan_encodings`, `fixture_full_dump`, `fixture_read_warnings`, `frame_load`, `map_split`, `sky_plain_axis`, `xphmap`) and converts the new ones (`hardening`, `cmpframe_mapping`, `line_geometry`, `attr_strings`) in the task that owns their behaviour, extending the tool where a tuple shape needs it.

### Port-only limits

| Java constant | Class | Value | Status | Message (Rust's text) |
| --- | --- | --- | --- | --- |
| `MAX_NATIVE_NESTING` | `NativeStream` | 130 | `AST__LDERR` | `astRead(<ChannelClass>): Objects nested more than 130 deep cannot be read.` |
| `MAX_EXPRESSION_NESTING` | `MathMapParser` | 100 | `AST__MIOPA` | `<method>(MathMap): The expression is nested more than 100 deep.` |
| `MAX_UNIT_NESTING` | `UnitsParser` | 100 | `AST__BADUN` | `The units string is nested more than 100 deep.` |
| `MXLOADEL` | `NativeNode` | 9999999 | `AST__LDERR` | `<loader>(<class>): <claim>, but a dump cannot hold more than 9999999 values.` at the seven sites of `survey-rust.md` section 3a that Java has |

C's own limits (`AST__MXAXES` 65536 as a package-private `Mapping.MXAXES`, PointSet `MXLOADVAL`, PermMap `MXLOADCON`, the full-matrix MatrixMap limit, DssMap `MAXNINT`, the Format checks) are mirrored as C has them (`survey-rust.md` section 3b).
The unit or diagonal MatrixMap limit Rust added and then removed (`6752984e`) is not copied.

### Fuzzing

Test resources under `src/test/resources/fuzz/`: `regressions/<target>/` (Rust's 24 inputs, and any Java finds), `open/<target>/` (open findings), `dict/` (Rust's token lists), and `README.md` naming the Rust commit each came from.
Targets are `native_read` (a `Channel` reading up to 16 Objects) and `fitschan_read_write` (cards into a FitsChan, read up to 16 Objects, write each back with the Encoding found), each then exercised as Rust's `fuzz_entry::exercise` does.
An input passes if it finishes within 10 s and throws nothing but `AstException`.

---

### Task 1: Move the pins, the probe script, and the deferrals

**Survey rows:** `survey-java.md` items 1 to 5; `survey-c.md` sections 4 and 5.

- [ ] Move both submodules (`git -C reference/starlink-ast checkout 51123135`, `git -C reference/starlink-ast-rs checkout c767069a`), check `git -C reference/starlink-ast-rs ls-tree HEAD reference/starlink-ast` prints `51123135`, and build the four C libraries at `51123135` in the scratchpad.
- [ ] Write `tools/probes.sh` (Shared Design, "Probes") and `ProbeScriptTest` asserting every `.c` under `probes/` has a header recipe the script understands; run `--all` into scratch and write the list of changed outputs to the ledger.
- [ ] Run the suite, record the failures (RED), then update the hard-coded counts to C's values (`OracleFileTest` 1631 to 1635, `SerialisationCorpusTest`, the `TransformOracleTest` gates 2261 to 2265, `NFIXTURES` 1170 to 1174, `SimplifyRegressionTest` 517 to 518, as the survey lists) and defer every other failure (Shared Design, "Deferred lists"); run until green.
- [ ] Rerun every reproducer in `docs/c-library-bugs/` against `build-ast-san` and mark the entries `51123135` fixes (the sky Polygon vertex crossing `746873e0`, the XphMap off-grid margin `65c31510`, the PolyMap part of the Invert entry `78c0f559`) as fixed with the commit, keeping the text; the Java behaviour they describe changes in Tasks 5, 8 and 4.
- [ ] Update `CLAUDE.md` and the phase 1 spec's pin references to `51123135` where they name the pin.
- [ ] Commit: `Move the reference pins to C 51123135 and Rust c767069a`.

### Task 2: Loaders refuse what the fixed C refuses

**Survey rows:** `survey-c.md` area 2 rows 2.1 to 2.21 and section 3; `survey-rust.md` section 1a rows for loaders.
**Tests:** `HardeningOracleTest` from the converted `hardening` table (261 cases, code and full ordered message list); `LoaderHardeningTest`, `FramePermTest`, `FrameSetLoadTest` and `CorruptInputTest` from the C programs' cases (code only, as C asserts; message text from the hardening table where it has the case).

- [ ] Convert `hardening` with `CasesToJson`; write the tests; RED.
- [ ] Port the loader checks, with C's codes and Rust's messages, at the Java loader that matches each C loader; a case whose class Java lacks is skipped by name with that reason, as Rust excludes it; `testcorruptinput`'s cut-text check (`:1018`) compares C's text as a prefix of Java's, as Rust does.
- [ ] Add `AST__UNMQT` for an unmatched quote (`8bec7bfb`) and end a line at a NUL (`29bac25a`) in `NativeStream`.
- [ ] GREEN; clear this task's deferred entries; update `rust-c-differences.md`; commit `Refuse the corrupt dumps the fixed C refuses`.

### Task 3: Port-only limits

**Survey rows:** `survey-rust.md` section 3; `survey-java.md` item 7.
**Tests (from Rust's `test_nesting_limits.rs` and `test_size_limits.rs`, one Java test per Rust test of a class Java has):** among them `aDumpNestedBeyondTheLimitIsRefused`, `aDumpNestedToTheLimitLoadsOnASmallStack` (each container class of Rust's `each_container_class_nested_to_the_limit_loads`, on a thread created with a 512 KiB stack), `aNativeFitsHeaderNestedBeyondTheLimitIsRefused`, `anExpressionNestedBeyondTheLimitIsRefused`, `aUnitNestedBeyondTheLimitIsRefused`, `aLargeObjectLoadsInLinearTime`, and the `MXLOADEL` and `MXAXES` cases; each limit has a "to the limit loads" test and a "beyond is refused" test asserting code and message.

- [ ] Write the tests; RED (the beyond-the-limit tests fail with `StackOverflowError` or succeed).
- [ ] Add the constants and checks (Shared Design, "Port-only limits") where Rust checks them; make the native reader's item lookup linear in the item count, as Rust's `KeyIndex` does, if the linear-time test shows it is not; reduce per-level stack use only if the small-stack test needs it.
- [ ] GREEN; a `rust-c-differences.md` entry per port-only limit saying C has none; commit `Mirror the Rust port's limits on hostile input`.

### Task 4: Simplification and MapMerge

**Survey rows:** `survey-c.md` area 3 rows 3.1 to 3.12 and the `astEQUAL` change `2d9d4449`; `survey-rust.md` 1c rows `79b37688` (an inverted WinMap's shift as `a * -(1/b)`, `WinMap.java:244`) and `2e3fc593`; the `Simplifier.java:254` freeze bound (`387ba48d`); the subnormal-scale WinMap departure (quirks line 2009).
**Tests:** `MapMergeCTest` (the 43 cases of `testmapmerge.c`), `PolyMapInvCTest` (`testpolymapinv.c`, codes `AST__TRNND`, `AST__ATTIN`), `SplineMapEdgeCTest` (`testsplinemapedge.c`), `DssMapCTest` (`testdssmap.c`), `nanAndInfiniteParametersCompareEqual`, `aFreezePastTheEndOfTheListDoesNothing`, and the simplify fixtures including `cap_xphmap_03`.

- [ ] Write the tests; RED.
- [ ] Port the rows; follow Rust for the subnormal WinMap (C's ShiftMap of NaN is arithmetic garbage and Rust has left it); port `3438acbc` (`MapSplit2` for MatrixMap and WcsMap) as a MatrixMap method at C's granularity.
- [ ] Regenerate this task's probe outputs; GREEN; clear its deferred entries; update `rust-c-differences.md` (the PolyMap Invert entry now as C); commit `Follow the fixed C's simplification`.

### Task 5: Regions

**Survey rows:** `survey-c.md` area 4 rows 4.1 to 4.20; `survey-rust.md` 1c `efd74036` (Region PickAxes and ActiveUnit) and the `line_geometry` table.
**Tests:** `RegionLogicCTest` (`testregionlogic.c`), `RegionHardeningCTest` (`testregionhardening.c`, 49 cases), `RegionsCTest.checkPolygonThroughVertex` (72 positions), `LineGeometryOracleTest`, and the reconverted tables this area owns.

- [ ] Write the tests; RED.
- [ ] Port the rows; invert Java's copy of the sky Polygon vertex bug (`SkyFrame.lineIncludes`, `746873e0`).
- [ ] Regenerate this task's probe outputs; GREEN; clear its deferred entries; update both docs; commit `Follow the fixed C's Regions`.

### Task 6: FITS reading and writing

**Survey rows:** `survey-c.md` area 5 rows 5.1 to 5.22 (zero CDELT from CRVAL `45ae1bd8`, MakeFitsFrameSet `5a3e23e3`, DATE-OBS `bd9ffbfc`, `wcslib/proj.c` set-up); `survey-rust.md` 1b FITS rows (printable-ASCII refusal on write `00d1f4ee`/`83782cdb`/`4418cc17`, ASCII-only keyword case and NUL end of card `cfb06f20`, comment trimming `b5d9d25c`, `CnvType` whole-value parse, replaced cards per FitsChan); the open-finding parity cases `undefined-cd-value-*` (`AST__FUNDEF`) and `invalid-alternate-wcsaxes`.
**Tests:** `FitsWriteCTest` (`testfitswrite.c`, 20 writes and 15 card checks), the Review Focus tests 2 and 5, `anUndefinedCdValueFailsTheRead`, `anInvalidAlternateWcsaxesFailsTheRead`, and the `wcsconv`, `headers` and `framesets` oracles.

- [ ] Write the tests; RED.
- [ ] Port the rows and the departures; a refused write leaves the FitsChan unchanged.
- [ ] Regenerate this task's probe outputs and reconverted tables (`fitschan_encodings`, `fixture_full_dump`, `fixture_read_warnings`); GREEN; clear its deferred entries; update both docs; commit `Follow the fixed C and the Rust port's FITS rules`.

### Task 7: Frames, casting, units and formats

**Survey rows:** `survey-c.md` area 6 rows 6.1 to 6.16 (the `Cast` rule `55cd143d`, CmpFrame `Equal` `c2bb907a`, SkyFrame `LineIncludes`, TimeFrame and date validation); `survey-rust.md` 1b and 1c rows for these classes (units `µ μ Å Å` `0962d31c`, `%a` `b6d4e160`/`d4b1c352`, non-finite values format as `<bad>`, `%c` 128 to 255, SkyFrame `lineCrossing` -0 `a5f5ef99`, CmpFrame System set `bcaa4a1d`, SpecFrame Unit trailing space `fc60ae8b`, `Top=x` recursion); CmpFrame as a Mapping (`8c7cc584` and its tables).
**Tests:** `CastCTest` (22 of `testcast.c`'s 27 cases; the 4 Plot cases and Rust's Plot3D case deferred with reason `needs Plot`), `CmpFrameCTest` additions (`check_match_no_axes`, `check_region_components_equal`), `CmpFrameMappingOracleTest` (`cmpframe_mapping` table), `AttrStringsOracleTest` (the 48 non-Plot `attr_strings` cases), the 5 date checks of `testfields.c` (the other 21 deferred `needs Plot: astFields, astAbbrev, astCentre`), the Review Focus test 3, and the reconverted `frame_load` and `sky_plain_axis` tables.

- [ ] Write the tests; RED.
- [ ] Port the rows and departures; the existing `DSBSpecFrameTest:580`, `CmpFrameModuleTest:281/299` and `SpecFluxFrameTest:793` cast expectations change to the new rule.
- [ ] Regenerate this task's probe outputs; GREEN; clear its deferred entries; update both docs; commit `Follow the fixed C's Frames, casts and units`.

### Task 8: The remaining Mappings

**Survey rows:** `survey-c.md` area 7 rows 7.1 to 7.6 (the XphMap `Transform` rewrite `65c31510` with `250d9fc0` and `7f917006`); the `survey-rust.md` 1a parity rows not taken by an earlier task.
**Tests:** `XphMapCTest` (the nine new functions of `testxphmap.c`, the unused HPX12 corner now `(n, n)`), the reconverted `xphmap` and `map_split` tables.

- [ ] Write the tests; RED.
- [ ] Port the rows; mark the XphMap off-grid entry of `c-library-bugs.md` resolved in Java.
- [ ] Regenerate this task's probe outputs; GREEN; clear its deferred entries; update both docs; commit `Follow the fixed C's XphMap and the remaining Mappings`.

### Task 9: Fuzz replay, fuzz driver and open findings

**Survey rows:** `survey-rust.md` section 4.
**Tests:** `FuzzRegressionTest` (each input under `fuzz/regressions/`, 10 s limit, nothing but `AstException`), `FuzzDriverTest` (a seeded run of 2000 mutated inputs per target in the suite; `-Dast.fuzz.iterations=<n>` for a long run, `-Dast.fuzz.seed=<s>` to repeat one), `OpenFindingsTest` (each input under `fuzz/open/` reads without error and has its `c-library-bugs.md` entry; with `-Dast.fuzz.open=true` it also asserts each still takes more than 10 s).

- [ ] Copy Rust's inputs and dictionaries (Shared Design, "Fuzzing"); the open findings are `slow-write-of-nine-axes` and `polymap-niterinverse-of-two-billion`, each with a `c-library-bugs.md` entry and reproducer; check whether Java's `NativeWriter` shares Rust's memory cost on `three-frames-of-65536-axes-written-back` and fix or record it.
- [ ] Write the tests; RED where an input fails.
- [ ] Write the driver as a test-only class with Rust's mutations (`survey-rust.md` section 4, `fuzz/src/lib.rs`), seeded from the fixtures and the regression inputs; run a long run (at least 200000 inputs per target), and for each input that breaks the goal commit it under `regressions/` and fix it, or, if C behaves the same, make it an open finding.
- [ ] GREEN; confirm no deferred entry starts `pin 51123135:`; commit `Replay and fuzz the readers`.

### Task 10: Report

- [ ] Run `tools/probes.sh --all` against the `51123135` builds and confirm no committed probe output changes.
- [ ] Sweep `docs/rust-c-differences.md` and `docs/c-library-bugs.md` for C behaviour this range changed that no task updated (`survey-c.md` lists about 90 headings).
- [ ] Write `docs/reports/2026-12-03-phase10-report.md` and `-rulings.md`: the account table (every C row and every Rust row, with its outcome), the open findings, the remaining deferrals and their reasons, the checks run (`mvn verify` on JDK 21, tests on the JDK 27 runtime), and the CI run on Java 8, 21 and 25 as the user's to confirm.
- [ ] Commit `Report phase 10`.
