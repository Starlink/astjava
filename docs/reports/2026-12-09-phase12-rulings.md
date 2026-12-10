# Phase 12: rulings

These are the decisions made while executing the phase 12 plan ([`2026-12-09-pure-java-ast-phase12-sync.md`](../superpowers/plans/2026-12-09-pure-java-ast-phase12-sync.md)) where the plan was wrong, unclear or silent, or where the port departs from Rust, C or jniast or keeps a C quirk.
They are copied from the execution ledger (the controller's rulings) and from each task's report (the implementer's decisions), grouped by task; within a task the implementer's come first, in the order of the report, fix rounds included, then the controller's.
Each ruling gives what was decided, why, and what it costs if wrong.
A later ruling can reverse or amend an earlier one; a ruling that a later one replaced or cleared carries a bracketed note saying so.
There are 43 rulings: 8 by the controller, 31 by the implementers of Tasks 1 to 9, fix rounds included, and 4 in Task 10.
The deferred minor findings of the task reviews follow the rulings, each under its own heading, with how it ended.
The phase report is [`2026-12-09-phase12-report.md`](2026-12-09-phase12-report.md).

## Task 1: move the pins, the surveys and the deferrals

### Implementer

- Ruling: a fixture the converted full-dump table names that is no longer in the tree (`simplify/poly_same_inverse_coeffs_cancel.*`, removed by C `0f5396cf`) counts as differing, with no `needs`, so `FixtureFullDumpOracleTest` defers it rather than failing on a missing file — the Rust table was still at `c767069a` — cost if wrong: none. [cleared in Task 7: the reconverted table no longer lists it]
- Ruling: a full-dump deferral whose Java hash already equals Rust's hash at `dc75e748` is given to the reconversion of the table (Task 9), and one that differs from it to the task that ports the behaviour (`cap_cheby_consolidate`, Task 7) — the hashes were compared before any reason was written — cost if wrong: one reason names the wrong task. [the reconversion happened in Task 7]
- Ruling: the four `fitschan_read_write` inputs of the default fuzz run that C at `8f08a9bd` also does not write within 100 s are open findings under `fuzz/open/` and the existing slow-write entries of `docs/c-library-bugs.md`, not deferrals; the driver skips an input whose bytes match an open finding and must still make all 2000 inputs — the review found an in-test deferral stopped the run at 1898 inputs and left threads running — cost if wrong: four inputs not replayed in the default run (`OpenFindingsTest` holds them).
- Ruling: `OpenFindingsTest` leaves `ASTWARN` cards out of its card count — the new inputs hold cards with illegal values that a FitsChan keeps with an `ASTWARN` card — cost if wrong: a looser count.

### Controller

- Ruling: `DeferredTest.PIN_MOVE` stays `"51123135:"` until Task 9, whose last step switches it to `"8f08a9bd:"`, so that `noPinMoveReasonsRemain` is the end gate — switching it in Task 1 would fail the suite on the 80 legitimate deferrals — cost if wrong: none, the gate is only delayed. [done in Task 9]
- Ruling: the Task 7 dispatch says its full-dump entry for `cap_cheby_consolidate` clears only when the `fixture_full_dump` table is reconverted (then planned for Task 9) — the entry depends on both the ChebyMap behaviour and the table — cost if wrong: an entry left over. [superseded in Task 7, which reconverted the table]

## Task 2: oracle tooling

### Implementer

- Ruling: the `# axes:` line is parsed into `OracleSection` (kinds and units), and an axes line out of place, of the wrong count or malformed is an error, but the gates do not read it — C's checker skips `#` lines — cost if wrong: none.
- Ruling: `withinTol` follows C for infinities (an infinity matches only the same infinity), where the Rust port differs — C's checker is the authority for the oracle; no committed oracle value is infinite, so no outcome changes — cost if wrong: one comparison rule.
- Ruling: a section-level oracle failure has row -1, so `deferred/oracle-rows.txt` cannot excuse it — C fails such a fixture whatever rows are listed — cost if wrong: none.
- Ruling: car, car-oblique, csc-oblique and hpx-chipass are `NOT_ROUND_TRIPPED` as `DIFFERS`, C's own outcome, shown by the committed probe `fitschan_header_roundtrip_probe` built without contraction (fix round 1); hpx-chipass round-trips in the contracting builds, so the 45-degree PC matrix makes `WorldAxes`' choice of pixel axis a near tie that contraction decides, and Java follows the unfused build as its other probes do — cost if wrong: four headers' round trips are excused as C's.

### Controller

- Ruling: hpx-chipass, which Java wrote with GLAT before GLON, goes to Task 9 as a port divergence in `WorldAxes`' tie-break — no C commit in the range explained it — cost if wrong: Task 9 grows by one FitsChan investigation. [withdrawn in Task 2's fix round 1: the probe shows it is C's own outcome without contraction]
- Ruling: `TransformOracleTest.withinTol` keeps C's rule for infinities where Rust differs — C is the oracle checker's authority — cost if wrong: none while no oracle value is infinite.

## Task 3: equality and linear merging

### Implementer

- Ruling: `badTerm` in `WinMapMerge` tests `AST__BAD` only, as C's `WinWin`, `WinZoom`, `WinShift` and `WinDiagMat` do, so an inverted WinMap of scale 1e-320 beside a ZoomMap simplifies to C's WinMap of NaN shift and infinite scale — simplification matches C where C and Rust differ (the design) — cost if wrong: one merge branch.
- Ruling: `MappingHelpers.astEqual` is kept beside the new `astEqualRel` for the C uses `astEQUAL` still has (`CompressMatrix`'s unit test and the other files) — C changed only the named comparisons — cost if wrong: none.
- Ruling: `ener-vel.head` is `NOT_ROUND_TRIPPED` as `DIFFERS`, and its cause, `IsMapLinear` comparing joule values with `astEQUAL`'s 1e-12 floor, is recorded as a C bug that Java keeps — C at `8f08a9bd` writes the identical cards — cost if wrong: one header excused; the fix waits for upstream.
- Ruling: `plot_frame_methods_probe`'s `time_unit_h_iso` lines are not regenerated and have no owner — they are gaps measured from the current time, so they change from run to run with no C change behind them, and `PlotFrameMethodsTest` compares them within 8 ulp of the clock as Rust does — cost if wrong: none.

## Task 4: GrismMap and grism FITS axes

### Implementer

- Ruling: `GrismMap.rateAt` tests its input only for `AST__BAD`, as C and Rust do, so an infinite or NaN input does not give a bad rate, unlike Java's transformations ("Infinite input coordinates") — the literal C and Rust code — cost if wrong: the rate of a non-finite input.
- Ruling: the wavelengths of `aGrismAtGrazingDiffractionWritesNoHeader` are those Rust's test took from C at `f1473813`, not rerun at `8f08a9bd` — `git diff f1473813 8f08a9bd` touches no grism code — cost if wrong: one test's inputs.

### Controller

- Ruling: the regenerated `grismmap_probe` output goes in the same commit as the GrismMap port — the probe-backed tests fail on either side of a split, and every commit must pass `mvn verify`, which outranks the separate-commit preference — cost if wrong: commit granularity only.

## Task 5: precession

### Implementer

- Ruling: the test the plan named `precIncludesTheFrameBias` is `SlaMapTest.precLeavesOutTheFrameBias` — the plan's name says the opposite of what C now checks — cost if wrong: a name.
- Ruling: `integrity.json` is reconverted in Task 5, not Task 9 — its only change between `10f61689` and `dc75e748` is the two precession cases, and the suite fails without it — cost if wrong: none.

### Controller

- Ruling: the name `precLeavesOutTheFrameBias` is accepted, and Task 9 drops `integrity` from its tables — as the implementer found — cost if wrong: none.

## Task 6: PolyMap and PolyTran

### Implementer

- Ruling: the iterative inverse of a PolyMap whose forward coefficients are all zero gives bad positions, where C since `c0603536` writes through a null pointer — no Java exception but `AstException`, and bad positions are what `c0603536` intends for a singular Jacobian; recorded as a C bug — cost if wrong: none.
- Ruling: the PolyMap inverse hooks (`getJacobian`, `linearGuess`, `iterInverse`, with `getNiterInverse`) are package-private and overridable — C's are protected, and no public API may change — cost if wrong: none.
- Ruling: the `int` field `iterInverse` is renamed `iterInverseValue` — PMD forbids a field named as a method — cost if wrong: a name.
- Ruling: rows 6.2 and 6.5 are not ported into PolyMap — `cda4a848` moved the safeguarded and batched iteration out of `polymap.c` into ChebyMap, so the net `polymap.c` diff has none of it; Task 7 ports them — cost if wrong: none.
- Ruling: the `poly_bad` table is reconverted in Task 7 — its only change is a ChebyMap gaining an inverse, which fails `PolyBadTest` until Task 7 — cost if wrong: none.

### Controller

- Ruling (carried to Task 7): reconvert `poly_bad`, rebuild the ChebyMap `polyTran` box through C's `AxisBounds`, and translate `testchebymap.c` 790-795, which alone shows the PolyTran sampling change — cost if wrong: an untested change. [done in Task 7]

## Task 7: the ChebyMap bounded iterative inverse

### Implementer

- Ruling: the terms of a ChebyMap Jacobian are sorted stably, as Rust sorts them, where C's `qsort` is not stable; equal terms are summed afterwards, so the order of equal keys changes no value — recorded in `docs/rust-c-differences.md` — cost if wrong: none found.
- Ruling: PMD `LogicInversion` is suppressed on `nudgeIntoDomain`, with the reason beside it — C's negated comparison makes a NaN end the loop — cost if wrong: none.
- Ruling: `fixture_full_dump` is reconverted in Task 7, which clears the Task 7 entries and the seven Task 9 entries the stale table caused, and raises `FixtureFullDumpOracleTest.NFIXTURES` to 1144 — clearing the Task 7 entries any other way would be relabelling — cost if wrong: none.
- Ruling: the expected values of the old forward-only dump and the refitted copy are two cases of `chebymap_probe`, and their tests live in `ChebyMapProbeTest`, comparing the committed output (fix round 2) — a scratch C program cannot be an oracle — cost if wrong: none; three contraction rows go on `oracle-rows.txt`.

## Task 8: Regions

### Implementer

- Ruling: "a box of one chunk" in the review focus is read as strips of the grid whose clipped bounding boxes are each one chunk, with public API only, rather than a chunk-size test hook — cost if wrong: the chunk boundaries are tested indirectly.
- Ruling: `maskBox` resamples through Java's signed byte `PixelArray` for C's `astResample8UB` — the values are 0 and 1 only — cost if wrong: none.
- Ruling: `PolygonTest.aLineThroughAVertexIsCountedAsC` pins the result of C without contraction — Java follows `build-ast-nofma`; the values come from the upstream issue and the committed reproducer, not a probe — cost if wrong: one test.
- Ruling: no code change to CmpRegion — Java's `regBaseMask` already applied Negated through C's `GetRegions`; the Rust finding was a Rust-only divergence — cost if wrong: none.

## Task 9: Rust's own fixes

### Implementer

- Ruling: the StcsChan cases of the reconverted `channel_dump` table are out of scope as the MocChan ones are, and `unreadable_dumps_match_c` is on `rust-tests.txt` as `StcsChan (not in jniast)` — Java has no StcsChan — cost if wrong: none.
- Ruling: the four Rust fixes (comment kept on a rewritten card, `Unknown` System, lower-case system label, `ActUnt` read silently) need no Java change, and each gets its translated test, which could not be red — Java already did what C does — cost if wrong: none.

### Controller

- Ruling: no `docs/rust-c-differences.md` entries for the SkyFrame `Unknown` System, the SpecFrame label or `ActUnt` — they were Rust defects Java never had, now fixed in Rust, so no difference exists — cost if wrong: three entries missing.

## Task 10: report

- Ruling: the line numbers of the `docs/c-library-bugs.md` entries at `51123135` are moved to `8f08a9bd`, mapped through the diff for `region.c` and `fitschan.c` (the only two of their files that changed) and checked against the source; the stack of `polygon_box_overlap` was rerun on the sanitiser build of the pin — every reproducer was rerun at the pin in Task 1 — cost if wrong: a line number.
- Ruling: "PolyMap `StoreArrays` caches" stays in `docs/rust-c-differences.md`, marked as a C bug fixed in `1ac4d2bf`, with Rust's code at `c767069a` showing Rust already cleared the caches — the file keeps fixed C bugs, as its other entries do, and the entry no longer claims a difference — cost if wrong: one entry to remove.
- Ruling: `tools/probes.sh`, `docs/rust-c-differences.md` ("Multiply-adds contracted in a UnitNormMap's arithmetic") and the `chebymap_probe.c` header say that the unoptimised build contracts; no probe recipe or test uses `build-ast` — Apple clang 21 emits `fmadd` for `a*b+c` at `-O0`, the unoptimised `unitnormmap.c.o` holds six fused instructions, and `chebymap_probe` against `build-ast` gives neither committed output (42 and 74 lines differ) — cost if wrong: none; the header's line count is unchanged, so C's line numbers stay.
- Ruling: the probe and test of `plot_frame_methods_probe`'s `time_unit_h_iso` rows stay as they are — the test compares them with the clock within 8 ulp, as the phase 11 ruling allows, and a rerun of the probe is expected to differ in those rows only — cost if wrong: `tools/probes.sh diff` names that probe after every run.

## Deferred minor findings

Each is a finding of a task review that was recorded and not fixed in its task.

### Task 1: the full-dump owner of `cap_cheby_consolidate`

The entry named Task 9 alone where both the Task 7 behaviour and Task 9's reconversion were needed.
Ended: Task 7 ported the behaviour and reconverted the table; the entry is gone.

### Task 1: `parseOverrides` skips the `equiv` and `values` lines

Ended: Task 2 applies every form and fails on a bad line.

### Task 1: `survey-rust.md` omits two commits and miscounts

`c9b0fc50` (a timing example of `astAddRegion` on the STC-S and Moc corpus) and `4a5c7c63` (the StcsChan examples' docs) touch `crates/starlink-ast` but are not in the survey; both are StcsChan or Moc and not applicable.
Ended: the account in the report lists them; of the 116 commits in the range, 53 touch `crates/starlink-ast`.

### Task 1: stale pin wording in `docs/c-library-bugs.md`

Ended: fixed in Task 10 (rulings above).

### Task 1: the attribution of `time_unit_h_iso` and of the `FitsChanWriteTest` headers

Ended: Task 3 found `time_unit_h_iso` depends on the clock; Task 2 showed the four headers' round trips are C's own outcome.

### Task 2: `excuseRows` can excuse `EQUIV_RECORDED` and `EQUIV_STALE`

`TransformOracleTest` (near line 763) lets `oracle-rows.txt` excuse an equivalence row failure, which C excuses only through `equiv-rows`; no committed row does so.
Not fixed.

### Task 2: recorded-only checks are skipped after a load failure, and some counts are hard-coded

As C's checker does; the axes-line and section counts are pinned numbers.
Not fixed.

### Task 2: the `tools/probes.sh` header says `build-ast` does not contract

Ended: fixed in Task 10.

### Task 3: the port commit alone fails `EqualTest`

The port commit failed `EqualTest.zoommapsCompareTheirStoredFactorsAsC` until the probe commit after it regenerated `equal_probe`, a gap for `git bisect`.
Ended: the probe commit was squashed into the port commit, `54c7af1`.

### Task 3: `time_unit_h_iso` is clock-dependent

Ended: kept as it is (Task 10 ruling).

### Task 3: Javadoc lines over 120 columns and a ragged rewrap

`MatrixMap.java:349`, `FitsChanWriteTest.java:298`, and the rewrapped Javadoc of `WinMapMerge.winMapMerge`.
Ended: fixed after the final review.

### Task 3: no test pins the `ener-vel` read-back value

An optional guard of 9.413835505e-25 J at pixel 512.5, the reproducer's value.
Not fixed.

### Task 4: `FitsWcsSpectral.grismRate` Javadoc says "only to about 1e-9" without a source

Ended: the figure is C's own, from the prologue of fitschan.c `GrismRate` ("accurate only to about 1E-9").

### Task 5: an unbalanced parenthesis in the `Prec` class Javadoc

Ended: the parentheses balance; no change.

### Task 6: `PolyMap.java:1874` Javadoc line of 150 columns

Ended: fixed after the final review.

### Task 6: "PolyMap `StoreArrays` caches" no longer describes a difference

Ended: kept as a fixed C bug (Task 10 ruling).

### Task 7: the commit cited for `AxisBounds`

Ended: fixed in Task 7's fix round 1 (`38114d58`).

### Task 7: a duplicated comment, a missing `// C:` and an assertion message

The comment at `ChebyMap.java:462` and `474`; `PolyMap.getTolInverse` (near line 1033) gives the default 1e-6 without a `// C:` citation; the wording of an assertion message in `FitsSipIntWorldTest`.
The comment and the citation are fixed after the final review; the assertion message is not.

### Task 8: `RegionMask.maskBox` names `astResampleUB` in its errors

C's function is `astResample8UB`.
Ended: fixed after the final review.

### Task 8: `chunkedOutsideMaskMatchesOneChunk` does not assert its chunk counts

The test relies on the whole grid being three chunks and each strip one without asserting it; Task 8's mutation check showed the chunked path is exercised.
Ended: fixed after the final review.
The test now asserts the whole box is more than one chunk and each strip at most one.

### Task 9: the `ActUnt` check of `RegionsTest` counts strings

`aRegionDumpWithActiveUnitReadsWithoutWarning` counts occurrences of `ActUnt` in the dump, a weak check of where they are.
Not fixed.
