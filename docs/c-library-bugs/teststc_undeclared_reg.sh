#!/bin/sh
# teststc_undeclared_reg.sh [FIXTURES]: checks the teststc STC-X documents
# of the C library's test fixtures, and their copies in the XML corpus, for
# namespace well-formedness with xmllint, which applies Namespaces in XML
# 1.0.  FIXTURES is ast_tester/fixtures of the C library (default: that of
# the reference/starlink-ast submodule).  For each document it prints
# "ok" or xmllint's first error, then checks that each document xmllint
# refuses reads once the root element declares the prefix reg.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
fixtures=${1:-$here/../../reference/starlink-ast/ast_tester/fixtures}
reg='http://www.ivoa.net/xml/STC/STCregion/v1.20'
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

for doc in "$fixtures"/programs/teststc/teststc_eg*.xml \
        "$fixtures"/xml/ivoa/teststc-eg*.xml; do
    name=${doc#"$fixtures"/}
    # xmllint reports a namespace error on standard error but exits 0.
    err=$(xmllint --noout "$doc" 2>&1 || true)
    if [ -z "$err" ]; then
        echo "$name: ok"
        continue
    fi
    echo "$name: $(printf '%s\n' "$err" | head -n 1 | sed "s|^$fixtures/||")"
    # The root element of each is <STCResourceProfile xmlns="...">.
    sed "s|<STCResourceProfile xmlns=|<STCResourceProfile xmlns:reg=\"$reg\" xmlns=|" \
        "$doc" > "$tmp/declared.xml"
    if [ -z "$(xmllint --noout "$tmp/declared.xml" 2>&1 || echo failed)" ]; then
        echo "$name: ok with xmlns:reg declared on the root element"
    else
        echo "$name: still refused with xmlns:reg declared"
    fi
done
