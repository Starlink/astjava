#!/bin/sh
# Writes reemit.txt: what libyaml makes of each YAML file of the tests (see README.md).
# Needs libyaml's headers and library; run from anywhere, with CFLAGS and LDFLAGS naming them.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
resources=$(dirname "$here")
corpus=$(cd "$resources/../../../reference/starlink-ast/ast_tester/fixtures/yaml" && pwd)
work=$(mktemp -d)
cc ${CFLAGS:-} -o "$work/reemit" "$here/reemit.c" ${LDFLAGS:-} -lyaml

set_of() {
    name=$1
    dir=$2
    ext=$3
    for file in "$dir"/*."$ext"; do
        if "$work/reemit" "$file" > "$work/out"; then
            result=$(shasum -a 256 "$work/out" | cut -d ' ' -f 1)
        else
            result=refused
        fi
        echo "$result $name/$(basename "$file")"
    done
}

{
    set_of native "$resources/yamlchan_native_oracle" yaml
    set_of docs "$resources/yamlchan_native_oracle/docs" yaml
    set_of write "$resources/yamlchan_write_oracle" asdf
    set_of corpus "$corpus" asdf
    set_of rejected "$corpus/rejected" asdf
} > "$here/reemit.txt"
rm "$work/reemit" "$work/out"
rmdir "$work"
