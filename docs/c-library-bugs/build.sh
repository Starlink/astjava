#!/bin/sh
# build.sh BUILD [OUTDIR]: compile every reproducer in this directory with
# AddressSanitizer and UndefinedBehaviorSanitizer against the C AST build
# directory BUILD (a CMake build tree holding ast.h, libast and the static
# libast_err and libast_grf* archives), writing the programs to OUTDIR
# (default: the current directory).  CC overrides the compiler (clang).
# SANITIZE overrides the sanitiser options; SANITIZE= (empty) builds without
# them, for timing: the AddressSanitizer runtime replaces malloc and free for
# the whole program, the library included, which makes AST several times
# slower.
#
# The sanitizers see inside the library only when AST itself was built with
# them: cmake -DCMAKE_BUILD_TYPE=Debug -DAST_ENABLE_SANITIZERS=ON.
set -eu
if [ $# -lt 1 ]; then
    echo "usage: $0 BUILD [OUTDIR]" >&2
    exit 2
fi
here=$(cd "$(dirname "$0")" && pwd)
build=$(cd "$1" && pwd)
out=${2:-.}
mkdir -p "$out"

# libast leaves the error and graphics routines to the program, which the
# linker must take whole from their archives.  A reproducer whose last
# comment line is "build.sh: grf_log" takes the logging graphics module in
# place of the three graphics modules of AST's own interface (they define the
# same functions), and one whose last is "build.sh: grf3d_log" the logging
# module of the 3-D interface in place of AST's own.
whole_of() {
    archives=""
    for lib in "$@"; do
        archives="$archives $build/libast_$lib.a"
    done
    if [ "$(uname)" = Darwin ]; then
        whole=""
        for a in $archives; do
            whole="$whole -Wl,-force_load,$a"
        done
    else
        whole="-Wl,--whole-archive $archives -Wl,--no-whole-archive"
    fi
}

for src in "$here"/*.c; do
    name=$(basename "$src" .c)
    if grep -q 'build\.sh: grf_log \*/' "$src"; then
        whole_of err grf_log grf3d
    elif grep -q 'build\.sh: grf3d_log \*/' "$src"; then
        whole_of err grf_2.0 grf_3.2 grf_5.6 grf3d_log
    else
        whole_of err grf_2.0 grf_3.2 grf_5.6 grf3d
    fi
    # $whole is split into words on purpose.
    # shellcheck disable=SC2086
    "${CC:-clang}" -std=gnu11 -g -O0 -fno-omit-frame-pointer \
        ${SANITIZE-"-fsanitize=address,undefined"} -Wall \
        -I"$build" -o "$out/$name" "$src" \
        -L"$build" -last $whole -Wl,-rpath,"$build" -lm
    echo "built $out/$name"
done
