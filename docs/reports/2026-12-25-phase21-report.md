# Pure-Java AST: phase 21 report

## Summary

Phase 21 added the public C functions that Java lacked for the classes it has, following the plan [`2026-12-25-pure-java-ast-phase21-functions.md`](../superpowers/plans/2026-12-25-pure-java-ast-phase21-functions.md) and its design, [`2026-12-25-pure-java-ast-phase21-functions-design.md`](../superpowers/specs/2026-12-25-pure-java-ast-phase21-functions-design.md).
The pins are unchanged: C `c0962e3d` and Rust `a9052bf4`.
`mvn verify` passes on JDK 21 with 6,587 tests, none skipped, which pass on the JDK 27 runtime too.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.
No existing public signature has changed.

## What was added

| Task | Methods |
| --- | --- |
| 1 | Functions that were ported but not public: `removeRegions`, `matchAxes`, `axNorm`, `normPoints`, `skyOffsetMap`, `addVariant`, `mirrorVariants`, `polyCoeffs`, `polyTran`, `pointInRegion`, `emptyFits`, `readFits`, `writeFits`, `setFitsK`, `setFitsU`, `setFitsCM`, the typed `getFits` methods and `stripEscapes` |
| 2 | `AstObject.hasAttribute`, `Region.getRegionFrameSet`, `FitsChan.showFits`, `Plot.bBuf` and `Plot.eBuf` |
| 3 | `Region.getRegionDisc`, `Region.getRegionMesh`, `Circle.circlePars` and `Ellipse.ellipsePars` |
| 4 | `Polygon.downsize`, and `Polygon.convex` and `Polygon.outline` for each type of array |
| 5 | `Mapping.quadApprox` |
| 6 | `Mapping.rebinSeq` with `rebinSeqD`, `rebinSeqF`, `rebinSeqI` and `rebinSeqB`, the class `RebinFlags`, `Mapping.rebinB`, and `byte[]` in `Mapping.rebin` |
| 7 | `AstObject.fromString`, which the check of completeness below found missing |

## Completeness

The prologues of C's sources give 315 public functions and macros by name, a type suffix `<X>` counting once.
Of these, 224 match a public Java member of the same name.
The other 91 are these.

| C | Why there is no Java member of that name |
| --- | --- |
| `astMoc`, `astAddCell`, `astAddMocData`, `astAddMocString`, `astAddPixelMask<X>`, `astAddRegion`, `astGetCell`, `astGetMocData`, `astGetMocHeader`, `astGetMocString`, `astTestCell`, `astMocChan`, `astMocChanFor`, `astStcsChan`, `astStcsChanFor`, `astPlot3D` (16) | Their classes are not ported yet |
| The 30 functions of `memory.c` | The Java runtime does their work |
| `astClearStatus`, `astOK`, `astSetPutErr`, `astSetPutErrWrapper`, `astSetStatus`, `astStatus`, `astWatch` (7) | Java has exceptions |
| `astActiveObjects`, `astBegin`, `astCreatedAt`, `astEnd`, `astExempt`, `astExport`, `astGetProxy`, `astI2P`, `astImport`, `astLock`, `astP2I`, `astSetProxy`, `astThread`, `astUnlock` (14) | They manage object handles |
| `astChannelFor`, `astFitsChanFor`, `astXmlChanFor`, `astYamlChanFor`, `astChannelData`, `astPutChannelData` (6) | A Java channel takes streams, or a subclass overrides `source` and `sink` |
| `astColumnNullK`, `astSlaAdd`, `astSame`, `astIsA`, `astVersion`, `astIntraReg`, `astIntraRegFor` (7) | Java has them in another form: `FitsTable.columnNull`, `SlaMap.add`, `sameObject`, `instanceof`, `reportVersions`, and the `Transformer` an `IntraMap` is given |
| `astGetGrfContext`, `astGrfPop`, `astGrfPush`, `astGrfSet` (4) | `Plot.setGrf` takes an object |
| `astTuneC` (1) | The delimiters it changes are constants, as in Rust |
| `astAxisFormat`, `astAxisNorm`, `astAxisNormValues`, `astAxisUnformat`, `astXphMap`, `astTemplateClass` (6) | Not in the documentation: `Axis` and `XphMap` are internal classes, and the last is a template for authors of classes |

Nothing in `src/test/resources/deferred` names a function of this phase any more.
`rust-tests.txt` has 230 entries, down from 268.

## Checks against C

- The captures of Rust's oracle tests for `rebinseq`, `region_disc`, `region_ellipsepars`, `region_convex`, `region_outline` and `tran_grid` are converted to JSON, and the `B` cases of `rebin` and `rebinseq` run.
- There are seven new probes: `has_attribute`, `show_fits`, `region_mesh_circle_pars`, `quad_approx`, `rebinseq_null_input`, `rebinseq_kernel` and `from_string`.
  `tools/probes.sh` run again gives the committed output of each.
- 20,000 random Polygons were downsized in Java and in C.
  19,677 results are the same, and the other 323 are those for which C uses a value it never set.
- All 72 sequences of `rebinSeq` calls give C's bits when Java is made to call the C library's `exp`, `sin`, `cos` and `pow`.
  With Java's own functions 14 of them differ in the last bits, and a test holds those to limits worked out for each pixel, which a relative error of 1e-13 in the functions breaks.

## Speed

`rebin` shares its code with `rebinSeq`, so it was timed before and after.
These are the best of 10 runs of `rebinD` on a 2000 by 2000 image, in milliseconds, for three virtual machines each, taken in turn.

| Mapping and spreading | Before | After |
| --- | --- | --- |
| ShiftMap, linear | 57.0, 57.4, 57.3 | 52.4, 54.7, 52.4 |
| ShiftMap, sinc-sinc | 152.0, 153.6, 155.5 | 155.5, 155.1, 155.4 |
| TAN projection, linear | 630.6, 635.6, 641.1 | 629.3, 645.6, 642.6 |
| TAN projection, sinc-sinc | 1091.5, 1091.3, 1082.8 | 1103.7, 1102.5, 1088.4 |

## C library bugs

Seven new entries of `docs/c-library-bugs.md`, each with a reproducer:

- The size of a SwitchMap is found by reading past an array.
- Downsizing a Polygon whose boundary crosses itself uses the index of a vertex that was never set.
- The number of points of a quadratic fit overflows.
- A rebinning sequence is not started by a call with no input, though the documentation says that the arrays are set to zero.
- Null bounds with no input crash `astRebinSeq<X>`, though the documentation says that they are not used.
- `astGetRegionDisc` of a negated NullRegion fails, and leaves the Region no longer negated.
- Rebinning sequences sum integer data in the type of the data, so an average of two bytes of 100 and 102 is -27.

Rust should hear of the second: it takes the first vertex where C uses an unset index, which can reduce a Polygon to one repeated vertex.
Java takes the vertex least far to the left of the line.
Rust lacks only `astHasAttribute`, on purpose.

## Rulings

- `getRegionDisc` works on a copy of a negated Region, where C changes the Region and changes it back, but not after an error.
- `showFits` leaves out the cards a read has consumed, as C does.
- An array shorter than its grid needs, or a grid of more points than a Java array holds, is an `AstException`.
  An array that is too short is found before anything is changed; a grid of too many pixels in `rebinSeq` is found where C finds it, when `RebinInit` may already have set the arrays to zero.
- A NaN coefficient of `quadApprox` is `AST__BAD`.
- With a null `in`, `rebinSeq` ignores `RebinInit`, as C's code does.
- `AstObject.fromString` was not in the approved list; the goal of the design calls for it.

## What remains

`Moc` and `MocChan` (phase 22), `StcsChan` (phase 23), `Plot3D` (phase 24), and C's pull requests 121 and 128 once Rust has them.
