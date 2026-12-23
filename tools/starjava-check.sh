#!/usr/bin/env bash
# starjava-check.sh: use astjava's jar in a starjava checkout in place of
# the one it has, run starjava's tests of AST against it, and build and run
# the starjava applications that use AST.
#
# The checkout may have either layout of starjava: jniast, the JNI wrapper
# (as on starjava's master), or the ast package, which ships a jar of this
# library (ast/src/lib/starlink-ast.jar) and holds the tests of jniast that
# test the library, adapted to it.  The script uses the ast package when
# ast/build.xml exists, and jniast otherwise.
#
#   tools/starjava-check.sh [check] [STARJAVA]
#       Builds astjava's jar (mvn -DskipTests package) and, with starjava's
#       bundled Ant, the starjava packages that astgui and SPLAT need, jniast
#       or ast among them.  It then puts astjava's jar where the packages
#       that use AST find it, and:
#         - with jniast: puts the jar in the slot of jniast's
#           (jniast/lib/jniast/jniast.jar) and hides jniast's classes
#           (jniast/build/classes), so that nothing else provides package
#           uk.ac.starlink.ast; compiles jniast's tests (jniast/src/testcases)
#           against the jar, util and JUnit, and runs each class named *Test*
#           with junit.textui.TestRunner, headless, comparing the failures
#           with tools/starjava-check/expected-failures.txt;
#         - with ast: runs "ant test" in ast with the jar in place of
#           ast/src/lib/starlink-ast.jar (by setting Ant's src.jars.dir, so
#           the tracked jar is not touched), which also puts it in
#           ast/lib/ast/starlink-ast.jar, the copy that the other packages
#           use; it says whether the tracked jar holds the same classes;
#         - cleans and rebuilds with Ant the packages that use AST (ndx, hds,
#           oldfits, datanode, astgui and SPLAT), so they compile against
#           astjava's jar.
#       jniast's jar and classes, or ast's copy of its tracked jar, are put
#       back when the script exits.
#
#   tools/starjava-check.sh run splat|astgui [STARJAVA]
#       Builds astjava's jar, puts it in place as above and starts the
#       application in the foreground from the tree a "check" built: SPLAT
#       (uk.ac.starlink.splat.SplatMain), or astgui's interactive
#       TestPlotConfigFrame (astgui/src/testcases), the only program astgui
#       has.  What it replaced is put back when it exits.  SPLAT is given
#       starjava's prebuilt native libraries for this machine's os.arch, if
#       any, through java.library.path.
#
# STARJAVA is the starjava checkout, ../starjava beside this repository by
# default.  JAVA_HOME must name a JDK that builds astjava (21 to 26, see
# CLAUDE.md); starjava's Ant and the tests run on the same JDK.
#
# SPLAT needs JAXB (javax.xml.bind) and javax.activation, which JDKs after
# 10 lack; put their jars on CLASSPATH, which starjava's Ant passes to javac,
# such as
#   CLASSPATH=jaxb-api-2.3.1.jar:javax.activation-api-1.2.0.jar
# (each with its path).  A SPLAT that still uses starjava's jsky (its
# build.xml names jsky, as on starjava's master) also needs jsky, which needs
# Java Advanced Imaging (JAI, javax.media.jai); on Java 9 and later JAI cannot
# be installed in the JDK, so put jai_core.jar and jai_codec.jar on CLASSPATH
# too.  Without what it needs, "check" builds everything but SPLAT (and jsky)
# and says so, and "run splat" refuses.  SPLAT also needs ttools, whose
# parquet dependency starjava's Ant downloads from Maven Central.
#
# Everything the script writes in STARJAVA is build output that starjava's
# .gitignore ignores; jniast's jar and classes are kept beside themselves
# (*.astjava-check-saved) while astjava's jar is in their place, ast's copy
# of its jar is marked the same way while it is astjava's, and a later run
# puts them back if a run was killed before it could.
#
# Exit status: 0 if everything passed; 1 if a build or test failed, or (with
# jniast) a test in expected-failures.txt passed; 2 if all else passed but
# SPLAT was not built for want of JAXB, javax.activation or JAI.

set -euo pipefail

usage() {
    sed -n '2,/^$/s/^# \{0,1\}//p' "$0" >&2
    exit 1
}

here=$(cd "$(dirname "$0")" && pwd)
astjava=$(cd "$here/.." && pwd)

mode=${1:-check}
app=
case $mode in
    check)
        [ $# -gt 0 ] && shift
        ;;
    run)
        [ $# -ge 2 ] || usage
        app=$2
        case $app in
            splat | astgui) ;;
            *) usage ;;
        esac
        shift 2
        ;;
    *)
        usage
        ;;
esac
[ $# -le 1 ] || usage
starjava=$(cd "${1:-$astjava/../starjava}" && pwd)

: "${JAVA_HOME:?set JAVA_HOME to a JDK 21 to 26}"
java=$JAVA_HOME/bin/java
javac=$JAVA_HOME/bin/javac
export STAR_JAVA=$java
ant=$starjava/ant/bin/ant

if [ -f "$starjava/ast/build.xml" ]; then
    layout=ast
    slot=$starjava/ast/lib/ast/starlink-ast.jar
    tracked_jar=$starjava/ast/src/lib/starlink-ast.jar
    classes=
elif [ -f "$starjava/jniast/build.xml" ]; then
    layout=jniast
    slot=$starjava/jniast/lib/jniast/jniast.jar
    classes=$starjava/jniast/build/classes
    saved_classes=$classes.astjava-check-saved
else
    echo "Neither ast/build.xml nor jniast/build.xml in $starjava" >&2
    exit 1
fi
saved_jar=$slot.astjava-check-saved

tmp=$(mktemp -d "${TMPDIR:-/tmp}/starjava-check.XXXXXX")

# Puts jniast's jar and classes, or ast's copy of its tracked jar, back if
# astjava's jar is in their place.  With ast the saved file only marks that
# the copy is astjava's; restoring it with cp -p keeps the tracked jar's time
# (Ant's copy does not preserve times by default).
restore() {
    if [ "$layout" = ast ]; then
        if [ -e "$saved_jar" ]; then
            cp -p "$tracked_jar" "$slot"
            rm -f "$saved_jar"
        fi
        return
    fi
    if [ -e "$saved_jar" ]; then
        mv -f "$saved_jar" "$slot"
    fi
    if [ -d "$saved_classes" ]; then
        rm -rf "$classes"
        mv "$saved_classes" "$classes"
    fi
}

cleanup() {
    restore
    rm -rf "$tmp"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# A run killed before its trap ran leaves astjava's jar in place.
restore

# Runs starjava's Ant in a package with the given targets, its output in a log
# that is shown only if the build fails.
ant_in() {
    local pkg=$1
    shift
    local log=$tmp/ant-$pkg.log
    echo "  ant $* ($pkg)"
    if ! (cd "$starjava/$pkg" && "$ant" -noinput "$@") >"$log" 2>&1; then
        grep -E 'error:|FAILED|Caused an ERROR' "$log" | head -40 >&2 || true
        tail -20 "$log" >&2
        echo "Ant failed in $pkg; see above" >&2
        exit 1
    fi
}

# Whether SPLAT's build uses starjava's jsky, which needs JAI.
splat_jsky=false
if grep -q jsky "$starjava/splat/build.xml"; then
    splat_jsky=true
fi

# Names the classes SPLAT needs that neither the JDK nor CLASSPATH has: JAXB and
# javax.activation, and JAI, as starjava's top-level build tests for it, if
# SPLAT uses jsky.
splat_missing() {
    local c classes="javax.xml.bind.JAXBContext javax.activation.DataSource"
    if $splat_jsky; then
        classes="javax.media.jai.JAI $classes"
    fi
    for c in $classes; do
        "$JAVA_HOME/bin/javap" -cp "${CLASSPATH:-}" "$c" >/dev/null 2>&1 || echo "$c"
    done
}

echo "Building astjava's jar"
(cd "$astjava" && mvn -q -DskipTests package)
astjar=
for f in "$astjava"/target/starlink-ast-*.jar; do
    case $f in
        *-sources.jar | *-javadoc.jar | *-tests.jar) continue ;;
        *) ;;
    esac
    [ -z "$astjar" ] || {
        echo "More than one astjava jar in target: $astjar $f" >&2
        exit 1
    }
    astjar=$f
done
[ -f "$astjar" ] || {
    echo "No astjava jar in $astjava/target" >&2
    exit 1
}
echo "  $astjar"

# Starjava's packages are built in the order of its top-level build.xml.
# None of these uses AST.
base_packages="junit tamfits axis jetty auth util soapserver xdoc plastic jsamp
    task connect pal diva help jnihds hdx array table fits votable feather
    rayreg registry vo tjoin dpac tfcat"
# These do; they are rebuilt against astjava's jar.
ast_packages="ndx hds oldfits datanode astgui"
# SPLAT needs these too, and jsky (if SPLAT uses it) needs JAI.
splat_base_packages="ecsv parquet ttools"
if $splat_jsky; then
    splat_base_packages="jsky $splat_base_packages"
fi

missing=$(splat_missing | tr "\n" " ")
missing=${missing% }
splat=false
if [ -z "$missing" ]; then
    splat=true
fi

# Puts astjava's jar in the place of jniast's, and hides jniast's classes;
# or, with ast, in the place of ast's copy of its tracked jar.
swap() {
    [ -f "$slot" ] || {
        echo "No $layout jar at $slot; run \"tools/starjava-check.sh check\" first" >&2
        exit 1
    }
    if [ "$layout" = ast ]; then
        : >"$saved_jar"
        cp "$astjar" "$slot"
        return
    fi
    mv "$slot" "$saved_jar"
    cp "$astjar" "$slot"
    if [ -d "$classes" ]; then
        mv "$classes" "$saved_classes"
    fi
}

# The classpath an application runs with: astjava's jar, every package's
# classes and every jar that starjava's packages distribute, as their Ant
# builds' built.classpath, and CLASSPATH (JAXB, javax.activation, JAI).
app_classpath() {
    local cp=$astjar d
    for d in "$starjava"/*/build/classes "$starjava"/splat/build/ids; do
        [ -d "$d" ] && cp=$cp:$d
    done
    for d in "$starjava"/splat/src/lib/contrib/*.jar "$starjava"/*/lib/*/*.jar; do
        [ -f "$d" ] && [ "$d" != "$slot" ] && cp=$cp:$d
    done
    if [ -n "${CLASSPATH:-}" ]; then
        cp=$cp:$CLASSPATH
    fi
    echo "$cp"
}

# Unpacks starjava's prebuilt native libraries for this machine (the
# <package>/src/lib/<arch>/*_libs.jar files, such as SPLAT's NDF library and
# jnihds) into $tmp/native.  A tree run from its build directories has no
# <starjava>/lib/<arch> for uk.ac.starlink.util.Loader to load them from, so
# SPLAT is given that directory as java.library.path.
native_libs() {
    local arch jar
    arch=$("$java" -XshowSettings:properties -version 2>&1 | sed -n 's/^ *os\.arch = //p')
    mkdir -p "$tmp/native"
    for jar in "$starjava"/*/src/lib/"$arch"/*_libs.jar; do
        [ -f "$jar" ] && (cd "$tmp/native" && unzip -q -o "$jar" -x 'META-INF/*')
    done
    return 0
}

if [ "$mode" = run ]; then
    if [ "$app" = splat ] && ! $splat; then
        echo "SPLAT needs these on CLASSPATH (see the header of $0): $missing" >&2
        exit 1
    fi
    [ -d "$starjava/$app/build/classes" ] || {
        echo "$app is not built; run \"tools/starjava-check.sh check\" first" >&2
        exit 1
    }
    swap
    cp=$(app_classpath)
    if [ "$app" = splat ]; then
        native_libs
        "$java" -Djava.library.path="$tmp/native" -cp "$cp" uk.ac.starlink.splat.SplatMain
    else
        mkdir -p "$tmp/astgui"
        "$javac" -nowarn -d "$tmp/astgui" -cp "$cp" "$starjava/astgui/src/testcases/TestPlotConfigFrame.java"
        "$java" -cp "$cp:$tmp/astgui" TestPlotConfigFrame
    fi
    exit 0
fi

# Builds the base packages and jniast, puts astjava's jar in jniast's place and
# runs jniast's tests against it.
check_jniast() {
    echo "Building starjava's packages with jniast"
    for pkg in $base_packages; do
        ant_in "$pkg" build
    done
    if $splat; then
        for pkg in $splat_base_packages; do
            ant_in "$pkg" build
        done
    fi
    ant_in jniast jars

    echo "Putting astjava's jar in the place of jniast's"
    swap

    echo "Running jniast's tests against astjava"
    src=$tmp/testcases
    out=$tmp/classes
    cp -R "$starjava/jniast/src/testcases" "$src"
    mkdir -p "$out"
    testcp=$astjar:$starjava/util/build/classes:$starjava/junit/lib/junit/junit.jar
    find "$src" -name '*.java' >"$tmp/sources"
    "$javac" -nowarn -encoding UTF-8 -d "$out" -cp "$testcp" "@$tmp/sources"

    expected=$tmp/expected
    sed -e 's/#.*//' -e '/^[[:space:]]*$/d' -e 's/[[:space:]].*//' \
        "$here/starjava-check/expected-failures.txt" | sort >"$expected"
    : >"$tmp/failed-tests"
    printf '  %-40s %s\n' "class" "result"
    while IFS= read -r f; do
        cls=${f#./}
        cls=${cls%.java}
        cls=${cls//\//.}
        log=$tmp/test-$cls.log
        if "$java" -Djava.awt.headless=true -cp "$testcp:$out:$src" junit.textui.TestRunner "$cls" >"$log" 2>&1; then
            result=$(grep -E '^OK \(' "$log" || echo "passed")
        else
            result=$(grep -E '^Tests run:' "$log" || echo "did not run")
        fi
        printf '  %-40s %s\n' "$cls" "$result"
        sed -n -E 's/^[0-9]+\) ([A-Za-z0-9_]+)\(([A-Za-z0-9_.]+)\).*/\2.\1/p' "$log" >>"$tmp/failed-tests"
        if ! grep -qE '^(OK|Tests run:)' "$log"; then
            tail -20 "$log" >&2
            failed=1
        fi
    done < <(cd "$src" && find . -name '*Test*.java' ! -path ./uk/ac/starlink/TestCase.java | sort)
    sort -u -o "$tmp/failed-tests" "$tmp/failed-tests"
    unexpected=$(comm -23 "$tmp/failed-tests" "$expected")
    passing=$(comm -13 "$tmp/failed-tests" "$expected")
    if [ -n "$unexpected" ]; then
        failed=1
        echo "Unexpected failures:"
        for t in $unexpected; do
            echo "  $t"
            grep -F -A8 ") ${t##*.}(${t%.*})" "$tmp/test-${t%.*}.log" | sed 's/^/    /'
        done
    fi
    if [ -n "$passing" ]; then
        failed=1
        echo "Tests in expected-failures.txt that passed (remove them from it):"
        for t in $passing; do
            echo "  $t"
        done
    fi
    echo "  $(wc -l <"$tmp/failed-tests" | tr -d ' ') failures, $(comm -12 "$tmp/failed-tests" "$expected" | wc -l | tr -d ' ') of them expected"
}

# Builds ast and the base packages with astjava's jar in place of ast's copy of
# its tracked jar, and runs ast's tests against astjava's jar.
check_ast() {
    echo "Building starjava's packages with ast"
    ant_in ast build
    echo "Putting astjava's jar in the place of ast's copy of its jar"
    swap
    for pkg in $base_packages; do
        ant_in "$pkg" build
    done
    if $splat; then
        for pkg in $splat_base_packages; do
            ant_in "$pkg" build
        done
    fi

    if cmp -s <(jar_classes "$tracked_jar") <(jar_classes "$astjar"); then
        echo "  ast/src/lib/starlink-ast.jar holds the same classes as astjava's jar"
    else
        echo "  ast/src/lib/starlink-ast.jar differs from astjava's jar (ast/README says how to update it)"
    fi

    echo "Running ast's tests against astjava"
    mkdir -p "$tmp/astlib"
    cp "$astjar" "$tmp/astlib/starlink-ast.jar"
    local log=$tmp/ant-ast-test.log
    if (cd "$starjava/ast" && "$ant" -noinput "-Dsrc.jars.dir=$tmp/astlib" test) >"$log" 2>&1; then
        :
    else
        failed=1
    fi
    printf '  %-40s %s\n' "class" "result"
    sed -n -E 's/^ *\[junit\] Testsuite: (.*)$/\1/p; s/^ *\[junit\] (Tests run: .*), Time elapsed.*$/\1/p' "$log" |
        paste - - | while IFS=$'\t' read -r cls result; do
        printf '  %-40s %s\n' "$cls" "$result"
    done
    if [ "$failed" -ne 0 ]; then
        grep -E 'error:|FAILED|Caused an ERROR' "$log" | head -40 >&2 || true
        tail -40 "$log" >&2
    fi
}

# Lists the CRC and name of each class and resource in a jar, without the
# manifest and Maven's files, whose contents name the build.
jar_classes() {
    unzip -v "$1" | awk '$NF !~ /^META-INF\// && $NF !~ /\/$/ && $7 ~ /^[0-9a-f]{8}$/ { print $7, $NF }' | sort -k2
}

failed=0
if [ "$layout" = ast ]; then
    check_ast
else
    check_jniast
fi

echo "Building the packages that use AST against astjava's jar"
for pkg in $ast_packages; do
    ant_in "$pkg" clean build
done
if $splat; then
    ant_in splat clean build
fi

if [ "$failed" -ne 0 ]; then
    echo "starjava check FAILED"
    exit 1
fi
if ! $splat; then
    echo "starjava check passed, but SPLAT was not built: these are not on CLASSPATH: $missing"
    exit 2
fi
echo "starjava check passed"
