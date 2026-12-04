#!/bin/sh
# probes.sh: build the C AST library at a commit, and run the C probes of
# src/test/resources/probes against it.
#
#   tools/probes.sh build COMMIT DIR
#       Exports reference/starlink-ast at COMMIT into DIR/src (git archive,
#       which leaves the submodule as it is) and builds the four libraries
#       the probes and the reproducers of docs/c-library-bugs use, each with
#       its static archives, out of tree in DIR:
#         cmake -S DIR/src -B DIR/build-ast -DBUILD_TESTING=OFF
#             (CMake's default flags: unoptimised, no contraction)
#         cmake -S DIR/src -B DIR/build-ast-o3 -DCMAKE_BUILD_TYPE=Release
#             -DBUILD_TESTING=OFF
#             (the compiler's default flags, which contract a*b+c into a
#             fused multiply-add on AArch64)
#         cmake -S DIR/src -B DIR/build-ast-nofma -DCMAKE_BUILD_TYPE=Release
#             -DBUILD_TESTING=OFF -DCMAKE_C_FLAGS=-ffp-contract=off
#         cmake -S DIR/src -B DIR/build-ast-san -DCMAKE_BUILD_TYPE=Debug
#             -DBUILD_TESTING=OFF -DAST_ENABLE_SANITIZERS=ON
#             (AddressSanitizer and UndefinedBehaviorSanitizer, for
#             docs/c-library-bugs/build.sh)
#         cmake --build DIR/<build> -j JOBS
#       and records the commit in DIR/COMMIT.
#
#   tools/probes.sh run DIR [--out OUTDIR] (--all | PROBE...)
#       Builds each probe named (PROBE is the name of its .c file without
#       the extension, such as frame_line_probe) against the builds in DIR,
#       which must be of the commit reference/starlink-ast is at, runs it
#       from the repository root and writes each of its outputs to
#       src/test/resources/probes, or to OUTDIR.
#
#   tools/probes.sh diff OUTDIR
#       Names each output in OUTDIR that differs from the committed one
#       (the "output" string of a .json file, the text of a .out file).
#
# Each probe ends with a comment holding its recipe, one line per item (at
# the end, so that the line numbers C's error reports give stay as they are):
#   * probes.sh cflags: <flags for compiling the probe, possibly none>
#   * probes.sh source: name | path
#   * probes.sh args: <arguments; <fixtures> is the C fixtures directory>
#   * probes.sh env: <NAME=value ... set when the probe runs>
#   * probes.sh stderr: merged | dropped
#   * probes.sh output: <file> <build> [<further flags>]
# args and env are optional; there is one output line for each output file,
# <build> being build-ast, build-ast-o3 or build-ast-nofma.  A probe is
# compiled as
#   cc <cflags> <further flags> -I<build> -o <exe> <source> <build>/libast.a
#      <build>/libast_pal.a <build>/libast_err.a <build>/libast_grf3d.a
#      <build>/libast_grf_2.0.a <build>/libast_grf_3.2.a
#      <build>/libast_grf_5.6.a <build>/libast_cminpack.a <libyaml> -lm
# (<libyaml> being the YAML library the build found), <source> being
# <probe>.c in src/test/resources/probes for "name" and
# src/test/resources/probes/<probe>.c from the repository root for "path"
# (the name C's error reports give as the file), and run from the
# repository root, standard error merged into standard output or dropped.
# Trailing white space is removed from every line of the output; a .out
# file ends with one newline, and a .json file is
#   {"source": "probes/<probe>.c", "output": "<the output>"}
# written as Python's json.dump writes it, with the indentation of the
# committed file (one space if there is none), and a final newline.
# ProbeScriptTest checks every probe's recipe.
#
# Environment: CC (cc), PYTHON (python3), JOBS (8).
set -eu

KEYS="cflags source args env stderr output"
BUILDS="build-ast build-ast-o3 build-ast-nofma build-ast-san"

root=$(cd "$(dirname "$0")/.." && pwd)
probes="$root/src/test/resources/probes"
fixtures="reference/starlink-ast/ast_tester/fixtures"
python=${PYTHON:-python3}

usage() {
    sed -n '2,/^set -eu$/p' "$0" | sed -e '/^set -eu$/d' -e 's/^# \{0,1\}//' >&2
    exit 2
}

die() {
    echo "probes.sh: $*" >&2
    exit 1
}

# The value of one recipe item of a probe: every value of KEY in FILE, one
# per line.
recipe() {
    sed -n -e "s/^ \* probes\.sh $2:[[:space:]]*//p" "$1"
}

build() {
    [ $# -eq 2 ] || usage
    commit=$1
    dir=$2
    full=$(git -C "$root/reference/starlink-ast" rev-parse --verify "$commit^{commit}") ||
        die "no commit $commit in reference/starlink-ast"
    mkdir -p "$dir"
    dir=$(cd "$dir" && pwd)
    [ ! -e "$dir/src" ] || die "$dir/src exists; use an empty directory"
    mkdir "$dir/src"
    git -C "$root/reference/starlink-ast" archive --format=tar "$full" | tar -x -C "$dir/src"
    for b in $BUILDS; do
        case $b in
            build-ast) set -- ;;
            build-ast-o3) set -- -DCMAKE_BUILD_TYPE=Release ;;
            build-ast-nofma) set -- -DCMAKE_BUILD_TYPE=Release -DCMAKE_C_FLAGS=-ffp-contract=off ;;
            build-ast-san) set -- -DCMAKE_BUILD_TYPE=Debug -DAST_ENABLE_SANITIZERS=ON ;;
            *) die "unknown build $b" ;;
        esac
        echo "probes.sh: configuring $b" >&2
        cmake -S "$dir/src" -B "$dir/$b" -DBUILD_TESTING=OFF "$@" > "$dir/$b.configure.log" 2>&1 ||
            die "configuring $b failed; see $dir/$b.configure.log"
        echo "probes.sh: building $b" >&2
        cmake --build "$dir/$b" -j "${JOBS:-8}" > "$dir/$b.build.log" 2>&1 ||
            die "building $b failed; see $dir/$b.build.log"
    done
    echo "$full" > "$dir/COMMIT"
    echo "probes.sh: built $full in $dir" >&2
}

# Writes the output RAW of probe NAME, cleaned, to the file OUT; COMMITTED is
# the committed file of that name, whose indentation a .json file keeps.
clean() {
    "$python" -I - "$@" <<'EOF'
import json, os, sys
raw, out, committed, name = sys.argv[1:5]
with open(raw, encoding="utf-8", errors="surrogateescape") as f:
    lines = f.read().split("\n")
if lines[-1] == "":
    lines.pop()
text = "".join(line.rstrip() + "\n" for line in lines)
if out.endswith(".json"):
    indent = 1
    if os.path.exists(committed):
        with open(committed, encoding="utf-8") as f:
            lines = f.read().splitlines()
        if len(lines) > 1:
            indent = len(lines[1]) - len(lines[1].lstrip(" ")) or 1
    with open(out, "w", encoding="utf-8") as f:
        json.dump({"source": "probes/" + name + ".c", "output": text}, f, indent=indent)
        f.write("\n")
else:
    with open(out, "w", encoding="utf-8", errors="surrogateescape") as f:
        f.write(text.rstrip("\n") + "\n" if text.strip("\n") else "")
EOF
}

# Builds and runs one probe against the builds in DIR, writing to OUTDIR.
run_probe() {
    name=$1
    src="$probes/$name.c"
    [ -f "$src" ] || die "no probe $src"
    sed -n -e 's/^ \* probes\.sh \([a-z]*\):.*/\1/p' "$src" | while read -r key; do
        case " $KEYS " in
            *" $key "*) ;;
            *) die "$name: unknown recipe item $key" ;;
        esac
    done
    for key in cflags source stderr; do
        [ "$(sed -n -e "/^ \\* probes\\.sh $key:/p" "$src" | wc -l)" -eq 1 ] ||
            die "$name: the recipe needs one $key line"
    done
    cflags=$(recipe "$src" cflags)
    args=$(recipe "$src" args | sed "s|<fixtures>|$fixtures|g")
    envs=$(recipe "$src" env)
    stderr=$(recipe "$src" stderr)
    case $(recipe "$src" source) in
        name) srcdir=$probes srcarg=$name.c ;;
        path) srcdir=$root srcarg=src/test/resources/probes/$name.c ;;
        *) die "$name: source must be name or path" ;;
    esac
    case $stderr in
        merged | dropped) ;;
        *) die "$name: stderr must be merged or dropped, not '$stderr'" ;;
    esac
    outputs=$(recipe "$src" output)
    [ -n "$outputs" ] || die "$name: no output line"
    echo "$outputs" | while read -r file b extra; do
        lib="$dir/$b"
        [ -f "$lib/libast.a" ] || die "$name: no $lib/libast.a"
        yaml=$(sed -n 's/^YAML_LIBRARY:FILEPATH=//p' "$lib/CMakeCache.txt")
        exe="$work/${file%.*}"
        # $cflags, $extra, $yaml, $envs and $args are split into words on purpose.
        # shellcheck disable=SC2086
        (cd "$srcdir" && "${CC:-cc}" $cflags $extra -I"$lib" -o "$exe" "$srcarg" "$lib/libast.a" \
            "$lib/libast_pal.a" "$lib/libast_err.a" "$lib/libast_grf3d.a" "$lib/libast_grf_2.0.a" \
            "$lib/libast_grf_3.2.a" "$lib/libast_grf_5.6.a" "$lib/libast_cminpack.a" $yaml -lm) ||
            die "$name: compiling for $file failed"
        status=0
        if [ "$stderr" = merged ]; then
            # shellcheck disable=SC2086
            (cd "$root" && env $envs "$exe" $args > "$work/$file.raw" 2>&1) || status=$?
        else
            # shellcheck disable=SC2086
            (cd "$root" && env $envs "$exe" $args > "$work/$file.raw" 2> /dev/null) || status=$?
        fi
        [ "$status" -eq 0 ] || echo "probes.sh: $name exited with status $status for $file" >&2
        clean "$work/$file.raw" "$out/$file" "$probes/$file" "$name"
        echo "probes.sh: wrote $out/$file" >&2
    done
}

run() {
    [ $# -ge 2 ] || usage
    dir=$(cd "$1" && pwd)
    shift
    out=$probes
    if [ "$1" = --out ]; then
        [ $# -ge 3 ] || usage
        mkdir -p "$2"
        out=$(cd "$2" && pwd)
        shift 2
    fi
    [ -f "$dir/COMMIT" ] || die "$dir/COMMIT is missing; make the builds with 'probes.sh build'"
    built=$(cat "$dir/COMMIT")
    pinned=$(git -C "$root/reference/starlink-ast" rev-parse HEAD)
    [ "$built" = "$pinned" ] ||
        die "the builds in $dir are of $built, but reference/starlink-ast, whose fixtures the probes read, is at $pinned"
    if [ "$1" = --all ]; then
        [ $# -eq 1 ] || usage
        set --
        for src in "$probes"/*.c; do
            name=${src##*/}
            set -- "$@" "${name%.c}"
        done
    fi
    work=$(mktemp -d "${TMPDIR:-/tmp}/probes.XXXXXX")
    trap 'rm -rf "$work"' EXIT
    for name in "$@"; do
        run_probe "$name"
    done
}

compare() {
    [ $# -eq 1 ] || usage
    "$python" -I - "$probes" "$1" <<'EOF'
import json, os, sys
probes, out = sys.argv[1:3]
def content(path):
    with open(path, encoding="utf-8", errors="surrogateescape") as f:
        text = f.read()
    return json.loads(text)["output"] if path.endswith(".json") else text
for name in sorted(os.listdir(out)):
    if not name.endswith((".out", ".json")):
        continue
    committed = os.path.join(probes, name)
    if not os.path.exists(committed):
        print("new", name)
    elif content(committed) != content(os.path.join(out, name)):
        print("changed", name)
EOF
}

[ $# -ge 1 ] || usage
command=$1
shift
case $command in
    build) build "$@" ;;
    run) run "$@" ;;
    diff) compare "$@" ;;
    *) usage ;;
esac
