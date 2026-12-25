# Golden values

`erfa_pal_roots.tsv` holds, for every PAL routine of the `internal.pal` package's interface (`Pal`), 180 to 900 calls: the inputs and the bits of the outputs.
It is a copy of the Rust port's `crates/starlink-ast/tests/erfa_pal_golden/roots.tsv` at Rust commit a9052bf4ae0c913f1b2aa7f622ae15653e01310b.
The values were captured from the C library (the PAL and ERFA of AST's fork at f1473813, which has the `palPrec` of C commit 9000ab94, built with `-O3 -ffp-contract=off` on macOS aarch64) by the Rust repository's `tools/oracle_fixtures/recapture_erfa_pal_golden.sh`, which recomputes every output from the inputs.
The file's header describes each line.
`PalGoldenTest` reads it.

`projections.tsv` holds, for every wcslib projection and the parameter sets that matter to it, the status and the output bits of forward and reverse calls at points that include the poles, the multiples of 45 degrees, the edges of the quad-cube and HEALPix facets, and points outside each projection's domain.
It is a copy of the Rust port's `crates/starlink-ast/tests/wcslib_golden/projections.tsv` at Rust commit a9052bf4ae0c913f1b2aa7f622ae15653e01310b.
The values were captured from the wcslib C of AST's fork at c0962e3d, built with `-O3 -ffp-contract=off` on macOS aarch64, by the Rust repository's `tools/oracle_fixtures/recapture_wcslib_golden.sh`, which recomputes every result from the inputs.
The file's header describes each line.
`WcslibGoldenTest` reads it.
