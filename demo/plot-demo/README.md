# Plot checking tool

A Swing application for checking by eye what the Java library draws.
The "Grids" tab compares its `Plot` with the C library's, the "STC-S and MOC" tab shows regions read from STC-S and the cells of their Mocs, and the "3-D" tab shows a `Plot3D` that can be turned.

## The Grids tab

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

## The STC-S and MOC tab

Choose a document from the C library's STC-S corpus, `ast_tester/fixtures/stcs`; only those that describe a region on the sky are listed.
Its text is on the right, followed by any warnings from `StcsChan`.
The picture is in ICRS, centred on the region, in a TAN, ZEA or AIT projection as its extent needs.

What is drawn:

- the region's outline, or a cross for each of its points, in yellow;
- the cells of the Moc that the library makes of the region, in blue;
- with "CDS bracket", the cells that the CDS's programs find wholly inside the region, filled in orange, and those that the region only touches, outlined in orange;
- in heavy red, any cell of the Moc that the region does not touch according to the CDS.

The library puts a cell in a Moc if its centre is inside the region, so a right Moc has every orange filled cell and none beyond the orange outlines.
The line under the controls counts the cells that break either rule.
The CDS's cells are at one order only, and the box is disabled at any other.

Zoom with the mouse's wheel, about the pointer; drag to move; double click to see the whole picture again.
The view stays when the order or a layer changes, so the same piece of a boundary can be seen at one order after another.

The other controls:

- "MOC, order" shows or hides the Moc and sets its `MaxOrder`.
- "MinOrder = MaxOrder" tests every cell in the region's bounding box, and otherwise the search follows the region's boundary down from the lowest order.
  Testing every cell of a large region takes a few seconds at order 10 and about a minute at order 12; following the boundary takes about a second.
  A Moc that is no longer wanted is dropped when it is made, and meanwhile others are made beside it, three at a time.
- "Copy MOC" and "Copy JSON" put the Moc on the clipboard as a string or JSON MOC, which Aladin can load, to compare the cells there.
- "Attributes" applies to the grid only, on Enter.

A cell that the edge of the projection cuts is outlined and not filled.
The Moc of the whole sky is empty, as it is in the C library (issue 116 of Starlink/ast).

A Moc can also be printed without the window:

```sh
java -cp target/classes:$(cat target/cp.txt) uk.ac.starlink.ast.demo.PlotDemo moc polygon 8
```

## The 3-D tab

Choose a case from the list: the rows of `ast_tester/fixtures/plot3d/cases.txt` that draw only a grid.
The case `cube` is a FITS cube of right ascension, declination and frequency.

On the left is Java's `Plot3D`, drawn once through `DefaultGrf3D` and painted again from each viewpoint:

- drag to turn it, half a degree a pixel; the elevation stops at 89 degrees either way;
- turn the wheel to zoom;
- double click, or press "Reset view", for the first view.

Text lies in the plane of the face it labels, so it follows its axis, and it is turned over when it would be seen from behind or upside down.
The line under the controls gives the viewpoint and how long the last frame took.

On the right is C's picture of the case, from the viewpoint that C's logging module `grf3d_log.c` chooses, which is also Java's first view.
C's module draws text facing the screen, at the height its first letter has, so the text of the two differs in direction and shape but not in content or place.
It also stretches the picture to its page, so the pictures were made on a page of the shape that keeps a cube's proportions.
Its colours 1 and 2 are changed to PGPLOT's white and red.
The library's probe `src/test/resources/probes/plot3d_svg_probe.c` made the pictures.

The other controls:

- "Perspective" makes things further away smaller; without it, parallel lines stay parallel.
- "Text size" changes the height of the characters, and draws the grid again, since labels are placed by their size.
- "Attributes" applies to the `Plot3D` on Apply or Enter; `Grid=1` draws the grid lines on all three faces, `Grid_XY=1` on one, and `RootCorner=ULU` moves the corner where the faces meet.
  If a setting is refused, the reason is shown and the picture stays.

A label can lie over the numbers of its axis, as with the vertical axis of `test1`: C places it there, and Java does the same (`docs/c-library-bugs.md`).

A case can also be painted without the window:

```sh
java -cp target/classes:$(cat target/cp.txt) uk.ac.starlink.ast.demo.PlotDemo 3d cube cube.png
```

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
For the other tab they check that the outline and the cells are where `Plot` puts them, that every Moc keeps to the CDS's limits, the mouse's gestures, and that a result no longer wanted is dropped.
For the 3-D tab they check that every case is drawn from several viewpoints, the mouse's gestures, that settings that are refused leave the last picture, and the command.
