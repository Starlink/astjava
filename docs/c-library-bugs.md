# Open bugs in the C library

Bugs in the C AST library (`reference/starlink-ast`) found while porting it to Java, each a candidate for an upstream fix.
Line numbers are those of `3d3f255f`, the previous pin, and of `1d0714fb`, the tip of the upstream pull request that hardens the library (Starlink/ast PR #104).
Every reproducer here was rerun against the sanitiser build of the pin, `51123135`: each bug is still present there, except where an entry says the pin fixes it.
Bugs that PR #104 fixes are not listed.

Each entry gives the C location, what happens, the consequence for a caller, what Java does, and a reproducer in [`c-library-bugs/`](c-library-bugs/), whose [`README.md`](c-library-bugs/README.md) says how to build and run them.
Where the Rust port's `docs/issues/c-library-quirks.md` already records the same bug, the entry says so.
To add an entry, give the same five things, with line numbers at the pin and at the newest upstream commit checked.
When an upstream commit in the pin fixes a bug, its entry says so and names the commit, and keeps its text while Java still behaves as the C before the fix; the entry is removed when Java follows the fixed C, and the commit that removes it names the fixing commit.

## Contents

- [Block averaging with a zero variance converts NaN to an integer type](#block-averaging-with-a-zero-variance-converts-nan-to-an-integer-type)
- [Flux conservation converts out-of-range products to an integer type](#flux-conservation-converts-out-of-range-products-to-an-integer-type)
- [Rebinning `int` data overflows `int` addition](#rebinning-int-data-overflows-int-addition)
- [Nearest-neighbour rebinning of `int` data converts out-of-range doubles to `int`](#nearest-neighbour-rebinning-of-int-data-converts-out-of-range-doubles-to-int)
- [The grid of a Region with more base Frame axes than current Frame axes fails](#the-grid-of-a-region-with-more-base-frame-axes-than-current-frame-axes-fails)
- [The overlap of a PointList and a PointList holding some of its points fails](#the-overlap-of-a-pointlist-and-a-pointlist-holding-some-of-its-points-fails)
- [A Polygon with vertices near 1e308 contains positions outside it](#a-polygon-with-vertices-near-1e308-contains-positions-outside-it)
- [Two equal 1-D SelectorMaps in series simplify to a UnitMap](#two-equal-1-d-selectormaps-in-series-simplify-to-a-unitmap)
- [Reading a `-TAB` header whose table is missing annuls a UnitMap twice](#reading-a--tab-header-whose-table-is-missing-annuls-a-unitmap-twice)
- [SwitchMap converts selector values outside the `int` range to `int`](#switchmap-converts-selector-values-outside-the-int-range-to-int)
- [A UnitNormMap with a bad centre writes outside its output](#a-unitnormmap-with-a-bad-centre-writes-outside-its-output)
- [An XphMap accepts positions up to a facet left of or below its grid](#an-xphmap-accepts-positions-up-to-a-facet-left-of-or-below-its-grid)
- [A ChebyMap cancels with a PolyMap of the same coefficients](#a-chebymap-cancels-with-a-polymap-of-the-same-coefficients)
- [`astChebyDomain` of an inverted ChebyMap with different numbers of inputs and outputs](#astchebydomain-of-an-inverted-chebymap-with-different-numbers-of-inputs-and-outputs)
- [A ChebyMap is written as SIP coefficients of powers](#a-chebymap-is-written-as-sip-coefficients-of-powers)
- [Simplifying a CmpMap changes the Invert attribute of a component it holds](#simplifying-a-cmpmap-changes-the-invert-attribute-of-a-component-it-holds)
- [Comparing two CmpMaps that share a component gives a wrong answer and changes the component](#comparing-two-cmpmaps-that-share-a-component-gives-a-wrong-answer-and-changes-the-component)
- [An IsA or End item whose value is an Object crashes the reader](#an-isa-or-end-item-whose-value-is-an-object-crashes-the-reader)
- [A FitsDigits of `INT_MIN` overflows `int`](#a-fitsdigits-of-int_min-overflows-int)
- [A Top, Bottom or Direction that is not a number set on a SpecFrame or TimeFrame recurses without end](#a-top-bottom-or-direction-that-is-not-a-number-set-on-a-specframe-or-timeframe-recurses-without-end)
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

### The overlap of a PointList and a PointList holding some of its points fails

- C location: `region.c` `OverlapX` (7165 at `51123135`), which at 7433 passes the mask `astRegPins` gives to `GetSubMesh` (3808), whose `astPointSet` at 3881 is asked for no points; `pointlist.c` `RegPins` (1902).
- What happens: `OverlapX` meshes the second PointList (its points), finds with `astRegPins` which of them are on the boundary of the first, and makes a PointSet of those that are not.
  Since `59aaa1be` `RegPins` checks every point of the first PointList against the points given, so when every point of the second is a point of the first, but not the other way round, `RegPins` finds the boundaries different while its mask marks every mesh point as on the boundary, and `GetSubMesh` asks for a PointSet of no points: `astOverlap` fails with AST__NPTIN, "astInitPointSet(PointSet): Number of points (0) is not valid."
  Before `59aaa1be`, `RegPins` checked only as many points of the first PointList as it was given, and found the PointList (1, 2), (3, 4) the same as the PointList (1, 2).
- Consequence: the overlap of two PointLists, one of which holds some of the other's points and nothing else, cannot be found.
- Java: as C (`RegionOverlap.subMesh`); `PointListTest.overlapsMatchC`, probe case `pointlist_subset` of `src/test/resources/probes/region_null_interval_pointlist_probe.c`; `docs/rust-c-differences.md`, "The overlap of a PointList and a PointList holding some of its points".
- Rust: makes an empty PointSet and goes on; not in its quirks file.
- Reproducer: `pointlist_subset_overlap`: the error, then `overlap 0 status 233933586`.

### A Polygon with vertices near 1e308 contains positions outside it

- C location: `polygon.c` `Cache` (597 at `51123135`), which takes the point inside the Polygon from `Polywidth` (4087), whose start, half way along an edge (4159), is not a number when the edge's length is infinite; `frame.c` `LineDef` (6878) tests its points only for `AST__BAD`; `polygon.c` `Transform` draws its lines from that point (6445).
- What happens: the length of an edge of the Polygon (0, 0), (1e308, 0), (0, 1e308) overflows to infinity, so the middle of that edge, and with it the point `Cache` keeps as inside the Polygon, is NaN.
  `LineDef` makes the line from that point to each point tested, which crosses no edge, so every point is taken to be inside.
- Consequence: such a Polygon contains every position: (1, 2), (50, 50), (0, 0), (-1, -1) and (0.1, 0.1) are all kept, though (-1, -1) is outside the triangle.
- Java: as C: its Frame geometry, as C's and Rust's since `0573fd06`, tests a coordinate only for `AST__BAD`, so it draws its lines from the point inside and keeps every position (`RegionHardeningCTest.polygons`); `docs/rust-c-differences.md`, "A Polygon with vertices near 1e308".
- Rust: its quirks file records it ("A Polygon with vertices near 1e308 contains positions outside it"), and the port mirrors it.
- Reproducer: `polygon_far_vertices`: `kept 1 1 1 1 1 status 0`.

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

- Fixed in the pin: `65c31510` ("xphmap: transform every position on the boundary of a used cell") rounds the facet indices down with `floor`, so that a position off the grid is bad; at `51123135` `xphmap_off_grid` gives the bad value for all four positions.
  The text below describes `3d3f255f`, which Java still follows.
- C location: `xphmap.c` `Transform`, whose facet indices `fx = ix/nppf` and `fy = iy/nppf` are at 759, 808, 1032, 1081, 1134 and 1191 (`fx = trunc( ix/nppf )` at 783, 832, 1056, 1105, 1158 and 1215 at `1d0714fb`), in the HPX12 and HPX0 forward transformations and every inverse transformation.
- What happens: the zero-based cell indices `ix = ceil( x - 1.5 )` and `iy = ceil( y - 1.5 )` are divided by the facet size `nppf` rounding towards zero, so a cell index from `-(nppf - 1)` to -1, which is outside the grid, gives facet index 0 and passes the test that the facet indices are those of the HPX layout; the position is then accepted wherever the sum of its cell indices is in the used part of the layout.
  At `1d0714fb` the indices are doubles but are still rounded towards zero with `trunc`, and a comment there says this is relied on: the Moc class can place a sky position on the lower edge of an HPX12 grid marginally outside it by rounding errors.
- Consequence: a position up to `nppf - 1` cells left of or below the grid is transformed as if it were on the grid rather than made bad: at order 1, (0, 4) is copied by an HPX12 XphMap and moved to (4, 8) by an HPX0 one, and at order 2 (-2, 8.5), three cells left of the grid, is copied (oracle `src/test/resources/oracle/xphmap.json`, from the Rust repository's `xphmap_probe.c`, holds the order 1 values).
  A position on the other sides of the grid, or a full facet or more outside it, is bad, so the accepted margin depends on the order and on which side of the grid the position lies.
- Java: as C (`XphMap.hpxCellSum`, `XphMapTest.positionsUpToAFacetOffTheGridAreAccepted`).
- Rust: as C (`xphmap.rs`, `hpx_cell`, integer division of `i64`); not in its quirks file.
- Reproducer: `xphmap_off_grid` (order 1 HPX12 and HPX0 forward at (0, 4); order 2 HPX12 forward at (-2, 8.5) and at (-3, 8.5), one cell further out, which is bad): `order 1 HPX12 forward 0 4 -> 0 4`, `order 1 HPX0 forward 0 4 -> 4 8`, `order 2 HPX12 forward -2 8.5 -> -2 8.5`.

### A ChebyMap cancels with a PolyMap of the same coefficients

- C location: `chebymap.c` `Equal` (413; 413), which calls PolyMap's `Equal` at 468 (468) and compares the bounding boxes only `if( astIsAChebyMap( that ) )` at 478 (478); `polymap.c` `Equal` (638; 658), which accepts any `that` for which `astIsAPolyMap` holds at 699 (719); and `polymap.c` `MapMerge` (3449; 3476), which takes every neighbour that is a PolyMap at 3953 (3980) and cancels it with the nominated one when `astEqual` holds at 3973 (4000).
- What happens: a ChebyMap is a PolyMap, so `MapMerge` offers a ChebyMap and a PolyMap applied in opposite directions to `astEqual`, and both classes' `Equal` compare only the coefficients when the two classes differ: a ChebyMap's Chebyshev coefficients are compared with the PolyMap's coefficients of powers, and the ChebyMap's bounding box is not compared at all.
- Consequence: simplifying changes the transformation: the ChebyMap 1 + T1(x') + 0.5 T2(x') over [0, 10] followed by the inverse of the PolyMap 1 + x + 0.5 x^2 maps 0 to -0.96875, and the UnitMap it simplifies to maps 0 to 0; with the PolyMap first it simplifies to a UnitMap too.
- Java: as C (`ChebyMap.equalTo`, `PolyMap.equalTo`, `ChebyMapProbeTest.cancelsWithAPolyMapOfTheSameCoefficients`); `docs/rust-c-differences.md`, "A ChebyMap compared with a PolyMap".
- Rust: `ChebyMap::equal` compares only with another ChebyMap, so the pair does not merge; not in its quirks file.
- Reproducer: `chebymap_polymap_cancel`: `equal 1 1`, `simplified class UnitMap`, `x 0: pair -0.96875 simplified 0`, and `reversed simplified class UnitMap`.

### `astChebyDomain` of an inverted ChebyMap with different numbers of inputs and outputs

- C location: `chebymap.c` `ChebyDomain` (245; 245), which takes the number of axes from the ChebyMap as it stands, `astGetNin( this )` at 342 and `astGetNout( this )` at 350 (the same at `1d0714fb`), and the box from the ChebyMap as created, chosen by `forward != astGetInvert( this )`; the box is read at 358 to 367 and mapped by `astMapBox` at 394.
- What happens: for an inverted ChebyMap the box chosen belongs to the other space, so the number of axes is that of the wrong space: the box is read for as many axes as the inverted ChebyMap has inputs (forward) or outputs (inverse), which is the number of axes of the other box.
- Consequence: for ChebyMap(1, 2) with both boxes, inverted, the forward domain fills one of the caller's two bounds and leaves the other unwritten, and the inverse domain reads two values of the one-axis forward box, beyond its end; without the requested box, `astMapBox` is asked for outputs that do not exist (AST__BADCI) or fewer than there are.
  A ChebyMap with as many inputs as outputs, or not inverted, is not affected.
- Java: `chebyDomain` returns, for each direction and Invert value, the box C chooses with that box's own number of axes, which is the number of inputs (forward) or outputs (inverse) of the ChebyMap as it stands (`ChebyMapProbeTest.givesTheDomainsWithUnequalAxes`); `docs/rust-c-differences.md`, "`astChebyDomain` of an inverted ChebyMap with different numbers of inputs and outputs".
- Rust: returns a stored box with its own number of axes; without the requested box it takes the number of axes from the ChebyMap as it stands, as C does, and gives bad bounds where `map_box` fails; not in its quirks file.
- Reproducer: `chebymap_inverted_domain`: `forward 1 axes 2: -1 -77 : 1 -77` (one bound of two written), then `AddressSanitizer: heap-buffer-overflow ... READ of size 8 ... in ChebyDomain chebymap.c:360`; built without the sanitisers it goes on to `astMapBox(ChebyMap): Output coordinate index (2) invalid - it should be in the range 1 to 1.` for the forward-only ChebyMap(2, 1), inverted.

### A ChebyMap is written as SIP coefficients of powers

- C location: `fitschan.c` `SIPIntWorld` (28888; 29547), which takes the first Mapping for which `astIsAPolyMap` holds at 29112 (29771), a ChebyMap among them; `ScalePolyInputs` (27289; 27864), called at 29215 (29874), which rebuilds it with `astPolyMap` from the coefficients `astPolyCoeffs` gives; and `AnalysePoly` (4402; 4523), called at 29226 (29885), which gives up for a Mapping without an iterative inverse at 4509 (4630) while `SIPIntWorld` goes on.
- What happens: a ChebyMap's coefficients, which multiply Chebyshev polynomials of its inputs normalised to its bounding box, are taken as coefficients of powers of the pixel offsets and written as SIP's A, B, AP and BP coefficients.
- Consequence: the header does not describe the FrameSet: a ChebyMap u = 50 T1(x/50) + 5 T2(x/50), v = 50 T1(y/50) + 3 T2(y/50) over [-50, 50] in a TAN FrameSet is written with `A_1_0 = 49` and `A_2_0 = 5`, and reading the header back maps pixel (1, 1) to (2.005, 1.507) where the FrameSet gives (-0.765, 1.570).
  The same FrameSet with a MathMap of the same transformation in place of the ChebyMap is not written at all (the reproducer's last line).
- Java: a ChebyMap is passed over when looking for the SIP polynomial (`FitsSipIntWorld.sipIntWorld`), so it is never written as SIP coefficients; with no other PolyMap the FrameSet is not written, as C does for the MathMap (`FitsSipIntWorldTest.aChebyMapIsNotWrittenAsSip`), and a plain PolyMap later in the Mapping, which C would not reach, is taken instead; `docs/rust-c-differences.md`, "A ChebyMap in a FrameSet written as SIP".
- Rust: `sip_int_world.rs` takes only a PolyMap, so a ChebyMap is passed over, as in Java; not in its quirks file.
- Reproducer: `chebymap_sip`: `written 1`, `A_1_0   =                 49.0`, `A_2_0   =                  5.0`, and `pixel 1 1: FrameSet -0.7650817839 1.570485557 header 2.005209305 1.507388147`; with the MathMap, `MathMap written 0 ncard 2 status 0`.

### Simplifying a CmpMap changes the Invert attribute of a component it holds

- C location: `splinemap.c` `MapMerge` (1620; 1786), which sets the nominated SplineMap's Invert attribute to the value the merge list applies it with at 1783 (1949), annuls its pointer when the SplineMap cancels with its neighbour at 1829 (1995), and sets the attribute back only when it did not, at 1851 (2017); `dssmap.c` `MapMerge` (845; 863), which does the same to the WinMap it absorbs: it sets the WinMap's attribute at 1021 (1039), annuls its pointer when the two merge at 1110 (1130), and sets the attribute back only when they did not, at 1138 (1158).
  The list is built by `cmpmap.c` `MapList` (1208; 1239) from the clones of the components that `mapping.c` `MapList` (7541; 7662) gives, so the Mapping in it is the CmpMap's own.
  Both cases are still present at `51123135`: `merge_invert` gives the output below.
- What happens: the merge list of an inverted CmpMap applies each component with the opposite of its own Invert value; when such a SplineMap cancels with its inverse, or such a WinMap is absorbed into a DssMap, the component is left with the list's value.
  Each Invert attribute that is set back is set back with `astSetInvert`, so one that was unset is left set to the value it had.
- Consequence: simplifying the inverse of a series CmpMap of a SplineMap and the inverse of an equal SplineMap b gives a UnitMap, as it should, but leaves b, which the caller may hold and use elsewhere, with Invert 0 where it was 1, so that it then transforms in the other direction; simplifying the inverse of a series CmpMap of an inverted DssMap and an inverted WinMap w does the same to w.
  The CmpMap itself is unaffected, since it applies each component with the Invert value it recorded.
- Java: sets each Invert attribute back as it was, set or unset, whether or not the Mappings merge, so a Mapping the caller holds is unchanged (`Mapping.cancelWithOppositeNeighbour`, used by `SplineMap.mapMerge`, and `DssMap.mapMerge`; `SplineMapProbeTest.simplifyingAnInvertedCmpMapLeavesTheSplineMapsAsTheyWere`, `DssMapTest.aMergeLeavesTheWinmapAsItWas`); the simplified Mapping is C's; `docs/rust-c-differences.md`, "SplineMap merges change Invert attributes" and "A DssMap merge leaves the WinMap's Invert attribute changed".
- Rust: compares or reads the Mappings in the list's orientations without changing them; not in its quirks file.
- Reproducer: `merge_invert`: `before: b Invert 1, b forward (0.5, 0.6) -> (0.25, 0.2)`, `simplified class UnitMap`, `after: b Invert 0, b forward (0.5, 0.6) -> (1, 1.8)`, then `before: w Invert 1, w forward (1, 1) -> (0.75, 0.75)`, `simplified class DssMap`, `after: w Invert 0, w forward (1, 1) -> (1.5, 1.5)`.

### Comparing two CmpMaps that share a component gives a wrong answer and changes the component

- C location: `cmpmap.c` `Equal` (458; 489), whose comparison without its expanded lists sets each component's Invert attribute to the value its list gives at 590 to 593 (621 to 624), calls `astEqual`, and sets the attributes back at 599 and 600 (630 and 631); `object.c` `astEqual_` (6045; 6146), which returns 1 when the two pointers are equal before calling any class's `Equal` (6047; 6148).
- What happens: when the two CmpMaps hold the same object at the same place, `astEqual` is given that object twice and returns 1, whatever Invert values the two lists apply it with.
  The attribute is then set back first to the value saved for the first list and then to the value saved for the second, which is the one just set for the first, so the object is left with the first list's value, and set where it may have been unset.
- Consequence: two CmpMaps that transform differently compare equal: a series CmpMap of a ZoomMap and a UnitMap equals the one made from the same ZoomMap while it was inverted, though one doubles and the other halves.
  The shared component, which the caller may hold, is left with its Invert attribute set; when the lists apply it with different values, it is left with the first list's, so it then transforms in the other direction.
  `Simplify` (`cmpmap.c`) compares CmpMaps this way, so simplifying `simplify/brad.map` changes the Invert attribute of its WcsMap from 1 to 0; the simplified Mapping transforms correctly, since a CmpMap applies each component with the Invert value it recorded.
- Java: as C, in both effects (`CmpMap.equalTo`, `AstObject.equals`); `brad.simp` records C's changed attribute; `docs/rust-c-differences.md`, "A CmpMap comparison changes a shared component's Invert attribute".
- Rust: compares owned copies in their list orientations, so nothing changes; not in its quirks file.
- Reproducer: `cmpmap_equal_shared`: `before: c1(1) = 2, c2(1) = 0.5, a Invert 0, set 0`, `astEqual(c1, c2) = 1`, `after: a Invert 0, set 1`.

### An IsA or End item whose value is an Object crashes the reader

- C location: `channel.c` `ReadClassData`, the `isa` test at 2848 and its `strcmp( val, class )` at 2850, and the `end` test with its `strcmp( val, object_class[ nest ] )` at 2875 (at `51123135`, the newest upstream commit checked).
- What happens: a line `IsA =` or `End =` in a dump is an item named `isa` or `end` whose value is an Object, read from the lines that follow, so `GetNextData` gives it no value string.
  `ReadClassData` tests the name before the value, takes the item for the keyword, and passes the null value to `strcmp`.
- Consequence: reading such a dump crashes (SEGV in `strcmp`).
- Java: reads the line as the item it is, as the Rust port does, so the dump fails with AST__BADIN (`NativeStream`; `CorruptInputTest`); `docs/rust-c-differences.md`, "An IsA or End item whose value is an Object".
- Rust: the same; its `docs/issues/c-library-quirks.md` records the bug as "An IsA or End item written as an Object value crashes the reader", with the inputs `native_read/isa-item-given-an-object` and `end-item-given-an-object` among its regressions.
- Reproducer: `isa_end_object_item`, and `isa_end_object_item isa`: AddressSanitizer reports a SEGV in `strcmp` called from `ReadClassData` at `channel.c:2875`, and at `channel.c:2850`.

### A FitsDigits of `INT_MIN` overflows `int`

- C location: `fitschan.c` `EncodeFloat` (10209 at `51123135`, the newest upstream commit checked), which takes the number of digits as `-digits` for a negative FitsDigits at 10287, and uses `ldigits - 1` as the precision of a value between -0.001 and -0.0001 at 10307.
- What happens: the FitsDigits attribute accepts any `int`, and for `INT_MIN` the negation overflows, as does the subtraction after it.
- Consequence: the card a FitsChan formats depends on how the library was compiled: the unoptimised build cannot encode the real part -5.1E-4 of a complex value (`AST__BDFTS`), and the build with the default flags writes it.
- Java: takes the size of FitsDigits as a `long`, so `INT_MIN` asks for as many digits as the field holds, and the value is written, as the build with the default flags and the Rust port write it (`FitsFormat.encodeFloatIn`; `FitsChanTest.fitsDigitsOfAnySizeWritesTheCard`).
- Rust: takes the size without overflow; not in its quirks file.
- Reproducer: `fitsdigits_int_min`: UBSan reports the negation at `fitschan.c:10287` and the subtraction at `fitschan.c:10307`, then `astFindFits(FitsChan): Cannot encode real part of a complex floating point value [-0.00051,1e+300] into a FITS header card for keyword 'C'.`

### A Top, Bottom or Direction that is not a number set on a SpecFrame or TimeFrame recurses without end

- C location: `specframe.c` `SetAttrib` (3708 at `51123135`, the newest upstream commit checked) and `timeframe.c` `SetAttrib` (4692), which take `Top`, `Bottom`, `Direction` and other axis names without an index by adding `(1)` and calling the Frame class's `SetAttrib`; `frame.c` `SetAttrib` (10712), whose generic axis path, after the Axis object refuses the setting, passes it without its index to the primary Frame of the axis through `astSetAttrib` (`object.c` 6158).
- What happens: the Frame class's `top(%d)= %lg` arm does not match a value that is not a number, so the setting goes to the Axis, which refuses it, and then to the primary Frame of the axis, which is the SpecFrame itself, whose `SetAttrib` adds `(1)` again.
- Consequence: `astSet( specframe, "Top=high" )` (or `Bottom`, `Direction`, and the same on a DSBSpecFrame or TimeFrame) calls itself until the stack overflows.
- Java: stops at the second visit and reports the Axis object's error, "astSet: The attribute setting "top=high" is invalid for a Axis.", as both libraries do for a plain Frame of one axis (`Frame.setOneAxisAttrib`; `AttrStringsOracleTest.anUnreadableAxisValueWithoutAnIndexIsAnError`); `docs/rust-c-differences.md`, "A Top, Bottom or Direction a SpecFrame or TimeFrame cannot read".
- Rust: the same; its `docs/issues/c-library-quirks.md` records the bug as "`astSet( specframe, "Top=x" )` recurses until the stack overflows".
- Reproducer: `specframe_top_recursion`, and `specframe_top_recursion time`: AddressSanitizer reports a stack-overflow, the stack repeating `SetAttrib` at `specframe.c:3708` (or `timeframe.c:4692`), `SetAttrib` at `frame.c:10712` and `astSetAttrib_` at `object.c:6158`.

## C quirks recorded with the differences from Rust

[`rust-c-differences.md`](rust-c-differences.md) is the other half of this record: its entries marked **C quirk** or **C bug** describe C behaviour that is at fault and that the Java port follows, or departs from, with what C, Rust and Java each do.
Many of those are wrong results with no memory error, found where the Java and Rust ports disagree, and some are among the entries above.
A bug found while porting that changes a result the Java port must match goes in both files: here, as an open bug for upstream, and there, as a difference that the port's behaviour depends on.
