# astjava

A pure-Java port of the [Starlink AST](https://github.com/Starlink/ast) library for handling world coordinate systems.
Its public API, in package `uk.ac.starlink.ast`, matches that of jniast, the JNI interface to the C library that starjava uses, so applications can use it without native libraries.
Its behaviour follows the C library.

The library runs on Java 8 and later, and has no dependencies beyond the JDK.
It is licensed under the GNU Lesser General Public License, version 3 or later (see `LICENSE`).
It embeds part of [SnakeYAML](https://bitbucket.org/snakeyaml/snakeyaml), under the Apache License, version 2.0, in a package of its own (see `src/snakeyaml/README.md`).

## Status

The classes of jniast are ported, and `docs/reports` has a report on each phase of the work.
`YamlChan`, which jniast lacks, reads and writes any Object in AST's own YAML encoding, NATIVE, and reads the GWCS object of an ASDF file as a FrameSet and writes one.
Every documented function that C has for these classes can be called, including those that jniast lacks, but for the few that serve the C language and those the [phase 21 report](docs/reports/2026-12-25-phase21-report.md) lists.
`Moc` and `MocChan`, which jniast lacks too, hold and read and write multi-order coverage maps (MOCs) of the sky.
`StcsChan`, another class that jniast lacks, reads and writes STC-S descriptions of regions.
`Plot3D`, which jniast lacks as well, draws annotated grids round a three-dimensional coordinate system, and `uk.ac.starlink.ast.grf.DefaultGrf3D` shows them on the screen from any viewpoint.
With it, every public class of the C library is here.
The design is in `docs/superpowers/specs/2026-11-02-pure-java-ast-design.md`, with those of later phases beside it.

## Building and testing

The build needs JDK 21 to 26 and Maven 3.9 or later; the JAR it makes runs on Java 8.

    git submodule update --init reference/starlink-ast
    mvn verify

`mvn verify` compiles with Error Prone and runs Checkstyle, PMD, the tests and the formatting check.
`mvn test -Dtest=ZoomMapTest` runs one test class, and `mvn spotless:apply` formats the sources.
To run the tests on another Java runtime, such as Java 8, build as usual and name the runtime:

    mvn test -Djvm=/path/to/jdk8/bin/java

## Test data

The tests read the C library's language-neutral fixtures and oracle files from the `reference/starlink-ast` submodule (`ast_tester/fixtures`), pinned to the commit the Rust port pins.
Expected values come from the C library only: the oracle files directly, and the C probe tables committed in the Rust port, converted to JSON under `src/test/resources/oracle`.

## Reference sources

| Submodule | Contents |
| --- | --- |
| `reference/starlink-ast` | The C library, the final reference for behaviour, and the test fixtures |
| `reference/starlink-ast-rs` | The Rust port, from which most of this library is ported |
| `reference/starjava` | starjava, whose jniast package defines the API to match |
