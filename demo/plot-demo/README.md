# Plot checking tool

A Swing application for checking by eye that the Java library's `Plot` draws as the C library's does.
Choose a grid test case from the list of `ast_tester/fixtures/plot/cases.txt`; three panels show it side by side:

- Java's live drawing through `DefaultGrf`, built with jniast's pixel constructor for the panel's size and rebuilt when the window is resized;
  `DefaultGrf` blanks the box each text's glyphs cover with the colour the panel gives it through `setBackground` (the panel's own), as PGPLOT does, so grid lines stop short of labels; `DefaultGrf` blanks nothing unless it is given a colour or a component, as jniast draws;
- the SVG that `SvgGrf` writes for the same case in `testgrid.c`'s layout (graphics box 0.1 to 0.9), drawn by JSVG; `SvgGrf` draws with equal aspect by default, on the largest centred square of the 720 by 540 page inside a margin of four character heights as PGPLOT does, so circles stay round;
- C's reference SVG for the case, drawn by the same library; C's `grf_log.c` maps the page's width and height separately, so it draws circles as ellipses and its labels at a different size.

The case's attributes are in an editable field, applied as `Plot.set` applies a setting string (`Grid=1,Colour(axes)=3`).
The two Java panels redraw on Apply or Enter, and an attribute error appears under the field.
The C panel keeps showing C's picture for the case's own attributes and says so once the field differs.
Reset restores the case's attributes.

Colours follow PGPLOT's table in every panel.
The C panel by default shows the committed reference with colour 1 as PGPLOT draws it (white), which is what C's `grf_log.c` writes once its colour mapping is fixed.
The C panel's title says which view it shows; the recoloured view equals C's drawing with the colour fix because every committed reference uses only colour 1 and black.
The check box switches to C's committed reference as it stands, which draws colour 1 as red.

The live panel draws every primitive in `Colour=1` (PGPLOT's white) by setting it before the case's attributes, since `DefaultGrf`'s own default ink is black, invisible on the black page.
`cases.txt` sets no `Colour`, so no case's drawing is changed by this.

## Build and run

The demo is its own Maven project and is not part of the library's build or JAR.
It needs the library built from this tree in the local Maven repository, and the C library's fixtures from the submodule.
It compiles for Java 8, the minimum of JSVG, and is built with JDK 21.

```sh
git submodule update --init reference/starlink-ast
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home   # any JDK 21
mvn -DskipTests install                      # at the repository root: installs the library
cd demo/plot-demo
mvn verify                                   # builds the demo and runs its headless tests
mvn -q dependency:build-classpath -Dmdep.outputFile=target/cp.txt
java -cp target/classes:$(cat target/cp.txt) uk.ac.starlink.ast.demo.PlotDemo
```

The fixtures are found at `reference/starlink-ast/ast_tester/fixtures` in the working directory or any directory above it.
Run with `-Dplot.demo.fixtures=<directory>` to name another copy.

## Tests

`mvn test` needs no window (surefire runs with `java.awt.headless=true`).
The Java SVG panel differs from the C panel in layout by design, so the two are compared by eye for the content of the drawing, not for its pixels.
The tests check that every case draws through `DefaultGrf`, `SvgGrf` and `LogGrf`, that every panel paints every case onto an off-screen image, that the graphics box keeps the plot box's aspect ratio, that an attribute error is reported as `Plot.set` reports it, and that a panel under 100 pixels in either direction is refused with a message.
