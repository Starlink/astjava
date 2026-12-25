# Phase 21: the public functions Java lacks

## Why

AST in C, Java and Rust should have the same features, so that nobody has to remember which library lacks what.
Comparing C's documented public functions at `c0962e3d` with this library found functions that are missing, and functions that are ported but not public.
Rust has every one of them but `astHasAttribute`, which it leaves out on purpose, so there is code to port from.
This phase closes that gap for the classes Java already has.
Moc and MocChan, StcsChan and Plot3D, the classes it lacks, follow as phases 22, 23 and 24.

## Goals

- Every documented public C function of a class this library has can be called from Java, but for those listed under "What is left out".
- Results and errors are C's, checked against values captured from C.
- The deferred tests that waited for these functions are translated and leave `src/test/resources/deferred`.

## Non-goals

- The missing classes, and C's pull requests 121 and 128.
- Changes to the behaviour of a function that is already ported.
- Changes to any existing public signature.

## Constraints

- `CLAUDE.md` holds: Java 8, no runtime dependency, no heuristic C lacks, expected values from C, British spelling.
- The pins stay at C `c0962e3d` and Rust `a9052bf4`.
- Code is ported from Rust with C as the final reference.
- A fault found in C goes in `docs/c-library-bugs.md` with a reproducer, and Java follows C unless C reads or writes memory it should not.

## Approaches

1. **jniast's style exactly**: arrays returned, and flags as an `int`.
   It matches what is there, but `rebinSeq` would take raw flag bits.
2. **Small result classes**, such as one with `getAngle()`.
   These read best, but jniast has no pattern for them and each is Java-only API.
3. **jniast's style, with one flags class** (chosen by the user).
   Results are arrays whose layout the Javadoc gives, and `rebinSeq` takes a `RebinFlags` modelled on jniast's `ResampleFlags`.

## The new functions

| Class | Method | Result |
| --- | --- | --- |
| `Mapping` | `rebinSeq`, `rebinSeqD`, `rebinSeqF`, `rebinSeqI`, `rebinSeqB` | see below |
| `Mapping` | `rebinB` | as `rebinI`, for `byte`; `rebin` accepts `byte[]` too |
| `Mapping` | `double[][] quadApprox(double[] lbnd, double[] ubnd, int nx, int ny)` | `{fit, {rms}}`, `fit` holding 6 coefficients for each output; null where C returns zero without an error |
| `Region` | `double[][] getRegionDisc()` | `{centre, {radius}}` |
| `Region` | `double[][] getRegionMesh(boolean surface)` | `[naxes][npoint]`, as `getRegionPoints` |
| `Region` | `FrameSet getRegionFrameSet()` | a deep copy |
| `Circle` | `double[][] circlePars()` | `{centre, {radius}, p1}` |
| `Ellipse` | `double[][] ellipsePars()` | `{centre, {a, b, angle}, p1, p2}` |
| `Polygon` | `Polygon downsize(double maxerr, int maxvert)` | a new Polygon |
| `Polygon` | `static Polygon convex<X>(value, int oper, array, int[] lbnd, int[] ubnd, boolean starpix)` | null if no pixel is selected |
| `Polygon` | `static Polygon outline<X>(value, int oper, array, int[] lbnd, int[] ubnd, double maxerr, int maxvert, int[] inside, boolean starpix)` | a new Polygon |
| `FitsChan` | `void showFits()` | writes every card to `System.out` |
| `Plot` | `void bBuf()`, `void eBuf()` | C's `astBBuf` and `astEBuf`: call the same method of the `Grf` in use |
| `AstObject` | `boolean hasAttribute(String attrib)` | whether getting the attribute succeeds, as C tests it |
| `AstObject` | `static AstObject fromString(String text)` | C's `astFromString`; null if the text holds no Object |

- For an unbounded Region, `getRegionDisc` gives a radius of `AST__BAD`.
  C then leaves the caller's centre as it was; a returned array has no earlier content, so its centre is `AST__BAD`.
- `convex` and `outline` come in the types `mask` has: `B`, `S`, `I`, `L`, `F` and `D`, with `value` and `array` of that type.
  Each also has a generic form taking `Number value` and `Object array`, as `mask` has.
- `Polygon` gets the public constants `AST__LT`, `AST__LE`, `AST__EQ`, `AST__GE`, `AST__GT` and `AST__NE`.
  `polygon.h` defines the last five as 2 to 6 and takes `AST__LT` from `timeframe.h`, where it is 11, so `Polygon.AST__LT` is 11 and 1 is refused with `AST__OPRIN`, as in C.
- `Grf` gets `bBuf()` and `eBuf()` as default methods that do nothing, so that classes that implement it now still compile and run; Rust's trait does the same.
- An array shorter than its bounds say, which C reads past, is refused with `AST__DIMIN`, as Rust does.

### rebinSeq

```java
public void rebinSeqD(double wlim, int ndimIn, int[] lbndIn, int[] ubndIn, double[] in, double[] inVar,
        Spreader spread, RebinFlags flags, double tol, int maxpix, double badval,
        int ndimOut, int[] lbndOut, int[] ubndOut, int[] lbnd, int[] ubnd,
        double[] out, double[] outVar, double[] weights, long[] nused)
```

- The arguments are C's, in C's order, with `Spreader` for C's `spread` and `params` as in `rebin`.
- `nused` is an array of one `long`, which C's pointer to an `int64_t` becomes, since the count is carried from call to call.
- With a null `in` no data is added, and `spread` and the input bounds are unused and may be null.
  RebinEnd still normalises, but RebinInit does nothing: C's prologue says that it zeroes the arrays, but its code does that only when there is input (`mapping.c:12493` and `12731`), and Rust does the same.
  Java follows the code, its Javadoc says so, and the disagreement goes in `docs/c-library-bugs.md` with a reproducer.
- `weights` and `nused` may be null where C allows it: with NoNorm, or with a null `in`, when nothing is normalised.
- What C does to the output after an error, zeroing or normalising it, Java does too.
- The generic `rebinSeq` takes `Object` arrays and a `Number` bad value, as `rebin` does.

`RebinFlags` is a public class with a public constructor, every flag false, and a `set` and `get` for each: `RebinInit`, `RebinEnd`, `UseBad`, `UseVar`, `GenVar`, `VarWgt`, `DisVar`, `NoNorm`, `ParWgt` and `ConserveFlux`.
`getFlagsInt()` gives C's combined value, as in `ResampleFlags`.
C reads the constant weight of `AST__PARWGT` from the front of `params`, which a `Spreader` does not expose, so `RebinFlags` holds it: `setInputWeight(double)` and `getInputWeight()`, 1 unless set, used only with ParWgt.

`Rebin` and `RebinSpreaders` already mark the places where C tests these flags.
Those places get the real tests, so `rebin` and `rebinSeq` share one implementation, as in C.
`rebin` must give the same bits as before, and no measurable loss of speed.

## The functions that become public

| Class | Methods |
| --- | --- |
| `Mapping` | `removeRegions` |
| `Frame` | `matchAxes`, `axNorm`, `normPoints` |
| `SkyFrame` | `skyOffsetMap` |
| `FrameSet` | `addVariant`, `mirrorVariants` |
| `PolyMap` | `polyCoeffs`, and `polyTran`, which `ChebyMap` overrides |
| `Escapes` | `strip`, as `stripEscapes` |
| `Region` | `pointInRegion` |
| `FitsChan` | `emptyFits`, `readFits`, `writeFits`, `setFitsK`, `setFitsU`, `setFitsCM`, and `getFitsF`, `getFitsI`, `getFitsK`, `getFitsL`, `getFitsS`, `getFitsCN`, `getFitsCF`, `getFitsCI` |

- A FITS getter returns null when the keyword is absent, where C returns zero, and a null name reads the current card.
- `setFitsK` keeps its name: an overload `setFits(String, long, ...)` would change which method existing calls with a `long` reach.
- `normPoints` takes jniast's form for sets of points, as `tranP` does: `normPoints(int npoint, int ncoordIn, double[][] in, boolean contig, int ncoordOut)`.
- Each gets full Javadoc and checks its arguments: a null or short array gives an `AstException` or `NullPointerException` by the rule its class's public methods already follow, and never an `ArrayIndexOutOfBoundsException`.
- `polyTran` returns null when the fit misses `maxacc`; a ChebyMap takes null bounds, meaning its own box, and a PolyMap refuses them.
  The ChebyMap Javadoc that says `astPolyTran` is not public is corrected.
- The variant attributes stay reachable through `getC("Variant")`, `set("Variant=...")` and `getC("AllVariants")`.

## What is left out

| C | Why |
| --- | --- |
| Unsigned and `long double` versions | Java has no such types |
| The 8-byte interfaces (`astRebinSeq8<X>` and others) | a Java array has fewer than 2^31 elements |
| Object handles, memory and status functions, and those that handle C strings | the Java runtime does their work |
| `astGetGrfContext`, `astGrfPush`, `astGrfPop`, `astGrfSet` | `Plot.setGrf` takes an object |
| `astTuneC` | the delimiters it changes are constants here, as in Rust; changing them needs global mutable state |

## Tests

- **Translated**: every test in `deferred/rust-tests.txt` that waits only for one of these functions, and the blocks of C's `testrebinseq.c`, `testregions.c`, `testhuge.c`, `testmatrixinv.c`, `testresample.c`, `testcmpframe.c`, `testregionhardening.c` and `testfitschan.c` that use them.
  A test that also needs Moc, StcsChan or Plot3D stays deferred, with its reason corrected.
- **C's values**: the captures in Rust's `rebinseq`, `region_disc`, `region_ellipsepars`, `region_convex`, `region_outline` and `tran_grid` oracle tests, converted to JSON as earlier ones were.
  Those of `rebin` and `rebinseq` include `byte`.
- **New probes** where no capture exists: `rebinSeq` with a null `in` and RebinInit, `circlePars`, `getRegionMesh` with both values of `surface`, `quadApprox` where C returns zero, `hasAttribute` over every class, and `showFits`, each run on the pinned C library and kept with its recipe.
- **Regression**: the existing `rebin` tests pass unchanged, and `rebin`'s time is measured before and after.
- **API**: `RebinFlags` goes in `astjava-api.txt` and every new member of a jniast class in `jniast-api-additions.txt`, so `JniastApiTest` checks both.
- `mvn verify` passes on JDK 21, and the tests on JDK 27.

## Documents

- A report, `docs/reports/2026-12-25-phase21-report.md`.
- `docs/rust-c-differences.md` and `docs/c-library-bugs.md` for what the port finds.
- `README.md`, where it says what the library lacks.

## Order and size

One branch, `u/timj/phase21-functions`, and one pull request:

1. the ported functions made public, with `hasAttribute`, `getRegionFrameSet`, `showFits`, `bBuf` and `eBuf`;
2. the Region functions: disc, mesh, `circlePars` and `ellipsePars`;
3. Polygon's `downsize`, `convex` and `outline`;
4. `quadApprox`;
5. `rebinSeq` and `RebinFlags`;
6. the report.

## Left to the builder

- Private class structure, such as whether Polygon's pixel code gets a class of its own.
- How the typed variants share code, so long as `long` values are not compared as `double`.
- The text of the Javadoc, drawn from C's prologues.
