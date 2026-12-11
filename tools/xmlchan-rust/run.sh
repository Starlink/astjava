#!/bin/sh
# run.sh: run XmlChan cases through the Rust port, for comparison with C's
# probe output and with this library.
#
#   tools/xmlchan-rust/run.sh reads src/test/resources/probes/xmlchan_read_cases.txt
#   tools/xmlchan-rust/run.sh writes
#
# The program (main.rs) is built in tools/xmlchan-rust/target, which git
# ignores and mvn clean leaves, against the reference/starlink-ast-rs
# submodule, with the versions of its Cargo.lock; its output is described at
# the head of main.rs. Set beside the probe's
# output with, for example,
#
#   python3 -c 'import json, sys; sys.stdout.write(json.load(open(sys.argv[1]))["output"])' \
#       src/test/resources/probes/xmlchan_read_probe.json | grep -v '^!! ' > c.txt
#   tools/xmlchan-rust/run.sh reads src/test/resources/probes/xmlchan_read_cases.txt > rust.txt
#   diff c.txt rust.txt
#
# Environment: CARGO (default cargo).
set -eu
root=$(cd "$(dirname "$0")/../.." && pwd)
[ $# -ge 1 ] || { sed -n '2,18p' "$0" | sed 's/^# \{0,1\}//' >&2; exit 2; }
work=$root/tools/xmlchan-rust/target
mkdir -p "$work/src"
cat > "$work/Cargo.toml" <<TOML
[package]
name = "xmlchan-rust"
version = "0.1.0"
edition = "2024"
publish = false

[dependencies]
starlink-ast = { path = "$root/reference/starlink-ast-rs/crates/starlink-ast" }

[workspace]
TOML
cp "$root/tools/xmlchan-rust/main.rs" "$work/src/main.rs"
cp "$root/reference/starlink-ast-rs/Cargo.lock" "$work/Cargo.lock"
# A path given relative to the repository is read from where it was given.
case ${2-} in
    ''|/*) ;;
    *) set -- "$1" "$(pwd)/$2" ;;
esac
"${CARGO:-cargo}" run --quiet --release --manifest-path "$work/Cargo.toml" -- "$@"
