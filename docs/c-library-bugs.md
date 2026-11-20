# Open bugs in the C library

Bugs in the C AST library (`reference/starlink-ast`) found while porting it to Java, each a candidate for an upstream fix.
Line numbers are those of the pinned C, `3d3f255f`, and of `1d0714fb`, the tip of the upstream pull request that hardens the library (Starlink/ast PR #104); every bug here is still present at both.
Bugs that PR #104 fixes are not listed.

Each entry gives the C location, what happens, the consequence for a caller, what Java does, and a reproducer in [`c-library-bugs/`](c-library-bugs/), whose [`README.md`](c-library-bugs/README.md) says how to build and run them.
Where the Rust port's `docs/issues/c-library-quirks.md` already records the same bug, the entry says so.
To add an entry, give the same five things, with line numbers at the pin and at the newest upstream commit checked.
An entry is removed when an upstream commit fixes the bug; the commit that removes it names the fixing commit, and the Java behaviour the entry describes is then checked against the fixed C.

## Contents

- [Block averaging with a zero variance converts NaN to an integer type](#block-averaging-with-a-zero-variance-converts-nan-to-an-integer-type)
- [Flux conservation converts out-of-range products to an integer type](#flux-conservation-converts-out-of-range-products-to-an-integer-type)
- [Rebinning `int` data overflows `int` addition](#rebinning-int-data-overflows-int-addition)
- [Nearest-neighbour rebinning of `int` data converts out-of-range doubles to `int`](#nearest-neighbour-rebinning-of-int-data-converts-out-of-range-doubles-to-int)
- [The grid of a Region with more base Frame axes than current Frame axes fails](#the-grid-of-a-region-with-more-base-frame-axes-than-current-frame-axes-fails)
- [A sky Polygon counts a crossing at a vertex twice](#a-sky-polygon-counts-a-crossing-at-a-vertex-twice)
- [Two equal 1-D SelectorMaps in series simplify to a UnitMap](#two-equal-1-d-selectormaps-in-series-simplify-to-a-unitmap)
- [Reading a `-TAB` header whose table is missing annuls a UnitMap twice](#reading-a--tab-header-whose-table-is-missing-annuls-a-unitmap-twice)
- [SwitchMap converts selector values outside the `int` range to `int`](#switchmap-converts-selector-values-outside-the-int-range-to-int)
- [A UnitNormMap with a bad centre writes outside its output](#a-unitnormmap-with-a-bad-centre-writes-outside-its-output)
- [An XphMap accepts positions up to a facet left of or below its grid](#an-xphmap-accepts-positions-up-to-a-facet-left-of-or-below-its-grid)
- [C quirks recorded with the differences from Rust](#c-quirks-recorded-with-the-differences-from-rust)

## Open

### Block averaging with a zero variance converts NaN to an integer type

- C location: `mapping.c` `InterpolateBlockAverage<X>` (`MAKE_INTERPOLATE_BLOCKAVE`, 5560 at `3d3f255f`, 5579 at `1d0714fb`), whose weight `pixwt = 1.0 / var` is at 5933, 6006 and 6089 (5952, 6025 and 6108); UBSan reports the conversion at the `signed char` instantiation, 6285 (6304).
- What happens: each input pixel is weighted by `1.0 / var`, and only a negative variance (and, with `AST__USEBAD`, a bad one) is left out.
  A zero variance makes the weight infinite, so the value `sum / wtsum` and its variance are NaN.
  A NaN passes the output's range test, so it is assigned and not counted as bad, and for `long`, `int`, `short` and `signed char` it is converted to the pixel type, which is undefined.
- Consequence: a variance of 0 is ordinary in integer data, and an integer output pixel whose block holds one gets whatever the platform's conversion gives: 0 on AArch64, while x86-64's conversion instructions give `INT_MIN` for `int` and `LONG_MIN` for `long`.
- Java: as the pinned library on AArch64 (`ResampleInterpolators.blockAverage`, `PixelArray.setResampled`); `docs/rust-c-differences.md`, "Block averaging with a zero variance".
- Rust: its quirks file records a different fault of the same function ("Block averaging with variances lets one pixel's bad variance decide for others"), not this one.
- Reproducer: `resample_rebin blockave_zero_variance.txt` (type `B`, `AST__BLOCKAVE`, variances, no `AST__USEBAD`): `mapping.c:6304:1: runtime error: nan is outside the range of representable values of type 'signed char'`.

### Flux conservation converts out-of-range products to an integer type

- C location: `mapping.c` `ConserveFlux<X>` (`MAKE_CONSERVEFLUX`, 960; 979), whose `out[ off_out ] *= factor` is at 974 (993); UBSan reports the conversion at the `short` and `signed char` instantiations, 997 and 998 (1016 and 1017).
- What happens: with `AST__CONSERVEFLUX` each output is scaled by the flux factor and the product converted back to the pixel type with no range check, which is undefined when it lies outside the type's range.
  The same function leaves alone any output equal to the bad value, so a good value that happens to equal it is not scaled.
- Consequence: an integer output whose scaled value is beyond its type's range can take any value; the pinned library on AArch64 converts to a 32-bit (or, for `long`, 64-bit) integer, saturating, and keeps the low 16 or 8 bits for `short` and `signed char`.
- Java: as the pinned library on AArch64 (`Resample.conserveFlux`, `PixelArray.set`); `docs/rust-c-differences.md`, "Flux conservation of an integer output beyond its type's range".
- Rust: saturates to the type's own range; not in its quirks file.
- Reproducer: `resample_rebin conserve_S_conv.txt` (`mapping.c:1016:1: runtime error: -48765.4 is outside the range of representable values of type 'short'`) and `resample_rebin conserve_B_conv.txt` (the same for `signed char` at 1017).

### Rebinning `int` data overflows `int` addition

- C location: `mapping.c` `SpreadKernel1<X>` (`MAKE_SPREAD_KERNEL1`, 17574; 17700), whose `out[ off_out ] += c` is at 18046, 18049, 18313, 18582 and 18585 (18172, 18175, 18439, 18708 and 18711); UBSan reports the overflow at the `int` instantiation, 18631 (18757).
  `SpreadNearest<X>` and `SpreadLinear<X>` add `CONV(IntType, c)`, an `int` for `int` data, the same way.
- What happens: the `int` instantiations of the spreading functions accumulate each contribution into the output pixel in `int` arithmetic, so a sum beyond the range of `int` is a signed overflow, which is undefined.
- Consequence: rebinning large `int` data can give any value for a pixel that several large contributions reach; the pinned library wraps.
- Java: as the pinned library: `PixelArray.add` wraps (`RebinSpreaders.deposit`); `docs/rust-c-differences.md`, "Adding a contribution to an `int` output pixel".
- Rust: adds through a `double` and saturates; not in its quirks file.
- Reproducer: `resample_rebin spreadkernel_I_overflow.txt`: `mapping.c:18757:1: runtime error: signed integer overflow: -1657627004 + -1157857441 cannot be represented in type 'int'`.

### Nearest-neighbour rebinning of `int` data converts out-of-range doubles to `int`

- C location: `mapping.c` `SpreadNearest<X>` (`MAKE_SPREAD_NEAREST`, 19646; 19772): each contribution `c = CONV(IntType,pfac*in_val)` at 19935, 20024 and 20116 (20061, 20150 and 20242), and each variance contribution `out_var[ off_out ] += CONV(IntType,in_var[ off_in ]*pfac*pfac)` at 19945, 20034 and 20126 (20071, 20160 and 20252); UBSan reports the conversion at the `int` instantiation, 20153 (20279).
- What happens: a contribution is converted to `int` with no range check, and a variance contribution, which `CONV`'s conditional leaves a `double`, is added to the `int` output variance in `double` and the sum converted back to `int`; either conversion is undefined beyond the range of `int`.
- Consequence: the output value or variance of a pixel can take any value once it passes the range of `int`; AArch64 saturates, and x86-64 gives `INT_MIN`.
- Java: as the pinned library on AArch64: `PixelArray.conv` and the variance sum use Java's saturating `(int)` cast (`RebinSpreaders.deposit`); `docs/rust-c-differences.md`, "Adding a contribution to an `int` output pixel".
- Rust: its quirks file records the same conversions for `B` and `UB` data only ("Rebinning `B` and `UB` data relies on out-of-range conversions wrapping").
- Reproducer: `resample_rebin spreadnearest_I_conv.txt`: `mapping.c:20279:1: runtime error: -4.29497e+09 is outside the range of representable values of type 'int'`.

### The grid of a Region with more base Frame axes than current Frame axes fails

- C location: `region.c` `RegBaseGrid` (7984; 8147), which makes a grid in the base Frame bounding box and passes it to `astBTransform` at 8091 (8254).
  At `3d3f255f` the grid first overflows the bounds `pointlist.c` `RegBaseBox` allocates (one element for each current Frame axis at 1614, filled for each base Frame axis at 1645); PR #104 fixes that overflow (`9b5a63a6`), and the failure below is what remains.
- What happens: `astGetRegionMesh` with surface 0 of a 2-D PointList mapped into a 1-D Frame by the protected `astMapRegion`, which keeps both base Frame axes, fails in `astBTransform` with AST__NCPIN: "astTransform(UnitMap): Bad number of coordinate values (2) in input PointSet."
- Consequence: no interior grid for such a Region.
  The public `astMapRegion` simplifies its result, so a caller reaches this only through Regions the library maps with the protected function.
  With the pinned library and no sanitiser the overflow corrupts the heap instead, and the call fails with "Number of points (-2) is not valid".
- Java: `Region.regBaseGrid` sizes the bounds by the base Frame, as PR #104 does, and fails as C does there, with AST__NCPIN from `bTransform` (whose message names the PointList where C's names a UnitMap); jniast's public Region API does not reach it, as its `mapRegion` simplifies.
  `docs/rust-c-differences.md`, "The bounding box of a PointList (`RegBaseBox`)", records the overflow at the pin.
- Rust: not in its quirks file.
- Reproducer: `pointlist_mapped_grid`: `grid points 0 status 233933522` after the error at `1d0714fb`; a heap-buffer-overflow in `RegBaseBox pointlist.c:1645` at `3d3f255f`.

### A sky Polygon counts a crossing at a vertex twice

- C location: `skyframe.c` `LineIncludes` (5761; 5840), whose test `t3 < -1.0E-10` is at 5833 (5912), with `polygon.c` `Transform` (6240; 6292).
- What happens: `Transform` counts the edges crossed by the line from the Polygon's point inside to the point tested, each edge including its start and not its end.
  `LineIncludes` takes a point up to 1e-10 radians behind the start of a line to be on it, so a crossing that rounding puts just before a vertex is on both edges there and is counted twice.
- Consequence: a point can be found on the wrong side of a sky Polygon.
  For a triangle round the north pole with its vertices at one latitude, the line from the point inside to the south pole passes through a vertex, and the pinned library (built with `-ffp-contract=off`) finds the south pole inside the triangle, so `astGetRegionBounds` gives -pi/2 as its lower latitude; the same C compiled with floating-point contraction allowed rounds the other way.
- Java: as C, by the same arithmetic (`SkyFrame.lineIncludes`, `Polygon`); `docs/rust-c-differences.md`, "A line from a sky Polygon's point inside that passes through a vertex", where `FrameLineTest` pins the tolerance itself.
- Rust: as C; not in its quirks file.
- Reproducer: `sky_polygon_vertex`: `north 1 south 1` with the pinned library, `north 1 south 0` with the sanitiser builds of `3d3f255f` and `1d0714fb`.

### Two equal 1-D SelectorMaps in series simplify to a UnitMap

- C location: `selectormap.c` `MapMerge` (543; 548), which compares at 758 (763) with `astEqual( map, slneb )`, and `Equal` (189; 194).
- What happens: `MapMerge` inverts the neighbouring SelectorMap, compares it with `astEqual`, inverts it back, and replaces the pair with a UnitMap when they are equal, intending to cancel a SelectorMap and its inverse.
  `Equal` compares the numbers of inputs, the Regions and the bad value but not the Invert attributes, and a 1-D SelectorMap has one input and one output whichever way round it is, so two equal 1-D SelectorMaps both applied forward are replaced too.
- Consequence: simplifying changes the transformation: the pair gives 1 for every good input, and the UnitMap gives the input.
  SelectorMaps of two or more dimensions are not affected, since the inverse has another number of inputs.
- Java: as C (`SelectorMap.mapMerge`); `docs/rust-c-differences.md`, "Two equal 1-D SelectorMaps in series simplify to a UnitMap".
- Rust: merges only when the Invert flags differ; not in its quirks file.
- Reproducer: `selectormap_merge`: `simplified class UnitMap`, and `in 2: pair 1 simplified 2`.

### Reading a `-TAB` header whose table is missing annuls a UnitMap twice

- C location: `fitschan.c` `TabMapping` (33898; 34596): the UnitMap of a linear axis at 34272 (34965), the two annuls at 34286 and 34287 (34979 and 34980), and `tmap0 = tmap2` at 34290 (34983); `GetNamedTable` (13912; 14307) reports AST__NOTAB.
- What happens: `TabMapping` builds the Mapping of the `-TAB` axes by appending each axis's Mapping `tmap2` in parallel to `tmap0`, and for the first axis sets `tmap0 = tmap2`, leaving both pointing at the same Object, a 1-D UnitMap when that axis is linear.
  For a later `-TAB` axis whose table neither the FitsChan nor a table source supplies, `GetNamedTable` reports an error, the block that makes the axis's Mapping is skipped, and `tmap2` still holds the first axis's UnitMap.
  No CmpMap is made, `tmap0` is annulled, which deletes the UnitMap, and then `tmap2`, the same pointer; `astAnnul` runs whatever the status, and its `astIsAObject` reads the freed Object.
- Consequence: a heap use after free reached through the public `astRead` of a FITS header with TabOK above 0, a first axis that is not `-TAB` and a later one that is, with its table missing.
  Without a sanitiser the read usually fails cleanly with "Failed to read FITS binary table from extension 'TABLE2'", since the freed block has not been reused; had another Object reused it, the second `astAnnul` would decrement or delete that Object.
- Java: `FitsWcsRead.tabMapping` reports AST__NOTAB with C's message at the first `-TAB` axis whose table the FitsChan does not hold, and keeps no shared reference to release twice; `FitsWcsReadTest` compares it with probe `src/test/resources/probes/lutmap_probe.c`, case `tab_other_extver`.
- Rust: not in its quirks file.
- Reproducer: `tab_missing_table`: `heap-use-after-free` in `astIsAObject_` from `astAnnul_` from `TabMapping fitschan.c:34980` at `1d0714fb` (34287 at `3d3f255f`); `tab_missing_table first`, with the `-TAB` axis first, fails cleanly.

### SwitchMap converts selector values outside the `int` range to `int`

- C location: `switchmap.c` `GetRoute` at 493 (499), which `Rate` calls with the selector value, and `Transform` at 1731, 1790 and 1809 (1737, 1796 and 1815), each `rindex = (int)( round( sel ) ) - 1`.
- What happens: only `AST__BAD` is excluded before the conversion, so a selector value beyond the range of `int`, an infinity or a NaN makes the conversion undefined, and a conversion giving `INT_MIN` makes the `- 1` a signed overflow, a second undefined step.
- Consequence: the documented result for a rounded selector below 1 or above the number of routes is no route and bad outputs.
  AArch64 and x86-64 both happen to give an index outside the routes, so both keep to it, but a conversion that kept the low 32 bits of a 64-bit integer would send 4294967297 to route 1.
- Java: converts as C does (`SwitchMap.routeIndex`), with Java's defined conversion, which leaves every such value outside the routes; `docs/rust-c-differences.md`, "A SwitchMap selector value beyond the range of `int`".
- Rust: its quirks file has the same bug ("SwitchMap converts its selector to `int` without a range check"); the Rust port compares the rounded value with the route range before converting.
- Reproducer: `switchmap_selector`: `switchmap.c:1737:22: runtime error: -1e+30 is outside the range of representable values of type 'int'` and `switchmap.c:1737:45: runtime error: signed integer overflow: -2147483648 - 1 cannot be represented in type 'int'`, and the same pairs at 1796, 1815 and 499.

### A UnitNormMap with a bad centre writes outside its output

- C location: `unitnormmap.c` `Transform`, whose branch for a centre with a bad coordinate sets `ptr_out[ point ][ coord_out ] = AST__BAD` at 1017 (1025 at `1d0714fb`).
- What happens: the indices are exchanged, the first of `ptr_out` being the coordinate and the second the point, so the loop over every point and output coordinate reads row pointers beyond the last output coordinate when there are more points than output coordinates, and writes beyond the end of a coordinate's array when there are more output coordinates than points.
- Consequence: a UnitNormMap whose centre holds `AST__BAD` (which the public constructor accepts, and which a null centre gives) corrupts memory or crashes when it transforms a number of points other than its number of outputs; when the numbers are equal it does make every output bad, as the code means to.
- Java: every output of every point is bad (`UnitNormMap.transformInto`); `docs/rust-c-differences.md`, "A UnitNormMap with a bad centre".
- Rust: its `docs/audits/mapping-c-parity.md` notes "C's bad-center branch indexes `ptr_out[point][coord]`, a C defect", not its quirks file; the Rust port makes every output bad.
- Reproducer: `unitnormmap_bad_centre` (a 1-D UnitNormMap with a bad centre transforming three points): `AddressSanitizer: heap-buffer-overflow ... READ of size 8 ... in Transform unitnormmap.c:1017`.

### An XphMap accepts positions up to a facet left of or below its grid

- C location: `xphmap.c` `Transform`, whose facet indices `fx = ix/nppf` and `fy = iy/nppf` are at 759, 808, 1032, 1081, 1134 and 1191 (`fx = trunc( ix/nppf )` at 783, 832, 1056, 1105, 1158 and 1215 at `1d0714fb`), in the HPX12 and HPX0 forward transformations and every inverse transformation.
- What happens: the zero-based cell indices `ix = ceil( x - 1.5 )` and `iy = ceil( y - 1.5 )` are divided by the facet size `nppf` rounding towards zero, so a cell index from `-(nppf - 1)` to -1, which is outside the grid, gives facet index 0 and passes the test that the facet indices are those of the HPX layout; the position is then accepted wherever the sum of its cell indices is in the used part of the layout.
  At `1d0714fb` the indices are doubles but are still rounded towards zero with `trunc`, and a comment there says this is relied on: the Moc class can place a sky position on the lower edge of an HPX12 grid marginally outside it by rounding errors.
- Consequence: a position up to `nppf - 1` cells left of or below the grid is transformed as if it were on the grid rather than made bad: at order 1, (0, 4) is copied by an HPX12 XphMap and moved to (4, 8) by an HPX0 one, and at order 2 (-2, 8.5), three cells left of the grid, is copied (oracle `src/test/resources/oracle/xphmap.json`, from the Rust repository's `xphmap_probe.c`, holds the order 1 values).
  A position on the other sides of the grid, or a full facet or more outside it, is bad, so the accepted margin depends on the order and on which side of the grid the position lies.
- Java: as C (`XphMap.hpxCellSum`, `XphMapTest.positionsUpToAFacetOffTheGridAreAccepted`).
- Rust: as C (`xphmap.rs`, `hpx_cell`, integer division of `i64`); not in its quirks file.
- Reproducer: `xphmap_off_grid` (order 1 HPX12 and HPX0 forward at (0, 4); order 2 HPX12 forward at (-2, 8.5) and at (-3, 8.5), one cell further out, which is bad): `order 1 HPX12 forward 0 4 -> 0 4`, `order 1 HPX0 forward 0 4 -> 4 8`, `order 2 HPX12 forward -2 8.5 -> -2 8.5`.

## C quirks recorded with the differences from Rust

[`rust-c-differences.md`](rust-c-differences.md) is the other half of this record: its entries marked **C quirk** or **C bug** describe C behaviour that is at fault and that the Java port follows, or departs from, with what C, Rust and Java each do.
Many of those are wrong results with no memory error, found where the Java and Rust ports disagree, and some are among the entries above.
A bug found while porting that changes a result the Java port must match goes in both files: here, as an open bug for upstream, and there, as a difference that the port's behaviour depends on.
