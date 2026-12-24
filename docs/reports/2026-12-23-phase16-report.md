# Pure-Java AST: phase 16 report

## Summary

Phase 16 brought the port up to date with the C library and the Rust port in everything but YamlChan, which has a phase of its own, following the plan [`2026-12-23-pure-java-ast-phase16-sync.md`](../superpowers/plans/2026-12-23-pure-java-ast-phase16-sync.md) and its design [`2026-12-23-pure-java-ast-phase16-sync-design.md`](../superpowers/specs/2026-12-23-pure-java-ast-phase16-sync-design.md).
The references moved: C from `25a8d20c` to `68ece4ad`, Rust from `f152fb0f` to `5b504981`, the commit that pins `68ece4ad`.
[`2026-12-23-phase16-survey.md`](2026-12-23-phase16-survey.md) gives the outcome of every upstream commit between the pins.
The one wide change is that an infinite coordinate is a number, as it is in C: only the bad value and a NaN are bad, and a result that is a NaN is made bad where it is computed.
No public API was added.
`mvn verify` passes on JDK 21 with 6,120 tests, which pass on the JDK 27 runtime too.
Java 8 and x86-64 have not been run; CI covers both once the branch is pushed.

## What was done

| Task | Commit | What |
| --- | --- | --- |
| 1 | Move the reference pins to C 68ece4ad and Rust 5b504981 | The survey, the fixture counts and the converted tables |
| 2 | Keep the ends of a ChebyMap's box inside it | Rounding no longer puts an end of the box outside it; positions beyond the allowance still are |
| 3 | Name the test for a bad or non-finite value; Take an infinite value to be a number in the linear Mappings | `isBad` tests a coordinate, `isBadOrNonFinite` a value that defines a Mapping |
| 4 | Take an infinite value to be a number in every Mapping | The nonlinear Mappings, against `InfinityOracleTest` |
| 5 | Follow C for infinities in Regions, Frames and FITS | `SkyAxis.axisIn` returns for an infinite angle, where C never does |
| 6 | Keep the KeyMap of associated data an Object carries | Read, copied, cast and written, with no public accessor |
| 7 | Follow C's two Plot fixes | An empty numerical label, and a tangent with one bad component |
| 8 | Read on past a line that ends in a byte that is not UTF-8; Report a Begin item that holds an Object as C does | The first is a bug of Java's own, which joined such a line to the next |
| 9 | Check merges, dumps and messages against C 68ece4ad | Java already agreed with C in every case |
| 10 | Test Objects and shared tables across threads | Nine tests; each was seen to fail with what it guards broken |

## Threads

An Object may pass from one thread to another, but no two threads may use it at once.
`ThreadsTest` holds what Objects and threads share: class initialisers, in new JVMs whose eight threads each make the first use of a different class; the tables a header read uses; Objects and copies whose threads have ended; and the values kept for a thread, after a simplification, a read, a transformation or a grid that failed in it.
No fault was found in the library.

## Speed

Against the classes before Task 4, no bulk transformation of a nonlinear Mapping is more than 5% slower but for GrismMap's forward one, which is 11 to 17% slower, about 1.1 ns a point, for the test of its result for a NaN.
PcdMap's forward transformation is about three times as fast.
Transformations of one point, up to 21% slower in a single run, were not measured again.

## C library bugs

`docs/c-library-bugs.md` loses three entries, whose bugs upstream fixed and Java now follows: an `IsA` or `End` item that holds an Object, a `Begin` item that does, and the bounding box of an empty label.
It gains three: `SkyAxis` `AxisIn` never returns for an infinite angle, a PolyMap's iterative inverse gives minus infinity for a bad target, and a linear fit whose error is NaN is accepted.
The entry for `IsMapLinear` now also covers an output range that is infinite.
Every reproducer was run against the sanitiser build of `68ece4ad`, and shows its bug there.
None of the open entries has been sent upstream by this work.

## Notes

- `plot_frame_methods_probe.out`'s `time_unit_h_iso` rows depend on the time the probe runs, so its rerun differs there and the committed output was kept; the other probes rerun by `tools/probes.sh` give their committed output.
- `deferred/rust-tests.txt` has the new Rust tests that are not translated, but for those of YamlChan, which are for its phase.

## What waits for YamlChan

- `astMtrGet`'s null result for a matrix that does not exist, `astFrameChain`'s use of each Mapping's own direction, and `astMtrEuler`.
- Rust's limits on the nesting and number of Mappings a YAML document may build, with their tests.
- The 99 native fixtures under `ast_tester/fixtures/yaml` are read already; the documents beside them are not.

## The review of the branch

A review of the whole branch found nothing critical and two things that were fixed.

- A PolyMap's iterative inverse of an infinite target gave an infinity of the wrong sign, or left the other axes good, where C gives NaN on every axis; it is now bad on every axis.
- `tranGrid`, `resample` and `rebin` with a tolerance took every position to be NaN where the Mapping overflows inside the grid, as C does; a linear fit whose error is NaN is now refused.

Two minor points are left: `transformNanProtocol`, which only tests use, does not always equal `transform` for some spherical Mappings and a CmpFrame that holds a Region, and GrismMap's forward transformation is 11 to 17% slower.

## Rulings

- Task 1: Rust's C-captured tables come in through CasesToJson as oracle/<x>.json, not as new probes/*.c — that is how every such table is held here — costs a rename if a probe source is wanted beside them.
- Task 2: refit_copy_inverse forward rows 0 and 2 join row 1 on oracle-rows.txt — the fix turns them from bad into values, and only C's contracting build differs from Java — a real difference there would be hidden only if it also matched the uncontracted build.
- Task 3: InfinityOracleTest reads oracle/infinity.json made by CasesToJson, not a new probe .c/.out pair — as ruled in Task 1 — a rename if a probe source is wanted.
- Task 3: the Region tests' lists of differences from C were narrowed here, not in Task 5 — their expectations changed with the ZoomMap kernel, and every difference left comes from a NaN being bad — a real Region difference hidden as a NaN one would need the probe text to say nan too.
- Task 3: LutMap's NaN index (an infinite input to a table starting at infinity) is bad, as C's clamp gives, where Rust's cast gives entry 0 for nearest-neighbour — C is the reference and Rust does not note the difference — one odd case.
- Task 3: quadApprox cases of the infinity oracle are not used — Java has no astQuadApprox — none.
- Task 4: SpecMap keeps an infinite result (e.g. an infinite energy to frequency), as C does, where Rust's last pass makes any non-finite result bad — Rust's infinity change did not reach specmap.rs, so it reads as an omission, not a departure — if wrong, an infinite SpecMap output should be bad.
- Task 4: PolyTran no longer makes infinite sampled values bad — neither C's default nor Rust does — if wrong, a fit over a source giving infinities could differ.
- Task 4: grism, sph, sla and wcs rows of the infinity table compare to within the repo's libm rounding, all others and every zero, infinity and bad value bit for bit — Java's maths library is not C's and differs by architecture — cost if wrong: a last-digit change in those rows is not seen.
- Task 4: GrismMapTest.infiniteInputIsBad deleted, not edited — it pinned the old rule and InfinityOracleTest has C's values for both directions.
- Task 5: SkyAxis.axisIn returns false for any angle outside the interval that a turn does not change, finite ones of 1e17 and more too, where Rust guards infinities only and C never returns — a hang has no answer to match — if wrong, only a caller relying on a hang is affected.
- Task 5: IsMapLinear's infinite range taken as zero width is followed as C and pinned in FitsIsMapLinearTest, but not entered in docs/c-library-bugs.md, as the C function is static and Rust's quirks file has it — if wrong, one bug is missing from our list.
- Task 5: new probe region_infinite_point_probe (22 Regions, 13 positions) rather than only translating Rust's Interval case — Rust's test holds only Intervals — no cost.
- Task 4: GrismMap's forward kernel is 11 to 17% slower than before the sync (about 1.1 ns a point, 7.5 to 8.6 ns), accepted: it is the test of the result for NaN, and moving the constants into locals did not change it — if wrong, a rarely used Mapping is slightly slower.
- Task 6: a KeyMap on the PointSet of a Region is dropped where C keeps it, documented and pinned, since Java's Region holds bare coordinates — if wrong, only a hand-edited dump loses it.
- Task 6: the converted probe has 27 cases, not the plan's 24; my own probe assoc_keymap_probe covers casts, Axis, PointSet and Table — no cost.
- Task 7: Rust's forwarding tests are not translated, as Java's Plot inherits FrameSet's methods; its own methods are tested (one new test, the rest existed) — no cost.
- Task 7: MocChan's new test is not applicable (no MocChan in Java); testunit.c's ten powers are tested in UnitsTest — no cost.
- Task 7: the empty-label reproducer became the probe plot_empty_label_probe rather than being deleted, as its log is the test's expected value — no cost.
- Task 8: the Latin-1 test found a Java bug (a line ending in such a byte was joined to the next), fixed in its own commit; the start of a character that text ends in, cut by a line end, now stays on its line, as C's bytes do, where a test pinned a line of its own — if wrong, only undecodable text is affected.
- Task 9: the cases beyond merge_rules are in a probe of my own, mapping_state_probe; every item already agreed with C, so no main source changed and no test was seen to fail first — if wrong, nothing.
- Task 10: anErrorInAPooledThread.. is four tests, one per operation, with a grid added since the escape flag is kept for a thread; the stale-registry check looks at IntraRegistry.lookup, as every Channel read sets its own registry and would hide it — if wrong, nothing.
- After the review: PolyMap's iterative inverse carries a NaN as C does and makes it bad at the end, where Rust makes it bad at every step — an infinite target is then bad on every axis, C's NaN — if wrong, Java differs from Rust for infinite targets alone.
- After the review: the reviewer's Minor 2 (grids with a tolerance give NaN on overflow) was raised to Important, and a linear fit whose error is NaN is refused, where C and Rust accept it — C's result copies one input pixel over the whole output — if wrong, linearApprox returns null where C returns NaN coefficients.
- After the review: IsMapLinear's infinite range is now in docs/c-library-bugs.md, in the entry for that function, reversing Task 5's ruling, but with no reproducer of its own — if wrong, one program to write.
- After the review: a NaN made bad in one stage is seen as bad by the next stage, where C carries it on as NaN — this is the design's rule and Rust's — if wrong, a compound Mapping gives bad or a value where C gives NaN.
- After the review: MathMap overflow and SlaMap J2000H stay as documented before this phase — not changed by the sync — if wrong, old differences remain.
- After the review: last-bit differences of the maths functions at singular points stay — Java's Math and the C library's differ there — if wrong, a different large number or sign at a pole.
- After the review: SkyAxis's reduction of a huge finite angle (1e15 and up) can in effect never return, as in C and before this phase; only the infinite angle is handled — if wrong, such an input hangs the caller.
- After the review: SplineMap's inverse of one point can depend on the others in the call, as in C and its oracle — if wrong, results vary with batching.
- After the review: YamlChan, C commits after the pin and starjava's jar are outside this phase — if wrong, work to schedule.
- After the review: Java 8 and x86-64 are left to CI, which runs once the branch is pushed — if wrong, a last-bit failure shows there first.
- After the review: the reviewer did not run the lint checks, ThreadsTest or the Plot fixes; mvn verify and the commit hooks run them here — if wrong, nothing.
- After the review: an associated KeyMap through XmlChan and FitsChan was not examined by the reviewer; AssocKeyMapTest covers it — if wrong, an association lost in a dump.
- After the review: the speed figures were not measured again by the reviewer nor after the fix pass — GrismMap forward is 11 to 17% slower, the rest within 5% — if wrong, a slower inverse PolyMap.
