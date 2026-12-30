# Fuzz inputs

Inputs for the fuzz tests of the readers: `FuzzRegressionTest`, `FuzzDriverTest` and `OpenFindingsTest`, which run each input as `FuzzEntry` does.
An input passes if it finishes within 10 s and throws nothing but `AstException`.

| Directory | What it holds | Test |
| --- | --- | --- |
| `regressions/<target>/` | Inputs that once broke that goal in this library, the Rust port or the C library | `FuzzRegressionTest` replays each one |
| `open/<target>/` | Inputs that take longer than 10 s in this library because they take as long in the C library | `OpenFindingsTest` checks that each reads and has its entry in `docs/c-library-bugs.md` |
| `dict/` | The tokens the driver inserts in an input, in libFuzzer's dictionary format | `FuzzDriverTest` |

The targets are `native_read`, a Channel reading a Native dump, and `fitschan_read_write`, a FitsChan reading a FITS header given one card per line and writing back what it read.

## Where they come from

Most are copied, unchanged, from the Rust port (`reference/starlink-ast-rs`) at `c767069a`, under their names there; one is changed as the table says, and the rest were found by `FuzzDriverTest`.

| Here | Rust port | Added by |
| --- | --- | --- |
| `regressions/fitschan_read_write/crota-without-a-longitude-cdelt` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `e307782d` |
| `regressions/fitschan_read_write/ctype-cut-at-projection-dash` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `b0cc393f` |
| `regressions/fitschan_read_write/ctype-cut-before-lon` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `b0cc393f` |
| `regressions/fitschan_read_write/ctype-cut-in-4-3-3-field` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `97e78021` |
| `regressions/fitschan_read_write/ctype-cut-in-first-four` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `b0cc393f` |
| `regressions/fitschan_read_write/ctype-cut-in-iraf-projection` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `97e78021` |
| `regressions/fitschan_read_write/ctype-cut-in-projection-code` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `b0cc393f` |
| `regressions/fitschan_read_write/ctype-cut-in-spectral-suffix` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `b0cc393f` |
| `regressions/fitschan_read_write/huge-naxis-with-no-cd-matrix` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `2b973903` |
| `regressions/fitschan_read_write/illegal-character-in-keyword` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `cfb06f20` |
| `regressions/fitschan_read_write/keyword-cut-before-native-suffix` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `b0cc393f` |
| `regressions/fitschan_read_write/lower-case-accent-in-keyword` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `cfb06f20` |
| `regressions/fitschan_read_write/multibyte-across-column-8` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `cfb06f20` |
| `regressions/fitschan_read_write/nul-card` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `cfb06f20` |
| `regressions/fitschan_read_write/qv-card-with-a-string-value` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `2847ebd7` |
| `regressions/fitschan_read_write/two-frames-at-one-node` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `603f0590` |
| `regressions/fitschan_read_write/unit-map-removed-at-the-end-of-a-looping-merge` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `387ba48d` |
| `regressions/fitschan_read_write/warning-wrapped-mid-character` | `crates/starlink-ast/tests/regressions/fitschan_read_write/` | `cfb06f20` |
| `regressions/fitschan_read_write/undefined-cd-value-aips` | `fuzz/open/fitschan_read_write/` | `c9e42f43` |
| `regressions/fitschan_read_write/undefined-cd-value-alternate` | `fuzz/open/fitschan_read_write/` | `c9e42f43` |
| `regressions/fitschan_read_write/undefined-cd-value-iraf` | `fuzz/open/fitschan_read_write/` | `c9e42f43` |
| `regressions/fitschan_read_write/invalid-alternate-wcsaxes` | `fuzz/open/fitschan_read_write/` | `c9e42f43` |
| `regressions/native_read/end-item-given-an-object` | `crates/starlink-ast/tests/regressions/native_read/` | `2847ebd7` |
| `regressions/native_read/invalid-utf8-keyword` | `crates/starlink-ast/tests/regressions/native_read/` | `cfb06f20` |
| `regressions/native_read/isa-item-given-an-object` | `crates/starlink-ast/tests/regressions/native_read/` | `2847ebd7` |
| `regressions/native_read/long-unreadable-line-cut-at-50` | `crates/starlink-ast/tests/regressions/native_read/` | `b0cc393f` |
| `regressions/native_read/prism-of-regions-with-bad-points` | `crates/starlink-ast/tests/regressions/native_read/` | `552e076a` |
| `regressions/native_read/shiftmap-of-65536-axes-with-no-shifts` | `crates/starlink-ast/tests/regressions/native_read/` | `b19ee323` |
| `regressions/native_read/three-frames-of-65536-axes-written-back` | `fuzz/open/native_read/` | `44190376` |
| `open/fitschan_read_write/slow-write-of-ten-axes` | `fuzz/open/fitschan_read_write/slow-write-of-nine-axes`, with `WCSAXES` changed from 9 to 10 | `c9e42f43` |
| `regressions/native_read/polymap-niterinverse-of-two-billion` | `fuzz/open/native_read/` | `c9e42f43` |
| `dict/native.dict` | `fuzz/dict/` | `c9e42f43` |
| `dict/fits.dict` | `fuzz/dict/` | `c9e42f43` |

These were found by `FuzzDriverTest`, and minimised by hand, but for the PolyMap:

| Here | What it holds | Recorded in |
| --- | --- | --- |
| `regressions/native_read/begin-item-given-an-object` | A `Begin` line written as an item with an Object value, which once crashed this library | `docs/rust-c-differences.md` |
| `regressions/native_read/wcsmap-of-a-bad-type-with-one-axis-and-a-parameter` | A WcsMap with no projection whose latitude axis lies outside it, given a parameter: this library indexed outside its parameters, as C reads outside them | `docs/c-library-bugs.md` |
| `regressions/fitschan_read_write/a-character-across-column-8` | A keyword name ending inside a character of two bytes, which this library read as a value card where C and the Rust port read a commentary card | `docs/rust-c-differences.md` |
| `regressions/fitschan_read_write/a-character-across-column-8-of-99-axes` | The header of 99 axes in which it was found, which this library read and then wrote slowly; C refuses it at once, and so does this library now, though with another error: column 8 holds a lone byte `0xF0`, which the harness gives this library as U+FFFD, three bytes, so `CDELT2` becomes a commentary card and the read fails with AST__FTCNV, where C reads one byte, finds no `CDELT1` and fails with AST__BDFTS | `docs/rust-c-differences.md` |
| `open/native_read/polymap-niterinverse-that-never-converges` | Written by C: a PolyMap of one axis whose iterative inverse never converges and may iterate 2147483647 times | `docs/c-library-bugs.md` |
| `regressions/fitschan_read_write/write-of-a-spectral-header-of-40-axes` | A header of 40 WCS axes with a spectral axis, whose write took minutes in C before `c0962e3d`, and tens of seconds here | `docs/c-library-bugs.md` |
| `open/fitschan_read_write/cd-keyword-with-a-last-index-of-300` | A header whose commentary card `CD2_300` makes a read translate a CD matrix of 300 by 300 elements, as in C | `docs/c-library-bugs.md` |
| `open/fitschan_read_write/write-of-99-axes-with-a-velocity-axis` | A header of 99 WCS axes with a spectral axis, whose write takes minutes in C | `docs/c-library-bugs.md` |
| `open/fitschan_read_write/write-of-99-axes-with-a-velocity-axis-and-car-cards` | The same, with CAR cards spliced in | `docs/c-library-bugs.md` |
| `open/fitschan_read_write/write-of-99-axes-after-a-velocity-card` | The same, with a `CTYPE3` card before `WCSAXES` | `docs/c-library-bugs.md` |
| `open/fitschan_read_write/write-of-nine-axes-with-sip` | A header of three axes with a SIP distortion given `WCSAXES = 9`, whose write takes minutes in C | `docs/c-library-bugs.md` |
| `open/fitschan_read_write/write-of-nine-axes-with-sip-and-an-undefined-crval` | Another such header, with a frequency axis and a `CRVAL1` that cannot be read | `docs/c-library-bugs.md` |
| `open/fitschan_read_write/write-of-an-image-with-sip-given-nine-axes` | A header of two axes with a SIP distortion given `WCSAXES = 9` | `docs/c-library-bugs.md` |
| `open/fitschan_read_write/write-of-99-axes-with-sip` | A header of two axes with a SIP distortion given `WCSAXES = 99` | `docs/c-library-bugs.md` |
| `open/fitschan_read_write/write-of-99-axes-from-nine-cards` | A header of 99 WCS axes with a spectral axis, in nine cards | `docs/c-library-bugs.md` |

The last eight are kept as the driver made them, not minimised; it skips them, as it skips every input of `open/`, when a run makes them again.

Six inputs the Rust port keeps among its open findings are regressions here.
`polymap-niterinverse-of-two-billion` is one because its inverse is bad at the first step.
The Rust port's header of nine axes takes about 10 s to write in this library, at the limit, so the open input here has ten, which take 168 s.
For the three `undefined-cd-value-*` inputs and `invalid-alternate-wcsaxes`, C, and so this library, refuses the header at once, where the Rust port reads on into a slow write.
`three-frames-of-65536-axes-written-back` is open in the Rust port for the memory its write takes; this library takes less, within the bounds (`docs/rust-c-differences.md`, "Writing an Object makes its whole description before the text").
It needs about 1.15 GB of heap under the parallel collector, Java 8's default, so on Java 8 `FuzzRegressionTest` skips it, and reports it as skipped with the reason; every later runtime replays it.

`FuzzMutator` translates the Rust port's `fuzz/src/lib.rs` (`c9e42f43`), and `FuzzEntry` its `crates/starlink-ast/tests/fuzz_entry/mod.rs` (`cfb06f20`), both as they are at `c767069a`.

## Running the driver

The suite makes 2000 inputs for each target from a fixed seed.
A longer run is made by hand; the tests' heap is 2 GB (`pom.xml`), the Rust port's bound:

```sh
mvn test -Dtest=FuzzDriverTest -Dast.fuzz.iterations=200000 -Dast.fuzz.seed=<seed> -DargLine=-Xmx2g
```

Each target prints the number of inputs, the time and its slowest input, and fails listing the inputs that broke the goal; each is written to `target/fuzz-findings/<target>/<seed>`, and `-Dast.fuzz.seed=<seed> -Dast.fuzz.iterations=1` makes it again while the corpus is unchanged (an input added to `regressions/` changes the input every seed makes, so the written file is the record).
Java cannot stop an input still running at the limit, so a run stops once four are, and its summary gives the seed from which another run goes on.
`docs/c-library-bugs/fuzz_entry.c` does with an input what `FuzzEntry` does, in C.

A finding is minimised by hand and put in `regressions/<target>/` with a name that says what it holds, then the library is fixed; if C takes as long, it goes in `open/<target>/` with an entry in `docs/c-library-bugs.md`.
When an open finding no longer takes longer than 10 s (`-Dast.fuzz.open=true` checks), it moves to `regressions/<target>/`.
