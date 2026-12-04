# Pure-Java AST: phase 10 report

## Summary

Phase 10 synced the port with upstream on 3 December 2026, following the plan [`2026-12-03-pure-java-ast-phase10-sync.md`](../superpowers/plans/2026-12-03-pure-java-ast-phase10-sync.md) and its design [`2026-12-03-pure-java-ast-phase10-sync-design.md`](../superpowers/specs/2026-12-03-pure-java-ast-phase10-sync-design.md).
The C reference moved from `3d3f255f` to `51123135`, the commit the Rust port pins, and the Rust reference from `10f61689` to `c767069a`; jniast is unchanged.
Every class Java has now follows the fixed C, and follows the Rust port where Rust deliberately departs from C (FITS: lenient on read, compliant on write), with simplification matching both.
Each of the 104 rows of C fixes in the range is ported, already so in Java, not applicable with its reason, or (one row, `astFields`, `astAbbrev` and `astCentre`) left for the Plot phase, whose methods it needs; the same holds for every Rust change outside Plot.
Java mirrors the Rust port's hostile-input limits (`MAX_NATIVE_NESTING`, `MAX_EXPRESSION_NESTING`, `MAX_UNIT_NESTING`, `MXLOADEL`) with their values, codes and messages, mirrors C's new limits (`AST__MXAXES` and the load limits), replays the Rust port's 24 fuzz regression inputs and the 9 inputs its own fuzzing added, and has a seeded fuzz driver of its own.
The 261 cases of the converted `hardening` table (C's status and whole message list for every `astFromString` of `testcorruptinput.c`, `testloaderhardening.c`, `testframeperm.c`, `testframesetload.c` and `testdssmap.c`) all match C, except 24 of classes Java does not have.
The phase recorded 8 C bugs still present at `51123135` (one of them recorded first by the Rust port), 3 more with the user's decisions on infinite coordinates, a note for upstream on infinite Region bounds, and 6 open findings (inputs that are slow, need gigabytes or overflow the stack in C, in the Rust port and in Java alike); each is in `docs/c-library-bugs.md` with a reproducer.
The review of the whole branch found a Native dump's numbers read in time quadratic in their length, a fault of Java alone; they are now read in linear time, as C and the Rust port read them, and a FrameSet's path is found without recursion, as the Rust port finds it.
Against `main` (`ea94bcc`) the branch adds 4,634 lines of main code and 15,847 of tests and test resources, and removes 1,907 and 1,558, before the fix wave after the review of the whole branch; `mvn verify` passes with 5,361 tests on JDK 21 (4,913 at the end of phase 9), after that fix wave, the fixes of the deferred minor findings, the fixes of the first CI run and the user's decisions on them, and the tests pass on the JDK 27 runtime.
The CI run on Java 8, 21 and 25 (x86-64 Linux) is the user's to make; see "For the user".

## What was done

| Task | Commit (subject) | What |
| --- | --- | --- |
| 1 | Move the reference pins to C 51123135 and Rust c767069a | Both pins; the four C builds at `51123135`; `tools/probes.sh` and `ProbeScriptTest` (each probe's recipe at the end of its source); C's new fixture counts; a `pin 51123135: Task <N>` deferral for every other failure; the `c-library-bugs` reproducers rerun |
| 2 | Refuse the corrupt dumps the fixed C refuses; Fail a read on any Object it cannot load, as C does; Require the flag array NativeStream.unquote fills | The loader checks of PR #103 and #104 at the Java loader matching each C loader, with C's codes and messages; `AST__UNMQT`; a line ends at a NUL; `HardeningOracleTest`, `FramePermTest`, `FrameSetLoadTest`, `LoaderHardeningTest`, `CorruptInputTest`, `NativeErrorsTest` |
| 3 | Mirror the Rust port's limits on hostile input | The four port-only limits, C's `AST__MXAXES`, `MXLOADVAL`, `MXLOADCON` and full-MatrixMap limits, the Format width checks, a linear-time item index for the native reader; `NestingLimitsTest`, `SizeLimitsTest` |
| 4 | Follow the fixed C's simplification | `astMapMerge`'s list checks, the MatrixMap, WinMap, CmpMap, WcsMap, PermMap, TimeMap and MathMap merge fixes, `astEQUAL` of NaN and infinity, PolyMap's IterInverse, `MapSplit2`; the subnormal-WinMap Rust departure; `MapMergeCTest`, `PolyMapInvCTest`, `SplineMapEdgeCTest` |
| 5 | Follow the fixed C's Regions | Every Region fix of area 4, the sky Polygon vertex fix (`746873e0`); `RegionLogicCTest`, `RegionHardeningCTest`, `LineGeometryOracleTest` |
| 6 | Follow the fixed C and the Rust port's FITS rules | Every FITS fix of area 5 (zero CDELT, DATE-OBS, WCSAXES, failed writes put back replaced cards), the printable-ASCII rule on write and the other Rust FITS departures; `FitsWriteCTest`, `FitsCorruptInputTest`, `FitsCharactersTest` |
| 7 | Follow the fixed C's Frames, casts and units | The new Cast rule, CmpFrame `Equal`, NormBox, FrameGrid, Frame geometry testing only `AST__BAD` (Rust `0573fd06`), TimeFrame dates, Format validation and `%a`, units `µ`, `μ`, `Å`, `Å`, escapes in `getC`, `Top=x`; `CastCTest`, `FieldsCTest`, `FrameInfinityTest`, `AttrStringsOracleTest`, `CmpFrameMappingOracleTest` |
| 8 | Follow the fixed C's XphMap and the remaining Mappings | XphMap's `Transform` rewritten as C's, DssMap's far side and plate limits, MathMap with no outputs; `XphMapCTest`, `DssMapCTest`, `MappingCorruptInputTest` |
| 9 | Replay and fuzz the readers | `FuzzRegressionTest`, `FuzzDriverTest`, `OpenFindingsTest`, the gate `DeferredTest.noPinMoveReasonsRemain`; three library fixes the fuzzing found (`Begin =`, WcsMap parameters of an axis outside it, card columns in UTF-8 bytes); the test JVM's heap |
| 10 | Report phase 10 | This report and its rulings; the docs sweep |
| Final review | Read Native dump numbers in linear time; Find a FrameSet's path between Frames without recursion; Record the open findings of long FrameSet chains and large LutMaps; Drop a character outside ASCII ending a keyword name, as C does; Lower-case the item names of a Native FITS header in ASCII only; Say how a DssMap transforms a coordinate that is not finite | The fixes of the review of the whole branch: numbers of any length read in linear time (`LongNumberTest`); the breadth-first path search of the Rust port (`FrameSetChainTest`); two open findings; the reversed Task 9 ruling (`FitsCharactersTest`); ASCII lower-casing of Native FITS item names (`FitsNativeReaderTest`); the `test_region_trace.rs` deferrals and two Javadoc corrections, as fixups |

Tasks 2, 4, 5, 7 and 9 each had one fix round, committed as fixups (`git commit --fixup`) of the task's commit.
Each task was done by one implementer subagent, reviewed by a second, and checked in the controlling session before it was recorded.
The reviews found no Critical problem and six Important ones, each fixed in one round: stale loader Javadoc (Task 2); four changed tests of the Rust port's `test_mapping.rs` untranslated, leaving a catch in `Mapping.simplify` untested (Task 4); a test pinning a non-C result for the Polygon near 1e308 (Task 5); a quadratic `Escapes.strip` (Task 7); and in Task 9 the heap of the three-frames replay, inflated C timings, `putCards` cutting per character where C cuts per byte, and a control character ending a keyword name, which C drops.
The tasks were committed between 12:19 (Task 1) and 23:38 (the Task 9 fix round), after the plan at 11:56.
The review of the whole branch then found one Critical problem, a Native dump's numbers read in quadratic time (40 KB took 9 s, and a megabyte would take hours, where C and the Rust port are linear), and three Important ones: a long chain of FrameSet nodes overflowing the stack, a dump of a few kilobytes of large LutMaps needing gigabytes, and `test_region_trace.rs` neither translated nor listed; it also reversed one Task 9 ruling.
One fix wave dealt with all of them; the commits on code that predates the branch are new commits, and the rest are fixups.

New main class: `Escapes` (package-private, C's `astStripEscapes`).
New test classes, with their tests: `AttrStringsOracleTest` (11), `CFormatHexTest` (1), `CastCTest` (2), `CmpFrameMappingOracleTest` (13), `CorruptInputTest` (16), `DssMapCTest` (6), `EscapesTest` (5), `FieldsCTest` (6), `FitsCharactersTest` (21), `FitsCorruptInputTest` (17), `FitsWriteCTest` (25), `FrameCorruptInputTest` (10), `FrameInfinityTest` (3), `FramePermTest` (5), `FrameProbeCasesTest` (10), `FrameSetChainTest` (3), `FrameSetLoadTest` (3), `FuzzDriverTest` (4), `FuzzRegressionTest` (34), `HardeningOracleTest` (5), `LineGeometryOracleTest` (7), `LoaderHardeningTest` (13), `LongNumberTest` (6), `MapMergeCTest` (46), `MappingCorruptInputTest` (8), `NativeErrorsTest` (9), `NestingLimitsTest` (12), `OpenFindingsTest` (4), `PolyMapInvCTest` (7), `RegionGridCostTest` (1), `RegionHardeningCTest` (16), `RegionInfiniteTest` (3), `RegionLogicCTest` (3), `RegionOverflowTest` (5), `RegionProbeTextTest` (2), `SizeLimitsTest` (23), `SplineMapEdgeCTest` (9), `XphMapCTest` (8), `ProbeScriptTest` (2); the helpers `CHardening`, `FrameChecksProbe`, `FuzzEntry` and `FuzzMutator`.
New probes: `fitschan_read_fail_probe.c` and `frame_checks_probe.c`; `splinemap_probe_pr104.json` is gone, as the pin has PR #104's `splinemap.c`.
New converted tables: `hardening`, `cmpframe_mapping`, `line_geometry`, `attr_strings`; reconverted: `fitschan_encodings`, `fixture_full_dump`, `fixture_read_warnings`, `frame_load`, `map_split`, `sky_plain_axis`, `xphmap`.
New test resources: `fuzz/` (README, Rust's two token lists, 33 regression inputs, 4 open inputs) and `simplify_trnnd_oracle/` (three dumps from the Rust port).

## Departures from the plan

The [rulings](2026-12-03-phase10-rulings.md) give each with its reason and cost.

- **Single-output probes are built against `build-ast-nofma`**, not the default build as the plan said: only that build reproduced the committed outputs at `3d3f255f`; the three probes with a `_nocontract` pair use the default build for their main output.
- **A probe's recipe is at the end of its source**, since header lines would shift the line numbers C's error reports give.
- **The C programs' tests check C's whole message list**, not only the status C's own tests check, through the `hardening` table and probes.
- **`testmapmerge.c` has 44 cases, `testcast.c` 23 portable cases and `attr_strings` 47 non-Plot cases**, not the plan's 43, 22 and 48; `MXLOADEL` is checked at six sites, not seven, as Java has six of the classes.
- **DssMap's row 7.4 was Task 8's**, not Task 4's, and Task 6 ported row 7.6 (`astRate` near zero), which its own FITS tests needed.
- **`frame_load` and `sky_plain_axis` were reconverted in Task 2**, whose loader change (row 2.8) was their only change.
- **Fixed C bugs are removed from `docs/c-library-bugs.md`**, as its own rule says, once Java follows the fix; the plan said "mark resolved".
- **A MathMap with no outputs gives `AST__BADNO`**, Rust's deliberate departure, where Java had followed C's `AST__BADNI`.
- **The open nine-axis input is kept with ten axes** (`slow-write-of-ten-axes`): Java writes nine axes in 9.6 to 10.3 s, either side of the 10 s limit; `three-frames-of-65536-axes-written-back` is a regression, not an open finding, and the tests run with a 2 GB heap (below).

## The account

Outcomes: **ported**, the Java behaviour changed in this phase; **already so**, Java behaved as the fixed C or the current Rust before the phase (each checked, most by a test that passed at the base); **n/a**, not applicable, with the reason; **deferred**, with what blocks it.
"T*N*" is the task whose commit (named above) shows the row; the test named shows the behaviour.

### C fixes, `3d3f255f..51123135`

#### Area 2: loaders and hostile input

| Row | C commit(s) | Outcome | Shown by |
| --- | --- | --- | --- |
| 2.1 | `80e779ba`, `afd8c283`, `7e48793d`, `1e1ae0fe` | ported (T2) | `FramePermTest`, `CorruptInputTest.invalidPermutations` |
| 2.2 | `6716f499`, `14ffe4a9` | ported (T2) | `FrameSetLoadTest`, `HardeningOracleTest` (`test_framesets`) |
| 2.3 | `4abd31f2`, `6d87f732` | ported (T2; DssMap's other checks T8) | `LoaderHardeningTest` (`check_coords`) |
| 2.4 | `d5fee31d` | ported (T2) | `LoaderHardeningTest` |
| 2.5 | `a247426e`, `1e1ae0fe` | ported (T2); Table and FitsTable parts n/a, classes Java lacks | `CorruptInputTest.anAssociatedKeyMapOfAnotherClassIsRefused`, `HardeningOracleTest` (`test_components`) |
| 2.6 | `8078ddd8` | ported (T2) | `HardeningOracleTest` (`test_regions`) |
| 2.7 | `63c9f42f` | accuracies already so (T2); `MXLOADVAL` ported (T3) | `SizeLimitsTest.aPointSetOfTheMostValuesLoads`, `HardeningOracleTest` (`#31`, `#72` to `#74`) |
| 2.8 | `2572667b` | ported (T2) | `CorruptInputTest.framesWithTheWrongAxesOrComponents`, `FrameLoadTest`, `SkyPlainAxisTest` |
| 2.9 | `65df6bf8`, part of `cfdbbe8d` | UnitNormMap no-axes message ported (T2); the NULL projection string is C memory safety, n/a | `UnitNormMapTest.loadingRefusesBadCounts` |
| 2.10 | `639232d1` | ported (T2) | `LoaderHardeningTest`, `WcsMapTest.anUnknownProjectionKeepsAxesTheChecksWouldRefuse` |
| 2.11 | `2ae11f85` | ported (T2) | `LoaderHardeningTest` |
| 2.12 | `cda35a7b` | ported (T2) | `LoaderHardeningTest`, `LutMapTest.aLoadedTableOfFewerThanTwoGoodValuesHasNoInverse` |
| 2.13 | `ca7c350e` | already so | `LoaderHardeningTest` (`check_spline_values`) |
| 2.14 | `c6932471` | ported (T2; `MXLOADCON` T3) | `HardeningOracleTest` (`#102`), `SizeLimitsTest.aPermMapOfTheMostConstantsLoads` |
| 2.15 | `da7d3330` | ported (T3) | `SizeLimitsTest.aFullMatrixOfTooManyElementsIsRefused`, `aFullMatrixOfMoreElementsThanAnIntCountsIsRefused` |
| 2.16 | `744ddab4` | already so | `HardeningOracleTest` |
| 2.17 | `aa915bed` | ported (T2) | `MathMapTest.loadingTooFewFunctionsIsRefused`, `LoaderHardeningTest` |
| 2.18 | `aa29054e` | ported (T2) | `HardeningOracleTest` (`test_regions`) |
| 2.19 | `8c542c65` | ported (T2) | `KeyMapTest.aHugeSizeGuessInADumpSizesNothing`, `aHugeTableSizeInADumpIsCapped` |
| 2.20 | `57a16d1a` | already so (C now agrees) | `HardeningOracleTest` (`test_integers`) |
| 2.21 | `b3a1143b` | ported (T3) | `CorruptInputTest.axisLimit`, `aCmpFrameReadBeyondTheAxisLimitIsRefused` |
| 2.22 | `50c3995a` | n/a: C allocator arithmetic | — |
| 2.23 | `1df4a93a` | n/a: C memory management | — |
| 2.24 | `2d00a457` | n/a: fixed buffer; Java keeps the whole message | `HardeningOracleTest` (`CUT_BY_C`) |
| 2.25 | `a782e537` | n/a: C memory safety | — |
| 2.26 | `73d3cc88` | n/a: C memory safety | — |
| 2.27 | `58f5de2f` | n/a: C's static vtab | — |

#### Area 3: simplification and MapMerge

| Row | C commit(s) | Outcome | Shown by |
| --- | --- | --- | --- |
| 3.1 | `e6141f23`, `1bb7a75d`, `ce8a892c`, `45e598ba` | ported (T4) | `SimplifierTest.aSeriesListThatDoesNotFitIsRefused`, `aMergerThatChangesTheShapeIsAnInternalError` |
| 3.2 | `b9cf680b` | ported (T4) | `MapMergeCTest` (`test_matrixmap`, `test_winmap`), `MatrixMapTest.mergingWithAnInvertedSingularMatrixLeavesThePair` |
| 3.3 | `f8c7723e` | ported (T4) | `MapMergeCTest` (`test_permmap_parallel`) |
| 3.4 | `f0230815` | ported (T4) | `WcsMapTest.wcsmapsWithDifferentParameterCountsDoNotMerge` |
| 3.5 | `e7cb7d95` | ported (T4) | `PermMapTest.permSplitRefusesAnInputWithNoOutput`, `aConstantThePermMapDoesNotHaveSimplifiesToBad` |
| 3.6 | `78c0f559` | already so (Java set both PolyMaps back) | `polymap_cancel_probe`, `MapMergeCTest` (`test_polymap`) |
| 3.7 | `8cad1a4f` | ported (T4) | `MapMergeCTest` (`test_timemap`) |
| 3.8 | `f584a552` | ported (T4) | `MathMapTest.equalityComparesCompiledOperations`, `EqualTest.mathmapsDifferingInTheirLastOpcodeAreNotEqual` |
| 3.9 | `2d9d4449` | ported (T4) | `EqualTest.nanAndInfiniteParametersCompareEqual` |
| 3.10 | `857f4a99` | ported (T4) | `PolyMapInvCTest` |
| 3.11 | `fd90f3b1`, `9a598e55`, `0b427150` | already so (Java had PR #104's `splinemap.c`, which the pin has unchanged) | `SplineMapEdgeCTest`, `splinemap_probe` |
| 3.12 | `3438acbc` | ported (T4) | `CorruptInputTest.twoCoupledAxesOfManySplitOffTogetherOnly` |

#### Area 4: Regions

| Row | C commit(s) | Outcome | Shown by |
| --- | --- | --- | --- |
| 4.1 | `ba6a0a62`, `27beb5a0` | ported (T5) | `RegionHardeningCTest.attributes` |
| 4.2 | `64c4401a` | ported (T5) | `RegionHardeningCTest.masks`, `region_overlap_mask_probe` |
| 4.3 | `07517ca8` | ported (T5) | `RegionHardeningCTest.fewerAxes`, `RegionMapRegionDropAxisTest` |
| 4.4 | `3b775b35` | ported (T5) | `RegionHardeningCTest.overlaps` |
| 4.5 | `93432265` | ported (T5) | `RegionHardeningCTest.overlaps`, `RegionOverlapTest` |
| 4.6 | `59aaa1be` | ported (T5); exposes a new C bug (below) | `PointListTest.regPinsLooksAtEachOfItsPoints` |
| 4.7 | `9b5a63a6` | ported for NullRegion and Prism (T5); PointList already so; the grid bug entry stays open | `RegionHardeningCTest.axes` |
| 4.8 | `8b86f10a` | already so (`gridRegion` throws) | `RegionHardeningCTest.masks` (a PointList of the wrong number of grid dimensions) |
| 4.9 | `bc374b82` | ported (T5) | `RegionHardeningCTest.overlaps`, `IntervalTest.limitsEachOthersNegationOnOneOfTwoAxesMatchC` |
| 4.10 | `3046b37e` | ported (T5) | `RegionHardeningCTest.ellipses` |
| 4.11 | `fbac9f50` | already so | `RegionHardeningCTest.ellipses` |
| 4.12 | `3e7c4051` | ported (T5) | `RegionHardeningCTest.ellipses`, `RegionBestFitTest` |
| 4.13 | `832be0e3` | ported (T5) | `RegionHardeningCTest.polygons`, `PolygonTest.coincidentVerticesMatchC` |
| 4.14 | `ec7d8586` | ported (T5) | `RegionHardeningCTest.polygons` |
| 4.15 | `f19880b3` | ported (T5): the Box is kept | none: no Box is known whose corners make no Polygon with its inside, and C's test programs have none; `Box.polygonOf` returns null and `simplifyStep` keeps the Box |
| 4.16 | `b222d947` | ported (T5) | `RegionLogicCTest.moves`, `IntervalTest.anIntervalUncertaintyIsMovedWithItsBounds` |
| 4.17 | `cd1ca2b7` | ported (T5) | `RegionLogicCTest.prisms` |
| 4.18 | `3cce24ce` | ported (T5) | `RegionLogicCTest.cmpregions`, `CmpRegionTest.andOfNestedUnboundedRegionsIsUnbounded` |
| 4.19 | `746873e0` | ported (T5): Java's copy of the old C bug inverted | `RegionsCTest.checkPolygonThroughVertex`, `LineGeometryOracleTest` |
| 4.20 | `ad2b515b` | ported (T5): message spelling | `region_compound_probe` |

#### Area 5: FITS reading and writing

| Row | C commit(s) | Outcome | Shown by |
| --- | --- | --- | --- |
| 5.1 | `df9c0243` | WCSAXES and SIP ported (T6); short CTYPE and WAT already so | `FitsChanTest.wcsaxesOutOfRangeIsRefusedAsCRefusesIt`, `FitsCorruptInputTest.fitsAxisCounts` |
| 5.2 | `cfdbbe8d` | ported (T6); LutMap index already so | `FitsChanTest.aFloatAnIntegerCannotHoldIsNotConverted`, `aGrismOrderOutOfRangeIsRefused`, `FitsCorruptInputTest.fitsIntegerOverflow` |
| 5.3 | `5a3e23e3` | n/a for the buffer; already so for the null FrameSet | — |
| 5.4 | `bd9ffbfc` | ported (T6) | `FitsChanTest.dateObsIsWrittenAsTheCLibraryWritesIt`, `FitsCorruptInputTest.fitsDateObs` |
| 5.5 | `41e2f2c3`, `45ae1bd8` | ported (T6) | `FitsCorruptInputTest.fitsPixelSteps`, the `zero-cdelt` rows of `TransformOracleTest` and `WcsconvTest` |
| 5.6 | `a6e42163` | ported (T6) | `FitsCorruptInputTest.fitsLoneCelestialAxis` |
| 5.7 | `6a00ff8f` | already so | `FitsWriteCTest.aCmpMapWithAnIdent` |
| 5.8 | `afc179b0` | ported (T6); one case needs FitsTable | `FitsWriteCTest.anAxisTabulatedAgainstTwoPixelAxes`, `twoAxesThatDependOnOnePixelAxis` |
| 5.9 | `68708cb5` | SIPIntWorld ported (T6); the rest already so | `FitsWriteCTest.distortedSkyAxesAndTwoAxesThatShareAPixelAxis` |
| 5.10 | `01fc69d6` | ported (T6) | `FitsWriteCTest.moreFramesThanVersionLetters`, `anOffsetSkySystemAndAnIdent` |
| 5.11 | `4e42485f` | ported (T6) | `FitsWriteCTest.aProjectionThatFitsPcCannotDescribe`, `aSecondaryDescriptionThatFitsPcCannotDescribe` |
| 5.12 | `75d87b05` | ported (T6) | none: not observable, as the values C stored went only into its FitsStore and such a description has no reference pixel, so is not written; `FitsMakeIntWorld` stores them only when `splitMat` succeeds |
| 5.13 | `e809b988` | n/a for the buffer; empty Symbol already so | `FitsWriteCTest.aLongSymbolForAnOffsetSkyAxis` |
| 5.14 | `8690ee52` | ported (T6) | `FitsWriteCTest.aDomainThatIsNearlyTheAxisSymbol`, `FitsWcsWriteTest.similarComparesEveryCharacter` |
| 5.15 | `4ae0505f` | ported (T6) | `FitsWriteCTest.aFourAxisCubeWithOneSpatialPixel` |
| 5.16 | `31541c4a` | ported (T6) | `FitsEncClassTest.aDescriptionWithoutThreeReferencePixelsIsNotWritten` |
| 5.17 | `cbd04fa7`, `4175c735` | `cbd04fa7` already so; `4175c735` ported (T6) | `FitsWriteCTest.aFailedWriteKeepsTheCurrentCardAndReplacedCards`, `FitsChanWriteTest.aFailedWriteKeepsACardItReplaced` |
| 5.18 | `a87d1700` | `proj.c` set-up already so; `LongRange` ported (T6) | `MappingCorruptInputTest.aProjectionWithUnusableParametersFailsEachTime` |
| 5.19 | `2a84cade` | already so | — |
| 5.20 | `07011b5f` | ported (T6): digits capped at the field, which changes Java's cards for a FitsDigits beyond it | `FitsChanTest.fitsDigitsOfAnySizeWritesTheCard` |
| 5.21 | `ef779057` | n/a: fixed buffers | — |
| 5.22 | part of `f38b4a9e` | ported (T6) | none: no FrameSet is known whose DSS description has a declination beyond 1e8 degrees; `FitsEncDss` takes whole turns off first, as C does |

#### Area 6: Frames, casting and units

| Row | C commit(s) | Outcome | Shown by |
| --- | --- | --- | --- |
| 6.1 | `55cd143d` | ported (T7); Region already so | `CastCTest`, `SpecFluxFrameTest`, `specflux_probe` |
| 6.2 | `107f7513` | already so | `CmpFrameTest.matchWithASelectionOfNoAxes` |
| 6.3 | `c2bb907a` | ported (T7) | `CmpFrameTest.regionComponentsCompareByComponent` |
| 6.4 | `b73010f9` | ported (T7) | `NormBoxTest.aPermutedCmpFrameAsksEachComponent`, `frame_line_probe` |
| 6.5 | `3bf19b0e` | ported (T7) | `RegionHardeningCTest` (`test_grids`), `aCmpFrameGridOfTooManyPoints`, `FrameGridTest` |
| 6.6 | `86601275` | already so (C now agrees) | `FieldsCTest.dates` |
| 6.7 | `56fdcbdd` | ported (T7) | `FieldsCTest.aHugeNumberOfDecimalPlacesFinishesQuickly` |
| 6.8 | `b6d4e160` | ported (T7) | `FieldsCTest.formats`, `FrameCorruptInputTest.formatAttribute`, `formatFromADump` |
| 6.9 | `c6a8f61d`, `acbda4d7` | `c6a8f61d` ported (T7); `acbda4d7` already so | T7 (`UnitsMapper.unitMapper`) |
| 6.10 | `865e65bd` | already so (whole text, as Rust) | `FrameCorruptInputTest.longDefaultText` |
| 6.11 | `bdb3fb86` | already so (whole text) | `FrameCorruptInputTest.longDomainOfACmpFrame`, `longLabelInASpecFluxFrame` |
| 6.12 | `591f3f2e` | already so (whole comment) | `FrameCorruptInputTest.surfaceBrightnessFluxFrameDump` |
| 6.13 | `50b6e3af` | ported (T7); the Dump buffer n/a | `FieldsCTest.hugeSkyValues` |
| 6.14 | part of `f38b4a9e` | ported (T7) | `FrameCorruptInputTest.largeValues` |
| 6.15 | `32b62f90` | n/a: no buffers | `FrameCorruptInputTest.longAttributeNamesAndValues` |
| 6.16 | `84b6b007` | n/a: no buffers, a Rust-followed departure that changes no reachable result | `FrameProbeCasesTest.longSkyReferenceText` |
| 6.17 | `49e2c58c`, `f3e0de73`, `3a32fec8`, `b009d17c` | deferred to the Plot phase: Java has no `astFields`, `astAbbrev` or `astCentre` | `rust-tests.txt` (`test_fields.rs`) |

#### Area 7: the remaining Mappings

| Row | C commit(s) | Outcome | Shown by |
| --- | --- | --- | --- |
| 7.1 | `7f917006` | ported (T8): Order checked before Type; doubles and non-finite inputs already so | `XphMapCTest.farPositionsGiveBadValues`, `anOrderOutOfRangeIsRefused`, `XphMapTest.probeOrderAndTypeUnusable` |
| 7.2 | `250d9fc0` | ported (T8) | `XphMapCTest.positionsOutsideTheGridAreBad`, the `neg_xph_*` simplify fixtures |
| 7.3 | `65c31510` | ported (T8) | `XphMapCTest.cellBoundariesContinueAUsedCell`, `everyPoleTransformsToTheSamePole`, `cap_xphmap_03` |
| 7.4 | `cba0743a` | ported (T8) | `DssMapCTest`, `HardeningOracleTest` (`testdssmap#6` to `#9`), `dssmap_inv_winmap_absorb` |
| 7.5 | `0f11fe09` | already so | `MappingCorruptInputTest.aRateMapRouteReportsTheTransformationItDoesNotDefine` |
| 7.6 | `7de5007a` | ported (T6) | `NumericRateTest.rateNearZeroTerminates`, `FitsCorruptInputTest.fitsSurvives` |

The C commits of classes Java does not have (Moc, MocChan, Plot, Plot3D, the Grf modules, XmlChan, YamlChan, StcsChan, Table, FitsTable) are n/a; their tests are listed in `rust-tests.txt` or wait for their phase.

#### C test programs and fixtures

| Program | Java counterpart |
| --- | --- |
| `testframeperm.c` (9 dumps) | `FramePermTest`, every call |
| `testframesetload.c` (7) | `FrameSetLoadTest`, every call |
| `testloaderhardening.c` (109 dumps) | `LoaderHardeningTest`: 81, the 28 others being Plot, Plot3D and Moc dumps and C's allocator |
| `testcorruptinput.c` | its 125 dumps in `HardeningOracleTest`; the other sections in `CorruptInputTest` (axis limits, split), `FitsCorruptInputTest` (FITS, documents), `FrameCorruptInputTest` (large values, long text, attributes) and `MappingCorruptInputTest`; Table, Plot3D, StcsChan, XmlChan and YamlChan parts left out |
| `testregionhardening.c` (49) | `RegionHardeningCTest`, every case |
| `testmapmerge.c` (44) | `MapMergeCTest` |
| `testcast.c` (23 portable of 27) | `CastCTest`; the 4 Plot cases on `rust-tests.txt` |
| `testcmpframe.c` (+2 functions) | `CmpFrameTest` |
| `testregions.c` (`checkPolygonThroughVertex`) | `RegionsCTest` |
| `testregionlogic.c` | `RegionLogicCTest` |
| `testxphmap.c` (+9 functions) | `XphMapCTest` |
| `testsplinemapedge.c` | `SplineMapEdgeCTest` |
| `testpolymapinv.c` | `PolyMapInvCTest` |
| `testdssmap.c` | `DssMapCTest` |
| `testfields.c` | the 5 date checks in `FieldsCTest.dates`; the 21 others need Plot's `astFields`, `astAbbrev` and `astCentre` |
| `testfitswrite.c` (20 writes, 15 cards) | `FitsWriteCTest`, every check |

The fixture changes (`framesets.oracle`, `headers.oracle`, `simplify_fixtures.oracle`, `cap_xphmap_03`, the `zero-cdelt` files) are read by the existing oracle tests with C's new counts (Task 1) and values (Tasks 6 and 8); the three new `wcsconv` inputs have no oracle and are read only by C's Plot tests.

### Rust changes, `10f61689..c767069a`

#### Parity fixes (survey section 1a)

| Rust commit | Outcome | Shown by |
| --- | --- | --- |
| `8bec7bfb` | ported (T2) | `CorruptInputTest.aDumpValueWithUnmatchedQuotes` |
| `29bac25a` | ported (T2) | `CorruptInputTest.aDumpLineEndsAtANul` |
| `82310b7e` | ported (T2) | `CorruptInputTest.aDumpWithABadObjectNoLoaderReads` |
| `26ecdc4b`, `2345b13f`, `718f353b` | ported (T2): the messages were there but numeric or shadowed values were read as absent | `CorruptInputTest.aDsbSpecFrameDumpWithAnUnknownSideBand`, `aSpecFrameDumpWithAnUnknownStandardOfRest`, `aMatrixMapDumpWithAnUnknownForm` |
| `4233a3f8` | already so | `CorruptInputTest.aMatrixMapDumpOfNoAxes` |
| `6752984e` | already so (C's matrix forms); its removed limit not copied | `SizeLimitsTest.aDiagonalMatrixMapOfTheMostAxesIsStoredAsItsDiagonal`, `aShiftMapOfTheMostAxesSimplifiesToAUnitMap` |
| `734d7461`, `ebfbe966` | already so | `FitsChanNativeKeywordTest` |
| `23ccdecb` | ported (T3) | `NestingLimitsTest.aNativeFitsHeaderNestedBeyondTheLimitIsRefused` |
| `8410f0ea`, `e9372094`, `fc64c634`, `cb977cf0`, `d56d6914`, `e91903fc`, `8cc57dfc` | already so | `FitsCorruptInputTest.fitsSingularPcMatrix`, `fitsCarWithoutALongitudeCdelt`, `fitsImageDimensionThatIsNotANumber`, `FitsChanTest.aGrismUnusableAtTheReferencePointIsRefused`, `FitsWriteCTest.classNeedsASkyFrameInTheSkyDomain`, `FitsChanTest.aCommentLosesItsLeadingBlanks`, `FitsChanEncodingsTest` |
| `e307782d`, `2b973903` | already so | `FitsCorruptInputTest.fitsCrotaWithoutBothCdelts`, regressions `crota-without-a-longitude-cdelt`, `huge-naxis-with-no-cd-matrix` |
| `603f0590` | already so | regression `two-frames-at-one-node` |
| `387ba48d` | ported (T4) | `SimplifierTest.aFreezePastTheEndOfTheListDoesNothing` |
| `552e076a` | already so | regression `prism-of-regions-with-bad-points` |
| `fc9cd5c3` | already so | `SizeLimitsTest.aFrameOfManyAxesDumpsInLinearTime` |
| `48ee9261` | ported (load T2, constructor T8) | `CorruptInputTest.mathMapExpressionErrorsOnLoad`, `MappingCorruptInputTest.mathMapExpressionErrorsOnConstruction` |
| `45b2aca4` | already so | `PermMapTest.pickedAxesDumpAsTheCLibraryDoes` |
| `0573fd06` | ported (T7) | `FrameInfinityTest`, `RegionHardeningCTest.polygons` |
| `b08409fa`, `98d97e30`, `517db237`, `8d312493` | already so | existing tests; `docs/rust-c-differences.md` entries updated |
| `6cd11fc9` | ported with `4ae0505f` (T6) | `FitsWriteCTest.aFourAxisCubeWithOneSpatialPixel` |
| `c7312978`, `007daf9c` | ported (T6) | `FitsChanTest.aCardFindFitsCannotFormatNamesTheMethod`, `writeFitsStopsAtACardItCannotFormat`, `anAxisKeywordPastTheStoresLimitsIsRefusedAsCRefusesIt` |
| `6ccd412a` (part) | already so | `NativeErrorsTest` |
| `ed336cd2` | already so | `FrameProbeCasesTest.anUnusableUnitExpressionGivesTheUnitParsersMessage` |

#### Deliberate departures from C (1b), which Java follows

| Rust commit | Outcome | Shown by |
| --- | --- | --- |
| `00d1f4ee`, `83782cdb`, `4418cc17` (printable ASCII on write, lenient read) | ported (T6) | `FitsCharactersTest` |
| `cfb06f20` (ASCII-only keyword case, NUL ends a card) | ported (T6) | `FitsCharactersTest.aCardEndsAtANulOrAtTheControlCharactersEndingALine`, regression `lower-case-accent-in-keyword` |
| `b5d9d25c` (comments lose Unicode white space) | ported (T6) | `FitsChanTest.aCommentLosesItsLeadingBlanks` |
| `0962d31c` (`µ`, `μ`, `Å`, `Å`) | ported (T7) | `UnitsTest.micronAndAngstromSignsReadAsRustReadsThem` |
| `289f9962` (`%c` 128 to 255) | already so | `FieldsCTest.aCharacterFormatOutsideAscii` |
| `d4b1c352` (`%a`) | ported (T7) | `CFormatHexTest` |
| non-finite values format as `<bad>` | already so | `FrameInfinityTest`, `FieldsCTest.hugeSkyValues` |
| subnormal-scale WinMap (in simplification) | ported (T4), as the user ruled at plan time | `WinMapTest.winmapWithASubnormalScaleBesideAZoommapSimplifies` |
| `CnvType` converts a whole value or none | already so | `FitsCorruptInputTest.aCrvalThatIsNotWhollyANumberDoesNotConvert` |
| `1ac4e426` (replaced cards per FitsChan) | ported (T6) | `FitsCharactersTest.eachFitsChanKeepsItsOwnReplacedCards` |
| `3806bcd0`, `3a32fec8`/`be728962` (TimeFrame `Centre`, `AxisFields`) | n/a: Plot-only methods | — |

#### Fixes inside Plot and attribute-string commits (1c)

| Rust commit | Outcome | Shown by |
| --- | --- | --- |
| `79b37688` (inverted WinMap shift `a * -(1/b)`) | already so | `WinMap.winTerms` |
| `2e3fc593` (WinMap distributed into a parallel CmpMap) | already so | `WinMapMerge.distribute` |
| `efd74036` (Region PickAxes, ActiveUnit) | already so | `RegionsTest.pickingAxesOfABoxSetsActiveUnitAsCDoes` |
| `8c7cc584`, `3b2ebebc`, `0191c736`, `a2dc8e74` (CmpFrame as a Mapping) | already so | `CmpFrameMappingOracleTest`, `MapSplitOracleTest` (71 cases) |
| `5c628270`, `9d80ec70` | ported with row 6.3 (T7); Region equality already so | `CmpFrameTest.regionComponentsCompareByComponent`, `RegionsTest.aRegionComparesAsAFrameAsItDoesAsAMapping` |
| `a5f5ef99` | already so | `LineGeometryOracleTest` |
| `bcaa4a1d`, `fc60ae8b` | already so | `FrameProbeCasesTest.aCmpFrameWithItsSystemSet`, `aSpecFrameUnitWithTrailingSpaces` |
| `1dbd342e`, `61286998` | already so | `FrameProbeCasesTest.unformatCountsDaysOutsideTheMonthFromItsStart` |
| attribute-string quirks (`71196fbc`, `6ca72679`, `1c6b8838`: escapes cut to 50, `FmtDecimalYr`, `ClearUnit`, `ObsLat=N`, `Top=x`) | escapes and `Top=x` ported (T7); the others already so | `AttrStringsOracleTest`, `EscapesTest` |

#### Rust-specific changes (1d) and the MapMerge audit (1e)

The 1d changes have no Java counterpart: UTF-8 cuts inside a character (Java's card columns are now counted in UTF-8 bytes, as C's, Task 9), stack-frame sizes (Java's own check is `NestingLimitsTest` on a 512 KiB stack), RefCell and tracing, the wasm clock, feature gating, the FK5 spin matrices (performance only, same bits, not ported), `PACKAGE_STRING` (Moc), the U+2212 minus sign and the Plot-supporting Frame methods (Plot phase); `16b1ac12`'s test was translated anyway (`CmpMapTest.nestedCmpMapCountsAxesQuickly`).
The MapMerge audit made no Rust-only finding in the range; the code changes it followed are the rows of area 3 and `387ba48d`, `2e3fc593`, `79b37688` and `6752984e` above, and its new CmpFrame checklist is `CmpFrameMappingOracleTest`'s.

#### Quirks entries (section 2)

| Quirks entry (line at `c767069a`) | Outcome |
| --- | --- |
| 595 `%a`; 608 SkyAxis 70 characters; 2048 `astGetC` escapes; 2077 `Top=x` | ported (T7) |
| 622 infinite values format; 772 RemoveRegions and a FrameSet; 786 split of a CmpFrame; 2056 `astFmtDecimalYr`; 2064 `astClearUnit`; 2070 `ObsLat=N`; 2269 `%c` | already so (T7) |
| 1993 `CnvType`; 2198 `badmat`; 2107 replaced cards per FitsChan; 2750 printable ASCII | already so (1993, 2198) or ported (2107, 2750) (T6) |
| 2009 subnormal WinMap | ported (T4) |
| 2118 Polygon near 1e308 | as C since Task 7; C bug entry |
| 2131 Polygon with a vertex at infinity | Java follows C and Rust, by the user's decision: the vertex is accepted and gives C's result (below) |
| 2143, 2156, 2730, 2739 limits | ported (T3) |
| 2167 slow write; 2188 PolyMap NiterInverse | open findings (T9) |
| 2207 QV card crashes SpecTrans | Java reads the header; C bug entry added in Task 10 |
| 2218 `IsA` or `End` as an Object | Java reads it as an item (T2); C bug entry |
| 2233, 2242, 2251, 2260, 2279 (C's buffer cuts) | not mirrored, as Rust; `docs/rust-c-differences.md` entries |
| 2768, 2785, 2795, 4045, 5830, 5842, 5853, 5862, 5876, 5887, 5898, 5907, 5917, 5925, 5935, 5946 (resolved upstream) | the C rows above (5.18, 5.5, 7.4, SIPIntWorld already so, 3.11, 3.9, 7.6, 3.2, 3.3, 3.4, 3.5, 5.17, 5.4, 5.2, 4.18, 6.6) |
| 2808 (SkyAxis Unit, resolved before the old pin) | text change only; no Java work |
| 5956, 5971 and the entries of 2b | n/a: Plot-only methods or classes Java lacks |

#### Limits (section 3)

Every port-only limit of 3a for a class Java has is ported with Rust's name, value, code and message (T3): `MAX_NATIVE_NESTING` (130, `AST__LDERR`, `NativeStream`, Native FitsChan included), `MAX_EXPRESSION_NESTING` (100, `AST__MIOPA`, measured on C's sort stack in `MathMapParser.evaluationSort`), `MAX_UNIT_NESTING` (100, `AST__BADUN`, `UnitsParser.makeTree`) and `MXLOADEL` at its six sites of Java's classes (LutMap, PolyMap's power and coefficients, SplineMap, KeyMap, Region's MeshSize); the Table and Plot sites are on `rust-tests.txt`.
Rust's `KeyIndex` is ported as `NativeNode`'s item index (`SizeLimitsTest.aLargeObjectLoadsInLinearTime`); Rust's loader restructuring for the stack was not needed.
Of 3b, C's limits are mirrored as C has them (T3): `Mapping.MXAXES`, `PointSet.MXLOADVAL`, `PermMap.MXLOADCON`, the full-MatrixMap limit and `AST__TOOBG`, the Format checks; DssMap's `MAXNINT` and XphMap's order are Task 8's; the SkyAxis 70 characters and 59 decimals were already so, the TimeFrame 9 decimals are row 6.7 and FitsDigits row 5.20.
The unit or diagonal MatrixMap limit Rust added and removed (`6752984e`) is not copied.

#### Fuzz (section 4)

`FuzzEntry` translates Rust's `fuzz_entry` for the targets `native_read` and `fitschan_read_write` (`mocchan_read` n/a: Java has no MocChan), and `FuzzMutator` Rust's mutations with libFuzzer's byte-level half; Rust's two token lists are copied.
All 24 of Rust's regression inputs pass (each well under 1 s); 3 of them failed on `main` before the phase.
Of Rust's open inputs, `undefined-cd-value-*` and `invalid-alternate-wcsaxes` fail at once as in C, so are regressions; `three-frames-of-65536-axes-written-back` is a regression (about 1 s; below); `slow-write-of-nine-axes` (kept with ten axes) and `polymap-niterinverse-of-two-billion` are open findings.
Long runs (JDK 21, 2 GB heap): `native_read` 830,000 inputs over three runs, whose 10 findings in the first run were two Java faults, fixed; `fitschan_read_write` over 430,000 inputs, every finding a timeout in an open-finding family except one parity fault (card columns), fixed; the last 200,000, on the final code, found no new family.

#### Rust tests (section 5)

Each new Rust test file of 5a and 5b for classes Java has is translated, by the classes listed under "What was done"; the tests of Plot, Plot3D and Table in them, and Rust-only checks of Rust's own exclusions, are on `rust-tests.txt` (15 entries added: 2 Table, 10 Plot or Plot3D, 3 Rust-only API).
Each changed test of 5c is translated into the Java class for its file, or Java's counterpart already behaved as the changed test expects: `FitsChanTest` (10), `XphMapCTest` (8), `CmpFrameTest` (3), `RegionsTest` (2), `RegionsCTest` (1), `PermMapTest` (3), `CmpRegionTest`, `SimplifyTrnndOracleTest` (`test_mapping.rs`, with three dumps copied from the Rust port), `MatrixMapTest`, `WinMapTest`, `WcsMapTest`, `EqualTest`, `MapSplitTest`, `MapSplitOracleTest`, `CmpMapTest`, `MathMapTest`, `NumericRateTest`, `LutMapTest`, `KeyMapTest`, `FrameProbeCasesTest` (`test_flux_badun.rs`, `test_timeframe.rs`), `FrameInMapSlotTest` and `CmpFrameMappingOracleTest`, `FitsChanNativeKeywordTest` (3), `FitsChanEncodingsTest` (1), `RegionErrorsOracleTest`, `IntervalTest`, and the counts of `TransformOracleTest`, `SimplifyRegressionTest` and `FixtureFullDumpOracleTest`; `test_fitschan_errors.rs`, `test_channel_read_oracle.rs`, `test_frameset_variants.rs` and `test_basicframe.rs` needed no change, and the API churn of the rest has no Java counterpart.
Of the tables of 5d, all seven changed ones are reconverted and the four new ones converted; the fixture changes of 5e arrive with the C pin, except `simplify_trnnd_oracle` (copied) and `wcslib_golden/projections.tsv`, whose only change is the C commit named in its header, the values being equal.

## Gates

| Gate | Before (`main`) | After |
| --- | --- | --- |
| `rust-tests.txt` entries | 222 | 244: 22 added (2 `needs Table`, 17 `needs Plot` or `Plot3D`, 3 Rust-only API) |
| `full-dumps.txt` entries | 0 | 2, both `needs MocChan` (two new C fixtures in the reconverted table) |
| `read-warnings.txt`, `serialisation.txt` entries | 2, 2 | 2, 2 (`needs MocChan`) |
| `oracle-rows.txt` entries | 29 | 29 (the probes' contraction rows are unchanged) |
| `framesets.txt`, `headers.txt`, `simplify.txt`, `simplify-cases.txt`, `wcsconv.txt` | 0 each | 0 each (the 18 `pin 51123135` entries Task 1 added are cleared, as are the 24 such deferrals inside `HardeningOracleTest` and `RegionHardeningCTest`) |
| `pin 51123135:` reasons | — | none, in the lists or in test sources (`DeferredTest.noPinMoveReasonsRemain`) |
| `hardening` cases run | — | 237 of 261 (24 `needs` Table, FitsTable, Plot, Plot3D or Moc) |
| Fuzz inputs replayed | — | 33 regressions; 4 open findings checked (`OpenFindingsTest`) |
| Probes | 42 | 44, every output reproduced by `tools/probes.sh` at `51123135` |
| Tests | 4,913 | 5,324 |

## Open findings

`docs/c-library-bugs.md` has 28 open entries, where it had 16; this phase added 14 and removed 2 (the sky Polygon vertex crossing, fixed by `746873e0`, and the XphMap off-grid margin, fixed by `65c31510`; Java follows both fixes), and the PolyMap part of the Invert entry was fixed by `78c0f559`.

C bugs still present at `51123135` that this phase recorded:

| Entry | Reproducer | Java |
| --- | --- | --- |
| The overlap of a PointList and a PointList holding some of its points fails (since `59aaa1be`) | `pointlist_subset_overlap` | as C |
| A Polygon with vertices near 1e308 contains positions outside it | `polygon_far_vertices` | as C |
| An IsA or End item whose value is an Object crashes the reader | `isa_end_object_item` | AST__BADIN, as Rust |
| A FitsDigits of `INT_MIN` overflows `int` | `fitsdigits_int_min` | the card, as Rust and C's default build |
| A Top, Bottom or Direction that is not a number set on a SpecFrame or TimeFrame recurses without end | `specframe_top_recursion` | the Axis error at the second visit, as Rust |
| A Begin item whose value is an Object crashes the reader | `fuzz_entry` | AST__OCLUK, as Rust |
| A WcsMap with no projection whose latitude axis lies outside it reads past its parameters | `fuzz_entry` | no parameters for that axis, as Rust |
| A QV card with a string value crashes `SpecTrans` (added in Task 10; Rust's quirks file has it) | `fuzz_entry` | reads the header, as Rust |

Open findings (inputs slow in C and Java alike, with no limit invented; `OpenFindingsTest` checks each still has its entry, and with `-Dast.fuzz.open=true` that it is still over 10 s):

| Entry | Input | C | Java |
| --- | --- | --- | --- |
| Writing a FITS header takes about eight times as long for each axis WCSAXES adds | `slow-write-of-ten-axes` | 307 s | 168 s |
| A PolyMap's NiterInverse has no upper limit | `polymap-niterinverse-of-two-billion` | over 150 s | over 120 s |
| Writing a FITS header with a spectral axis takes minutes for some tens of WCS axes | `write-of-a-spectral-header-of-40-axes` | 121 s | 30 s |
| The last index of one CD keyword sets the size of the CD matrix a FITS read translates | `cd-keyword-with-a-last-index-of-300` | 319 s | 70 s |

Two more open findings, from the review of the whole branch, have no input under `fuzz/open/`: each reproducer makes its dump in memory.

| Entry | Reproducer | C | Rust | Java |
| --- | --- | --- | --- | --- |
| A FrameSet whose nodes form a long chain overflows the stack | `frameset_chain` | overflows 8 MB at 50000 nodes, in `Span` | overflows 2 MB at 1500 nodes, in the CmpMap transformation | finds the path without recursion, as Rust; overflows 1 MB at 2000 nodes and 8 MB at 50000, in the CmpMap transformation (`FrameSetChainTest`) |
| A dump of a few kilobytes of large LutMaps needs gigabytes of memory | `lutmap_tree` | 4544 bytes: 20 s, 2.6 GB to read, 5.1 GB in the fuzz target | 20 s, 10.2 GB | `OutOfMemoryError` in the 2 GB test heap; 7.4 s and 9.1 GB with 16 GB |

The input of the first that overflows C's stack is 4 MB, and `OpenFindingsTest` holds inputs over the time bound, not the stack's depth; reading the second exhausts the test heap, so the harness cannot hold it.

The C times and sizes are of the default-flags build without sanitisers, and the Rust ones of its fuzz target built for release; all were measured on this machine.
Every reproducer except the four timed ones was rerun against the sanitiser build of `51123135` for this report and shows what its entry says.
The entries open since earlier phases are unchanged at `51123135`: the four resampling entries, the PointList grid, the 1-D SelectorMaps, the `-TAB` missing table, the SwitchMap selector, the UnitNormMap bad centre, the three ChebyMap entries, the SplineMap and DssMap parts of the Invert entry, and the CmpMap `Equal` with a shared component; simplification keeps C's results for the last of these and the ChebyMap/PolyMap cancel, as the design requires.

## Remaining deferrals

No deferral exists because of the sync.
What remains, each for a reason that predates it or is outside the phase:

- `rust-tests.txt`, 244 entries: Rust-only API (80), hardware SIMD (47), Moc and MocChan (55), `astRebinSeq` (14), `astGetRegionDisc` (7), Plot and Plot3D (17, all added here, 7 of them the RegTrace and RegSplit tests of `test_region_trace.rs`), FitsTable (5), Table (2 added here), and other methods jniast lacks (`astCirclePars`, `astConvex` and the like).
- `full-dumps.txt`, `read-warnings.txt`, `serialisation.txt`: 2 each, `needs MocChan`.
- `oracle-rows.txt`: 29 rows of the NormMap, ChebyMap and SplineMap probes that C's default build changes by contracting a multiply-add, each compared with the unfused build.
- `HardeningOracleTest` excludes 24 cases by class (Table 3, FitsTable 1, Plot 7, Plot3D 7, Moc 6); `FitsWriteCTest.twoAxesThatDependOnOnePixelAxis` expects `needs FitsTable` where C writes nothing.
- `testfields.c`'s 21 checks of `astFields`, `astAbbrev` and `astCentre` (row 6.17) wait for the Plot phase.

## Checks run

- `tools/probes.sh run <the 51123135 builds> --out <scratch> --all`, then `tools/probes.sh diff`: all 44 probes built and ran, and no output differs from the committed one.
- `mvn -q verify` on JDK 21 (Homebrew OpenJDK 21.0.13.1), after the fix wave, with the surefire reports cleared first: exit 0; 5,324 tests, 0 failures, 0 errors, 0 skipped; Error Prone, Checkstyle, PMD and Spotless clean.
  After the fixes of the deferred minor findings it gave 5,340 tests, then 5,344 (3 added by the fixes of the first CI run and 1 by the review of those fixes), and it now gives 5,361 (13 added with the user's decisions: 2 for the grid against C and 1 for its cost, 1 for the Java 8 rule, 1 for Polygon vertices at infinity, 5 for Regions whose extent overflows and 4 for Boxes, Circles and Ellipses at infinity) and 3 with the second CI run (Java 8's reading of numbers), likewise clean.
- After the user's decisions, with the surefire reports cleared first: `mvn -q verify` on JDK 21, the whole suite with `-DargLine="-Xmx2g -XX:+UseParallelGC -Xss1m"` (Java 8's collector and Linux's default stack), and `mvn test -Djvm=<JDK 27 java>` (27.0.1.1) each pass 5,361 tests with 0 failures, 0 errors and 0 skipped.
  With a 1 GB heap under the parallel collector only the replay of `three-frames-of-65536-axes-written-back` fails, so no other test needs more than about 1 GB.
  (Before the fix wave it gave 5,314; the Task 9 fix round's 5,320 counted 6 tests of stale surefire reports left by scratch test classes that no longer exist.)
- `mvn -q test -Djvm=<JDK 27 java>` (27.0.1.1), before the fix wave: exit 0; 5,314 tests, 0 failures, 0 errors, 0 skipped.
- The in-suite fuzz runs (2,000 inputs per target): slowest input 82 ms on JDK 21 and 36 ms on JDK 27 before the fix wave, and 77 ms on JDK 21 after it.
- The fix wave's number scan gives the old code's result on 400,026 inputs, compared class for class.

No Java 8 runtime is installed here.

## For the user: the CI run

CI's x86-64 Linux runs on Java 8, 21 and 25 need a push, which only the user makes; please confirm them.
Points to watch:

- **Small-stack loads.**
  The 130-level loads of each container class (`NestingLimitsTest.aDumpNestedToTheLimitLoadsOnASmallStack`, `aNativeFitsHeaderNestedToTheLimitLoads`) run on a thread with a 512 KiB stack; here they pass at 256 KiB and fail at 128 KiB, a margin of two, but they were not run on Java 8, whose frames may be larger.
- **Two values derived on AArch64.**
  `FrameInfinityTest`'s one finite SkyFrame value and the `fs_aitoff` dump in `AttrStringsOracleTest` are compared to a relative 1e-14, a bound derived in each test, through `java.lang.Math` paths that can differ in the last bit on x86-64.
- **The test heap.**
  `pom.xml` now gives the forked test JVM a 2 GB heap (`<argLine>-Xmx2g</argLine>`): writing back the three Frames of 65536 axes (`FuzzRegressionTest`) needs about 1.15 GB under Java 8's default parallel collector (0.9 GB under G1), where C peaks at 470 MB.
  By the user's decision that replay is skipped on Java 8 (`java.specification.version` 1.8), with a JUnit assumption, so the Java 8 run reports one test skipped with the reason; every later runtime replays it.
- **Fuzz thread stacks.**
  The fuzz threads have a stack of 1 MiB, the JVM's default on Linux, set explicitly so that a run here, where the default is 2 MiB, has CI's stack; the suite's inputs pass with it.
  `FrameSetChainTest` finds the path of a chain of 20000 nodes on a 512 KiB stack; the transformation of such a chain is the open finding above, and no test runs it.

### What the first CI run found

The first CI run, on x86-64 Linux with Java 8, 21 and 25, failed three ways, each fixed in its own commit:

- **A recursion without end in `astOverlap`.**
  A bounded Region with no boundary mesh, such as a Polygon of one vertex, sends region.c `OverlapX` to `BndBaseMesh`, whose test of the Region against a box comes back to `OverlapX` with a box twice the size; every visit can only fail, so C recurses about 1000 deep, or until the stack overflows for a box about the origin (a C bug, in the Rust port too).
  Java recursed as deep, which overflowed the 1 MB default stack on Java 25.
  A second visit to `BndBaseMesh` for the same Region is now refused, so the first fails at once with C's error (`PolygonTest.overlapAskingForABoxThatCannotGrowEnds`; `docs/c-library-bugs.md` and `docs/rust-c-differences.md`, "A second visit to `BndBaseMesh` for the same Region").
- **The sign of a NaN.**
  x86-64 sets the sign of the NaN that infinity less infinity gives and AArch64 clears it, and C's `printf` and `CFormat` write it, so `IntervalTest`'s mapped unbounded Interval gave `-nan` on x86-64 against the probe's `nan` from AArch64; the probe text is now compared whatever the sign of a NaN (`RegionProbeTextTest`).
- **Memory for a Region's grid on Java 8.**
  region.c `RegBaseGrid` grows a Box grid until enough points fall inside, and for a Prism of a PointList and an Interval it reaches 31 million points; C, and Java, transformed the whole grid at once and needed 2 GB, more than the test heap leaves Java 8's parallel collector.
  The grid is now transformed 4096 points at a time, keeping only the points inside, as the Rust port does.
  Transforming points can change the Region in the last bit (a PointList moves its uncertainty to each of its points and back, and the move back can change it), so every block but the last is transformed with copies of what a transformation moves (a PointList's uncertainties), made from the Region's own as they were when the try began, and the last with the Region's own: every grid point is tested with the Region C's single transformation sees, and the Region is left as C leaves it (`Region.gridInside`).
  Only what a transformation moves is copied, so the grid of an Ellipse, which keeps a boundary mesh of MeshSize points, or of a Polygon of many vertices takes no longer than the whole-grid code's (0.88 s against 0.96 s at the largest MeshSize a dump allows; `RegionGridCostTest` compares two sizes).
  The grids and the uncertainty left behind are those of the whole-grid code bit for bit for five PointLists at MeshSize 200 and 500 (31 million points), and C's (`PointListTest`, against `probes/region_grid_probe.c`), including a PointList whose grid points lie on the edge of its uncertainty, where blocks that all used the Region itself gave 10368 points against C's 10082.
  `PrismTest.pointListPrismMatchesC` needs 768 MB under the parallel collector (640 MB is too little) and takes 1.0 s, against 1.25 GB and 1.2 s for the whole grid.

### What the second CI run found

The CI run at `ccf1174`, on x86-64 Linux with Java 8, 21 and 25, failed two ways:

- **The sign of a NaN, again.**
  `RegionInfiniteTest` compared two cases (`circle_radius`, `ellipse_axis`) with `assertEquals` on texts holding `nan`, so x86-64's `-nan` failed on every runtime; every comparison of Region probe text now goes through `RegionProbeText.checkText`, which ignores the sign of a NaN, as `check` does.
- **A long number on Java 8.**
  `LongNumberTest.nativeValuesOfEachForm` reads a point, a million zeros and `15e+1000004`, which C's `strtod` reads as 1500 and Java 8 as infinity: Java 8's `FloatingDecimal.readJavaFormatString` replaces an exponent larger than the number of digits allows (324 plus the digits) with that limit, without allowing for the leading zeros after the point, which it has already taken from the exponent; later Java allows for them unless the exponent is beyond a tenth of `Integer.MAX_VALUE` (from the JDK sources as recalled, not run here).
  `CScan.parseDecimal` now drops the leading zeros and changes the exponent to match, in a `long` that saturates, before the parse, for the Native reader and for `CScan.strtod` (FITS cards, attribute values, units, MathMap expressions, dates), with no change on later Java (`CScanTest`, 100,000 random decimals bit for bit against Java's own parse).

## Decisions of the user

- **A Polygon with an infinite or NaN vertex.**
  The user decided that Java follows C and Rust.
  A vertex at infinity is now accepted, and the Polygon's points, bounds, membership, default uncertainty, mesh, grid, masks, overlaps, simplification and dump are C's, against `probes/region_polygon_infinite_probe.c`; the Rust port's `infinite_vertex` case is translated.
  A NaN vertex stays refused: C accepts it, but the Rust port refuses it, taking a NaN to be bad on any input, so C and Rust do not agree there, and Java follows the Rust port's deliberate departure.
  The overlap of another Region with such a Polygon, and the Polygon mapped by a Mapping other than a UnitMap, fail with `AST__NODEF` where C goes on with infinities and NaNs, since Java's Mappings, like Rust's, take a value that is not finite to be bad; following C there would change that rule for every Mapping.
  The Boxes the library makes for its own use, such as the default uncertainty, refuse only `AST__BAD`, as C's do.
  The same Boxes change Regions whose extent overflows, such as a Box, Interval, PointList, Polygon, Ellipse or Prism reaching ±1.7e308 and a Box mapped to bounds that overflow: their default uncertainty was refused with `AST__BADIN`, and they now give C's results (`probes/region_overflow_probe.c`, `RegionOverflowTest`), except, by "Infinite input coordinates", that another Region's overlap with them (Box, Interval, PointList, Polygon and mapped Box), the Interval's and the Prism's overlap with themselves, the Prism's uncertainty and a second mapping of the mapped Box give `AST__NODEF`, and the mapped Ellipse's bounds are bad where C's are NaN (`docs/rust-c-differences.md`, "Regions whose extent overflows").
  Two C bugs this shows are recorded: the mesh of such a Polygon converts a NaN to `int`, and a Channel writes `inf`, which its reader refuses.
- **Boxes, Circles and Ellipses with a coordinate at infinity.**
  The user decided that they follow C, as the Polygon does, and then, shown what that reaches (option A), to keep accepting them and record every `AST__INTER` it reaches.
  The public constructors accept an infinite coordinate and refuse `AST__BAD` and a NaN given, as the Rust port refuses a NaN input; a point worked out from the values given (the circumference point of an infinite radius, the end of an axis of infinite length) is checked for `AST__BAD` alone, as C checks it; the Circles and Ellipses the library makes for itself, like its Boxes, refuse only `AST__BAD`.
  The Rust port accepts an infinite Box, but an infinite Circle only when its circumference point is given (it refuses one given by an infinite centre or radius, through the NaN that makes of the circumference point), and no Ellipse with an infinite value (`ellipse.rs` 466); neither refusal is recorded as a departure there, so Java follows C for them.
  Each Region's points, bounds, membership, uncertainty, mesh, grid, masks without a Mapping, overlaps with finite Regions, simplification, dump and read-back error are C's (`probes/region_infinite_probe.c`, `RegionInfiniteTest`), including C's own `AST__INTER`s (a Box with an infinite side has no mesh; overlaps C cannot settle), which are recorded as a C bug.
  By "Infinite input coordinates" Java differs in the rest: a NaN defining point is given as `AST__BAD`; mapping, masking through a Mapping and a Prism of such a Region give `AST__NODEF`; and the overlap of two such Regions ends at `AST__INTER` ("Neither ... has a finite boundary") where C answers 1 or gives its other `AST__INTER`.
  In the review's sweep of 336 calls C gives `AST__INTER` in 47 and Java in 93: 9 with C's message, 32 with region.c's other message, and 52 where C answers; so public input now reaches Java's `AST__INTER` in calls where C does not, which only a change of that rule for every Mapping would remove (`docs/rust-c-differences.md`, "Regions with a coordinate at infinity").
  The overflowing Ellipse is now remade as C remakes it, so its overlaps and simplification are C's; its mapped bounds stay bad where C's are NaN.
  C's `CalcPars` reads an Ellipse's secondary half-length and angle uninitialised when the primary axis length is a NaN (a C bug, `ellipse_nan_axis`); Java makes them NaN, which gives what C gives when the value read is positive.
  At the user's request `docs/c-library-bugs.md` has a note for upstream, not a bug, on whether accepting infinite Region bounds is what users expect, citing the SIA 2.0 Recommendation's `POS=RANGE` with `+Inf` and `-Inf` (§2.1.1), and listing where C and the Rust port disagree, with two Rust-port bugs found on the way; nothing has been posted.
- **The 2 GB test heap in `pom.xml`.**
  Java's writer builds an Object's whole description before the text, about 25 items per axis, as Rust's does; C writes as it goes.
  The user decided to keep the 2 GB heap and to skip, on Java 8 only, the one replay that needs it (above).

## Gaps and risks

- **Message text outside hostile input** is not matched everywhere, as the design allows; where a test compares messages, they come from C.
- **`rust-tests.txt` has no checker.**
  Besides the Plot, Grf and Moc test files the design leaves to their phases, every Rust test file added or changed in the range is translated or listed; `test_region_trace.rs` (RegTrace and RegSplit, Plot-only methods) was listed in the fix wave.
- **Hostile input that only C and the Rust port share.**
  A long chain of FrameSet nodes still gives `StackOverflowError` when transformed, and a few kilobytes of LutMaps still need gigabytes, as they do in C and the Rust port; both are open findings, with no Java-only limit.
- **Probe headers.**
  The headers of `region_circle_ellipse_probe.c` and `region_mapregion_drop_axis_probe.c` were left by Task 1 describing the patched old build, and a few probe headers repeat their recipe; their outputs reproduce exactly, and changing a header's line count would move C's line numbers in the outputs.
- **The minor findings the reviews deferred**, 35 from the task reviews and 6 lines from the review of the whole branch and its re-review, are listed in the rulings file with how each ended: two were fixed in Task 10, three in the fix wave and two by Tasks 3 and 7, and two were already right in the committed docs; the rest were fixed after the review and its fix wave, except two ruled out (a fuzz seed's input depending on the corpus, and fuzz mutations that grow an input), and the Polygon vertex, which the user then decided (above).
  Those fixes add 17 tests, and with the 3 of the CI fixes `mvn verify` passes with 5,344 on JDK 21; four change a result to C's (a Native item name and `strtod`'s "inf" and "nan" are read with ASCII case rules, a loader error names the reading Channel's class, and an illegal keyword name is warned of as C's `Split` reads it, so `ABCé = 1` gets one ASTWARN block, not two), and two to the Rust port's deliberate departures (AllVariants joins every name, and a refused card's text escapes a single quote).

## Rulings

Every decision made while executing the plan where it was wrong, unclear or silent, every departure from Rust, C or jniast and every C quirk kept is in [`2026-12-03-phase10-rulings.md`](2026-12-03-phase10-rulings.md), with its reason and its cost if wrong.
