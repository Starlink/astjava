# Pure-Java AST: phase 12 report

## Summary

Phase 12 synced the port with upstream on 9 December 2026, following the plan [`2026-12-09-pure-java-ast-phase12-sync.md`](../superpowers/plans/2026-12-09-pure-java-ast-phase12-sync.md) and its design [`2026-12-09-pure-java-ast-phase12-sync-design.md`](../superpowers/specs/2026-12-09-pure-java-ast-phase12-sync-design.md).
The C reference moved from `51123135` to `8f08a9bd`, the commit the Rust port pins, the Rust reference from `c767069a` to `dc75e748`, and starjava from `dd47cb4a` to `e3eab2b2`, with no change under `jniast`.
The C range brings four pull requests that touch classes Java has: #101 (relative equality of linear Mapping terms, the rounding of WinMap shifts, the GrismMap rate and cancellation, and `palPrec` without the frame bias), #81 (the bounded iterative inverse of a ChebyMap and the PolyMap changes beneath it), #126 (`astMask<X>` and the Closed attribute, in chunks) and the oracle tooling of #119 and #120.
Every class Java has now gives the new C's results: each of the 89 numbered rows of C commits in the range (the other 77 commits are StcsChan, Moc, YamlChan, the wcsdiff harness and the C repository's own notes and build) is ported, already so in Java, or not applicable with its reason, and so is each Rust change to code Java has; nothing is deferred.
Rust's own fixes in the range (a card's comment kept when its value is rewritten unchanged, the SkyFrame `Unknown` System, the lower-case system label, a Region read with `ActUnt`) were already C's behaviour in Java, and each has its translated test.
The phase recorded three new C bugs, two of them candidates to send upstream (`IsMapLinear`'s absolute floor on axes in joules, and a crash in the inverse of a PolyMap whose forward coefficients are all zero), the third already recorded upstream; two entries of `docs/c-library-bugs.md` are removed, as the pin fixes them and Java follows.
Against `main` (`173b262`) the branch adds 1,959 lines of main code and 4,677 of tests and test resources, and removes 355 and 382; `mvn verify` passes with 5,614 tests on JDK 21 (5,526 on `main`), and the tests pass on the JDK 27 runtime.
The CI run on Java 8, 21 and 25 (x86-64 Linux) is the user's to make; see "For the user".

## What was done

The commits are named as they are after the fixups were squashed; "T*N*" in the account is the task.

| Task | Commits | What |
| --- | --- | --- |
| 1 | `fb58ed3` Move the reference pins to C 8f08a9bd, Rust dc75e748 and starjava e3eab2b2 | The three pins; the C builds at `8f08a9bd`; the counts that only changed; a `pin 8f08a9bd: Task <N>` reason for every other failure; four new slow FITS writes of the fuzz driver as open findings; the `c-library-bugs` reproducers rerun |
| 2 | `a24f977` Read the new oracle format and compare as the C checker now does | The `# axes:` line; `check_transform_oracle.c`'s per-axis tolerance, equivalence at every sampled row, the `equiv` and `values` overrides, pair-state and coverage checks; the probe `fitschan_header_roundtrip_probe` |
| 3 | `54c7af1` Compare linear Mapping terms with a relative tolerance and track rounding in WinMap merges | `astEQUALREL`, `SameMatrix`, `astMtrTranShift`, WinMap `MergeSeries` and the corner snap; `WinMapCTest` |
| 4 | `b18c8f2` Give GrismMap an exact rate and cancel only an identical grism | GrismMap `Rate`, `SameGrism`, `CanMerge`; FitsChan's grism scale and the grism axis it refuses; `GrismMapCTest`; `grismmap_probe` |
| 5 | `e1dfe6c` Leave the frame bias out of precession as the corrected palPrec does | `palPrec`; the `testslamap.c` checks; `sky_convert`, `sky_use_defs`, `integrity` and `erfa_pal_roots.tsv` from Rust `dc75e748` |
| 6 | `c433e90` Validate PolyMap iteration controls and sample the caller in PolyTran | PolyMap's inverse hooks, attribute validation, loader, empty Jacobian column; PolyTran's sampling and ChebyMap's box |
| 7 | `117d68d` Give ChebyMap a bounded iterative inverse as the C library now does | The ChebyMap bounded Newton inverse, `AxisBounds`, `AST__NOBOX`, NiterInverse 10; `ChebyInverseCTest`; `poly_bad` and `fixture_full_dump` reconverted; `chebymap_probe` with two new cases |
| 8 | `108f3f9` Mask inside a Region by its Closed attribute, a chunk at a time | `RegionMask` as region.c `Mask<X>`: Closed on the boundary, `MASK_CHUNK` chunks, no negation in place; `MaskBoundaryCTest`; seven region probes; `region_mask` reconverted |
| 9 | `1ef1773` Port the Rust fixes made since c767069a | Tests of Rust's four fixes; `fixture_read_warnings`, `hardening` and `channel_dump` reconverted; `DeferredTest.PIN_MOVE` at `8f08a9bd` |
| 10 | Correct the stale pin and contraction notes in the docs; Report phase 12 | This report and its rulings; the docs sweep below |

Tasks 1, 2 and 7 had fix rounds (one, one and two), squashed into their commits.
Each task was done by one implementer subagent, reviewed by a second, and checked in the controlling session before it was recorded.
The reviews found no Critical problem and three Important ones, each fixed in one round: in-test fuzz deferrals that stopped the default run short and left threads running (Task 1); the round-trip outcome of four headers resting on an uncommitted C program (Task 2); and two review-focus tests missing, whose expected values then also had to come from a committed probe (Task 7).

New test classes, with their tests: `WinMapCTest` (9), `GrismMapCTest` (8), `ChebyInverseCTest` (9), `MaskBoundaryCTest` (5).
New probe: `fitschan_header_roundtrip_probe.c` (two outputs); regenerated: `equal_probe`, `grismmap_probe`, `chebymap_probe` (both outputs), and `region_compound_probe`, `region_infinite_probe`, `region_mapregion_drop_axis_probe`, `region_null_interval_pointlist_probe`, `region_overlap_mask_probe`, `region_polygon_infinite_probe`, `region_polygon_probe`.
Reconverted from Rust `dc75e748`: `channel_dump`, `fixture_full_dump`, `fixture_read_warnings`, `hardening`, `integrity`, `poly_bad`, `region_mask`, `sky_convert`, `sky_use_defs`, and `golden/erfa_pal_roots.tsv`.

## Departures from the plan

The [rulings](2026-12-09-phase12-rulings.md) give each with its reason and cost.

- **Five headers do not round-trip in C either.**
  car, car-oblique, csc-oblique and hpx-chipass (new oracle sections) and ener-vel (once its read follows C) are `NOT_ROUND_TRIPPED`, C's outcome without contraction, shown by `fitschan_header_roundtrip_probe` and, for ener-vel, the new `IsMapLinear` C bug.
- **Tables were reconverted where their behaviour was ported**: `integrity` in Task 5, `fixture_full_dump` and `poly_bad` in Task 7, not Task 9.
- **Rows 6.2 and 6.5 were ported in Task 7**, as `cda4a848` moved them from `polymap.c` into `chebymap.c`.
- **The GrismMap port and its probe output share a commit**, since neither passes the probe-backed tests alone.
- **The `time_unit_h_iso` rows of `plot_frame_methods_probe` were not attributed to a C change**: they depend on the clock.
- **The ChebyMap class Javadoc** already described the inverse as it is after Task 7; Task 10 checked it against `chebymap.c` and changed nothing.

## The account

Outcomes: **ported**, the Java behaviour changed in this phase; **already so**, Java behaved as the new C or Rust before the phase (each checked, most by a test that passed at the base); **n/a**, not applicable, with the reason.
No row is deferred.
"T*N*" is the task whose commit (named above) shows the row; the test named shows the behaviour.

### C commits, `51123135..8f08a9bd`

All 166 non-merge commits in the range are numbered rows below or in a not-applicable group.

#### Area 2: oracle tooling

| Row | C commit | Outcome | Shown by |
| --- | --- | --- | --- |
| 2.1 | `0b3ca83d` | ported (T1 counts, T2): the quad-cube sweep rows 10, 16, 22 licensed as Rust's list; four headers `NOT_ROUND_TRIPPED` as C's outcome | `TransformOracleTest`, `FitsChanWriteTest.cRoundTripsTheProbeHeadersAsListed` |
| 2.2 | `439c93cf` | ported (T2) | `TransformOracleTest.everyTransformableFixtureHasASection`, `aFixtureWithATransformIsOneTheScanReports` |
| 2.3 | `17e39752` | ported (T2): the two headers with no transform in `NO_SECTION` | `TransformOracleTest.everyTransformableFixtureHasASection` |
| 2.4 | `9dbc1099` | ported (T2) | `OracleFileTest.anAxesLineAfterASectionIsReadAsItsAxisKinds` |
| 2.5 | `90d8b620` | ported (T2); the gates do not read the axes, as C's checker does not | `OracleFileTest.misplacedOrMalformedAxesLinesAreErrors` |
| 2.6 | `975c18f2` | n/a: the generator's buffer handling and the wcsdiff harness | — |
| 2.7 | `75fdb357` | ported (T2) | `TransformOracleTest.pairStateTellsAnUncomparablePairFromNoPair`, `simplifySectionsMatchOracle` |
| 2.8 | `8f29d4fa` | ported (T2) | `TransformOracleTest.goldenScalesTheAbsoluteToleranceToEachAxis`, `axisToleranceIsScaledOnlyBelowOne` |
| 2.9 | `4ccc6e51` | n/a: generator input; Java reads the regenerated rows | `TransformOracleTest` |
| 2.10 | `43cbad2f` | ported (T2) | `TransformOracleTest.equivFlagsLiveDivergenceWhereTheRecordAgrees`, `equivFailsRowsWhereRecordedDisagreeUnlessAccepted` |
| 2.11 | `c18879c5` | ported (T2) | `TransformOracleTest.valuedInputsCountDistinctRowsWithAValue`, `fewerThanTwoValuedInputsNeedAnOverride` |
| 2.12 | `68f3be51` | ported (T2) | `TransformOracleTest.parsesCommittedOverridesFile` |
| 2.13 | `4079b2f6` | n/a: text only | — |
| 2.14 | `9c8be4d6` | already so once precession was ported (T5) | `SimplifyRegressionTest`, `TransformOracleTest` |
| 2.15 | `0f5396cf` | ported (T4 grism fixtures; T7 full-dump table without the removed fixture) | `SimplifyRegressionTest`, `FixtureFullDumpOracleTest` |
| 2.16 | `4d9b7836` | already so (T5) | `SimplifyRegressionTest` |
| 2.17 | `b239096f` | already so (T2) | `SimplifyRegressionTest` |
| 2.18 | `e583dbb0` | already so (T2's parser reads the grating headers' axes lines; T4) | `TransformOracleTest` |
| 2.19 | `8d7c6126` | already so (T2): the text of an existing rule | `TransformOracleTest.parsesCommittedOverridesFile` |
| 2.20 | `c38784f4` | ported (T7) | `TransformOracleTest.simplifySectionsMatchOracle` |

#### Area 3: equality and linear merging (PR #101)

| Row | C commit | Outcome | Shown by |
| --- | --- | --- | --- |
| 3.1 | `2c2d387a` | ported (T3) | `MappingHelpersTest.astEqualRelHasNoAbsoluteFloor`, `astEqualRelIdenticalNanAndBad` |
| 3.2 | `7530e827` | ported (T3); the ener-vel deferrals cleared | `WinMapCTest.checkSmallShift`, `checkDistinctShifts`, `checkJoules`, `checkSmallTerms`; `WcsconvTest` |
| 3.3 | `39f2484b` | ported (T3) | `EqualTest.zoommapsCompareTheirStoredFactorsAsC` (`equal_probe`), `WinMapCTest.checkSmallTerms` |
| 3.4 | `d5bcea0b` | ported (T3) | `WinMapCTest.checkResidue`, `checkIdentityChain`, `checkMatrixSwap`, `checkExactDifference`, `checkCorners` |

#### Area 4: GrismMap and grism FITS axes (PR #101)

| Row | C commit | Outcome | Shown by |
| --- | --- | --- | --- |
| 4.1 | `c5b70ffd` | ported (T4) | `FitsChanEncodingsTest.grismBuildsGrismMapping`, `WcsconvTest` |
| 4.2 | `7111f2d8` | ported (T4 wcsconv and headers; T9 the read-warnings rows) | `WcsconvTest`, `TransformOracleTest`, `FixtureReadWarningsOracleTest` |
| 4.3 | `79bb18b4` | ported (T4) | `FitsChanEncodingsTest.grismBuildsGrismMapping`, `FitsChanTest.aGrismUnusableAtTheReferencePointIsRefused` |
| 4.4 | `bbda53bf` | ported (T4) | `GrismMapCTest.checkRate`, `GrismMapTest.ratesMatchC` (`grismmap_probe`) |
| 4.5 | `eb463414` | ported (T4) | `GrismMapTest.sameGrismInOppositeDirectionsCancels`, `aDifferentOrderDoesNotCancel` |
| 4.6 | `8e82dae3` | ported (T4) | `GrismMapCTest` |
| 4.7 | `616364e2` | ported (T4) | `GrismMapCTest.checkSimplifyUndefined`, `checkConstantInverse`; `GrismMapTest.equalityMatchesC` |
| 4.8 | `5b284f3f` | ported (T4) | `GrismMapCTest.checkRate` |
| 4.9 | `2a9861f7` | ported (T4) | `FitsChanWcsWriteTest.aNonLinearGrismAxisWritesAHeaderThatReadsBack` |
| 4.10 | `b53b4a4b` | ported (T4) | `FitsChanWcsWriteTest.anUndiffractedGrismWritesNoHeader`, `aGrismAtGrazingDiffractionWritesNoHeader` |

#### Area 5: precession (PR #101)

| Row | C commit | Outcome | Shown by |
| --- | --- | --- | --- |
| 5.1 | `9000ab94` | ported (T5) | `SlaMapTest.precLeavesOutTheFrameBias`, `eqeclAtMjd58849`; `PalGoldenTest`, `SkyConvertTest`, `FrameSetIntegrityTest` |

#### Area 6: PolyMap and PolyTran (PR #81)

| Row | C commit | Outcome | Shown by |
| --- | --- | --- | --- |
| 6.1 | `10c639df` | ported (T6): package-private hooks | `ChebyInverseCTest`, which uses them |
| 6.2 | `d78db843` | ported with row 7.12 (T7): `cda4a848` moved it into ChebyMap | `ChebyInverseCTest.boundedSolver` |
| 6.3 | `c942ba8d` | already so (T6): the Jacobian is kept only once every column is built | — |
| 6.4 | `36a41126` | ported (T6) | `ChebyMapTest.cForwardRefitSamplesTheSuppliedTransformation790795` |
| 6.5 | `48912118` | ported with rows 7.12 and 7.17 (T7): `cda4a848` moved it into ChebyMap | `ChebyInverseCTest.boundedSolver` |
| 6.6 | `6c7990ba` | n/a: C memory management | — |
| 6.7 | `d5a3ea22` | ported (T6): `iterInverse` called virtually | `ChebyInverseCTest` |
| 6.8 | `8dd310dd` | ported (T6 loader, T7 ChebyMap's override removed) | `PolyMapInvCTest.aDumpRecordingAnUnusableIterInverseLoadsWithItUnset` |
| 6.9 | `4aae11f8` | ported (T6) | `PolyMapTest.cIterationControlsAreValidated80428048` |
| 6.10 | `7f589a2c` | ported (T6) | `ChebyMapTest.cForwardRefitSamplesTheSuppliedTransformation790795` |
| 6.11 | `03c48a51` | ported (T6) | `PolyMapInvCTest.aDumpWithUnusableIterationControlsLoadsWithDefaults`, `unusableIterationControlsInADumpLoadUnset` |
| 6.12 | `c0603536` | ported (T6); a forward with no terms gives bad positions where C crashes (new C bug) | `PolyMapTest.cSingularJacobianEverywhereIsBad80498051`, `aForwardTransformationWithNoTermsHasABadInverse` |
| 6.13 | `383732af` | ported (T6) | `ChebyMapTest.cPolyTranTests30013004` |
| 6.14 | `f0ca6396` | ported (T6) | `ChebyMapTest.cPolyTranTests30013004`, `cDescendingBox800803` |

#### Area 7: ChebyMap (PR #81)

| Row | C commit | Outcome | Shown by |
| --- | --- | --- | --- |
| 7.1 | `ea0b04f1` | ported (T7) | `ChebyInverseCTest.derivatives` |
| 7.2 | `3e860a93` | ported (T7) | `ChebyInverseCTest.seeds` |
| 7.3 | `dad380be` | ported (T7) | `ChebyMapTest.cIterativeInverseIsTheDefault700706`, `TranDefinednessTest.chebymapForwardOnlySquareHasAnIterativeInverse`, `chebymap_probe` |
| 7.4 | `2c8965db` | ported (T7) | `ChebyMapTest.cEndpointRoundingOutsideTheDomain775776` |
| 7.5 | `60483ea3` | ported (T7): the ChebyMap Javadoc | — |
| 7.6 | `a92cfe53` | ported (T7) | `ChebyMapTest.cLegacyInverseOnlyDumpWithIterInv784788` |
| 7.7 | `1118dc8f` | ported (T7) | `ChebyInverseCTest.derivatives` |
| 7.8 | `513f30ac` | ported (T7) | `ChebyMapTest.cDegenerateBoxInvertsToBadWithoutError796798` |
| 7.9 | `acf27ce0` | ported (T7) | `ChebyMapTest.cDomainBoundsAreEvaluable620622` |
| 7.10 | `d06e7d00` | ported (T7) | `ChebyMapTest.cBoxRequiredOnlyWithCoefficients610613` |
| 7.11 | `6ddfb8e3` | ported (T7) | `ChebyMapTest.cBoxRequiredOnlyWithCoefficients610613` |
| 7.12 | `cda4a848` | ported (T7) | `ChebyInverseCTest.boundedSolver`, `largeOffset` |
| 7.13 | `6014bc3b` | already so (T7); its C bug entry removed | `FitsSipIntWorldTest.aChebyMapWithAnIterativeInverseIsNotWrittenAsSip` |
| 7.14 | `90e3ecd2` | ported (T7) | `ChebyInverseCTest.singularSeed` |
| 7.15 | `96baf2aa` | ported (T7) | `ChebyInverseCTest.defaultAttributes` |
| 7.16 | `38114d58` | ported (T7) | `ChebyMapTest.cDomainBoundsAreEvaluable620622`, `cPolyTranTests30013004` |
| 7.17 | `4e1e7f06` | ported (T7): accepted forward values reused, in C's order of evaluation | `ChebyInverseCTest.boundedSolver` |
| 7.18 | `1fe98185` | ported (T7) | `ChebyInverseCTest.singularSeed` |
| 7.19 | `44342e17` | ported (T7) | `ChebyInverseCTest.analyticInverses` |
| 7.20 | `dc9e1037` | ported (T7); its C bug entry removed | `ChebyMapTest.cDomainOfAnInvertedRectangularChebymap810815` |
| 7.21 | `4e840064` | ported (T7): the test codes | `ChebyMapTest` |
| 7.22 | `17b7243d` | ported (T7) | `ChebyInverseCTest.singularSeed` |
| 7.23 | `e3da5ab7` | ported (T7): a comment | — |
| 7.24 | `2d4fb83b` | ported (T7): the ChebyMap and PolyMap Javadoc | — |
| 7.25 | `2df3493b` | n/a: text only | — |
| 7.26 | `f585f13e` | ported (T7) | `SimplifyRegressionTest`, `FixtureFullDumpOracleTest` (`cap_cheby_consolidate`) |
| 7.27 | `a52da0f4` | ported (T7) | `ChebyInverseCTest.singularSeed` |
| 7.28 | `aa2e6de7` | ported (T7) | `ChebyMapTest.cDegenerateBoxInvertsToBadWithoutError796798` |
| 7.29 | `542afc16` | ported (T7) | `ChebyInverseCTest.analyticInverses` |
| 7.30 | `6c92ce3b` | n/a: C thread test | — |
| 7.31 | `1ac4d2bf` | ported (T6 PolyMap, T7 ChebyMap); the lock and size parts n/a | `PolyMapTest.aRefitDiscardsTheLinearGuess`, `ChebyInverseCTest.caches`, `ChebyMapProbeTest.aRefittedCopyDropsTheCachedInverse` |

#### Area 8: Regions (PR #126)

| Row | C commit | Outcome | Shown by |
| --- | --- | --- | --- |
| 8.1 | `34af2037` | ported (T8) | `MaskBoundaryCTest.shapesAtUnitScale`, `RegionMaskTest.maskIntegerData`, `RegionHardeningCTest.masks`, the region probes |
| 8.2 | `bdaeb29d` | ported (T8): the `Region.mask` Javadoc | — |
| 8.3 | `4f86b4dc` | ported (T8) | `MaskBoundaryCTest.shapesAtScale10` |
| 8.4 | `491d13d8` | ported (T8) | `MaskBoundaryCTest.boxAndCircleInChunksAtScale180`, `chunkedOutsideMaskMatchesOneChunk` |
| 8.5 | `74d1679a` | n/a: C allocation failure, and Java has no 4-byte interface | — |
| 8.6 | `d514af84` | ported (T8) | `MaskBoundaryCTest.skyPolygonThroughATanMapping` |
| 8.7 | `cedfda10` | already so (T8): Java mirrors C's miscount; recorded as a C bug | `PolygonTest.aLineThroughAVertexIsCountedAsC` |
| 8.8 | `d106aba0` | ported (T8): the comment | — |
| 8.9 | `038df5a2` | ported (T8) | `MaskBoundaryCTest` |

#### Not applicable

| Group | Commits | Reason |
| --- | --- | --- |
| wcsdiff (pull request 120) | 16 | Python harness against wcslib and astropy, its docs and CI (rows 2.4 to 2.6 hold the oracle parts) |
| newsfragments | 5 | release notes |
| plans and docs | 8 | C repository plans and issue notes |
| autotools | 2 | C build system |
| YamlChan | 3 | Java has no YamlChan |
| StcsChan (pull requests 122, 123) | 27 | Java has no StcsChan |
| Moc (pull requests 124, 127) | 16 | Java has no Moc |

### Rust commits, `c767069a..dc75e748`

Of the 116 commits in the range, 53 touch `crates/starlink-ast`; the rest touch plans, reports, the plot demo and the Moc and STC-S tooling.

| Row | Rust commit | Part | Outcome |
| --- | --- | --- | --- |
| R.1 | `9bd6c5b7` | WinMap, MatrixMap, ShiftMap, ZoomMap, `ast_equal_rel` | ported (T3); Rust's `finalize_linear` has no Java counterpart, as Java follows C's merges |
| R.1 | `9bd6c5b7` | GrismMap, grism FITS, the trial wavelength Frame in metres | ported (T4); the Frame in metres already so |
| R.1 | `9bd6c5b7` | `pal/prec.rs` | ported (T5) |
| R.1 | `9bd6c5b7` | `card_list.rs` `same_value_as_written` | already so (T9): `FitsCardListTest.anIntegerCardRewrittenWithTheSameFloatKeepsItsComment` |
| R.1 | `9bd6c5b7` | tests and the `fixture_full_dump` cases | translated (T3, T4, T5); table reconverted (T7) |
| R.2 | `5b40679c` | `test_winmap.rs` (+9) | translated (T3): `WinMapCTest` |
| R.2 | `5b40679c` | `test_grismmap.rs` (+10, -2) | translated (T4): `GrismMapCTest`, `GrismMapTest` |
| R.3 | `aa80f0e7` | `test_slamap.rs` precession checks | translated (T5) |
| R.3 | `aa80f0e7` | `test_fitschan_wcs_write.rs` grism checks | translated (T4) |
| R.4 | `340a974c` | ERFA/PAL golden roots | copied (T5) |
| R.5 | `46a454ac` | `integrity`, `sky_convert`, `sky_use_defs` recaptured | reconverted (T5) |
| R.6 | `4e8c1829` | PolyMap, PolyTran, `analyse_poly`, `scale_poly_inputs` | ported (T6) |
| R.6 | `4e8c1829` | ChebyMap, SIP, `wcs_matrix` | ported (T7) |
| R.6 | `4e8c1829` | `test_chebymap.rs` (+20, -1), `test_tran_definedness.rs` | translated (T7; `c_poly_tran_tests_3001_3004` in T6) |
| R.6 | `4e8c1829` | `test_polymapinv.rs` | translated (T6) |
| R.6 | `4e8c1829` | `test_transform_oracle.rs` (+6, -1) | translated (T2) |
| R.6 | `4e8c1829` | attribute oracles, `poly_bad`, `hardening`, `fixture_full_dump` | ported (T7 attributes, `poly_bad`, `fixture_full_dump`; T9 `hardening`) |
| R.6 | `4e8c1829` | `set_tol_inverse(...).unwrap()` in tests | n/a: Rust's setter returns a Result; Java's `set` throws |
| R.7 | `34e5ae80` | `test_chebyinverse.rs` | translated (T7): `ChebyInverseCTest` |
| R.7 | `34e5ae80` | `test_polymap.rs` (+3) | translated (T6) |
| R.7 | `34e5ae80` | `test_fitschan_wcs_write.rs` `a_chebymap_is_not_written_as_sip` | already so (T7): `FitsSipIntWorldTest` |
| R.8 | `fbe70e9c` | masking, CmpRegion negation, `region_mask` | masking ported (T8); CmpRegion already so in Java (a Rust-only divergence); table reconverted; the Moc part n/a |
| R.9 | `0c9adaf8` | `test_maskboundary.rs` | translated (T8); `testmocboundary.c` n/a (Moc) |
| R.10 | `c0b06a77` | an unknown SkyFrame System | already so (T9): `SkyFrameTest.anUnknownSystemIsGivenInMixedCase` |
| R.11 | `f53d7682` | lower-case SpecFrame system label | already so (T9): `SpecFrameTest.aMatchToUnitsOfAnotherKindNamesTheSystemInLowerCase`; the STC-S nesting part n/a |
| R.12 | `41463b0f` | a Region read with `ActUnt` | already so (T9): `RegionsTest.aRegionDumpWithActiveUnitReadsWithoutWarning`; the corpus part n/a (StcsChan) |
| R.13 | `c8c064ed` | pin to `37f52a20`: transform-oracle counts | ported (T1, T2); Rust's audits n/a |
| R.14 | `a752f393`, `f4db8256` | pins to `82aabf65` and `2cdc7ceb`: `hardening` | reconverted (T9; only its header changed) |
| R.15 | `17ae5ef7` | regenerated doc3-props full-dump row | reconverted (T7) |
| R.16 | `9077c28a` | StcsChan serialisation, `channel_dump` | table reconverted (T9), its StcsChan cases out of scope; `unreadable_dumps_match_c` on `rust-tests.txt` (StcsChan) |
| R.17 | `66e2816a` | StcsChan writing, `Region::remap_frame` | n/a: StcsChan; the design settles `remap_frame` (no Java caller) |
| R.18 | `3887c591` | per-class Indent default | n/a: only StcsChan's default differs |
| — | StcsChan (12 commits), Moc (17), `c9b0fc50`, `4a5c7c63` | | n/a: Java has neither class (`c9b0fc50` times `astAddRegion` on the STC-S and Moc corpus; `4a5c7c63` rewraps the StcsChan examples) |
| — | `9940a8e5`, `0a94924f`, `c4c30b5a` | sync records | n/a: Rust tracker and report text |

## Gates

| Gate | Before (`main`) | After |
| --- | --- | --- |
| `pin 8f08a9bd:` reasons | — | none, in the lists or in test sources (`DeferredTest.noPinMoveReasonsRemain`, now reading `8f08a9bd:`) |
| `framesets.txt`, `headers.txt`, `simplify.txt`, `simplify-cases.txt`, `wcsconv.txt` | 0 each | 0 each (Task 1 added 75 pin-move entries to these and to `full-dumps.txt` and `read-warnings.txt`; all cleared) |
| `full-dumps.txt`, `read-warnings.txt`, `serialisation.txt` | 2 each | 2 each, `needs MocChan` |
| `oracle-rows.txt` | 29 | 32: three `chebymap_probe` rows that contraction changes, each compared with the unfused build |
| `rust-tests.txt` | 234 | 235: `unreadable_dumps_match_c` (StcsChan) |
| Converted Rust tables | at `c767069a` or `10f61689` | every changed table at `dc75e748` |
| Probes | 61 | 62, every output reproduced by `tools/probes.sh` at `8f08a9bd` but the clock rows |
| Tests | 5,526 | 5,614 |

## C bugs for upstream

For the user to send; none is sent.
Each has an entry in `docs/c-library-bugs.md` and a reproducer under `docs/c-library-bugs/` (listed in its README).

1. **`IsMapLinear` takes an axis whose values are all below 1e-12 to be linear** (`fitschan.c` `IsMapLinear`, 20077 at `8f08a9bd`); reproducer `ismaplinear_small_units`.
   The absolute floor of `astEQUAL` and the `1.0E-15` mean test make a velocity-sampled energy axis in joules (`ENER-VEL`) be written as a linear `ENER` axis, more than ten pixels off at the reference pixel.
   PR #101 replaced the same floor with `astEQUALREL` in the Mapping classes but not here, so this is a natural follow-up to that PR.
   Java and Rust behave as C.
2. **The Jacobian of a PolyMap whose forward transformation has no terms is written through a null pointer** (`polymap.c` `GetJacobian`, 2028 at `8f08a9bd`), introduced by `c0603536`; reproducer `polymap_empty_jacobian` (a segmentation fault on the default build, an AddressSanitizer report on the sanitiser build).
   Java gives bad positions, the result `c0603536` intends.
3. **A Polygon counts the crossings of a line from its reference point through a vertex wrongly** (`polygon.c` `Transform`, `frame.c` `LineCrossing`); reproducer `polygon_vertex_ray`.
   Upstream already records it as open (`docs/issues/2026-12-08-polygon-vertex-ray-crossing.md`, `cedfda10`), and so does the Rust port's quirks file, so it needs no report; Java mirrors C without contraction.

Still open at the pin, and worth a reminder upstream: "A PolyMap's NiterInverse has no upper limit" (`4aae11f8` refuses only a negative value), and the slow-write entries, which the fuzz driver now reaches with four more inputs (three of `WCSAXES = 99` with a velocity axis, one of nine axes with SIP), none of which C at `8f08a9bd` writes within 100 s.
Fixed at the pin and removed from `docs/c-library-bugs.md`, as Java follows: "`astChebyDomain` of an inverted ChebyMap with different numbers of inputs and outputs" (`dc9e1037`) and "A ChebyMap is written as SIP coefficients of powers" (`6014bc3b`).
`docs/c-library-bugs.md` has 47 open entries, where `main` has 46.

## The docs sweep

- `docs/c-library-bugs.md`: the header now says which commit an entry's line numbers are at; the entries that gave them at `51123135` now give them at `8f08a9bd`, mapped through the diff for `region.c` and `fitschan.c` (the only two of their files that changed) and checked against the source, and those of unchanged files carried over; `polygon_box_overlap`'s stack, `grf_svg_aspect` and `grf_svg_label_gap` were rerun on the sanitiser build of the pin.
- `tools/probes.sh`: the header no longer says `build-ast` does not contract (Apple clang 21 emits `fmadd` for `a*b+c` at `-O0`), and says `build-ast-nofma` is the build whose arithmetic Java's matches; no probe recipe or test uses `build-ast`.
  The same correction is made in `docs/rust-c-differences.md` ("Multiply-adds contracted in a UnitNormMap's arithmetic") and in the `chebymap_probe.c` header, whose claim that the unoptimised build gives the unfused output is false at the pin (it gives neither output); the header keeps its line count.
- `docs/rust-c-differences.md`: "PolyMap `StoreArrays` caches" is kept as a C bug fixed in `1ac4d2bf`, with Rust's code at `c767069a` showing Rust already cleared the caches.
  Every test and main-source name the two files cite exists.
- The ChebyMap class Javadoc describes the iterative inverse as it is (default, box, NiterInverse 10, TolInverse per half-width, the seed and halving, the unbounded fallback for a map without a box), checked against `chebymap.c`; no change.

## Checks run

Before each, `target/surefire-reports` was cleared.

| Check | Result |
| --- | --- |
| `mvn verify` on JDK 21 (Homebrew OpenJDK 21; Error Prone, Checkstyle, PMD, tests, Spotless) | BUILD SUCCESS, 5,614 tests, 0 failures, 0 errors, 0 skipped |
| `mvn test -Djvm=<JDK 27 java>` (27.0.1.1) | BUILD SUCCESS, 5,614 tests, 0 failures, 0 errors, 0 skipped; no last-bit difference from JDK 21 |
| `tools/probes.sh run <8f08a9bd builds> --all`, then `diff` | 67 outputs; only `plot_frame_methods_probe.out` differs, in its 42 clock-dependent `time_unit_h_iso` lines |
| Java 8 | not run locally (no Java 8 runtime); the library is compiled `--release 8` |

## For the user

### The CI run

Please run CI on Java 8, 21 and 25 on x86-64 Linux and tell me what fails; the tests were run here on macOS AArch64 only.
Things that can differ:

- **Values that depend on contraction or libm.**
  `ChebyMapProbeTest` compares the ChebyMap inverse bit for bit with C built without contraction, and `GrismMapCTest`, `WinMapCTest` and `ChebyInverseCTest` compare with the values and tolerances of C's test programs; the GrismMap rate goes through `java.lang.Math` (`tan`, `asin`, `atan`, `cos`, `sqrt`), so a last-bit difference of `Math` on x86-64 or Java 8 would show there first.
- **The Polygon vertex test.**
  `PolygonTest.aLineThroughAVertexIsCountedAsC` pins C's result for a line through a vertex, which turns on the rounding of a crossing distance, so a last bit that differs on another runtime would change it.
- **The chunked masks.**
  `MaskBoundaryCTest.boxAndCircleInChunksAtScale180` and `chunkedOutsideMaskMatchesOneChunk` mask grids of 911 by 911 pixels, three chunks each; they take under half a second each here, and their arrays of a few megabytes are well inside the 2 GB test heap.
- **The default fuzz run** skips the four new open findings and must still make all 2000 inputs; the open-finding checks themselves (`-Dast.fuzz.open=true`) are off in CI.

### To send upstream

The two C bugs above (1 and 2), with the NiterInverse and slow-write reminders.

## Gaps and risks

- **The deferred minor findings** of the task reviews, 21 in all, are listed in the rulings file with how each ended: nine ended in the phase (four in Task 10, one of them a decision to keep the clock rows), and twelve, Javadoc line lengths, comments, a test's chunk assumptions and a weak string count, are left.
- **`plot_frame_methods_probe` will always differ** in `tools/probes.sh diff`, in its clock rows; `PlotFrameMethodsTest` compares them with the clock, as phase 11 ruled.
- **Header round trips excused as C's.**
  Five headers (car, car-oblique, csc-oblique, hpx-chipass, ener-vel) are `NOT_ROUND_TRIPPED`; three of them (hpx-chipass most of all, a near tie of `WorldAxes`) depend on whether C contracts, and Java follows the unfused build.
- **Bit-for-bit ChebyMap results** rest on Java evaluating in C's order; three `chebymap_probe` rows differ in C's own contracting build, and are listed.

## Rulings

[Phase 12 rulings](2026-12-09-phase12-rulings.md) give every decision with its cost, and the deferred minor findings of the task reviews, each under its own heading.
