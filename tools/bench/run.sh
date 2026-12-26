#!/bin/sh
# run.sh: time this library's transforms on an ast-bench set (the Rust port's
# crates/ast-bench), for comparison with ast-bench's C and Rust timings.
#
#   tools/bench/run.sh OUT.tsv [SET] [java options...]
#
# SET defaults to reference/starlink-ast-rs/crates/ast-bench/sets/bench.txt,
# so the reference/starlink-ast-rs submodule must be checked out. Build the
# library and its tests first (mvn test-compile); the harness uses the test
# classes' oracle reader. Java options such as -Dbench.into=true are passed to
# the JVM. tools/bench/compare.py summarises the TSV with ast-bench's.
#
#   tools/bench/run.sh roman [TRANSFORM...]
#
# times the transforms of the C library's perf/bench_transform.c instead, all
# of them or those named (poly2_fwd, for instance), and prints nanoseconds a
# point; RomanBench.java has the details.
#
# Environment: JAVA_HOME (the JDK whose javac and java are used).
set -eu
root=$(cd "$(dirname "$0")/../.." && pwd)
[ $# -ge 1 ] || { sed -n '2,19p' "$0" | sed 's/^# \{0,1\}//' >&2; exit 2; }
bin=${JAVA_HOME:+$JAVA_HOME/bin/}
cp=$root/target/classes:$root/target/test-classes
mkdir -p "$root/target/bench"
if [ "$1" = roman ]; then
    shift
    "${bin}javac" -nowarn -d "$root/target/bench" -cp "$cp" "$root/tools/bench/RomanBench.java"
    exec "${bin}java" -cp "$root/target/bench:$cp" uk.ac.starlink.ast.RomanBench \
        "$root/reference/starlink-ast-rs/crates/ast-bench/fixtures/roman" "$@"
fi
out=$1
shift
set_file=$root/reference/starlink-ast-rs/crates/ast-bench/sets/bench.txt
if [ $# -ge 1 ] && [ "${1#-}" = "$1" ]; then
    set_file=$1
    shift
fi
"${bin}javac" -nowarn -d "$root/target/bench" -cp "$cp" "$root/tools/bench/JavaBench.java"
"${bin}java" "$@" -cp "$root/target/bench:$cp" uk.ac.starlink.ast.JavaBench "$set_file" \
    "$root/reference/starlink-ast/ast_tester/fixtures" \
    "$root/reference/starlink-ast-rs/crates/ast-bench/fixtures" "$out"
