# Phase 9: rulings

These are the decisions made while executing the phase 9 plan ([`2026-11-20-pure-java-ast-phase9-mappings.md`](../superpowers/plans/2026-11-20-pure-java-ast-phase9-mappings.md)) where the plan was wrong, unclear or silent, or where the port departs from Rust, C or jniast or keeps a C quirk.
They are copied from the plan's Shared Design (the rulings made when the plan was written), from the execution ledger (the controller's rulings) and from each task's report (the implementer's rulings), grouped by task; within a task the implementer's come first, in the order of the report, fix rounds included, then the controller's, in the order they were made.
Each ruling gives what was decided, why, and what it costs if wrong; the plan's rulings state what and why, and the cost here is added from what the tasks found.
A later ruling can reverse or amend an earlier one; a ruling that a later one replaced carries a bracketed note saying so.
There are 95 rulings: 9 from the plan, 3 by the controller before Task 1, 53 by the implementers of Tasks 1 to 4, 11 by the controller during Tasks 1 to 4, 8 by the implementer of Task 5 and 1 by the controller, and 10 in the final fix pass after the review of the whole branch, 5 by the controller and 5 by the implementer.
Commits are cited by subject.
The phase report is [`2026-11-20-phase9-report.md`](2026-11-20-phase9-report.md).

## Plan: Shared Design

### The API rule

- Ruling: the public API of a class that is in AST but not in jniast is what jniast's generator (`JMaker.pm`) would make from the C prologue, and nothing else (constructor arguments in C order without `options`, `astFoo` as `foo`, out-parameter arrays the caller sizes from the object returned, attributes as typed `get`/`set` pairs, constants on the class whose header defines them), checked by `src/test/resources/astjava-api.txt` and `JniastApiTest` — the spec asks for such classes to follow jniast's conventions, and jniast's classes are the generator's output — cost if wrong: a later phase's class may need a member the rule does not give, which would then need its own ruling. [amended before Task 1: written into the spec as a settled decision, not marked for the user to confirm]
- Ruling: `XphMap` is package-private, as C's constructor is protected, and no public member is added to a jniast class in this phase — the API rule — cost if wrong: Moc (phase 9c) reaches XphMap from inside the package, so none.

### Where the code goes

- Ruling: `ChebyMap extends PolyMap`, as C's structure and vtab do, with the ChebyMap branch of `polymap.c`'s `MapMerge` in `PolyMap.java`; the per-input scaling comes from `chebymap.c`, not from Rust's composition — C's layout, and the user's answer at plan review — cost if wrong: none (user decision).
- Ruling: Java's `isA` for ChebyMap follows what C prints (`astIsAPolyMap` and the dump's `IsA` lines), since `astMAKE_ISA(ChebyMap,Mapping)` names Mapping — C's behaviour is the reference, not its macro — cost if wrong: none; Task 3's probe shows `astIsAPolyMap` of a ChebyMap is 1.

### Taken from C rather than Rust

- Ruling: constructors check their arguments as C's do, with C's status and message, and a null array or Frame is a `NullPointerException` naming the argument, as phase 6 ruled for jniast arguments — C is the reference for jniast's users — cost if wrong: an exception type or order where both a size and an array are wrong.
- Ruling: copy and share follow C; NormMap copies its Frame at construction — the plan's reading of `astInitNormMap_` — cost if wrong: a caller's change to the Frame does or does not reach the NormMap. [amended in Task 1: `astInitNormMap_` clones the Frame, so NormMap shares it]
- Ruling: loaders follow C where C's result is usable and raise `AST__LDERR` where C would store a null and fail later (H9) — an error is better than a plausible wrong value — cost if wrong: a dump C reads (and mis-transforms) does not load.
- Ruling: attribute setters clear `IsSimple` where C's do (SplineMap's InvNiter, InvTol and OutUnit, and PolyMap's attributes on a ChebyMap) — C's `astMAKE_SET1` and clearers — cost if wrong: a simplified record survives a change, or is discarded needlessly.

### Gates and deferred lists

- Ruling: each Rust test file of these classes becomes a Java test class, the `xphmap_oracle` and `spline_inverse_oracle` cases are converted with `CasesToJson`, the tests of other Rust files that name these classes go into the existing Java classes for those files, and each task removes from the deferred lists only the entries whose missing classes it adds — the convention of phases 1 to 8 — cost if wrong: none.

## Before Task 1

### Controller

- Ruling: ChebyMap extends PolyMap — the user confirmed "ChebyMap is a PolyMap" at plan review; the probe still records C's `astIsAPolyMap` and dump lines — cost if wrong: none (user decision).
- Ruling: C bugs found go in `docs/c-library-bugs.md` with a reproducer (CLAUDE.md rule), not in a private report — the user's instruction — cost if wrong: none.
- Ruling: the API rule goes into the spec as a settled decision, not marked "to confirm" — the user approved the plan ("looks good") after being asked about the API rule specifically — cost if wrong: one sentence in the spec.

## Task 1: The API rule, NormMap and UnitNormMap

### Implementer

- Ruling: NormMap holds (shares, `markShared`) the Frame it is given, as `astInitNormMap_` calls `astClone`; the plan's "Taken from C" item 2 says NormMap copies its Frame, but normmap.c clones it (only `Copy` copies) — C wins, and `ObjectIdOracleTest` case `normmap` (the Frame's ID kept in C's dump) confirms it — cost if wrong: a caller's later change to the Frame changes the NormMap.
- Ruling: UnitNormMap's `MakeMergedMap` compares centres and WinMap scales with unitnormmap.c's own `EQUAL` macro (1.0E9 epsilons, floor `DBL_MIN`), not `astEQUAL` as Rust does, while `Equal` uses `astEQUAL`; probe cases `unm_simplify_near_centres` and `unm_simplify_win_near_unit` show C merging where Rust would not; recorded in `docs/rust-c-differences.md` — cost if wrong: none, C shown.
- Ruling: a bad centre makes every UnitNormMap output bad (Rust; what C's code means), where C's bad-centre branch indexes `ptr_out[point][coord_out]` and overruns (C bug, new entry and reproducer) — cost if wrong: none for valid memory behaviour.
- Ruling: non-finite inputs, norms and centre values count as bad in UnitNormMap (Java's `isBad`, as Rust and the existing "Infinite input coordinates" entry), where C tests only `AST__BAD` — cost if wrong: infinite inputs give bad where C gives NaN.
- Ruling: NormMap gives a NaN input to the Frame as `AST__BAD` (what C receives for bad) and returns a NaN the Frame gives as `AST__BAD`; infinities pass to the Frame as in C — cost if wrong: none seen.
- Ruling: constructor checks follow the phase 1 rule: a null `centre` or `frame` is a `NullPointerException` naming it (C treats a NULL centre as all bad), a short centre `AST__DIMIN`, then `ncoord <= 0` is `AST__BADSM` with C's exact message "The centre must have at least one axis" (probe case `unm_error_no_axes`) — cost if wrong: the exception type for a null centre.
- Ruling: loaders raise `AST__LDERR` for a missing or non-Frame `Frame` item, for a NormMap whose Nin or Nout differ from its Frame's axes, and for a UnitNormMap whose Nout is not Nin+1 (H9: the pinned C stores them and fails or overruns later; PR #104 at `1d0714fb` adds similar checks with its own messages); a UnitNormMap with no inputs uses C's pinned message — cost if wrong: message text differs from PR #104's when the pin moves.
- Ruling: NormMap's `mapMerge` does not set the NormMap's Invert for the duration as C does (its two directions are the same, so it has no effect); UnitNormMap swaps and restores each neighbour's Invert exactly, where C leaves it set — cost if wrong: only `test("Invert")` afterwards.
- Ruling: an empty `mapSplit` selection gives no split (C's `astStore` of no indices gives NULL; oracle case `normmap_empty` is `None`) — cost if wrong: none.
- Ruling: `GetMappingType` compares class names, as C does, so a subclass of ShiftMap or WinMap would not merge — cost if wrong: none (no subclasses).
- Ruling: the committed probe output is from a Release build with default flags (which contracts multiply-adds), not the phase 8 build (unoptimised, so never contracting, identical to the unfused output); the second, unfused, output is committed so the cause of each listed row is shown, and `oracle-rows.txt` gains a `probes/<probe>/<case>` form that `TransformOracleTest`'s gates skip — cost if wrong: one more output file and a format extension to maintain.
- Ruling: Rust's `try_merge` tests (Rust-only API) are translated as simplifications of the pair in a CmpMap, which reach the same C merge — cost if wrong: none; the probe covers the same merges against C.
- Ruling: `test_mapping_bad.rs`, neither translated nor listed and naming NormMap, is translated as `MappingBadTest` with `oracle/mapping_bad.json` — cost if wrong: none.
- Ruling: the package-private centre accessor is `getCentre()` (PMD forbids a method named like the field); no NormMap Frame accessor is kept, as nothing needs it — cost if wrong: none.
- Ruling: the API rule is written into the spec as a settled decision, as the dispatch says the user approved it, not "for the user to confirm" as the plan's text has it — cost if wrong: one spec sentence.

#### Fix round 1

- Ruling: the probe-row registry is checked by reflection on the package-private `ROWS_PREFIX` (PMD forbids `setAccessible`) — cost if wrong: a later probe test must declare that field. [superseded in Task 3: `PROBE_ROW_TESTS` maps each probe name to its prefix directly, without reflection]

### Controller

- Ruling: keep both loader refusals (do not narrow NormMap's) and record them in `docs/rust-c-differences.md` with exactly what C does in each case — Java's `mapMerge` and `mapSplit` assume Nin = Nout = the Frame's axes, so accepting Nin greater than the axes would need its own unported handling; C stores the counts, Rust rederives them — cost if wrong: a hand-edited description that C transforms loads in C but not in Java.
- Ruling: Task 3 simplifies `PROBE_ROW_TESTS` to hold the prefixes directly when it registers `chebymap_probe`, since it touches the registry anyway — cost if wrong: one small test refactor.

## Task 2: XphMap

### Implementer

- Ruling: grid and facet indices are held in doubles, facet indices rounded towards zero (`trunc`), as the hardening PR (Starlink/ast #104 at `1d0714fb`) does, not in `int` as the pinned C nor `i64` as Rust — the pinned C's `int` conversion is undefined beyond `int` range (on AArch64 it saturates, transforming (3e9, 5e9) through XPHN order 1 to (4999999998, -2999999989)), and the PR's change keeps every in-range result — cost if wrong: positions beyond ±2^31 pixels differ from the pinned C build on this machine; recorded in `docs/rust-c-differences.md`, "XphMap positions far from the grid".
- Ruling: a NaN or infinite input makes both outputs bad (Java's `isBad`, as Rust and every Java Mapping), where C tests only `AST__BAD` and converts a NaN to `int` (undefined) — cost if wrong: none for finite inputs.
- Ruling: the loader refuses an order outside 0 to 27 and numbers of inputs or outputs other than 2 with `AST__LDERR`, using the hardening PR's messages, after the pinned C's Type check (`AST__OPT` first, where the PR checks the order before reading the Type) — the pinned C stores them and then shifts by an undefined amount, overflows `9*nppf`, or reads and writes beyond the coordinate arrays (H9), as Task 1 ruled for NormMap and UnitNormMap — cost if wrong: dumps the pinned C would load (and mis-transform) are refused.
- Ruling: `mapMerge` restores each Invert attribute as it was, set or unset, where C's `astSetInvert` leaves both set — the phase 2 convention used by every Java merge — cost if wrong: only `test("Invert")` differs afterwards.
- Ruling: `mapMerge` uses `astEqual` on the list's shared objects as C does, not Rust's clones; one XphMap appearing twice does not falsely cancel, since C's `astInitCmpMap` copies a repeated component and `SeparateMappings` (Java `MergeList.separate`) gives each later place a copy (probe cases `same_object_twice` and `same_object_then_inverse`) — cost if wrong: none observed.
- Ruling: `NativeClassesTest` uses Moc where it used XphMap as the example of a class the library cannot load — the test's point is an absent class — cost if wrong: none.

### Controller

- Ruling: the truncation that accepts positions up to a facet off the grid goes in `docs/c-library-bugs.md` as a probable C bug with a reproducer, and Java keeps C's behaviour (the oracle agrees) — the user's rule is to track every C bug found, and PR #104 keeps `trunc`, so it is not a hardening item — cost if wrong: one entry the user may reclassify as intended (a comment at `1d0714fb` says Moc relies on it).
- Ruling: the loader keeps the pinned C's check order (Type first, `AST__OPT`), with the docs and report corrected to say so — the pinned C is the reference, and the PR differs only when both are bad — cost if wrong: a different status for a doubly corrupt dump.

## Task 3: ChebyMap

### Implementer

- Ruling: Java `isA` is `instanceof`, so a ChebyMap is a PolyMap — the probe shows C's `astIsAPolyMap` of a ChebyMap is 1 (its vtab parent is PolyMap's) and its dump has `IsA PolyMap`, although `astMAKE_ISA(ChebyMap,Mapping)` names Mapping — cost if wrong: none (user ruling, C agrees).
- Ruling: `ChebyMap.equalTo` finds a ChebyMap equal to a PolyMap of the same coefficients, and `MapMerge` therefore cancels them, as C does; recorded as a C bug with reproducer `chebymap_polymap_cancel` (present at `3d3f255f` and `1d0714fb`) and in `docs/rust-c-differences.md` — C wins over correctness by the project rule — cost if wrong: a ChebyMap and PolyMap pair simplifies to a UnitMap in Java too.
- Ruling: `chebyDomain` throws the error MapBox reports (`AST__MTRMT` for a bad coefficient), as C does, although C's prologue says bad bounds and no error; Rust returns bad — cost if wrong: an exception where a caller reading the prologue expects bad values.
- Ruling: the input box is kept only with forward coefficients (C), not always (Rust); a ChebyMap of no inputs or outputs, and longer bounds arrays, are accepted (C); a used null bounds array is a `NullPointerException` naming it and a short one `AST__DIMIN` (jniast convention), checked after PolyMap's coefficient checks — cost if wrong: the error order when both a coefficient and a bounds array are wrong.
- Ruling: Rust tests that assert Rust-only refusals are translated to C's behaviour (`chebymap_nin_zero_rejected` and `nout_zero_rejected` become `...Accepted`, `chebymap_bad_bounds_len_rejected` checks `AST__DIMIN` for a short array and acceptance of a longer one, `chebymap_inverse_without_bounds_rejected` checks `NullPointerException`), and `try_merge` tests become simplifications of the pair in a CmpMap — cost if wrong: none; the probe gives C's behaviour.
- Ruling: the loader follows C exactly (no scales means an ordinary polynomial, an incomplete set is `AST__OBJIN` with C's message, items of a transformation without coefficients are unread); no H9 refusal is needed, since C's result is usable — cost if wrong: none seen.
- Ruling: PolyMap's dump writes the held IterInverse value when set (C's `GetIterInverse` there is the non-virtual one), so a ChebyMap with IterInverse set dumps `IterInv = 1` — cost if wrong: none for PolyMap, whose virtual and held values agree when set.
- Ruling: `isMonomial()` is false for every ChebyMap, so its transformations are evaluated point by point; PolyMap's block path gives the same values — cost if wrong: speed only.
- Ruling: `oracle-rows.txt` probe entries gain the `other` kind, since contraction changes fitted coefficients, dumps, domains and rates, which are not transformed points — cost if wrong: one more form to maintain; the parser refuses it outside `probes/`.
- Ruling: the probe's error lines naming the C routine below the first message (`!  AST: Error in routine ...`) are dropped by the test with the `!! ` lines — cost if wrong: none; they name C source lines.
- Ruling: `TransformOracleTest`'s `tnx-cheb` comment (from Rust) said its inverse is bad because it builds a ChebyMap; the fixture holds no ChebyMap (C makes a TPN WcsMap) and C's recorded inverse values are finite but recover no pixel; the comment now says that, and the round-trip exclusion is unchanged — cost if wrong: a comment.
- Ruling: `EqualTest`'s two ChebyMap tests take C's answers from `chebymap_probe` (case `equal_rust`) rather than regenerating `equal_probe` — cost if wrong: none.
- Ruling: the Rust tests' tolerances are kept where they compare with exact values (`NumericRateTest`, `ChebyMapTest`); every value Java computes against C is compared exactly in `ChebyMapProbeTest` — cost if wrong: none.

#### Fix round 1

- Ruling: `chebyDomain` on an inverted ChebyMap with different numbers of inputs and outputs gives the box C chooses with that box's own number of axes, not C's out-of-bounds result — cost if wrong: none for equal counts or an uninverted ChebyMap, where C agrees.
- Ruling: Java's SIP writer passes over a ChebyMap, as Rust does, so such a FrameSet is not written as FITS-WCS, where C writes a header that does not describe it — cost if wrong: a FrameSet C writes, wrongly, is not written.

### Controller

- Ruling: `chebyDomain` returns the box C selects with that box's own axis count (the count at creation, as Rust), with a `docs/c-library-bugs.md` entry and reproducer, a `docs/rust-c-differences.md` entry and a test with Nin ≠ Nout in both directions — C reads and writes beyond its arrays, which cannot be copied — cost if wrong: Java returns full boxes where C returns garbage.
- Ruling: Java's SIP writer does not take a ChebyMap (follows Rust), recorded as a C bug and a `docs/rust-c-differences.md` entry, while the ChebyMap and inverted-PolyMap cancellation stays "Java follows C", since it is a simplification result (precedent `WinDiagMat`, phase 2) and is flagged to the user — C writes a FITS header describing a different distortion, which other software would read as true, so writing none is the honest failure — cost if wrong: Java gives no SIP header where C gives a wrong one.

## Task 4: SplineMap

### Implementer

- Ruling: the constructor takes SciPy's coefficient order (C's public and internal `astSplineMap`), so every Rust test built with `SplineMap::new` (CMLIB order) is translated with transposed coefficients, and Rust's `scipy_and_cmlib_constructors_agree` becomes "the coefficients `splineCoeffs` gives back build an equal SplineMap, and the transposed values a different one" — no CMLIB-order constructor exists in C's C API or jniast — cost if wrong: one translated test.
- Ruling: `splineKnots` and `splineCoeffs` take any axis other than 1 as the second, as C does (probe case `knots_coeffs`); Rust's `coeffs_ignore_invert_and_check_the_axis` (`AST__AXIIN` for 0 and 3) is translated to C's behaviour — cost if wrong: a caller passing 0 or 3 gets data, not an error.
- Ruling: the constructor checks C's sizes, then PR #104's overflow check, then null (`NullPointerException`) and length (`AST__DIMIN`, jniast convention), then C's knot checks — the array lengths depend on valid sizes — cost if wrong: the error chosen when both sizes and arrays are wrong.
- Ruling: the loader refuses Nin or Nout other than 2 (`AST__LDERR`) and bad orders, counts and knots (`AST__ATTIN`, `astLoadSplineMap: ...`) with PR #104's statuses and messages, where the pinned C stores them and later transforms out of bounds (the XphMap precedent of following the PR) — cost if wrong: a corrupt dump the pinned C would load (then misbehave on) is refused.
- Ruling: Java gives `AST__BAD` exactly where the pinned C would index outside its arrays (Y outside the range a non-clamped knot vector covers, a NaN Y, and a NaN X in `Dbvalu` for k > 1), matching what the pinned C gives along X for the same position — cost if wrong: with OutUnit set and a non-clamped Y knot vector, Java gives bad where the hardened C gives the input. [superseded in fix round 1: the pinned C does not give bad along X there, and Java follows PR #104's range test on both axes]
- Ruling: the pinned C's quirk that a spline with a single knot interval along Y is bad on its upper Y limit is kept (Rust and Rust's test agree; PR #104 changes it) — cost if wrong: one edge line per such spline, to change when the pin moves. [superseded in the final fix pass: `Db2val` is PR #104's as written, which gives the value there]
- Ruling: `MapMerge` follows C exactly, including setting attributes back with `setInvert` (unset becomes set) and leaving the nominated SplineMap with the list's Invert value when it cancels, as the probe records C's `astTest` — cost if wrong: Java mutates a caller's SplineMap as C does. [superseded in fix round 1: the merge uses `swapInvert` and `restoreInvert`, as PolyMap does, and only a cancelled nominee keeps C's change; superseded again in the final fix pass: the cancelled nominee is set back too]
- Ruling: a NaN or infinite user input is bad and a NaN output is bad (the Mapping contract), while the iterative inverse's internal values use C's `!= AST__BAD` tests, so its bookkeeping (and the clamp of converged points on later iterations) is C's — cost if wrong: none seen; Java differs from C only for non-finite inputs, where C reads out of bounds or returns NaN.
- Ruling: `Dbvalu` is C's generic version, not Rust's per-order specialisation — the quirks entry says the bits are the same — cost if wrong: speed.
- Ruling: `Dbvalu`'s `AST__INTER` check for `k < 1 || n < k || ideriv < 0` is kept, though the constructor and loader make it unreachable — cost if wrong: none.
- Ruling: Rust tests' tolerances are kept where they compare with exact analytic values (`SplineMapTest`), and `testsplinemap_c.c`'s tolerances (1e-11, 1e-6, 1e-12) where they come from C; every value Java computes against C is compared exactly in `SplineMapProbeTest` and `forwardAndInverseMatchTheCLibraryBitForBit` — cost if wrong: none.
- Ruling: the four `FitsChanWcsWriteTest` lsst2 tests keep Rust's assertions (count and keyword membership), and their C values are checked exactly (full keyword lists) by the probe cases `fits_lsst2_*` — cost if wrong: none.
- Ruling: `NativeClassesTest` uses `Table`, absent after phase 9, in place of SplineMap — cost if wrong: none.

#### Fix round 1

- Ruling: where the pinned C is well defined but PR #104 changes the result (the single-interval upper Y limit), Java keeps the pinned C; where the pinned C overruns or combines bad values, Java gives PR #104's result; each such row is named in the test — the controller's ruling applied row by row — cost if wrong: the named rows. [amended in Task 5: the step-back of PR #104's `Dbvalu` also replaces one well-defined pinned result, for an order-1 spline whose covered range along X has zero width] [superseded in the final fix pass: `Db2val` and `Dbvalu` are PR #104's as written, so no row keeps the pinned C's value]
- Ruling: PR #104's values come from a library built here with `-ffp-contract=off` (Release, at `1d0714fb`), not from the existing sanitiser build, which contracts multiply-adds — cost if wrong: none; the PR-only rows are exact values.
- Ruling: a NaN input stays bad (the Mapping contract), where PR #104 gives the default (the NaN itself with OutUnit set) — cost if wrong: NaN inputs with OutUnit set.

### Controller

- Ruling: SplineMap's out-of-range handling follows PR #104 on both axes (its bad-column check and its basic-interval test in `Db2val` and `Dbvalu`), with expected values from the PR #104 build for rows where the pinned C reads out of bounds or gives garbage, recorded in `docs/rust-c-differences.md` — the XphMap precedent of following the PR where the pinned C misbehaves — cost if wrong: out-of-range rows change when the pin moves past PR #104 only if the PR changes again.
- Ruling: SplineMap's `MapMerge` uses `swapInvert` and `restoreInvert` as PolyMap does (a cancelled nominee keeps C's change), with the tests adjusted as `XphMapTest` does and the standard sentence in the entry — the project's convention since phase 2 — cost if wrong: `test("Invert")` differs from C after a merge. [amended in the final fix pass: the cancelled nominee is set back too]
- Ruling: one `docs/c-library-bugs.md` entry covers the cancelled-nominee Invert bug in PolyMap, DssMap and SplineMap, and their `docs/rust-c-differences.md` entries point to it — the user's rule is to track every C bug, and it is one pattern — cost if wrong: none.
- Ruling: the zero-width covered X range (`Dbvalu` divides 0 by 0, so `rate` gives infinity or NaN) is fixed in Task 5 by porting PR #104's `Dbvalu` step-back and testing the rate — a NaN or infinity from `rate` breaks the bad-value contract, and the ruling above already follows PR #104 there — cost if wrong: one small fixup.
- Ruling: Task 5 also makes the C quirk and C bug labels of the cancelled-nominee Invert entries consistent, and shows the MathMap comparison of the SIP entry in committed code — cost if wrong: none.

## Task 5: Sweep and report

### Implementer

- Ruling: `SplineMap.dbvalu` steps back from the upper limit as PR #104's `Dbvalu` does (`do { if (i == k - 1) return BAD; i--; } while (x == t[i])`), so a range covered along X of zero width gives bad values and rates, where the pinned C evaluates the interval of zero width (NaN and infinity for order 2, knots 0, 1, 1, 2) — the controller's ruling — cost if wrong: none for order 2, where the pinned C gives no usable value.
- Ruling: the same step-back makes an order-1 spline with knots 1, 1 bad at x = 1, where the pinned C gives its first coefficient, a defined value; the PR's behaviour is kept there too rather than keeping the pinned C's loop for order 1 alone, which neither C version has — cost if wrong: such a spline (every X knot equal) gives bad where the pinned C gives a value, until the pin moves past PR #104.
- Ruling: the zero-width case (`tran_zero_width_x`) runs against the pinned C as well as PR #104, not only against the PR, so the pinned C's NaN, infinite and coefficient values are committed and `pr104DiffersOnlyInTheNamedRows` checks that the two libraries differ in exactly the rows that take the PR's values — the pinned C reads within its arrays there — cost if wrong: none.
- Ruling: the PolyMap and DssMap entries of `docs/rust-c-differences.md` for the cancelled-nominee Invert defect are labelled **C bug**, as the SplineMap entry is and as `docs/c-library-bugs.md` lists them — cost if wrong: none.
- Ruling: `FitsSipIntWorldTest.aChebyMapIsNotWrittenAsSip` also writes the FrameSet with a MathMap of the same transformation, and the reproducer `chebymap_sip.c` prints C's result for it (`MathMap written 0 ncard 2 status 0`), so the claim of the entry and the Javadoc is in committed code — cost if wrong: none.
- Ruling: the three carried-over fixes are fixup commits of `Add SplineMap` (the step-back and the labels) and `Add ChebyMap` (the SIP comparison), the commits that added the code and entries they change — cost if wrong: none.
- Ruling: no `Sweep the deferred lists after phase 9` commit — Tasks 1 to 4 removed every deferred entry and deferral note naming this phase's classes, every Rust test naming them is translated or listed, and `mvn test -Dast.writeDeferred=true` changed nothing (phase 8's precedent) — cost if wrong: none.
- Ruling: three Rust tests that name this phase's classes are neither translated nor listed: `src/serial/object_text.rs::every_class_name_matches_the_class_its_dump_names`, `tests/test_mapmerge_audit.rs::no_checklist_is_orphaned` and `tests/test_simplify_regression.rs::drift_licence_lapses_outside_the_bound` (which names ChebyMap only in a neighbouring comment); they test the Rust port's own files and licences, and phases 7 and 8 left such meta-tests unlisted — cost if wrong: `rust-tests.txt` stays incomplete for Rust-only meta-tests until a checker exists.

### Controller

- Ruling: accept PR #104's bad for the order-1 all-equal-knots case — a spline covering zero width is degenerate, and a Java-only condition keeping the pinned value for order 1 alone exists in neither C version — cost if wrong: one degenerate input gives bad instead of a coefficient.

## Final fix pass

These follow the review of the whole branch.

### Controller

- Ruling: the cancelled nominee's Invert attribute is restored in `Mapping.cancelWithOppositeNeighbour` (PolyMap, ChebyMap, SplineMap) and in DssMap's merge — PR #104 does so for PolyMap, and the only effect of C's behaviour is to change a Mapping the caller holds (Rust's copies never show it); the `docs/c-library-bugs.md` entry keeps SplineMap and DssMap as open C bugs with Java's line updated; this supersedes the phase 2 and 5 rule that a cancelled nominee keeps C's change — cost if wrong: `test("Invert")` and `getInvert()` of a held Mapping after `simplify` differ from the pinned C.
- Ruling: `SplineMap.db2val` ports PR #104's `Db2val` as written along Y, with no mix of the pinned and the PR's searches — the reason of the order-1 ruling — cost if wrong: the rows of a single knot interval's upper Y limit take the PR's values now rather than when the pin moves.
- Ruling: one stated rule goes in the report and this file: Java follows the pinned C, except where it reads or writes out of bounds, gives arithmetic garbage, or changes a Mapping the caller holds; there Java follows PR #104 where the PR fixes it, and otherwise gives the corrected result and records the C bug — cost if wrong: none; it states what the rulings above do.
- Ruling: the review's minor findings that are false or misleading statements in committed text (the ChebyMap Javadoc's `polyTran`, the SIP writer's "not written", the report's runtime caveat, the spec's "C's names", the rulings file's missing ruling, the probe header's build list) enter the fix pass — cost if wrong: text-only fixups.
- Ruling: the 15-digit formatting of floating-point attributes (PolyMap TolInverse, SphMap PolarLong, Region FillFactor, WcsMap), where C uses 17 digits, predates phase 9 and is named as a follow-up in the report, not fixed — cost if wrong: `getC` of those attributes differs from C in the last digits until it is fixed.

### Implementer

- Ruling: the PolyMap, SplineMap and DssMap tests assert that each Mapping the caller holds is as it was, value and set-ness (the probe's C after-line replaced by its before-line), where PR #104 sets a cancelled PolyMap back but leaves its attribute set (its probe output is `after p 0 set 1 q 1 set 1`) — the phase 2 convention restores set-ness exactly — cost if wrong: `test("Invert")` differs from PR #104's.
- Ruling: `SplineMapProbeTest.PR104_ROWS` names exactly the rows where the PR's library differs from the pinned C's, and `pr104DiffersOnlyInTheNamedRows` asserts the two sets are equal; the `tran_open_knots_x` rows with OutUnit unset, where both give bad at y = 0.5 (the pinned C by chance), are dropped from it, since both libraries agree there — cost if wrong: none; the expected lines are the same.
- Ruling: the DssMap change is a fixup of `Leave the WinMap a DssMap merges with at the list's Invert value, as C`, the commit that made the merge leave the WinMap changed, which is in this branch's base and not on `main` — the coordinator's rule — cost if wrong: autosquash rewrites a commit shared with the earlier phase branches.
- Ruling: the search of the other Mapping classes for a merge that leaves a held Mapping changed found only cmpmap.c's `Equal` on a CmpMap whose two components are one object (recorded since phase 2, "A CmpMap comparison changes a shared component's Invert attribute", visible in `simplify/brad.simp`); it uses different code and changes a fixture's recorded result, so it is listed in the report, not changed — cost if wrong: Java still changes a held WcsMap's Invert there, as C does.
- Ruling: the ChebyMap Javadoc says that without inverse coefficients a ChebyMap has no inverse, and that C's `astPolyTran` is not part of its public interface, rather than pointing to the package-private `polyTran` — cost if wrong: none.
