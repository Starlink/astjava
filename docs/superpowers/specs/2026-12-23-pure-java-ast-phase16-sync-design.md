# Phase 16: sync with upstream C and Rust, without YamlChan

Status: approved 2026-12-23, with the pins moved on to include the ChebyMap fix.

## Intent

Rust now has YamlChan, and Java's YamlChan phase will port it.
First Java takes every other upstream fix since the phase 15 pins, so that phase starts from a baseline where C, Rust and Java agree on the classes Java has.

## The pins

| Submodule | From | To |
| --- | --- | --- |
| `reference/starlink-ast-rs` | `f152fb0f` | `5b504981` (upstream `main` on 2026-12-23) |
| `reference/starlink-ast` | `25a8d20c` | `68ece4ad`, the commit Rust pins |
| `reference/starjava` | `e3eab2b2` | unchanged |

- `68ece4ad` is C's `master`, and includes thread fixes (#93), portability (#139) and autotools (#138).
  Of these, the ChebyMap fix of #139, which keeps a position on the edge of its box from rounding to bad, affects a class Java has.
- starjava stays because upstream has removed `jniast/`, the API this library matches and the source of `jniast-api.txt`.

## What changes

Most of the C and Rust commits are YamlChan, its corpus, or C compiler warnings.
What follows is the rest, compared with Java's source on 2026-12-23.

### To port

1. **An infinite value is a number in every Mapping.**
   Rust now follows C: a coordinate or term is bad only if it is `AST__BAD` or NaN, and a NaN result is bad (`3f26dc94`, `0769c947`, `0d66d521`, `9efa97ff`, `cd6d6d87`, `9943dcde`, `a95f404e`).
   Java has Rust's former rule in `Mapping.isBad`, called from 36 classes.
   Each call is checked against its C function, as Rust's audit did; where C itself tests for a finite value (WinMap corners, MatrixMap and LutMap elements, Frame formatting), Java keeps that test.
   Resampling and rebinning still make a non-finite position bad.
2. **The KeyMap of associated data.**
   C keeps a KeyMap on every Object and dumps it when it is not empty; Java reads it, checks it and drops it (`AstObject`).
   Java is to keep it, package-private, through copying, inversion, simplification and dumps as C does (`5f182d8b`).
   YamlChan needs it too.
3. **Plot.**
   A label that would not be drawn overlaps nothing, and `GVec` tests both components of the supplied tangent (C `bf232f65`, `9d9e61e4`; Rust `a2b5a812`).
4. **IsA, End and Begin items that hold an Object.**
   C now reports errors where it crashed (`b224219e`, `00f67d1c`); Java must give C's status and message.
5. **The ends of a ChebyMap's box.**
   A normalised coordinate outside [-1, 1] by no more than rounding is the end of the box (C `45bce9c9`; Rust `293d8ce3`).

### To verify, and fix if they differ

- The records of simplification (`IsSimp`) that TranMap and ZoomMap merges leave (`748110b7`, `d43276b5`, `083973cc`).
- PermMap merges and dumps (`802fcf52`, `b2ab9e0d`, `b6aeabc1`), and the absent `Nin` of a Mapping with no inputs (`a7820cb8`).
- MatrixMap's infinite elements (`ffe52902`), the messages of `addFrame` (`5e8018e1`) and of a zero ZoomMap (`667011b9`), and a source file that is not UTF-8 (`97d35ce0`).

Java was ported from C in several of these places and appears to agree already, so they need the new tests more than new code.

### Not applicable

C changes that only affect memory, threads, builds or warnings; protected functions only YamlChan calls (`astMtrGet`, `astFrameChain`), which are listed for the YamlChan phase; Moc, MocChan and StcsChan.

## Goals

1. The two pins are moved and the suite runs against the new fixtures.
2. Every C and Rust commit in the two ranges is accounted for in the report: ported, already so, not applicable, or left to the YamlChan phase, with the reason.
3. Rust's new C probes for classes Java has (`infinity_probe`, `merge_rules_probe`, `assoc_keymap_probe`) are converted and pass, and its changed ones are reconverted.
   New C and Rust tests for those classes are translated, or listed in `deferred/rust-tests.txt` with a reason.
4. All committed probe outputs are rechecked at the new pin with `tools/probes.sh`.
5. `docs/c-library-bugs.md` and `docs/rust-c-differences.md` match the new pins; entries upstream has fixed go when Java follows the fix.
6. No deferred entry exists because of the sync, but for YamlChan's.
7. Tests show that Objects may pass between threads, and that the library's shared tables and per-thread caches are safe when many threads use it, the counterpart of C's `testthreadexit.c`.
8. `mvn verify` passes on JDK 21 and the tests pass on the newest JDK; CI covers x86-64 and Java 8.

## Non-goals

- YamlChan, the YAML corpus and `testchanroundtrip.c`'s YamlChan half.
- C commits after `68ece4ad`, and open upstream pull requests.
- A new `starlink-ast.jar` for starjava, which follows the merge.

## Anti-goals

- A simplified result that differs from C and Rust.
- A tolerance widened to absorb a changed value.
- Expected values taken from Rust rather than C.
- Slower transforms: a NaN result is made bad inside each kernel, not in a pass afterwards, which cost Rust 10 to 28 per cent.

## Approaches

- **One move of the pins (recommended)**, as in phases 10 and 12: move both, defer what breaks with a reason, then clear it by area.
- **Step through each of Rust's syncs**: each step is smaller, but nearly every step is YamlChan's, and the probes would be rerun each time.
- **Port YamlChan in the same phase**: one move for everything, but the infinity change touches every Mapping and would be hard to review beside a new class.

## Order of work

Pins and survey; ChebyMap; infinities; associated KeyMap; Plot; Channel items; the list to verify; threads; report.
The split into tasks is left to the plan.
