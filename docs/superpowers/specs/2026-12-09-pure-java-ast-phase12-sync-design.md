# Phase 12: sync with upstream C and Rust — design

Move the reference submodules to current upstream and bring the Java port up to date with every change made there since the phase 10 pins, for the classes Java already has.

## Intent

Phase 10 synced Java with C at `51123135` and Rust at `c767069a`, and phase 11 ported Plot from that Rust.
Upstream has since merged five C pull requests that touch classes Java has (#101, #81, #126, #127, and the oracle tooling of #119 and #120), and Rust has synced to them in three steps (`f1473813`, `73965fec`, `8f08a9bd`) and fixed defects of its own.
Java should again give C's results, through Rust's code, for every class it has, so later phases start from a baseline where the three agree.

## Decisions already made

These are the user's.

- **Phase 10's approach applies again.**
  Both pins move once, to their final commits.
  The tests the move breaks go on the deferred lists, each with its reason, so the suite stays green.
  Later tasks each take one area and clear its entries.
  Phase 10's rulings still hold: hostile input follows Rust's goal, Java follows Rust where Rust deliberately departs from C (outside simplification), and simplification never changes away from C and Rust.
- **Only classes Java has.**
  StcsChan, Moc, YamlChan and the wcsdiff harness are out of scope, as are their fixes and fixtures.
- **starjava moves too**, to upstream `main`, since it has changed; jniast has not.

## The pins

| Submodule | From | To |
| --- | --- | --- |
| `reference/starlink-ast-rs` | `c767069a` | `dc75e748` (upstream `main` on 2026-12-09) |
| `reference/starlink-ast` | `51123135` | `8f08a9bd`, the commit Rust pins, which is also C's `main` |
| `reference/starjava` | `dd47cb4a` | `e3eab2b2` (upstream `main`; 19 commits, none in `jniast/`) |

## Where the change is

Recon on 2026-12-09.

- **C, `51123135..8f08a9bd`**, library sources outside StcsChan, Moc and YamlChan:
  - PR #101 (`f1473813`): `palPrec` no longer includes the frame bias (FK5 equinox and ecliptic conversions move by up to 23 mas); new `astEQUALREL` (`object.h.in`), so WinMap, ShiftMap, ZoomMap and MatrixMap compare terms with a relative tolerance and no 1e-12 floor; WinMap `MergeSeries` tracks the rounding of each shift and zeroes one within it, the `WinWin` cancel test, the `astInitWinMap` corner snap, and three removed snaps; MatrixMap `SameMatrix` and the protected `astMtrTranShift`; GrismMap gets an analytic `Rate`, `SameGrism` and a corrected `CanMerge`; FitsChan finds the grism scale from that rate and writes no grism axis when the rate is undefined or zero.
  - PR #81 (`73965fec`): ChebyMap gains its own bounded Newton iterative inverse (analytic Jacobian, affine seed, `astChebyDomain` reconstruction of bounds, `NiterInverse` default 10, `TolInverse` relative to each input's half-width); PolyMap's iterative inverse becomes protected virtual hooks, its attribute validation becomes errors (`IterInverse` without a forward transformation, non-positive or non-finite `TolInverse`, negative `NiterInverse`) while loaders treat such dumped values as unset, and a Jacobian column with no terms has a zero derivative; `astPolyTran` samples the caller's Mapping, accepts a descending ChebyMap box and refuses three or more axes with `AST__BADNI`; FitsChan writes no SIP for a FrameSet holding a ChebyMap.
  - PR #126: `astMask<X>` honours Closed on the boundary when masking the inside, and classifies the bounding box in chunks of `MASK_CHUNK` (262144) pixels without copying the array.
  - PR #127: Moc only (not applicable).
  - `ast.news` fragments under `newsfragments/` describe each user-visible change.
- **C tests**: new `testgrismmap.c`, `testwinmap.c`, `testchebyinverse.c`, `testmaskboundary.c`; extended `testchebymap.c`, `testpolymap.c`, `testpolymapinv.c`, `testslamap.c`, `testfitschan.c`, `testregionhardening.c`, `testthreads.c`.
  `testmocboundary.c`, `teststcschan.c`, `testyamlchan.c`, `testmoc.c` and `check_stcs_corpus.c` are not applicable.
- **Fixtures**, read by Java's tests straight from the submodule:
  - every oracle section gains a `# axes:` line (PR #120), which `OracleFile` must accept;
  - the transform-oracle checker (`check_transform_oracle.c`, `transform_oracle_util.c`) changed its rules (PR #101, #119): a per-axis absolute tolerance scaled to the values, equivalence of `.map` and `.simp` at every sampled row, the `equiv`/`values` override forms in `transform_oracle_overrides.txt`, the sampling domains in `transform_oracle_domains.txt`, and failure on a fixture with a transform but no section; `TransformOracleTest` must follow them;
  - `simplify_fixtures.oracle`, `framesets.oracle` and `headers.oracle` are regenerated, simplify fixtures are added and changed (the WinMap and GrismMap ones, `cap_cheby_consolidate.map`), and five grism headers are added under `wcsconv/inputs` with their expected files.
- **Rust, `c767069a..dc75e748`** (116 commits): the three syncs above plus StcsChan, the Moc boundary descent and the plot demo.
  Rust's sync records are the checklist for this phase:
  - plans `docs/superpowers/plans/2026-12-07-sync-c-f1473813.md`, `2026-12-07-sync-c-73965fec.md`, `2026-12-09-sync-c-8f08a9bd.md`;
  - design `docs/superpowers/specs/2026-12-07-sync-73965fec-chebymap-inverse-design.md`;
  - `CHANGELOG.md` `Unreleased`, and `docs/issues/c-library-quirks.md`;
  - the re-anchored `docs/audits/mapmerge/` rows for WinMap, MatrixMap, ShiftMap, ZoomMap, GrismMap and PolyMap.
- **Rust's own fixes found so far** that touch code Java has:
  - a negated CmpRegion applies Negated through its components, as C's `Transform` does, so a point on the boundary of a closed component is inside the negation;
  - FitsChan `SetFits` keeps an overwritten card's comment when the new value equals the old one converted to the new type (`card_list.rs`, `same_value_as_written`);
  - SkyFrame gives `System` as `Unknown` in mixed case, as C's `SystemString` does;
  - a SpecFrame system name in a label is lower case, as C's `SystemLabel` gives it (`specframe.rs` near 2167);
  - reading a Region's Native dump with `ActUnt` set gives no warning.
- **Not a fix**: Rust's new `Region::remap_frame` (`66e2816a`, "Port StcsChan writing") is the port of C's protected `astSet<Attribute>` on a Region, which always remaps the Region's FrameSet, where the public `astSet` remaps only when Adaptive is set.
  Only StcsChan writing uses it, in Rust and in C; Java's Region already follows the public rule.
  It is not applicable until Java has a caller.
- **Open C bugs this pin may fix**: at least "A ChebyMap is written as SIP coefficients of powers" (`6014bc3b`), and possibly the ChebyMap and PolyMap entries on `astChebyDomain` and `NiterInverse`.

## Goals

1. All three pins are moved, and every test that reads `reference/` runs against the new fixtures and oracle files.
2. Every behavioural C change in `51123135..8f08a9bd` to code Java has is ported or recorded as not applicable, with the reason (phase 10's valid reasons).
3. Every C behaviour Java copied that upstream changed follows the new C, and its `docs/rust-c-differences.md` entry is updated or removed with the upstream commit.
   Every `docs/c-library-bugs.md` entry the new pin fixes is marked fixed with the commit, its reproducer rerun; entries still present stay open.
4. Every Rust change in `c767069a..dc75e748` to code Java has is ported or recorded with the reason it is not (phase 10's valid reasons).
5. Each new or extended C test program for classes Java has gets a Java counterpart, usually by translating the Rust counterpart, with C's values and tolerances.
   `src/test/resources/deferred/rust-tests.txt` lists every new Rust test not translated, with a valid reason (StcsChan, Moc and YamlChan tests as out-of-scope classes).
6. ChebyMap's iterative inverse is a full port: its public behaviour (default availability, `IterInverse`, `NiterInverse`, `TolInverse`, bad positions for unsolved points) matches C, through the jniast-shaped API that ChebyMap and PolyMap already expose.
7. Every committed C probe output under `src/test/resources/probes/` is regenerated at the new pin with `tools/probes.sh`, and `src/test/resources/deferred/oracle-rows.txt` is rechecked.
8. When the phase ends, no deferred-list entry exists because of the sync.
9. `mvn verify` passes on JDK 21, and the tests pass on the newest JDK runtime (`-Djvm=`); the CI run on x86-64 (Java 8, 21, 25) is handed to the user.
10. A dated report and rulings file go in `docs/reports/`, with an account table of every C library commit in the range outside StcsChan, Moc and YamlChan, and every relevant Rust fix commit, each marked ported, not applicable or deferred, with the reason.

## Non-goals

- StcsChan, Moc, MocChan, YamlChan, XmlChan, the STC-S corpus and wcsdiff.
- Rust-only API such as `BoxRegionBuilder::from_dyn` and `Moc::cell_boundary`, and the plot demo.
- C commits after `8f08a9bd`.
- Any change to simplification results away from C and Rust.
- Java-only fixes for C bugs still present at `8f08a9bd`.
- New public API beyond what jniast or the C attributes require.

## Anti-goals

- A tolerance widened to absorb a value the pin move changed; the value is regenerated from C, or the reason it differs is found.
- A tolerance or threshold in the ported WinMap, MatrixMap, GrismMap or ChebyMap code that has no analogue in the C.
- A deferred entry with no reason, or a test that passes without comparing anything, such as an oracle equivalence check that skips rows.

## Constraints

- Everything in `CLAUDE.md`, the phase 1 spec and the phase 10 design still applies: Java 8, no runtime dependencies, expected values from C only, British spelling, one sentence per line, no pushing.
- The C library is rebuilt at `8f08a9bd` with `tools/probes.sh` in the session scratchpad (unoptimised, default, `-ffp-contract=off`, sanitiser).
- Tolerances come from error bounds derived for them, never from drift observed on AArch64.
- Branch `u/timj/phase12-sync` off `main` at `173b262`.

## Approaches considered

- **One jump (chosen)**, as in phase 10.
  The alternative was stepping through Rust's three sync points.
  Each step is a clean C PR, but the fixtures and oracles change in the first two together, and stepping would regenerate probes and deferred lists three times.
- **Including StcsChan** (rejected by the user): it is a new class, most of the fixture churn, and belongs in its own phase if wanted.

## Work areas

The builder settles the task split and order, as long as the pin move comes first.
This list is Claude's proposal.

1. **Pin move.**
   Move the three pins, rebuild C, regenerate the probes, rerun the `docs/c-library-bugs/` reproducers, put every broken test on the deferred lists with a reason naming its area, and write the survey mapping each C and Rust change to a Java file and an area.
2. **Oracle tooling.**
   `OracleFile` and the `# axes:` line; `TransformOracleTest` following the new checker rules, overrides and domains.
3. **Equality and linear MapMerge (PR #101).**
   `astEQUALREL`, the WinMap, ShiftMap, ZoomMap and MatrixMap `Equal` changes, `SameMatrix`, `astMtrTranShift`, WinMap `MergeSeries`, `WinWin` and the corner snap; `testwinmap.c`; the simplify fixtures.
4. **GrismMap and FitsChan grism (PR #101).**
   Analytic `Rate`, `SameGrism`, `CanMerge`, the FitsChan grism scale and refusal; `testgrismmap.c`, the `testfitschan.c` checks, the new grism headers.
5. **Precession (PR #101).**
   `Prec` and the `testslamap.c` checks, and every SkyFrame or wcsconv expectation it moves.
6. **PolyMap and ChebyMap iterative inverse (PR #81).**
   The PolyMap hooks, validation and loader leniency, zero Jacobian column, `PolyTran` changes, the ChebyMap bounded inverse, the SIP exclusion; `testchebyinverse.c` and the `testchebymap.c`, `testpolymap.c`, `testpolymapinv.c` and `testthreads.c` additions.
7. **Regions (PR #126 and Rust).**
   `RegionMask` chunked masking honouring Closed, the negated CmpRegion fix; `testmaskboundary.c` and the `testregionhardening.c` expectations.
8. **Rust's own fixes**: the FitsChan comment rule, SkyFrame `Unknown`, the SpecFrame label, the `ActUnt` warning, and whatever else the survey finds.
9. **Report**: the account table, the rulings, and the `rust-c-differences.md` and `c-library-bugs.md` updates, kept current by each task.

## Calls made in writing this design

These are Claude's, for the user to check.

- **The inverted WinMap with a subnormal scale follows C.**
  Rust's `compose_linear_terms` stores a non-finite term as bad, where C keeps the NaN and the infinity (Rust's `c-library-quirks.md`, "Simplifying an inverted WinMap with a subnormal scale gives a WinMap of NaN and infinity").
  Both transform every point to bad; only the stored terms differ.
  This is inside simplification, where Java matches C until upstream changes it, so Java keeps C's terms and `docs/rust-c-differences.md` records the difference.
- **Plot needs no code change**: Rust's Plot and Grf sources did not change in this range; only probes and expectations moved by `palPrec` are regenerated.
- **Rust's C-captured tables** (such as `golden/erfa_pal_roots.tsv`, which `palPrec` changes) are reconverted as phase 10 did.

## Left to the builder

- The exact task split and order, after the pin move.
- How the Java ChebyMap inverse is structured internally, as long as it mirrors C's control flow and the jniast API is unchanged.
