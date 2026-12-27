# Open bugs in the C library

Bugs in the C AST library (`reference/starlink-ast`) found while porting it to Java, each a candidate for an upstream fix.
Line numbers are at the commit an entry names, which for most entries is `8f08a9bd`, a pin before the present one, `b8c42f7b`.
Where an entry names no commit, they are those of `3d3f255f`, an earlier pin, and, after a semicolon or in parentheses, of `1d0714fb`, the tip of the upstream pull request that hardens the library (Starlink/ast PR #104).
Every reproducer here was rerun against the sanitiser build of the pin, `b8c42f7b`, and shows its bug there, but for one whose entry names another build; the times and sizes in an entry were measured on the build with the default flags of the commit the entry names.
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
- [The boundary mesh of a Polygon with a vertex at infinity converts NaN to `int`](#the-boundary-mesh-of-a-polygon-with-a-vertex-at-infinity-converts-nan-to-int)
- [A Polygon counts the crossings of a line from its reference point through a vertex wrongly](#a-polygon-counts-the-crossings-of-a-line-from-its-reference-point-through-a-vertex-wrongly)
- [A Channel writes an infinite value that it refuses to read](#a-channel-writes-an-infinite-value-that-it-refuses-to-read)
- [The overlap of a Region with no boundary mesh and a Region about the origin recurses without end](#the-overlap-of-a-region-with-no-boundary-mesh-and-a-region-about-the-origin-recurses-without-end)
- [The grid of a PointList grows to about the cube of its MeshSize](#the-grid-of-a-pointlist-grows-to-about-the-cube-of-its-meshsize)
- [Two equal 1-D SelectorMaps in series simplify to a UnitMap](#two-equal-1-d-selectormaps-in-series-simplify-to-a-unitmap)
- [Reading a `-TAB` header whose table is missing annuls a UnitMap twice](#reading-a--tab-header-whose-table-is-missing-annuls-a-unitmap-twice)
- [SwitchMap converts selector values outside the `int` range to `int`](#switchmap-converts-selector-values-outside-the-int-range-to-int)
- [A UnitNormMap with a bad centre writes outside its output](#a-unitnormmap-with-a-bad-centre-writes-outside-its-output)
- [A ChebyMap cancels with a PolyMap of the same coefficients](#a-chebymap-cancels-with-a-polymap-of-the-same-coefficients)
- [Simplifying a CmpMap changes the Invert attribute of a component it holds](#simplifying-a-cmpmap-changes-the-invert-attribute-of-a-component-it-holds)
- [Comparing two CmpMaps that share a component gives a wrong answer and changes the component](#comparing-two-cmpmaps-that-share-a-component-gives-a-wrong-answer-and-changes-the-component)
- [A FitsDigits of `INT_MIN` overflows `int`](#a-fitsdigits-of-int_min-overflows-int)
- [A Top, Bottom or Direction that is not a number set on a SpecFrame or TimeFrame recurses without end](#a-top-bottom-or-direction-that-is-not-a-number-set-on-a-specframe-or-timeframe-recurses-without-end)
- [Writing a FITS header takes about eight times as long for each axis WCSAXES adds](#writing-a-fits-header-takes-about-eight-times-as-long-for-each-axis-wcsaxes-adds)
- [A PolyMap's NiterInverse has no upper limit, so a dump can make its inverse run for hours](#a-polymaps-niterinverse-has-no-upper-limit-so-a-dump-can-make-its-inverse-run-for-hours)
- [The Jacobian of a PolyMap whose forward transformation has no terms is written through a null pointer](#the-jacobian-of-a-polymap-whose-forward-transformation-has-no-terms-is-written-through-a-null-pointer)
- [Writing a FITS header with a spectral axis takes minutes for some tens of WCS axes](#writing-a-fits-header-with-a-spectral-axis-takes-minutes-for-some-tens-of-wcs-axes)
- [The last index of one CD keyword sets the size of the CD matrix a FITS read translates](#the-last-index-of-one-cd-keyword-sets-the-size-of-the-cd-matrix-a-fits-read-translates)
- [A WcsMap with no projection whose latitude axis lies outside it reads past its parameters](#a-wcsmap-with-no-projection-whose-latitude-axis-lies-outside-it-reads-past-its-parameters)
- [A QV card with a string value crashes `SpecTrans`](#a-qv-card-with-a-string-value-crashes-spectrans)
- [A FrameSet whose nodes form a long chain overflows the stack](#a-frameset-whose-nodes-form-a-long-chain-overflows-the-stack)
- [A dump of a few kilobytes of large LutMaps needs gigabytes of memory](#a-dump-of-a-few-kilobytes-of-large-lutmaps-needs-gigabytes-of-memory)
- [An Ellipse whose primary axis has a length that is not a number reads uninitialised values](#an-ellipse-whose-primary-axis-has-a-length-that-is-not-a-number-reads-uninitialised-values)
- [A Region with a coordinate at infinity reaches `AST__INTER`](#a-region-with-a-coordinate-at-infinity-reaches-ast__inter)
- [CmpFrame `Centre` lends the Format of the wrong axis](#cmpframe-centre-lends-the-format-of-the-wrong-axis)
- [The PLplot and logging graphics modules draw a Colour index in colours other than PGPLOT's](#the-plplot-and-logging-graphics-modules-draw-a-colour-index-in-colours-other-than-pgplots)
- [A grid whose MajTickLen or MinTickLen is not a finite number never ends](#a-grid-whose-majticklen-or-minticklen-is-not-a-finite-number-never-ends)
- [`AxisGap` converts a NaN to an `int` and reads its table before the start](#axisgap-converts-a-nan-to-an-int-and-reads-its-table-before-the-start)
- [CmpRegion `RegTrace` tests its first component twice](#cmpregion-regtrace-tests-its-first-component-twice)
- [CmpRegion `RegSplit` maps an unsplit CmpRegion into its own Frame again](#cmpregion-regsplit-maps-an-unsplit-cmpregion-into-its-own-frame-again)
- [CmpRegion `RegSplit` ignores the CmpRegion's own Negated](#cmpregion-regsplit-ignores-the-cmpregions-own-negated)
- [`PurgeRows` counts a value of row 0 before the start of its array](#purgerows-counts-a-value-of-row-0-before-the-start-of-its-array)
- [The length of a Table column whose element count an `int` cannot hold overflows](#the-length-of-a-table-column-whose-element-count-an-int-cannot-hold-overflows)
- [The public `astMapPut1A` skips a Table's checks of the cell](#the-public-astmapput1a-skips-a-tables-checks-of-the-cell)
- [The public `astMapGet0A`, `astMapGet1A` and `astMapGetElemA` skip a Table's checks of the key](#the-public-astmapget0a-astmapget1a-and-astmapgetelema-skip-a-tables-checks-of-the-key)
- [XmlChan reads and writes XML that breaks XML 1.0 and Namespaces in XML](#xmlchan-reads-and-writes-xml-that-breaks-xml-10-and-namespaces-in-xml)
- [`ReadContent` formats a null string in two messages](#readcontent-formats-a-null-string-in-two-messages)
- [`ReadContent` uses an element it failed to make](#readcontent-uses-an-element-it-failed-to-make)
- [`ReadContent` counts the dashes that open a comment as dashes that close it](#readcontent-counts-the-dashes-that-open-a-comment-as-dashes-that-close-it)
- [The XML reader crashes on a comment, processing instruction or DOCTYPE before the document has a prologue](#the-xml-reader-crashes-on-a-comment-processing-instruction-or-doctype-before-the-document-has-a-prologue)
- [A read after one that returned an element written as an empty-element tag starts from the freed element](#a-read-after-one-that-returned-an-element-written-as-an-empty-element-tag-starts-from-the-freed-element)
- [`OutputText` reads past the end of its text when a cut falls there](#outputtext-reads-past-the-end-of-its-text-when-a-cut-falls-there)
- [Five teststc STC-X documents use the prefix `reg` without declaring it](#five-teststc-stc-x-documents-use-the-prefix-reg-without-declaring-it)
- [STC-X `AstroCoordAreaReader` formats the reference position with the value and axis of `astFormat` swapped](#stc-x-astrocoordareareader-formats-the-reference-position-with-the-value-and-axis-of-astformat-swapped)
- [The STC-X readers give a per-axis unit list such as `deg deg` to the unit mapper whole](#the-stc-x-readers-give-a-per-axis-unit-list-such-as-deg-deg-to-the-unit-mapper-whole)
- [The STC-X readers crash on a `<Name>` with no character data and on an `<Error2PA>` without a `<PosAngle>`](#the-stc-x-readers-crash-on-a-name-with-no-character-data-and-on-an-error2pa-without-a-posangle)
- [STC-X `RedshiftSys` tests for an angular unit with its `strstr` arguments the other way round](#stc-x-redshiftsys-tests-for-an-angular-unit-with-its-strstr-arguments-the-other-way-round)
- [STC-X `AstronTimeReader` takes an `<MJDTime>` or `<JDTime>` in the unit of the `<Time>` that holds it](#stc-x-astrontimereader-takes-an-mjdtime-or-jdtime-in-the-unit-of-the-time-that-holds-it)
- [STC-X `PolygonReader` reads a Polygon across longitude zero as the rest of the band](#stc-x-polygonreader-reads-a-polygon-across-longitude-zero-as-the-rest-of-the-band)
- [STC-X `AstroCoordsReader` crashes on a name that is not on the first axis](#stc-x-astrocoordsreader-crashes-on-a-name-that-is-not-on-the-first-axis)
- [SkyAxis `AxisIn` never returns for an infinite angle](#skyaxis-axisin-never-returns-for-an-infinite-angle)
- [A linear fit whose error is NaN is accepted](#a-linear-fit-whose-error-is-nan-is-accepted)
- [The XmlChan loader crashes on an `XmlLen` that is not an integer](#the-xmlchan-loader-crashes-on-an-xmllen-that-is-not-an-integer)
- [A YamlChan crashes on an Object in an entry called `SOURCE_TEXT`](#a-yamlchan-crashes-on-an-object-in-an-entry-called-source_text)
- [A YamlChan scales an `arcsec` celestial axis as `arcmin`](#a-yamlchan-scales-an-arcsec-celestial-axis-as-arcmin)
- [A YamlChan scales a `rad` axis beside a scaled one by an unset value](#a-yamlchan-scales-a-rad-axis-beside-a-scaled-one-by-an-unset-value)
- [A YamlChan reads a Julian or Besselian epoch or a Julian date given as a number as an MJD](#a-yamlchan-reads-a-julian-or-besselian-epoch-or-a-julian-date-given-as-a-number-as-an-mjd)
- [A YamlChan names a time format wrongly after another error](#a-yamlchan-names-a-time-format-wrongly-after-another-error)
- [A YamlChan reports a minor version that is too new as one that is too old](#a-yamlchan-reports-a-minor-version-that-is-too-new-as-one-that-is-too-old)
- [A YamlChan swaps the two numbers when a property has the wrong length](#a-yamlchan-swaps-the-two-numbers-when-a-property-has-the-wrong-length)
- [A YamlChan refuses a `rotate3d` that does not rotate](#a-yamlchan-refuses-a-rotate3d-that-does-not-rotate)
- [A YamlChan loses the domain of an `ortho_polynomial` that has a window](#a-yamlchan-loses-the-domain-of-an-ortho_polynomial-that-has-a-window)
- [A YamlChan reads every `ortho_polynomial` as a Chebyshev polynomial](#a-yamlchan-reads-every-ortho_polynomial-as-a-chebyshev-polynomial)
- [A YamlChan writes a TranMap of one Mapping twice with its forward transformation inverted](#a-yamlchan-writes-a-tranmap-of-one-mapping-twice-with-its-forward-transformation-inverted)
- [A YamlChan names every `wcs` with an empty string](#a-yamlchan-names-every-wcs-with-an-empty-string)
- [A YamlChan overwrites the Proxy of what it writes, and takes any Proxy for its own mark](#a-yamlchan-overwrites-the-proxy-of-what-it-writes-and-takes-any-proxy-for-its-own-mark)
- [A YamlChan overflows the stack writing a Mapping of many axes](#a-yamlchan-overflows-the-stack-writing-a-mapping-of-many-axes)
- [A YamlChan writes the inverse of a projection or a SphMap between scalings to degrees](#a-yamlchan-writes-the-inverse-of-a-projection-or-a-sphmap-between-scalings-to-degrees)
- [A YamlChan loses a factor when it merges two scalings between degrees and radians](#a-yamlchan-loses-a-factor-when-it-merges-two-scalings-between-degrees-and-radians)
- [A YamlChan writes a matrix that is not 2 by 2 as an `affine`](#a-yamlchan-writes-a-matrix-that-is-not-2-by-2-as-an-affine)
- [A YamlChan reports a null pointer for a SphMap whose inverse it cannot write](#a-yamlchan-reports-a-null-pointer-for-a-sphmap-whose-inverse-it-cannot-write)
- [A YamlChan reads a ChebyMap with an output of no terms with the wrong domain](#a-yamlchan-reads-a-chebymap-with-an-output-of-no-terms-with-the-wrong-domain)
- [Checking the lock of a TranMap or CmpMap takes twice as long for each one that holds one Mapping twice](#checking-the-lock-of-a-tranmap-or-cmpmap-takes-twice-as-long-for-each-one-that-holds-one-mapping-twice)
- [A YamlChan writes a bad element of a matrix as a number](#a-yamlchan-writes-a-bad-element-of-a-matrix-as-a-number)
- [The inverse of a TPN projection can fail at the reference pixel](#the-inverse-of-a-tpn-projection-can-fail-at-the-reference-pixel)
- [An image centred on the south pole at a longitude of 180 degrees is not written with the SFL projection](#an-image-centred-on-the-south-pole-at-a-longitude-of-180-degrees-is-not-written-with-the-sfl-projection)
- [A write that returns 0 leaves its table in the FitsChan](#a-write-that-returns-0-leaves-its-table-in-the-fitschan)
- [The reference position of an offset SkyFrame is written with its axes exchanged](#the-reference-position-of-an-offset-skyframe-is-written-with-its-axes-exchanged)
- [A singular matrix has an inverse if the scales of its axes differ enough](#a-singular-matrix-has-an-inverse-if-the-scales-of-its-axes-differ-enough)
- [Writing a cylindrical image on the equator after a change of system is an error](#writing-a-cylindrical-image-on-the-equator-after-a-change-of-system-is-an-error)
- [The size of a SwitchMap is found by reading past an array](#the-size-of-a-switchmap-is-found-by-reading-past-an-array)
- [Downsizing a Polygon whose boundary crosses itself uses the index of a vertex that was never set](#downsizing-a-polygon-whose-boundary-crosses-itself-uses-the-index-of-a-vertex-that-was-never-set)
- [The number of points of a quadratic fit overflows](#the-number-of-points-of-a-quadratic-fit-overflows)
- [A rebinning sequence is not started by a call with no input](#a-rebinning-sequence-is-not-started-by-a-call-with-no-input)
- [Null bounds with no input crash `astRebinSeq<X>`](#null-bounds-with-no-input-crash-astrebinseqx)
- [Rebinning sequences sum integer data in the type of the data](#rebinning-sequences-sum-integer-data-in-the-type-of-the-data)
- [astGetRegionDisc leaves a Region un-negated after an error](#astgetregiondisc-leaves-a-region-un-negated-after-an-error)
- [A Moc keeps the default uncertainty it had before its cells changed](#a-moc-keeps-the-default-uncertainty-it-had-before-its-cells-changed)
- [Adding a Moc to itself reads memory that has been freed](#adding-a-moc-to-itself-reads-memory-that-has-been-freed)
- [A pixel mask fails if the first axis of its cube is not a sky axis](#a-pixel-mask-fails-if-the-first-axis-of-its-cube-is-not-a-sky-axis)
- [A Moc of a PointList covers most of the sky](#a-moc-of-a-pointlist-covers-most-of-the-sky)
- [A Moc of a very small Region writes past an array on the stack](#a-moc-of-a-very-small-region-writes-past-an-array-on-the-stack)
- [The Moc of a small Polygon may hold the rest of the sky](#the-moc-of-a-small-polygon-may-hold-the-rest-of-the-sky)
- [The intersection of a Moc with nothing may not be empty](#the-intersection-of-a-moc-with-nothing-may-not-be-empty)
- [The boundary of a Moc with a high MaxOrder may need any amount of memory](#the-boundary-of-a-moc-with-a-high-maxorder-may-need-any-amount-of-memory)
- [A Moc keeps the grid of points inside it that it had before its cells changed](#a-moc-keeps-the-grid-of-points-inside-it-that-it-had-before-its-cells-changed)
- [The Moc of a Region that covers the whole sky is empty](#the-moc-of-a-region-that-covers-the-whole-sky-is-empty)
- [A StcsChan averages a range of Error values with a value it has not set](#a-stcschan-averages-a-range-of-error-values-with-a-value-it-has-not-set)
- [A StcsChan crashes on a redshift that ends with `unit` or with its type](#a-stcschan-crashes-on-a-redshift-that-ends-with-unit-or-with-its-type)
- [A StcsChan crashes on the flavours it does not support](#a-stcschan-crashes-on-the-flavours-it-does-not-support)
- [A StcsChan crashes on a Position without its values](#a-stcschan-crashes-on-a-position-without-its-values)
- [A StcsChan loses the Error of a StartTime or StopTime](#a-stcschan-loses-the-error-of-a-starttime-or-stoptime)
- [A StcsChan writes a time without its TimeOrigin](#a-stcschan-writes-a-time-without-its-timeorigin)
- [A StcsChan counts as written what it refuses to write](#a-stcschan-counts-as-written-what-it-refuses-to-write)
- [The dump of a StcsChan with StcsCoords or StcsProps set cannot be read back](#the-dump-of-a-stcschan-with-stcscoords-or-stcsprops-set-cannot-be-read-back)
- [A StcsChan changes the KeyMaps it writes](#a-stcschan-changes-the-keymaps-it-writes)
- [A StcsChan writes numbers in the format of another](#a-stcschan-writes-numbers-in-the-format-of-another)
- [A StcsChan writes a Position twice](#a-stcschan-writes-a-position-twice)
- [A StcsChan cannot write an AllSky that follows a time](#a-stcschan-cannot-write-an-allsky-that-follows-a-time)
- [A StcsChan reads a redshift without a Doppler definition as a wavelength](#a-stcschan-reads-a-redshift-without-a-doppler-definition-as-a-wavelength)
- [A StcsChan crashes on properties that no System has](#a-stcschan-crashes-on-properties-that-no-system-has)
- [The StcsProps attribute of a StcsChan cannot be cleared](#the-stcsprops-attribute-of-a-stcschan-cannot-be-cleared)
- [Plot3D pairs the Plot that labels an axis with the other Plot's axis](#plot3d-pairs-the-plot-that-labels-an-axis-with-the-other-plots-axis)
- [Removing a Frame from a Plot3D uses the old index of its pixel Frame](#removing-a-frame-from-a-plot3d-uses-the-old-index-of-its-pixel-frame)
- [A Plot3D updates its inner Plots before its axes are remapped](#a-plot3d-updates-its-inner-plots-before-its-axes-are-remapped)
- [A Plot made from a Plot never examines its last Frame's Domain](#a-plot-made-from-a-plot-never-examines-its-last-frames-domain)
- [Plot3D reports an unusable RootCorner without its text](#plot3d-reports-an-unusable-rootcorner-without-its-text)
- [Plot3D takes a plane's suffix out of the value of a setting](#plot3d-takes-a-planes-suffix-out-of-the-value-of-a-setting)
- [A Plot3D read from a dump has no graphics box](#a-plot3d-read-from-a-dump-has-no-graphics-box)
- [The Plot3D loader does not check PixFrm](#the-plot3d-loader-does-not-check-pixfrm)
- [Plot3D draws three edges of the box after an error](#plot3d-draws-three-edges-of-the-box-after-an-error)
- [A Plot3D's grid that fails leaves tick values in an inner Plot](#a-plot3ds-grid-that-fails-leaves-tick-values-in-an-inner-plot)
- [A Plot3D read from a dump loses the settings of single planes](#a-plot3d-read-from-a-dump-loses-the-settings-of-single-planes)
- [An outline that fails leaves its Region in a Plot3D](#an-outline-that-fails-leaves-its-region-in-a-plot3d)
- [A Plot3D has no values for attributes its grid works out](#a-plot3d-has-no-values-for-attributes-its-grid-works-out)
- [A Plot3D draws labels of a mirrored face towards the plot](#a-plot3d-draws-labels-of-a-mirrored-face-towards-the-plot)
- [For discussion upstream, not a bug: Regions with infinite bounds](#for-discussion-upstream-not-a-bug-regions-with-infinite-bounds)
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

- C location: `region.c` `OverlapX` (7306 at `8f08a9bd`), which at 7574 passes the mask `astRegPins` gives to `GetSubMesh` (3826), whose `astPointSet` at 3899 is asked for no points; `pointlist.c` `RegPins` (1902).
- What happens: `OverlapX` meshes the second PointList (its points), finds with `astRegPins` which of them are on the boundary of the first, and makes a PointSet of those that are not.
  Since `59aaa1be` `RegPins` checks every point of the first PointList against the points given, so when every point of the second is a point of the first, but not the other way round, `RegPins` finds the boundaries different while its mask marks every mesh point as on the boundary, and `GetSubMesh` asks for a PointSet of no points: `astOverlap` fails with AST__NPTIN, "astInitPointSet(PointSet): Number of points (0) is not valid."
  Before `59aaa1be`, `RegPins` checked only as many points of the first PointList as it was given, and found the PointList (1, 2), (3, 4) the same as the PointList (1, 2).
- Consequence: the overlap of two PointLists, one of which holds some of the other's points and nothing else, cannot be found.
- Java: as C (`RegionOverlap.subMesh`); `PointListTest.overlapsMatchC`, probe case `pointlist_subset` of `src/test/resources/probes/region_null_interval_pointlist_probe.c`; `docs/rust-c-differences.md`, "The overlap of a PointList and a PointList holding some of its points".
- Rust: makes an empty PointSet and goes on; not in its quirks file.
- Reproducer: `pointlist_subset_overlap`: the error, then `overlap 0 status 233933586`.

### A Polygon with vertices near 1e308 contains positions outside it

- C location: `polygon.c` `Cache` (597 at `8f08a9bd`), which takes the point inside the Polygon from `Polywidth` (4087), whose start, half way along an edge (4159), is not a number when the edge's length is infinite; `frame.c` `LineDef` (6878) tests its points only for `AST__BAD`; `polygon.c` `Transform` draws its lines from that point (6445).
- What happens: the length of an edge of the Polygon (0, 0), (1e308, 0), (0, 1e308) overflows to infinity, so the middle of that edge, and with it the point `Cache` keeps as inside the Polygon, is NaN.
  `LineDef` makes the line from that point to each point tested, which crosses no edge, so every point is taken to be inside.
- Consequence: such a Polygon contains every position: (1, 2), (50, 50), (0, 0), (-1, -1) and (0.1, 0.1) are all kept, though (-1, -1) is outside the triangle.
- Java: as C: its Frame geometry, as C's and Rust's since `0573fd06`, tests a coordinate only for `AST__BAD`, so it draws its lines from the point inside and keeps every position (`RegionHardeningCTest.polygons`); `docs/rust-c-differences.md`, "A Polygon with vertices near 1e308".
- Rust: its quirks file records it ("A Polygon with vertices near 1e308 contains positions outside it"), and the port mirrors it.
- Reproducer: `polygon_far_vertices`: `kept 1 1 1 1 1 status 0`.

### The boundary mesh of a Polygon with a vertex at infinity converts NaN to `int`

- C location: `polygon.c` `RegBaseMesh` (4384 at `8f08a9bd`, the newest upstream commit checked), which shares MeshSize among the edges in proportion to their lengths: the points per unit length, `mp`, are MeshSize over the total length (4501), and each edge has `1 + (int)( lens[ iv ]*mp )` points (4506, 4536, 4571).
- What happens: `astInitPolygon` accepts a vertex at infinity, as it refuses only `AST__BAD`; for the Polygon (0, 0), (inf, 0), (0, 1) two edges have an infinite length, so the total is infinite, `mp` is 0, and `inf*0` is a NaN, which is converted to `int`, which is undefined (UBSan: `polygon.c:4506:55: runtime error: nan is outside the range of representable values of type 'int'`, and again at 4536).
- Consequence: the number of mesh points depends on the platform: on AArch64 the conversion gives 0, so each edge has one point and the mesh is the three vertices; on x86-64 it gives `INT_MIN` (inferred, not run), which makes the count of points negative.
- Java: `(int)` of a NaN is 0 in Java, so the mesh is the vertices, C's on AArch64, on every platform (`Polygon.regBaseMesh`; `PolygonTest.infiniteVertexMatchesC`); `docs/rust-c-differences.md`, "Bad and non-finite vertices of a Polygon".
- Rust: `as usize` of a NaN is 0 (`polygon.rs` `region_base_mesh`), the same mesh; its quirks file records the Polygon ("A Polygon with a vertex at infinity leaves out positions inside it") but not the conversion.
- Reproducer: `polygon_infinite_vertex`: `mesh 3 points status 0`, after the UBSan reports above against the sanitiser build.

### A Polygon counts the crossings of a line from its reference point through a vertex wrongly

- C location: `polygon.c` `Transform` (6292 at `8f08a9bd`, the newest upstream commit checked), which takes a point as inside when the line from the Polygon's cached interior reference point to it (`astLineDef`, 6445) crosses an even number of edges (`astLineCrossing`, 6465); `frame.c` `LineCrossing` (6724) counts a crossing at `0 <= t1 < len1` and `0 <= t2 < len2` (6854), so a crossing at a vertex belongs to the second edge alone.
  Upstream records it as open in `docs/issues/2026-12-08-polygon-vertex-ray-crossing.md`.
- What happens: the line directions are unit vectors, whose components are not exactly representable, so when the line passes through a vertex the rounding of the crossing distances can put the crossing just before the end of the first edge or just before the start of the second, and the vertex is counted twice or not at all.
  For the triangle (7.5, 4.5), (55.5, 4.5), (7.5, 52.5), whose reference point is (19.5, 16.5), the points (60, 3), (63, 2) and (69, 0), outside it on the line through the vertex (55.5, 4.5), are kept, and their neighbours (60, 3.5) and (61, 3) are not, with the build of the pin without contraction (`build-ast-nofma`); the builds that contract multiply-adds (`build-ast`, `build-ast-o3`, `build-ast-san`) round differently and keep none of them.
  The square (0, 0), (10, 0), (10, 10), (0, 10), whose arithmetic is exact, does not keep (12, 12) on its diagonal.
- Consequence: `astTran<X>` and `astPointInRegion` on a Polygon in a basic Frame can misclassify a point collinear, to within rounding, with the reference point and a vertex; `astMask<X>` is affected only for such a point within the bounding box it consults, so `ast_tester/testmaskboundary.c` compares a Polygon's mask with `astTran2` only within the Polygon's bounding box.
- Java: as C without contraction: `Polygon.regBaseMask` and `Frame.lineCrossing` are the ports of `Transform` and `LineCrossing`, and keep the three points and not their neighbours (`PolygonTest.aLineThroughAVertexIsCountedAsC`); `MaskBoundaryCTest` compares a Polygon's mask with its transformation only within its bounding box, as C does.
- Rust: its quirks file records it ("A Polygon miscounts the boundary crossings of a line from its reference point through a vertex"), and the port mirrors it.
- Reproducer: `polygon_vertex_ray`: `triangle kept 1 1 1 0 0; square kept 0 status 0` against `build-ast-nofma` (built with `SANITIZE=`), and `triangle kept 0 0 0 0 0; square kept 0 status 0` against the sanitiser build, which contracts.

### A Channel writes an infinite value that it refuses to read

- C location: `channel.c` `WriteDouble` (4451 at `8f08a9bd`), which writes any value with `%.*g` (4575), and `ReadDouble` (2977), which refuses a value that is not finite (`astISFINITE`, 3072).
- What happens: an Object holding an infinite value, such as the Polygon (0, 0), (inf, 0), (0, 1), is written with the value `inf`; reading the dump back fails with AST__BADIN, "astRead(Channel): Illegal double precision floating point value "inf" read for "x3"", then "Failed to read the "points" Object value." and "Error while reading a Polygon from a Channel.".
- Consequence: a dump of such an Object, written without error, cannot be read back.
- Java: as C: the writer writes `inf` and the reader refuses it with C's messages (`PolygonTest.infiniteVertexMatchesC`, the `_dump` and `_reload` cases).
- Rust: not checked; its quirks file does not record it.
- Reproducer: `polygon_infinite_vertex dump`: `written: with inf` and `read back: nothing status 233933202`, after C's error report.

### The overlap of a Region with no boundary mesh and a Region about the origin recurses without end

- C location: `region.c` `OverlapX` (7306 at `8f08a9bd`, the newest upstream commit checked), which, when no boundary mesh of the first Region can be made (`astRegBaseMesh`, 7628), asks `astBndBaseMesh` (7663) for the part of its boundary inside a box of twice the bounds of the second Region's mesh; `BndBaseMesh` (1776), which tests the Region against that box with `astOverlap` (1868).
- What happens: since `93432265` `BndBaseMesh` refuses a Region that neither it nor its negation bounds, but a bounded Region can still have no boundary mesh: a Polygon of one vertex, or of coincident vertices, whose `RegBaseMesh` reports "The boundary of the supplied Polygon has an undefined length".
  `astOverlap` of such a Region and the box goes to `OverlapX` again, which finds no mesh of the Region again and asks `BndBaseMesh` again, for a box of twice the bounds of the first box's mesh, and so on.
  A visit can succeed only through the boundary mesh of the AND of the Region and the box, which needs the Region's own mesh, so each visit ends by failing: when the bounds grow they become infinite after about 1000 visits, and the overlap fails with "The current implementation of astOverlap cannot determine the overlap between the supplied Regions"; when every bound is zero, a box about the origin, they never grow, and the recursion has no end.
- Consequence: `astOverlap` of a Polygon of one vertex and a PointList holding only the origin (or a Region whose mesh points are all at the origin) overflows the stack; with any other second Region it fails as above, after recursing more than 1000 deep (6134 frames of the unoptimised build for a Circle of radius 1 about the vertex).
- Java: refuses the second visit to `BndBaseMesh` for the same Region, so the first visit fails at once and `astOverlap` reports C's error (`RegionOverlap.bndBaseMesh`, `Region.isInBndBaseMesh`; `PolygonTest.overlapAskingForABoxThatCannotGrowEnds`, and `PolygonTest.coincidentVerticesMatchC` for C's error); `docs/rust-c-differences.md`, "A second visit to `BndBaseMesh` for the same Region".
- Rust: recurses as C does: the overlap of a Polygon of one vertex and a PointList of the origin overflows the stack of the main thread; not in its quirks file.
- Reproducer: `polygon_box_overlap`: against the build with the default flags, a SIGSEGV (exit status 139) after 0.7 s, with a peak of 400 MB; against the sanitiser build, AddressSanitizer reports a stack-overflow, the stack repeating `BndBaseMesh` at `region.c:1868`, `Overlap` at `region.c:7303` and `OverlapX` at `region.c:7663`.
  `polygon_box_overlap circle` gives the error, then `overlap 0 status 233933410`, in 0.05 s.

### The grid of a PointList grows to about the cube of its MeshSize

- C location: `region.c` `RegBaseGrid` (8288 at `8f08a9bd`, the newest upstream commit checked), which grids the Region's bounding box with a Box (`astRegBaseGrid`, 8389), transforms the whole grid with the Region (`astBTransform`, 8395), copies the points inside into a PointSet as large as the grid (8404), and, unless the count is within 5% of MeshSize, scales the Box's MeshSize by MeshSize over the count, `np *= (double)meshsize/(double)ipr` (8451), up to three grids; `prism.c` `RegBaseMesh` (2085), which asks for a grid of each component (`astRegGrid`, 2243), of a quarter of the Prism's MeshSize for a component of two axes extruded along one (2215).
- What happens: a PointList holds only the grid points that fall on its points, so the count stays at a few points whatever the size of the grid, and the grid grows twice by MeshSize over that count, to about MeshSize³/4 points for a PointList of two points on the corners of its bounding box.
  For the Prism of the PointList (1, 1), (2, 2) and the Interval 0 to 1, whose default MeshSize is 2000, the PointList's grid is 31 million points; at a MeshSize of 2500 it is 61 million, at 3000 105 million.
  At a MeshSize of 10000 the third size, 3.9e9, is beyond the range of `int`, and converting it is undefined (UBSan: `region.c:8310:19: runtime error: 3.90625e+09 is outside the range of representable values of type 'int'`); on AArch64 it becomes `INT_MAX`, whose grid C then tries to allocate (34 GB for its first array).
- Consequence: the boundary mesh of such a Prism (its mesh, or an overlap that meshes it) needs memory and time in proportion to the cube of a MeshSize a caller or a dump can set: with the default flags C peaks at 2.0 GB in 1.5 s for a MeshSize of 2000, 3.9 GB in 3.0 s for 2500, and 6.8 GB in 5.3 s for 3000, and at 10000 it asks for more memory than there is.
- Java: grows the grid as C does, with the conversion saturating at `Integer.MAX_VALUE` as Rust's does, but transforms the grid a block of points at a time, each block with the PointList as it was when the grid began, as C's single transformation sees it, and keeps only the points inside (`Region.regBaseGrid`), so that it holds the grid itself but no copy of it; with the parallel collector the Prism's mesh fits a heap of 768 MB at a MeshSize of 2000 (`PrismTest.pointListPrismMatchesC`; 640 MB is too little), 1.5 GB at 2500 (1.25 GB is too little), and 3 GB at 3000 (2 GB is too little), and at 10000 fails with `OutOfMemoryError` at once in a heap of any size tried, up to 8 GB, instead of an `AstException`.
- Rust: the same growth (`data.rs` `region_base_grid`, whose `as i32` saturates), keeping only the points inside: built for release it peaks at 1.6 GB in 1.6 s for a MeshSize of 2000, 3.1 GB in 3.1 s for 2500, and 5.3 GB in 5.5 s for 3000 (10000 not run); not in its quirks file.
- Reproducer: `pointlist_grid_growth`, with the MeshSize as its argument (2000 if none): `MeshSize 2000 mesh 68 points status 0`; the times and peaks above come from the build with the default flags, under `/usr/bin/time -l`.
  `pointlist_grid_growth 10000` against the sanitiser build, with `ASAN_OPTIONS=allocator_may_return_null=1,max_allocation_size_mb=4096` so that the allocation fails rather than the machine running out of memory, gives the UBSan report above and then `Failed to allocate 34358329600 bytes of memory.` and `MeshSize 10000 mesh 0 points status 233933562`.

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

### A ChebyMap cancels with a PolyMap of the same coefficients

- C location: `chebymap.c` `Equal` (413; 413), which calls PolyMap's `Equal` at 468 (468) and compares the bounding boxes only `if( astIsAChebyMap( that ) )` at 478 (478); `polymap.c` `Equal` (638; 658), which accepts any `that` for which `astIsAPolyMap` holds at 699 (719); and `polymap.c` `MapMerge` (3449; 3476), which takes every neighbour that is a PolyMap at 3953 (3980) and cancels it with the nominated one when `astEqual` holds at 3973 (4000).
- What happens: a ChebyMap is a PolyMap, so `MapMerge` offers a ChebyMap and a PolyMap applied in opposite directions to `astEqual`, and both classes' `Equal` compare only the coefficients when the two classes differ: a ChebyMap's Chebyshev coefficients are compared with the PolyMap's coefficients of powers, and the ChebyMap's bounding box is not compared at all.
- Consequence: simplifying changes the transformation: the ChebyMap 1 + T1(x') + 0.5 T2(x') over [0, 10] followed by the inverse of the PolyMap 1 + x + 0.5 x^2 maps 0 to -0.96875, and the UnitMap it simplifies to maps 0 to 0; with the PolyMap first it simplifies to a UnitMap too.
- Java: as C (`ChebyMap.equalTo`, `PolyMap.equalTo`, `ChebyMapProbeTest.cancelsWithAPolyMapOfTheSameCoefficients`); `docs/rust-c-differences.md`, "A ChebyMap compared with a PolyMap".
- Rust: `ChebyMap::equal` compares only with another ChebyMap, so the pair does not merge; not in its quirks file.
- Reproducer: `chebymap_polymap_cancel`: `equal 1 1`, `simplified class UnitMap`, `x 0: pair -0.96875 simplified 0`, and `reversed simplified class UnitMap`.

### Simplifying a CmpMap changes the Invert attribute of a component it holds

- C location: `splinemap.c` `MapMerge` (1620; 1786), which sets the nominated SplineMap's Invert attribute to the value the merge list applies it with at 1783 (1949), annuls its pointer when the SplineMap cancels with its neighbour at 1829 (1995), and sets the attribute back only when it did not, at 1851 (2017); `dssmap.c` `MapMerge` (845; 863), which does the same to the WinMap it absorbs: it sets the WinMap's attribute at 1021 (1039), annuls its pointer when the two merge at 1110 (1130), and sets the attribute back only when they did not, at 1138 (1158).
  The list is built by `cmpmap.c` `MapList` (1208; 1239) from the clones of the components that `mapping.c` `MapList` (7541; 7662) gives, so the Mapping in it is the CmpMap's own.
  Both cases are still present at `8f08a9bd`: `merge_invert` gives the output below.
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

### A FitsDigits of `INT_MIN` overflows `int`

- C location: `fitschan.c` `EncodeFloat` (10209 at `8f08a9bd`, the newest upstream commit checked), which takes the number of digits as `-digits` for a negative FitsDigits at 10287, and uses `ldigits - 1` as the precision of a value between -0.001 and -0.0001 at 10307.
- What happens: the FitsDigits attribute accepts any `int`, and for `INT_MIN` the negation overflows, as does the subtraction after it.
- Consequence: the card a FitsChan formats depends on how the library was compiled: the unoptimised build cannot encode the real part -5.1E-4 of a complex value (`AST__BDFTS`), and the build with the default flags writes it.
- Java: takes the size of FitsDigits as a `long`, so `INT_MIN` asks for as many digits as the field holds, and the value is written, as the build with the default flags and the Rust port write it (`FitsFormat.encodeFloatIn`; `FitsChanTest.fitsDigitsOfAnySizeWritesTheCard`).
- Rust: takes the size without overflow; not in its quirks file.
- Reproducer: `fitsdigits_int_min`: UBSan reports the negation at `fitschan.c:10287` and the subtraction at `fitschan.c:10307`, then `astFindFits(FitsChan): Cannot encode real part of a complex floating point value [-0.00051,1e+300] into a FITS header card for keyword 'C'.`

### A Top, Bottom or Direction that is not a number set on a SpecFrame or TimeFrame recurses without end

- C location: `specframe.c` `SetAttrib` (3708 at `8f08a9bd`, the newest upstream commit checked) and `timeframe.c` `SetAttrib` (4692), which take `Top`, `Bottom`, `Direction` and other axis names without an index by adding `(1)` and calling the Frame class's `SetAttrib`; `frame.c` `SetAttrib` (10712), whose generic axis path, after the Axis object refuses the setting, passes it without its index to the primary Frame of the axis through `astSetAttrib` (`object.c` 6158).
- What happens: the Frame class's `top(%d)= %lg` arm does not match a value that is not a number, so the setting goes to the Axis, which refuses it, and then to the primary Frame of the axis, which is the SpecFrame itself, whose `SetAttrib` adds `(1)` again.
- Consequence: `astSet( specframe, "Top=high" )` (or `Bottom`, `Direction`, and the same on a DSBSpecFrame or TimeFrame) calls itself until the stack overflows.
- Java: stops at the second visit and reports the Axis object's error, "astSet: The attribute setting "top=high" is invalid for a Axis.", as both libraries do for a plain Frame of one axis (`Frame.setOneAxisAttrib`; `AttrStringsOracleTest.anUnreadableAxisValueWithoutAnIndexIsAnError`); `docs/rust-c-differences.md`, "A Top, Bottom or Direction a SpecFrame or TimeFrame cannot read".
- Rust: the same; its `docs/issues/c-library-quirks.md` records the bug as "`astSet( specframe, "Top=x" )` recurses until the stack overflows".
- Reproducer: `specframe_top_recursion`, and `specframe_top_recursion time`: AddressSanitizer reports a stack-overflow, the stack repeating `SetAttrib` at `specframe.c:3708` (or `timeframe.c:4692`), `SetAttrib` at `frame.c:10712` and `astSetAttrib_` at `object.c:6158`.

### Writing a FITS header takes about eight times as long for each axis WCSAXES adds

- C location: `fitschan.c` `IsMapLinear` (20077 at `8f08a9bd`, the newest upstream commit checked), called from `LogAxis` (21558) and `OtherAxes` (25313) as `Write` describes each axis, through `cmpmap.c` `MapSplit` (3096).
- What happens: five cards describe a 2-dimensional image with nine WCS axes:

  ```text
  CTYPE1  = 'OFLN-TAN'           / Offset longitude
  CTYPE2  = 'OFLT-TAN'           / Offset latitude
  CRVAL2  =                0.000 / Reference offset lat (deg)
  CRPIX2  =               50.500 / Reference pixel
  WCSAXES =                    9
  ```

  Reading them is immediate, but writing the FrameSet read from them back to a FitsChan with the Encoding that read it (FITS-WCS) splits the pixel-to-WCS CmpMap once for each output `IsMapLinear` tests, and the time grows about eightfold with each axis `WCSAXES` adds: the build of `c0962e3d` with the default flags takes 0.33 s, 2.6 s and 26 s for 7, 8 and 9 axes on macOS AArch64, and 10 axes took 307 s at `8f08a9bd`.
  `WCSAXES` may be as large as 99.
- Consequence: a header of a few cards makes any program that writes the WCS it reads (a copy, a reprojection) run for minutes or longer.
- Java: as C, since `FitsIsMapLinear.isMapLinear` and `CmpMap.mapSplit` follow it: 0.22 s, 1.0 s and 11 s for 7, 8 and 9 axes, and 168 s for 10 when last timed, on the same machine, nine axes at the fuzz targets' limit of 10 s, on one side of it or the other from run to run.
  So the input `fuzz/open/fitschan_read_write/slow-write-of-ten-axes` of `src/test/resources`, which `OpenFindingsTest` holds, is these cards with `WCSAXES = 10`, well over the limit.
  A SIP distortion makes each split slower: `fuzz/open/fitschan_read_write/write-of-nine-axes-with-sip`, which the fuzz driver made from a header of three axes, a SIP distortion and a frequency axis by adding `WCSAXES = 9`, has not finished its write after 80 s here, nor after 100 s in C at `8f08a9bd`, where Java and C split the CmpMap holding the SIP PolyMap for each output.
  `fuzz/open/fitschan_read_write/write-of-nine-axes-with-sip-and-an-undefined-crval` is a second such header, with a CRVAL1 that cannot be read, whose write has not finished after 45 s here nor after 60 s in C at `c0962e3d`.
- Rust: the same; its `docs/issues/c-library-quirks.md` records it as "Writing a FITS header takes about eight times as long for each axis WCSAXES adds", with the five cards above among its fuzz targets' open findings (`slow-write-of-nine-axes`).
- Reproducer: `fuzz_entry fits ../../src/test/resources/fuzz/open/fitschan_read_write/slow-write-of-ten-axes`, run from this directory: `write to a FitsChan 306.528 s` with the build of the pin with the default flags; with `write-of-nine-axes-with-sip` in its place the write has not finished after 100 s at `8f08a9bd`.

### A PolyMap's NiterInverse has no upper limit, so a dump can make its inverse run for hours

- C location: `polymap.c` `SetNiterInverse` and `GetNiterInverse` (6481 to 6485 at `51123135`; 6617 to 6625 at `8f08a9bd`, the newest upstream commit checked), the loader's `astReadInt( channel, "niterinv", ... )` (7752; 7919), and `IterInverse` (2501; 2561), which takes the attribute as its limit on iterations at 2656 (2731).
  `4aae11f8` ("Reject unusable TolInverse and NiterInverse values"), in the pin, rejects a negative value but sets no upper limit.
- What happens: NiterInverse, the most iterations the iterative inverse of a PolyMap makes for each point, defaults to 4, and any value is accepted, from a setting or from a dump's `NiterInv`.
  A dump of a PolyMap with `IterInv = 1` and `NiterInv = 2147483647` makes the inverse transformation iterate each point that does not converge two billion times, as none does for `x**2 + 0.5*x + 100` and a target of zero.
- Consequence: a dump of a few lines makes any program that uses the inverse of the Mapping it reads stop responding.
- Java: as C (`PolyMap.iterInverse`): the inverse of six points has not finished after 10 s; the dump is the input `fuzz/open/native_read/polymap-niterinverse-that-never-converges` of `src/test/resources`, which `OpenFindingsTest` holds.
- Rust: the same; its `docs/issues/c-library-quirks.md` records it as "A PolyMap's NiterInverse has no upper limit, so a dump can make its inverse run for hours", with a dump of a FrameSet among its fuzz targets' open findings; since `e256cf92` C finds every position of that one bad at the first step (`fuzz/regressions/native_read/polymap-niterinverse-of-two-billion` of `src/test/resources`).
- Reproducer: `fuzz_entry native ../../src/test/resources/fuzz/open/native_read/polymap-niterinverse-that-never-converges`, run from this directory: the forward transformation takes 0.000 s, and the inverse has not finished after 40 s at `c0962e3d`.

### The Jacobian of a PolyMap whose forward transformation has no terms is written through a null pointer

- C location: `polymap.c` `GetJacobian` (2028 at `8f08a9bd`, the newest upstream commit checked), which allocates room for as many coefficients as the forward transformation holds at 2124 and, since `c0603536` ("Give a PolyMap Jacobian column with no terms a zero derivative"), writes one zero coefficient for a column with no terms at 2181 to 2187.
- What happens: a forward coefficient of zero is not kept, but the forward transformation is still defined, so a PolyMap made with only zero forward coefficients and no inverse ones has an iterative inverse by default.
  Its forward transformation holds no terms, so `GetJacobian` allocates nothing, which `astMalloc` gives as a null pointer, and every column of the Jacobian has no terms; the zero coefficient for the first column is written through the null pointer.
- Consequence: the inverse transformation of such a PolyMap, which should give bad positions as for any singular Jacobian, crashes the program; before `c0603536` it reported `AST__TRNND`.
- Java: the zero coefficient always has room, so the inverse gives bad positions, the result `c0603536` intends (`PolyMap.getJacobian`; `PolyMapTest.aForwardTransformationWithNoTermsHasABadInverse`).
- Rust: treats a forward transformation of zero coefficients as undefined (`docs/rust-c-differences.md`, "PolyMap with all-zero coefficients"), so such a PolyMap has no inverse; not in its quirks file.
- Reproducer: `polymap_empty_jacobian`: the sanitiser build reports a store to a null pointer in `GetJacobian` and stops, and the build with the default flags stops with a segmentation fault, at `8f08a9bd`.

### Writing a FITS header with a spectral axis takes minutes for some tens of WCS axes

- C location: `fitschan.c` `MakeFitsFrameSet` at `c0962e3d`, which sets the SpecFrame's reference position (RefRA and RefDec) through the FrameSet; `frameset.c` `RestoreIntegrity`, which then converts the old current Frame to the new; `cmpframe.c` `Match` and `PartMatch`, which match the CmpFrame of the WCS axes against itself.
- What happens: a few cards that give `WCSAXES` as some tens, two celestial axes and a spectral one (such as `CTYPE3  = 'VELO-LSD'`) describe a FrameSet of that many WCS axes.
  Reading them is immediate, but writing the FrameSet back to a FitsChan with the Encoding that read it changes attributes of the spectral axis through the FrameSet, and each time the conversion that keeps the FrameSet's Mappings consistent matches every part of the CmpFrame of the WCS axes, splitting it into subframes and simplifying their unit Mappings.
  The header `write-of-99-axes-with-a-velocity-axis-and-car-cards` with `WCSAXES` changed to 12, 16, 20 and 30 takes the build of `c0962e3d` 1.3 s, 3.3 s, 6.6 s and 24 s on macOS AArch64, and with 40 it has not finished after 50 s.
  Since `e8880df5` `SpectralAxes` no longer sets the System through the FrameSet, which removes part of the time.
- Consequence: a header of a few cards makes any program that writes the WCS it reads run for minutes or longer.
- Java: as C (`FitsFsetToStore.setReferencePosition`, `FrameSet.restoreIntegrity`, `CmpFrame.match`), though faster: 3.2 s and 9.8 s for 20 and 30 axes on the same machine.
  Three headers of `WCSAXES = 99` that the fuzz driver made have not finished their write after 50 s in C nor within the limit here: `fuzz/open/fitschan_read_write/write-of-99-axes-with-a-velocity-axis`, `fuzz/open/fitschan_read_write/write-of-99-axes-with-a-velocity-axis-and-car-cards` and `fuzz/open/fitschan_read_write/write-of-99-axes-after-a-velocity-card` of `src/test/resources`, which `OpenFindingsTest` holds.
- Rust: not in its quirks file; its write follows the same C functions.
- Reproducer: `fuzz_entry fits ../../src/test/resources/fuzz/open/fitschan_read_write/write-of-99-axes-with-a-velocity-axis-and-car-cards`, run from this directory: the write has not finished after 50 s at `c0962e3d`.

### The last index of one CD keyword sets the size of the CD matrix a FITS read translates

- C location: `fitschan.c` `SpecTrans`, whose translation of a CD matrix (32587 at `8f08a9bd`, the newest upstream commit checked) takes its size from `astKeyFields( this, "CD%d_%d", 1, &naxis, lbnd )` and reads and writes every element of a matrix of that size; `KeyFields` (15105) through `Match` (23482), which gives the first `maxfld` integer fields it decodes, and decodes the last field of the template first.
- What happens: asked for one field of `CD%d_%d`, `KeyFields` gives the largest second index of the CD keywords, not the first, so four cards, the last a commentary card whose keyword is `CD2_300`, make a read translate a CD matrix of 300 by 300 elements, setting a PC keyword for each:

  ```text
  CTYPE1  = 'RA---TAN'
  CTYPE2  = 'DEC--TAN'
  CD1_1   =                    1
  CD2_300  comment
  ```

  The build of the pin with the default flags takes 3.9 s, 63 s and 319 s for indices of 100, 200 and 300 on macOS AArch64, before the read fails, the time growing as about the fourth power of the index; a keyword name holds up to 8 characters, so the index may be as large as 99999.
- Consequence: a header of a few cards makes a read run for minutes or longer.
- Java: as C (`FitsMatch.matchKeyword`, `FitsCardList.keyFields`, `FitsSpecTrans`): 0.69 s, 12 s and 70 s for indices of 100, 200 and 300 on the same machine; the four cards are the input `fuzz/open/fitschan_read_write/cd-keyword-with-a-last-index-of-300` of `src/test/resources`, which `OpenFindingsTest` holds.
- Rust: the same, as its translation sizes the matrix by the larger of the two indices (`fitschan/spec_trans.rs`, since `2b973903`); not in its quirks file.
- Reproducer: `fuzz_entry fits ../../src/test/resources/fuzz/open/fitschan_read_write/cd-keyword-with-a-last-index-of-300`, run from this directory: `read 319.370 s`, and the read fails.

### A WcsMap with no projection whose latitude axis lies outside it reads past its parameters

- C location: `wcsmap.c` `InitPrjPrm`, which takes the number of parameters of the latitude axis, `(this->np)[ latax ]` (2429 at `8f08a9bd`, the newest upstream commit checked), called by `SetPV` (4112) as `astLoadWcsMap` reads a parameter (6284).
- What happens: a WcsMap with no projection keeps the axes its dump gives without checking them (since `639232d1`), so the dump of a WcsMap of one axis gives it a latitude axis, the second by default, outside it; a parameter read for its first axis, `PV1_3`, makes `InitPrjPrm` read the number of parameters of the latitude axis from beyond the array of numbers.
- Consequence: the read is undefined: the number read is whatever lies beyond the array, and that many parameters are copied from wherever the pointer beyond the array of parameters points.
- Java: an axis outside the WcsMap has no parameters, as in the Rust port (`WcsMap.axisPV`; `WcsMapTest.aWcsMapWithNoProjectionAndItsLatitudeAxisOutsideIt`); `docs/rust-c-differences.md`, "Projection parameters of a WcsMap axis outside it".
- Rust: finds no parameters for such an axis (`get_pv`); not in its quirks file.
- Reproducer: `fuzz_entry native ../../src/test/resources/fuzz/regressions/native_read/wcsmap-of-a-bad-type-with-one-axis-and-a-parameter`, run from this directory: AddressSanitizer reports a heap-buffer-overflow, a READ of size 4 in `InitPrjPrm` at `wcsmap.c:2429`, from `SetPV` at `wcsmap.c:4112` and `astLoadWcsMap_` at `wcsmap.c:6284`.

### A QV card with a string value crashes `SpecTrans`

- C location: `fitschan.c` `SpecTrans`, which renames each `QVi_m` card `PVi_m` and stores its value with `SetValue( ret, keyname, CardData( this, &size, status ), CardType( this, status ), ... )` (33167 at `8f08a9bd`, the newest upstream commit checked); `SetValue` (29296) passes the value to `SetFits`, which for `AST__STRING` takes the pointer it is given as the address of a `char *` (`cval = *( (char **) value)`, 16422).
- What happens: for a string card `CardData` gives the characters themselves, so `SetFits` reads eight characters of the value as a pointer to the string to store.
- Consequence: reading such a header crashes; a TAN header with `QV1_1   = 'abcdefghijklmnop'` makes `NewCard` call `strlen` on the address `0x6867666564636261`, and a value shorter than eight characters is read beyond.
- Java: stores the card's value as it is, as the Rust port does, and reads the header (`FitsSpecTrans`; `FuzzRegressionTest`, input `fitschan_read_write/qv-card-with-a-string-value`).
- Rust: the same; its `docs/issues/c-library-quirks.md` records the bug as "A QV card with a string value crashes SpecTrans", and suggests passing `&cval` for a string card, as the other `SetValue` calls do.
- Reproducer: `fuzz_entry fits ../../src/test/resources/fuzz/regressions/fitschan_read_write/qv-card-with-a-string-value`, run from this directory: AddressSanitizer reports a SEGV in `strlen` called from `NewCard` at `fitschan.c:24344`, from `InsCard` (19651), `SetFitsS` (16603), `SetFits` (16321), `SetValue` (29183) and `SpecTrans` (33037).

### A FrameSet whose nodes form a long chain overflows the stack

- C location: `frameset.c` `Span` (10316 at `8f08a9bd`, the newest upstream commit checked), which finds the path between two nodes by calling itself once for each node on it (10499); `GetMapping` (5342), which joins the Mappings of the path in series one at a time (`astCmpMap`, 5511), so that the Mapping it gives nests one CmpMap for each node; and `cmpmap.c` `Transform` (4066), which transforms a CmpMap by transforming each of its two Mappings (4214 to 4218), and `ManageLock` (1145), which calls itself for each (1231, 1232).
- What happens: `astLoadFrameSet` takes any number of nodes, each with its `Lnk` and `Map` items, and checks that they form a tree; a dump of two 1-axis Frames whose 50000 nodes form a chain, each derived from the one before by a UnitMap, about 4 MB, loads, and transforming it recurses once for each node, first in `Span` and then in the transformation of the nested CmpMap.
- Consequence: a dump of a few megabytes crashes a program that transforms it or asks for its Mapping.
  The build of the pin with the default flags overflows an 8 MB stack at 50000 nodes (not at 40000), and a 1 MB stack at 10000 (not at 5000); a CmpMap of 49999 UnitMaps joined one at a time, as `GetMapping` joins them, overflows an 8 MB stack when it is transformed (not one of 39999).
- Java: finds the path without recursion, as the Rust port does (`FrameSet.findPath`; `FrameSetChainTest`), and transforms the nested CmpMap as C and Rust do, recursing for each node, so the fuzz target's use of such a FrameSet throws `StackOverflowError`: on a 1 MB stack at 2000 nodes (not at 1000), on a 2 MB stack at 5000 (not at 2000), and on an 8 MB stack at 50000 (not at 10000).
  No input is in `fuzz/open/` of `src/test/resources`: the one that overflows C's 8 MB stack is 4 MB, and `OpenFindingsTest` holds inputs that are over the time bound, not the depth of the stack.
- Rust: finds the path by a breadth-first search (`find_path`), and joins its Mappings in series one at a time (`compose_path`), whose transformation recurses (`CmpMap::transform_into`, `series_batches`): its fuzz target, built for release, overflows a 2 MB thread's stack at 1500 nodes (not at 1000) and the 8 MB stack of the main thread at 5000 (not at 3000); not in its quirks file.
- Reproducer: `frameset_chain` (50000 nodes), against the build with the default flags: `read a FrameSet of 50000 nodes, status 0`, then a SIGSEGV; against the sanitiser build, AddressSanitizer reports a stack-overflow in `Span` at `frameset.c:10466`, called from `Span` at `frameset.c:10499`.
  `frameset_chain 40000` transforms 5 to 5; `frameset_chain cmpmap 50000` gives `joined 49999 UnitMaps, status 0` and then a SIGSEGV in the transformation (the sanitiser build overflows already while the CmpMap is made, in `ManageLock` at `cmpmap.c:1231`).

### A dump of a few kilobytes of large LutMaps needs gigabytes of memory

- C location: `lutmap.c` `astLoadLutMap`, which reads `Nlut` (2598 at `8f08a9bd`, the newest upstream commit checked), allocates that many elements (2629), and reads each one by name (2636), taking a missing one to be bad.
- What happens: a dump names only the elements it gives, so a LutMap of a few lines with `Nlut = 9999999` and two elements allocates 80 MB and looks up ten million names; a CmpMap tree five levels deep whose 32 leaves are such LutMaps is a dump of 4544 bytes.
  The build of the pin with the default flags reads it in 20.3 s, with the largest resident set of the process 2564 MB; the fuzz target's use of it, which simplifies and copies it, peaks at 5126 MB.
  C bounds no single LutMap but by `int`, and nothing bounds the total over the Objects of a dump.
- Consequence: a dump of a few kilobytes makes a program that reads it allocate gigabytes and run for tens of seconds.
- Java: as C, with the most elements a LutMap may name bounded as in the Rust port (`MXLOADEL`, 9999999, which bounds each Object and not their total): with the suite's 2 GB heap the fuzz target gives `OutOfMemoryError` after 5.1 s; with a 16 GB heap it takes 7.4 s and its largest resident set is 9063 MB.
  No input is in `fuzz/open/` of `src/test/resources`: reading one is enough to exhaust the 2 GB heap the tests run in, so `OpenFindingsTest`, which reads each input as far as its slow part, could not hold it; the reproducer keeps the record.
- Rust: the same (`LutMap` `from_node` allocates `vec![BAD_VALUE; nlut]`), with the same per-Object bound: its fuzz target, built for release, takes 20.1 s and its largest resident set is 10248 MB; its quirks entry "The port refuses any count in a dump that needs more than 9999999 values" records the bound on each count, not the total.
- Reproducer: `lutmap_tree` (five levels), against the build with the default flags: `read a CmpMap of 32 LutMaps from 4544 bytes in 20.320 s, status 0` and `maximum resident set size 2564 MB`; `lutmap_tree 2` reads 4 LutMaps from 512 bytes in 2.5 s with 324 MB.

### An Ellipse whose primary axis has a length that is not a number reads uninitialised values

- C location: `ellipse.c` `CalcPars` (728 at `8f08a9bd`, the newest upstream commit checked), which sets the secondary half-length `b` and the angle only when the primary half-length `a`, the distance from the centre to the end of the primary axis, is greater than zero; `Cache` (610), whose `b` and `angle` are uninitialised locals, then checks `a <= 0.0 || a == AST__BAD || b <= 0.0 || b == AST__BAD` (683) and keeps all three.
- What happens: `astInitEllipse` refuses only `AST__BAD`, so an Ellipse centred at infinity, or with an axis of infinite length, is made; the distance to the end of its primary axis is then `inf - inf`, a NaN, which is not greater than zero, so `b` and `angle` are never set, and the check, which a NaN `a` passes, reads `b` uninitialised.
- Consequence: undefined behaviour, which depends on the value read: every use of `b` and `angle` is combined with the NaN `a`, so when the value read is positive the bounds, mesh and membership come out the same whatever it is, as in the reproducer, but when it is zero or negative the Ellipse is refused with `AST__BADIN` "The supplied points do not determine an ellipse"; the sanitiser build does that for the mesh and membership of Ellipses with an infinite axis or centre in the review's sweep.
- Java: `Ellipse.calcPars` gives NaN for `b` and the angle when `a` is not a number, which gives what C gives when the value read is positive (`RegionInfiniteTest`, cases `ellipse_axis` and `ellipse_centre`); `docs/rust-c-differences.md`, "Bad and non-finite coordinates of a Circle or an Ellipse".
- Rust: its Ellipse refuses an infinite value when it is made, and a half-axis that is not finite in `cache`, so it does not reach this.
- Reproducer: `ellipse_nan_axis` (the Ellipse centred on (inf, 0) with half-axes 1 and 0.5): `bounds inf 1.7976931348623157e+308 inf -1.7976931348623157e+308 status 0` and `inside 0 status 0` on all four builds, for its two calls; neither sanitiser reports the read, which MemorySanitizer, not available on macOS, would.

### A Region with a coordinate at infinity reaches `AST__INTER`

- C location: `box.c` `RegBaseMesh` (2256 at `8f08a9bd`, the newest upstream commit checked), which shares MeshSize among the edges in proportion to their lengths only when the total length is greater than zero (2504) and otherwise reports `AST__INTER` "Distance around box perimeter is zero (internal AST programming error)" (2521); `region.c` `Overlap` (7222), whose `OverlapX` (7306) reports `AST__INTER` "The current implementation of astOverlap cannot determine the overlap between the supplied Regions" when `astBndBaseMesh` finds no mesh (7670), and "Neither of the two supplied Regions ... has a finite boundary" when neither Region gives a usable mesh (7489).
- What happens: `astInitBox`, `astInitCircle` and `astInitEllipse` refuse only `AST__BAD`, so a Region with an infinite coordinate is made; the length round a Box with an infinite side is infinite or NaN, not greater than zero, so its mesh is reported as an internal error, and so is every overlap, mask or CmpRegion that needs it; and overlaps of such Regions with each other or with finite ones that `OverlapX` cannot settle end at its two `AST__INTER`s.
- Consequence: public input reaches the status AST keeps for its own programming errors, with a message that blames AST (and that calls an infinite length zero); in the review's sweep of 336 calls on twelve such Regions, C gives `AST__INTER` in 47.
- Java: as C for most of these 47; where its Mappings make a NaN bad first it gives `AST__NODEF` (6 calls in that sweep, made while its Mappings took an infinite value to be bad too), and it reaches `AST__INTER` in 52 more calls, overlaps of two such Regions where C answers 1 (`docs/rust-c-differences.md`, "Regions with a coordinate at infinity").
- Rust: refuses most such Circles and every such Ellipse; for the Boxes it gives C's `AST__INTER`s, and also the mesh error for the Box from (-inf, -inf) to (inf, inf), where C makes a mesh.
- Reproducer: `infinite_region_inter`: with no argument the mesh of the Box from (0, 0) to (inf, 1), `mesh 0 points status 233933410` after the "perimeter is zero" report; `cannot`, its overlap with the Circle of infinite radius about (0, 0), `overlap 0 status 233933410` after "cannot determine the overlap"; `neither`, its overlap with the Box centred on (0, 0) with a corner at (inf, 1), `overlap 0 status 233933410` after "Neither of the two supplied Regions ... has a finite boundary"; the same against the default and sanitiser builds.

### CmpFrame `Centre` lends the Format of the wrong axis

- C location: `cmpframe.c` `Centre` (1445 at `8f08a9bd`), which replaces `axis` by the axis's number in its component Frame and then calls `astGetFormat( this, axis )` on the CmpFrame to find the Format to lend to a component axis that has none.
- What happens: the CmpFrame's `GetFormat` takes the number as an axis of the CmpFrame, so for an axis of the second component it returns the Format of the axis of the CmpFrame that has the same number as the axis has in its component, which is in the first component for an unpermuted CmpFrame.
- Consequence: a TimeFrame that is the second component of a CmpFrame is centred as a date if the first component's axis has a date Format, as a plain axis if it has none, whatever its own Format is: `astCentre` of 56000.37 with a gap of 1 on a plain TimeFrame gives 55986 where 56000 is meant.
  Only Plot calls `astCentre`.
- Java: lends the Format of the axis itself, `CmpFrame.centre` (`PlotFrameMethodsTest.cmpFrameCentreLendsTheFormatOfTheAxisItself`); the Rust port does the same, without recording it.
- Reproducer: `cmpframe_centre_format` (a CmpFrame of a TimeFrame with the Format `iso.0` and a TimeFrame with its default): both axes print 55986.

### The PLplot and logging graphics modules draw a Colour index in colours other than PGPLOT's

- C location: `grf_plplot.c` `astGAttr` (459-465 at `8f08a9bd`, the newest upstream commit checked), which passes the rounded index to `c_plcol0` unchanged, and `grf_log.c` `cmap0` (77-84) and `SvgColour` (154), which copy PLplot's colour map 0 and look the index up in it.
  The same file, `grf_plplot.c` `astGAttr` (428-475), also never sets `old_value` (`(void)old_value`, 473), so a caller cannot read back the value it replaced.
- What happens: AST's `Colour` attribute is an index into PGPLOT's default table (`grf_pgplot.c` passes it to `cpgsci`): 1 white, 2 red, 3 green, 4 blue, 5 cyan, 6 magenta, 7 yellow, 8 orange and so on to 15 light grey, with 0 the background.
  PLplot's map 0 is different (1 red, 2 yellow, 3 green, 4 aquamarine, 5 pink, ...), so the same attribute value is a different colour.
  `astGAttr` of `grf_plplot.c` returns without setting `old_value`, though the interface (`grf.h`, and `grf_pgplot.c`) returns the value replaced.
- Consequence: a Plot drawn through PLplot or the logging module is not coloured as through PGPLOT: the default colour 1, white under PGPLOT, is red, and every graphical element's default (`Colour(Grid)`, `Colour(Border)` and so on is 1) with it; C's committed reference SVGs (`ast_tester/fixtures/plot/expected`) draw colour 1 as red for this reason.
  `Plot` saves and restores an attribute through `old_value`, so under PLplot it restores nothing it changed with `astGAttr`.
- Java: `DefaultGrf` and `SvgGrf` use PGPLOT's table, and the C captures of SVG that the tests compare against are made with `grf_log.c` patched to it (`c-library-bugs/grf_colours.patch`, applied to a copy by `tools/probes.sh`; the patch gives `grf_plplot.c` the same table with `c_plscol0`).
  The call log is the same with and without the patch, since `grf_log.c` logs the value it is given.
- Rust: not recorded; its egui demo uses PGPLOT's table (`crates/ast-plot-demo/src/grf.rs`).
- Reproducer: `grf_colours` (a line in colour 1 through `grf_log`): it prints the stroke `#ff0000`, where PGPLOT draws `#ffffff`, which is what it prints with the patch.
  The probe `src/test/resources/probes/grf_log_probe.c` makes both captures (`grf_log_probe.out` unpatched and `grf_log_probe_pgplot.out` patched); they differ only in the colours of the SVG.

### The logging module's SVG draws every circle as an ellipse

- C location: `grf_log.c` `SvgX` and `SvgY` (146-152 at `8f08a9bd`): `SvgX = round( wx * svg_w )` and `SvgY = round( svg_h - wy * svg_h )`.
- What happens: the square graphics world 0 to 1 is mapped onto the page of `astGrfLogSetSvg` with a different scale on each axis, so on its usual 720 by 540 page a figure is stretched by 4/3 in x.
  Characters keep a size fixed in pixels (`SvgFontSize`) while the geometry is stretched, so text and drawing do not keep their proportions either.
- Consequence: every circle a Plot draws, and every grid of a projection with round latitude circles, is an ellipse in the committed reference SVGs (`ast_tester/fixtures/plot/expected`), and a picture drawn at one image size is a different shape at another.
- Proposal: draw on the largest centred square inside a margin of four character heights, as PGPLOT lays out its default viewport after `PGWNAD(0, 1, 0, 1)`, with characters 1/40 of the image's shorter side high at a text size of 1.
  The Rust port's `SvgOptions.equal_aspect` does this, and so does the Java `SvgGrf` by default.
- Java: `SvgGrf` draws with equal aspect by default and as C does when constructed with `equalAspect` false, which every test that compares with C's SVG uses (`docs/rust-c-differences.md`, "`SvgGrf` draws on a centred square by default").
- Rust: `SvgOptions.equal_aspect`, off by default.
- Reproducer: `grf_svg_aspect` (a circle of radius 0.4 drawn as a polyline through `grf_log` on a 720 by 540 page): it prints `circle drawn 576 pixels wide and 432 high`, where a circle has them equal (the output of both the sanitiser and the `-O3` builds of `51123135`, and of the sanitiser build of `8f08a9bd`).

### The logging module's SVG blanks the curve beside a numerical label

- C location: `grf_log.c` `TextBox` (263-264 at `8f08a9bd`): the box `astGTxExt` returns, and the SVG blanks under each text (`svg_erase`), reaches `phys_hd`, a fifth of the character height of 4 mm, below the text's reference point; `plot.c` puts a numerical label justified at its bottom `NumLabGap` (0.01 by default) times the smaller side of the plotting area from the curve it labels.
- What happens: on `grf_log`'s 200 mm page the box reaches 0.8 mm below the reference and the gap is 0.8 mm only for a plotting area 80 mm (0.4 of the page) high; any smaller and the box covers the curve, any near that and its edge runs along the curve's middle.
  The `hpx` grid of `ast_tester/fixtures/plot/expected/hpx.svg` is near that: the box under its label `-60` ends within a quarter of a pixel of the labelled curve, so half the curve's width is blanked beside each of `-90`, `-60` and `-30`.
- Consequence: a numerical label drawn inside the plotting area (`Labelling=interior`) on a small plot erases part or all of the curve it labels in the SVG; whether it does depends on the plot's size, not on anything the caller sets on purpose.
- Proposal: blank a box that reaches less far below the reference than the default gap can be, for example a tenth of the character height around the text, and keep `astGTxExt`'s box as it is, since `Plot` lays labels out with it.
  The Java `DefaultGrf` blanks the glyphs' own box with a margin of a tenth of the font's height for this reason (`docs/rust-c-differences.md`, "`DefaultGrf` blanks the box under each text").
- Java: `SvgGrf` blanks the box of `astGTxExt` as C does, in both its modes; in its default equal-aspect mode, where characters are 1/40 of the shorter side high, the box reaches 1/200 of that side below the reference and the `hpx` grid's gap is about the same, so its curve is shaved beside the labels as in C.
- Rust: the same: `SvgGrf` with `erase_under_text` blanks the box of `GrfPage::text_box` (`grf/page.rs`, `phys_hd` -0.2 times the character height).
- Reproducer: `grf_svg_label_gap` (the axes of a Plot of a plain Frame on a plotting area 0.25 of the page high, labelled inside along the line where axis 2 is 0.5, written on a 7200 by 5400 page so that rounding does not hide the overlap): it prints `the line labelled is on row 2565` and, for each label, `the box blanked under "0.5" reaches row 2573`, 0.3 mm past the line (the output of both the sanitiser and the `-O3` builds of `51123135`, and of the sanitiser build of `8f08a9bd`).

### The border of a Plot with an invalid-coordinate boundary takes a time that grows as 1/Tol

- C location: `plot.c` `Boundary` (4909 at `8f08a9bd`, the newest upstream commit checked), which sets the cell size of its sampling grid from `Tol` and calls `TraceBorder` (27863), which refines every cell that holds the boundary between valid and invalid coordinates, recursively, until the cells are smaller than `Tol` times the larger extent of the plotting area; `astMAKE_SET( Plot, Tol, ... )` (2447) clamps `Tol` to 1e-7 to 1 and nothing else bounds the work.
- What happens: the number of cells refined is the length of the boundary divided by `Tol`; a Plot of an all-sky (Aitoff) header drawn through the logging graphics module takes 0.09 s at `Tol=1e-3`, 5.9 s at `1e-5` and 92 s at `1e-6`, about sixteen times longer for each factor of ten, so `Tol=1e-7`, the least the attribute takes (and what `Tol=1e-30` is clamped to), takes tens of minutes (extrapolated, about sixteen times the 92 s at 1e-6).
- Consequence: a program that lets a user set `Tol` can be made to run for hours by one attribute setting; no limit on the work or the time exists.
- Java: as C, with no bound of its own: the same Plot takes 0.13 s, 3.0 s and 44 s at the three tolerances (`PlotBorder.traceBorder`; `OpenFindingsTest.aTinyTolBorderIsStillSlow`, run with `-Dast.fuzz.open=true`).
- Rust: the same (`Plot::set_tol` clamps to 1e-7 to 1, `border.rs` `boundary` and `trace_border` have no bound); not in its quirks file.
- Reproducer: `border_tiny_tol` (`border_tiny_tol HEADER [TOL]` with `reference/starlink-ast/ast_tester/fixtures/wcsconv/inputs/aitoff.head`), against the build with the default flags and the reproducer built without the sanitisers: `astBorder with Tol=1e-3 took 0.093 s, status 0`, `Tol=1e-5` 5.892 s, `Tol=1e-6` 91.655 s.

### A grid with a huge MinTick draws millions of tick marks and its time grows as the square of MinTick

- C location: `plot.c` `astMAKE_SET( Plot, MinTick, ... )` (4023) clamps MinTick to at least 1 and nothing else bounds it; `DrawTicks` (10312) calls `Ticker` once for each of the MinTick divisions of each major tick of each axis, and each call draws a polyline that `Fpoly` (13437) later joins to the others, so the work for one grid is quadratic in the number of polylines.
- What happens: a Plot of the `car3.head` header drawn through the logging graphics module takes 0.23 s at `MinTick=1000` and 20.9 s at `MinTick=10000`, a hundred times longer for ten times as many tick marks, so `MinTick=1000000` takes about 21 s times ten thousand, some 58 hours (extrapolated); the memory stays small (15 MB at `MinTick=10000`).
- Consequence: a program that lets a user set MinTick can be made to run for days by one attribute setting; no limit on the work or the time exists.
- Java: as C with no bound of its own, and the same quadratic work (the search of `Fpoly` through the many tick polylines that start at the same x): 0.7 s at `MinTick=1000` and 66 s at `MinTick=10000`, about three times C's time, with a 61 MB heap (248 MB resident, which is mostly the JVM) against C's 15 MB; `MinTick=1000000` is out of reach in time and memory (`PlotCurves.fpoly`; `OpenFindingsTest.aHugeMinTickGridIsStillSlow`, run with `-Dast.fuzz.open=true`).
- Rust: the same, no limit (`attrs.rs` clamps MinTick to at least 1; `axes.rs` `draw_ticks` has none); not in its quirks file.
- Reproducer: `grid_huge_mintick` (`grid_huge_mintick HEADER [MINTICK]` with `reference/starlink-ast/ast_tester/fixtures/wcsconv/inputs/car3.head`), against the build with the default flags and the reproducer built without the sanitisers: `astGrid with MinTick=1000 took 0.226 s, peak memory 8 MB, status 0`, `MinTick=10000` 20.872 s, 15 MB.

### A grid whose MajTickLen or MinTickLen is not a finite number never ends

- C location: `plot.c` `Fpoly` (13437 at `8f08a9bd`), which sets `drawn[ 0 ] = 1` (13579) where it means the polyline it has just chosen, `drawn[ ipoly ]`, reached from `DrawTicks` (10312) through `Ticker`.
- What happens: `Fpoly` starts each joined line from the first polyline not yet drawn and marks polyline 0 as drawn, not that one.
  A polyline other than the first is marked only when the search for a polyline that continues the line finds it by the coordinates of its end, and an end that is NaN is equal to nothing, so the same polyline is chosen and drawn again for ever.
  A MajTickLen or MinTickLen that is NaN or infinite gives tick marks with NaN ends.
  Finite extremes such as 1e308 are drawn in a few milliseconds.
- Consequence: a program that lets a user set either attribute can be made to run for ever, writing graphics output that grows without bound, by one attribute setting.
  Marking `drawn[ ipoly ]` ends the loop, but it also changes every finite grid (a polyline that starts a joined line other than the first is drawn a second time in C, reversed on the end of itself), so it is a decision for upstream and not a fix to follow here.
- Java: as C, never returns (`PlotCurves.fpoly`; `OpenFindingsTest.aNonFiniteTickLengthGridIsStillEndless`, run with `-Dast.fuzz.open=true`).
  Marking `drawn[ ipoly ]` in Java was tried and changes the output of 11 comparisons with C (borders, grids, Region grids, tick values, methods and the dropped-longest-polyline case), so Java keeps `drawn[ 0 ]`.
- Rust: the same `drawn[ 0 ]` (`curve.rs` 384); not in its quirks file.
- Reproducer: `grid_nonfinite_ticklen` (`grid_nonfinite_ticklen HEADER [ATTRIBUTE [VALUE [SECONDS]]]` with `reference/starlink-ast/ast_tester/fixtures/wcsconv/inputs/car3.head`): for `MajTickLen` and `MinTickLen` set to `nan` and to `inf`, `astGrid still running when the time limit expired` after 10 s on the default and sanitiser builds, and `MajTickLen 1e308` finishes in 0.005 s with status 0.

### `AxisGap` converts a NaN to an `int` and reads its table before the start

- C location: `axis.c` `AxisGap` (1026 at `8f08a9bd`): `index = (int) round( absgap / b ) - 1;`, then `table1[ index ]` (1027) and `table2[ index ]` (1033).
- What happens: for a gap that is NaN or infinite, or so small that its power of ten underflows to zero, `absgap / b` is NaN or infinite and the conversion is undefined; on AArch64 a NaN gives 0, so that the index is -1, and an infinity saturates, so that the index is far out of range, and the tables, of ten entries, are read out of bounds.
  `astGrid` of a Plot whose base box is `{1e308, 0, -1e308, 1}` reaches this.
- Consequence: a read outside a global table (a value that depends on the platform picks the gap), reachable from the public API with `astPlot` on a very wide base box and `astGrid`.
- Java: reports `AST__BDPAR` for a gap that cannot be made nice (`Axis.axisGap`), and for the box above the drawing fails with `AST__VSMAL`; `docs/rust-c-differences.md`, "A gap that cannot be made nice".
- Rust: reports `AST__BDPAR` for such a gap.
- Reproducer: `axisgap_nan_gap`: against the sanitiser build `axis.c:1026:15: runtime error: nan is outside the range of representable values of type 'int'`, `axis.c:1027:20` and `axis.c:1033:29` `index -1 out of bounds`, then an AddressSanitizer `global-buffer-overflow` in `AxisGap`; the build with the default flags reports `astGrid(Plot): No grid curves can be drawn for axis 1.` with status 233933410.

### CmpRegion `RegTrace` tests its first component twice

- C location: `cmpregion.c` `RegTrace` (2815 at `8f08a9bd`, the newest upstream commit checked) decides whether the CmpRegion can be traced with `!astRegTrace( this->region1, 0, NULL, NULL ) || !astRegTrace( this->region1, 0, NULL, NULL )`, testing the first component twice where it means both.
- What happens: a CmpRegion whose second component cannot be traced (a PointList, a Prism, an Stc) claims it can; `SetBreakInfo` leaves that component's length at `AST__BAD`, so every distance falls on the second component, and the positions are read from arrays its `RegTrace` never fills.
- Consequence: a Plot whose current Frame is such a CmpRegion draws its border from undefined values instead of taking the generic path for a Region it cannot trace.
  The fix is to test `this->region2` in the second call.
- Java: as C in the claim, and bad positions where C reads the unfilled arrays (`CmpRegion.regTrace`, `RegionTraceTest.anUntraceableSecondComponentGivesBadPositions`); `docs/rust-c-differences.md`, "CmpRegion `RegTrace` and `RegSplit`".
- Rust: the same (its quirks file, "CmpRegion `RegTrace` tests its first component twice").
- Reproducer: `cmpregion_regtrace`, first line: `second: RegTrace of a CmpRegion with a PointList component says 1 (0 is right)` on the default and sanitiser builds.

### CmpRegion `RegSplit` maps an unsplit CmpRegion into its own Frame again

- C location: `cmpregion.c` `RegSplit` (2491) maps every Region it returns through the CmpRegion's base to current Mapping into its current Frame.
- What happens: that is right for the parts it splits off, which are the components, defined in the base Frame, but a CmpRegion it cannot split (an AND, or an OR with a negated or unbounded component) is returned as a clone of itself, already in the current Frame, and is mapped again.
  While the base to current Mapping is a UnitMap this changes nothing; once a Frame attribute has been changed through the CmpRegion, such as its System, the returned Region covers a different area.
- Consequence: a Plot whose current Frame is the CmpRegion draws its border in the wrong place.
  The fix is to map only the parts, or to map the clone through the base Frame.
- Java: as C (`CmpRegion.regSplit`, the `and_sky_gal` case of `RegionTraceTest.regSplitMatchesTheCLibrary`).
- Rust: the same (its quirks file, "CmpRegion `RegSplit` maps an unsplit CmpRegion into its own Frame again").
- Reproducer: `cmpregion_regtrace`, second line: an ICRS AND of a Circle and a Box with System set to Galactic has bounds `2.855657 -0.352367 2.959490 -0.250634`, and the one part `RegSplit` returns `4.645345 0.642392 4.782808 0.714557`.

### CmpRegion `RegSplit` ignores the CmpRegion's own Negated

- C location: `cmpregion.c` `RegSplit` (2571) says it splits only CmpRegions that are not negated, but tests the Negated attribute of the two components and not that of the CmpRegion itself.
- What happens: a negated OR of two disjoint Circles, the area outside both, comes back as the two Circles, which cover the area inside them.
- Consequence: none for a Plot, which traces only the boundaries of the parts, and a Region and its negation share their boundary; the split itself never reaches a negated CmpRegion through its own recursion, since a negated component stops the split.
  The fix is to test the CmpRegion's Negated too, or to negate each part.
- Java: as C (`CmpRegion.regSplit`, the `or_disjoint_neg` case of `RegionTraceTest.regSplitMatchesTheCLibrary`).
- Rust: the same (its quirks file, "CmpRegion `RegSplit` ignores the CmpRegion's own Negated").
- Reproducer: `cmpregion_regtrace`, last lines: the point (50, 50) is inside the negated CmpRegion and inside neither of the two Regions `RegSplit` returns.

### `PurgeRows` counts a value of row 0 before the start of its array

- C location: `table.c` `PurgeRows` (3699 at `8f08a9bd`, the newest upstream commit checked), which allocates one count per row at 3756, refuses a key whose row index is beyond the last row at 3770, and adds to the count of row `iold` at `w1[ iold - 1 ]` at 3778.
- What happens: a key whose row index is 0 or negative is not refused, so its value is counted one or more elements before the start of the array.
  `astMapPut<X>` refuses such a key, but `astMapRename`, which a Table inherits from KeyMap unchanged, does not, so `astMapRename( table, "Fred(1)", "Fred(0)" )` makes one.
- Consequence: the write lands in the header AST's memory allocator keeps before the array, so `astFree` at 3818 reports `AST__PTRIN` ("Invalid pointer or corrupted memory"); a more negative index writes further outside the array.
- Java: refuses such a key as it refuses one beyond the last row, with `AST__INTER` ("Illegal key ... found in a Table") (`Table.purgeRows`).
- Rust: its `purge_rows` would index its count vector with a wrapped-round index and panic; not in its quirks file.
- Reproducer: `table_purge_row_zero`: `Invalid pointer or corrupted memory`, then `Nrow 0 status 233933634` (`AST__PTRIN`), on the sanitiser build and the build with the default flags.

### The length of a Table column whose element count an `int` cannot hold overflows

- C location: `table.c` at the pin, `8f08a9bd`: `AddColumn` (410) checks only that each axis length is at least 1, and `GetColumnLength` (1419) multiplies the lengths in an `int` at 1502.
- What happens: for axis lengths whose product an `int` cannot hold the multiplication overflows, which is undefined; in practice it wraps, so lengths of 65536 and 65536 give a ColumnLength of 0, with no error.
  A dump reaches it too: `astLoadTable` reads the column definitions without checking their `Shape` or a stored `Length`, which `GetColumnLength` then uses as it is.
- Consequence: the column's cells take a wrong number of elements, so every vector put to them is refused or a wrong one accepted, and a FitsTable built from it writes a wrong `TFORMn`.
- Java: `addColumn` refuses such a shape with `AST__DIMIN` (`Table.addColumn`), and a Table read refuses a column whose `Shape` has a length below 1 or such a product, or whose stored `Length` is not that product, with `AST__LDERR` (`Table.checkLoadedShape`); `docs/rust-c-differences.md`, "A column whose element count an `int` cannot hold".
- Rust: `column_length` multiplies the lengths as an `i32` product, which panics in a debug build and wraps in a release build; not in its quirks file.
- Reproducer: `table_column_length_overflow`: UndefinedBehaviorSanitizer reports `signed integer overflow: 65536 * 65536 cannot be represented in type 'int'` at `table.c:1502` on the sanitiser build, and both builds print `ColumnLength 0 status 0`.

### The public `astMapPut1A` skips a Table's checks of the cell

- C location: at the pin, `8f08a9bd`, `keymap.h` 590 defines the public `astMapPut1A` as `astMapPut1AId_` (`keymap.c` 5278), which converts the Object identifiers and stores the entry itself, rather than calling the virtual `MapPut1A` that `table.c` overrides (`MapPut1<X>`, 3134, expanded for `A` at 3196).
- What happens: a C program's `astMapPut1A` on a Table makes none of the Table's checks of the cell (the column's type and length, the key, parameters) and does not raise Nrow; the reproducer stores a vector of three Objects in row 2 of a column of scalar ints with no error, and Nrow stays 0, where `astMapPut0A` of the same column is refused with `AST__BADTYP`.
- Consequence: a Table can hold a cell of the wrong type and length, which the getters, `astPurgeRows` and a FitsTable's header then meet, and a cell beyond the last row that Nrow does not count.
- Java: `Table.mapPut1A` overrides KeyMap's and makes the checks of the other `mapPut1<X>` methods (`TableTest`).
- Rust: `Table::put_1a` (`table/mod.rs`, the `typed_access` macro) checks the cell as its other `put_1<x>` methods do; not in its quirks file.
- Reproducer: `table_put1a_bypass` prints `astMapPut1A: status 0 Nrow 0 type 4 length 3`, then C's `astMapPut0A(Table): Failed to store a AstObject * value ...` error and `astMapPut0A: status 233934274` (`AST__BADTYP`), on the sanitiser build and the build with the default flags.

### The public `astMapGet0A`, `astMapGet1A` and `astMapGetElemA` skip a Table's checks of the key

- C location: at the pin, `8f08a9bd`, `keymap.h` 588, 589 and 591 define the public `astMapGet0A`, `astMapGet1A` and `astMapGetElemA` as `astMapGet0AId_` (`keymap.c` 5826), `astMapGet1AId_` (6522) and `astMapGetElemAId_` (7419), which read the entry themselves and convert the Objects to identifiers, rather than calling the virtual `MapGet0A`, `MapGet1A` and `MapGetElemA` that `table.c` overrides (`MapGet0<X>` 2431, `MapGet1<X>` 2576 and `MapGetElem<X>` 2797, expanded for `A`).
- What happens: a C program's Object getters on a Table skip the Table's checks of the key, which the getters of the other types make.
  With KeyError set, a key that is not a cell of a column of the Table is reported with `AST__MPKER` ("No value was found ...") where the other getters report `AST__BADKEY` ("... the table does not contain a column called ..." or "... the cell name is invalid"), and a cell beyond Nrow is reported with `AST__MPKER` where the other getters give no value and no error.
  A cell beyond Nrow that the public `astMapPut1A` stored (the entry above) is read, where the other getters give no value.
- Consequence: the Object getters of a Table report errors with another code than the getters of the other types, and read cells the Table does not count.
- Java: `Table.mapGet0A`, `mapGet1A` and `mapGetElemA` override KeyMap's and make the checks of the other getters (`TableTest.theObjectGettersCheckTheKey`).
- Rust: `Table::get_0a`, `get_1a` and `get_elem_a` (`table/mod.rs`, the `typed_access` macro) check the key through `gettable` as the other getters do; not in its quirks file.
- Reproducer: `table_get_a_bypass` gives, for each case, status 233934250 (`AST__MPKER`) for the Object getter and 233934266 (`AST__BADKEY`) for `astMapGet0I`, status 0 for `astMapGet0I` of a cell beyond Nrow, and `found 1` for `astMapGet0A` of the cell beyond Nrow that `astMapPut1A` stored with Nrow left at 1, on the sanitiser build and the build with the default flags.

### XmlChan reads and writes XML that breaks XML 1.0 and Namespaces in XML

- C location: `xml.c` and `xmlchan.c` at the pin, `bd21b6d2`, the same at `9b7bba62`, the newest upstream commit checked: the reader's state machine, `xml.c` `ReadContent` (6037), and what it calls (`CheckName` 3002, `CleanText` 3312, `DefaultURI` 3535, `InitXmlAttribute` 4342, `RemoveEscapes` 5493, `ResolvePrefix` 5663, `astXmlAddAttr` 756, `astXmlAddURI` 1218, `memory.c` `astChrLen` 4469, and `xmlchan.c` `IsUsable` 5217); the writer's `xml.c` `Format` (3924), through `AddEscapes` (405), and `xmlchan.c` `WriteBegin` (12156), `WriteEnd` (12427) and `OutputText` (6031), which cuts the lines at XmlLength.
  The table gives the lines of each case.
- What happens: `ReadContent` reads markup by states of its own, not by the grammar of XML 1.0 (Fifth Edition, <https://www.w3.org/TR/xml/>) and Namespaces in XML 1.0 (Third Edition, <https://www.w3.org/TR/xml-names/>), so an XmlChan refuses documents that a conforming parser reads, reads documents that a conforming parser must refuse, and reads some values otherwise than the standard says; and the writer writes strings that C and every conforming parser read back as other strings, or that no conforming parser reads, and with XmlLength set cuts the document into lines that a conforming parser given them as a file reads as another document or refuses.
- Consequence: XML that other software writes is read wrongly or refused, as when the JDK's serialiser writes a tab in an attribute value as `&#9;`, which jniast's `XAstReader` passes to C and C keeps as those five characters; XML that an XmlChan writes is read otherwise by other software, as when the JDK's parser, through jniast's `XAstWriter.makeElement`, reads a tab in a Title as a space; a document an XmlChan reads may be one that every other XML parser refuses; and the lines an XmlChan writes with XmlLength set, saved as a file, are XML only for an XmlChan, which joins them with nothing between them (`xmlchan.c` `GetNextChar`, 4939).
  The fix for each case is in the table: in short, to read by the standard's productions and constraints, to decode references and normalise attribute values as XML 1.0 §3.3.3 says, and to write a tab, line feed or carriage return in an attribute value as a character reference, refuse a character that `[2] Char` excludes, refuse an XmlPrefix that the namespace rules forbid, and either cut a line only where XML ignores a line break or document that XmlLength's pieces are not lines of an XML file.
- Java: follows the standard in every case but `std-doctype-with-subset`, whose internal subset it refuses as unsupported, the second of the fixes the table gives: `XmlTokenizer` accepts, refuses or decodes the markup as the standard says and passes names and namespace declarations to the reader as written; `XmlReader` applies the namespace rules, and refuses text the source ends in as other text outside every element; `XmlChan` passes over a byte order mark that starts its source; and `XmlWriter` writes the references, refuses the forbidden characters and the reserved prefixes, and cuts a line only where a line break is white space XML ignores, the first of the fixes the cutting rows give, so that a line holding a stretch of markup longer than XmlLength with no place where XML ignores a line break, such as an attribute or a name, is longer than XmlLength (`XmlWriter.outputText`).
  Each reading case has its test in `XmlTokenizerTest` or `XmlReaderTest` (`XmlTokenizerTest.eachStdCaseHasItsOwnTest` makes a test of each `std-` case of `xmlchan_read_cases.txt`, which fails unless it reads both Java's outcome and C's), and `XmlChanReadErrorsTest.everyProbeCaseReadsAsCOrAsTheStandardSays` reads each through an XmlChan; the writing cases are `XmlChanWriteTest.tabLineFeedAndCarriageReturnInAValueAreWrittenAsReferences`, `everyCharacterXmlForbidsFailsTheWrite`, `aReservedPrefixIsRefused` and `aPrefixOutsideAsciiIsWritten`, and for the cuts `XmlLengthCutsTest`, which cuts the native corpus's lines at every XmlLength from 1 to 80 as an XmlChan writes them and parses the lines as a file, `XmlChanWriteTest.aTitleWithSpacesSurvivesXmlLengthSplitting`, `aShortXmlLengthTerminatesAndRejoins` and `xmlLengthCountsUtf8BytesAndNeverCutsACharacter`, which compare Java's lines with C's from `xmlchan_write_probe`, and `XmlWriterTest.aCutInsideAValueFallsBeforeIt`, `aLineWithNoPlaceToCutIsWhole` and `aCutNeverFallsInsideACharacter`.
  Where both refuse, Java gives C's status and message, but in three cases: in `std-non-ascii-name` C refuses the name `Axé` (`AST__XMLNM`), and Java, for which it is a name, the element as one no loader reads (`AST__BADIN`); in `std-pi-target-colon-within` Java refuses the PI target (`AST__XMLPT`), and C the PI as an item no loader reads (`AST__BADIN`); and in `std-cr-in-refused-markup` Java quotes the line feed that XML 1.0 §2.11 makes of the carriage return C quotes.
  Where Java alone refuses text outside every element, in `std-text-at-end`, it gives the status and message C gives for such text before a `<` (`astXmlAddCharData`, 986).
- Rust: at `f3d1870c`, run over the cases with `tools/xmlchan-rust/run.sh reads src/test/resources/probes/xmlchan_read_cases.txt` and `tools/xmlchan-rust/run.sh writes`, follows the standard in 15 of the 62 reading cases, giving quick-xml's message or its own where it refuses: `std-gt-in-value`, `std-space-around-equals`, `std-end-tag-space`, `std-non-ascii-name`, `std-text-before-quote`, `std-repeated-attribute`, `std-unknown-entity`, `std-bare-ampersand`, `std-numeric-reference`, `std-comment-dash-arrow`, `std-comment-arrow`, `std-space-before-empty-end`, `std-doctype-literal-gt`, `std-non-ascii-prefix-declared` and `std-bom`.
  It reads 42 as C reads them: `std-text-at-end`, `std-no-space-between-attributes`, `std-lt-in-value`, both `std-forbidden-character-` cases, `std-unbound-prefix`, `std-empty-prefixed-uri`, `std-cdata-outside-skip1`, `std-cdata-end-in-text`, the three `std-pi-target-` cases outside every element and `std-pi-target-colon-in-wrapper`, `std-xml-declaration-without-version`, `std-comment-ending-in-dash`, `std-comment-double-dash-skipped`, `std-pi-target-xml-skipped`, `std-leading-colon`, `std-empty-declared-prefix`, `std-reference-in-namespace`, `std-doctype-name`, the three `std-doctype-qname-` cases, the six `std-doctype-` cases of the external identifier, and every case of the namespace rules but `std-non-ascii-prefix-declared`.
  It reads the other five otherwise than both: it decodes `&#1;` to U+0001 and reads it (`std-reference-to-forbidden-character`); it decodes `&#9;` but keeps a tab written as itself (`std-attribute-value-white-space`, Title `a`, tab, `b`, tab, `c`); it keeps an internal subset without applying it, and refuses `&t;` as an entity not declared (`std-doctype-with-subset`); and it reads `na/me` and `Ax/is` as names, refusing the document only as no loader reads them (`std-slash-in-attribute-name`, `AST__BADIN`, and `std-slash-in-element-name`, `AST__LDERR` `unknown AST class: Ax/is`).
  In writing it shares `write-white-space` (it writes the three characters as themselves, the carriage return included), `write-forbidden-character`, `write-prefix-xml` and `write-prefix-xmlns` with C, and writes `write-prefix-non-ascii` as the standard allows.
  It cuts lines as C does (`output_text`, `channel/xmlchan/write.rs:303`, C's choice of cut at 354-385), inside values and names too (its tests pin C's `<FrameS` at XmlLength 10, `write.rs:449`, and a cut inside the namespace URI at XmlLength 21, `tests/test_xmlchan.rs:541`), but moves a cut that falls inside a character to after it (`write.rs:387-389`), so it shares `write-cut-inside-value` and `write-cut-inside-name` with C, and its lines for `write-cut-inside-character` are UTF-8, cut inside the value.
  None of the cases is in its quirks file; `docs/rust-c-differences.md`, "XmlChan", gives each difference from Java.
- Reproducer: `xml_conformance`, which reads each document and writes each Object through a C XmlChan and prints the case, what the standard requires with its section, and what C does, and for a write with an XmlLength whether the lines, each ended by a line feed, are UTF-8; its output, the table's fourth column, is the same on the default and sanitiser builds of the pin, and with the reproducer built without the sanitisers (`SANITIZE=` for `build.sh`), but for the sanitisers' own report and the signal that ends `std-comment-arrow`, `SIGABRT` (6) where AddressSanitizer catches the fault and `SIGSEGV` (11) where nothing does, and for each reading case the same as C's in `src/test/resources/probes/xmlchan_read_probe.json`, the output of the probe over the same documents.
  The white-space write is of a KeyMap's string entry, since `astSetC` cannot give a Title a line feed (`astSet` splits settings at line feeds, `object.c` 5023) or a carriage return (`astSetC` passes each comma to `astSet` as a carriage return, 4066, and `astSet` turns every carriage return into a comma, 5044).
  The XmlPrefix writes are of a Frame with no Title set; `src/test/resources/probes/xmlchan_attrib_probe.c` writes a ZoomMap with the same prefixes, with the same outcome, which `XmlChanWriteTest.aReservedPrefixIsRefused` and `aPrefixOutsideAsciiIsWritten` read.
  The probe's other six `std-` cases are not rows of the table: in `std-line-ends` and `std-doctype-without-subset` C does what the standard says, in `std-line-ends` for the text the lines make, in which the carriage return that ends the first line ends a line that C joins to the next as a line feed (Java, whose XmlChan takes that carriage return as the end of the line it ends, reads none there, `docs/rust-c-differences.md`, "XmlChan"); in `std-cr-in-refused-markup` both refuse, C quoting the carriage return it read where Java quotes the line feed that XML 1.0 §2.11 makes of it; in `std-pi-target-colon-within` both refuse, C only as an item no loader reads (`xmlchan.c` `Remove`, 9002, `AST__BADIN`), the PI being one that C passes over in a wrapper (`std-pi-target-colon-in-wrapper`); and in `std-cr-line-end-in-value` and `std-cr-line-end-in-namespace` a carriage return ends the first line inside a value, which C reads as the text's next character, keeping a line feed in the Title, as `std-attribute-value-white-space` keeps a tab, and making the namespace URI one other than AST's, as the standard does for the text the lines make (`AST__BADIN`), where Java's XmlChan takes the carriage return as part of the line end and reads the Title `abcd` and the Frame (`docs/rust-c-differences.md`, "A carriage return").

| Case | The standard | C | `xml_conformance` | Fix |
| --- | --- | --- | --- | --- |
| `std-gt-in-value`: `value="a>b"` | XML 1.0 §2.3 `[10] AttValue` allows `>` | `ReadContent` states 14 and 15 (6563, 6578) refuse a `>` in a value (6568, 6583) | `Illegal value for attribute "value" in XML tag "<_attribute name="Title" value="a>...".`, `AST__XMLWF` | end a value only at its closing quote |
| `std-space-around-equals`: `name = "Naxes"` | XML 1.0 §3.1 `[41] Attribute` and §2.8 `[25] Eq` allow white space on either side of `=` | state 12 (6519) adds the white space after a name to the name (6542-6543), which `CheckName` then refuses through `InitXmlAttribute` (4419), or through `InitXmlNamespace` (4978) for `xmlns:p ="urn:x"` | `InitXmlAttribute: The illegal XML attribute name "name " was encountered.`, `AST__XMLNM` | end a name at white space, allowing only white space and `=` after it |
| `std-end-tag-space`: `</Frame >` | XML 1.0 §3.1 `[42] ETag` allows white space before `>` | state 5 (6417) adds every character before `>` to the name (6421), which `CheckPrefName` refuses (6778), and the `(null)` is [another fault](#readcontent-formats-a-null-string-in-two-messages) | `The illegal XML element name "Frame " was encountered.`, then `Start tag "(null)" closed by end tag "</Frame >".`, `AST__XMLWF` | end the name at white space, allowing only white space after it |
| `std-non-ascii-name`: `<Axé>` | XML 1.0 §2.3 `[4] NameStartChar` and `[4a] NameChar` include letters outside ASCII, such as U+00E9 | `CheckName` (3002) tests each byte with `isalpha` and `isalnum` (3056, 3062), true only for ASCII letters and digits in the C locale | `InitXmlElement: The illegal XML element name "Axé" was encountered.`, `AST__XMLNM` | decode the UTF-8 and test the code points of `[4]` and `[4a]` |
| `std-no-space-between-attributes`: `name="Naxes"value="1"` | XML 1.0 §3.1 `[40] STag` and `[44] EmptyElemTag` require white space before each attribute | state 107 (6939) returns to state 12 (6519), which starts a name at any character | `read Frame, Naxes 1, Title not set` | require white space between a value's closing quote and the next name |
| `std-slash-in-attribute-name`: `na/me="Naxes"` | `/` is not a §2.3 `[4a] NameChar`, so `na/me` is not the Name of a §3.1 `[41] Attribute` | state 12 drops each `/` (6543) | `read Frame, Naxes 1, Title not set` | refuse a `/` other than that of `/>` |
| `std-text-before-quote`: `name=junk"Naxes"` | XML 1.0 §3.1 `[41] Attribute` is Name Eq AttValue, and a §2.3 `[10] AttValue` starts with its quote | state 13 (6548) passes over every character before the quote | `read Frame, Naxes 1, Title not set` | allow only white space between `=` and the quote |
| `std-lt-in-value`: `value="a<b"` | XML 1.0 §2.3 `[10] AttValue` excludes `<` | states 14 and 15 (6563, 6578) take any character but the quote and `>` | `read Frame, Naxes 1, Title "a<b"` | refuse `<` in a value |
| `std-repeated-attribute`: `value="a" value="b"` | XML 1.0 §3.1, WFC Unique Att Spec | `astXmlAddAttr` (756) replaces an attribute of the same name and prefix (841) | `read Frame, Naxes 1, Title "b"` | refuse the second |
| `std-forbidden-character-in-value`: U+0001 in a value | XML 1.0 §2.2 `[2] Char` excludes U+0001 | nothing tests the characters read | `read Frame, Naxes 1, Title "a\x01b"` | refuse each character that `[2] Char` excludes, wherever it is |
| `std-forbidden-character-in-comment`: U+FFFF in a comment | XML 1.0 §2.2 `[2] Char` excludes U+FFFF, and a §2.5 `[15] Comment` holds Chars | nothing tests the characters read | `read Frame, Naxes 1, Title not set` | as `std-forbidden-character-in-value` |
| `std-reference-to-forbidden-character`: `&#1;` | XML 1.0 §4.1 `[66] CharRef`, WFC Legal Character | `RemoveEscapes` (5493) replaces only `&amp;`, `&lt;`, `&gt;`, `&apos;` and `&quot;`, keeping any other reference as written | `read Frame, Naxes 1, Title "a&#1;b"` | decode character references, refusing one to a character that `[2] Char` excludes |
| `std-unknown-entity`: `&nbsp;` | XML 1.0 §4.1, WFC Entity Declared: a document without a DTD refers only to the five entities of §4.6 | as `std-reference-to-forbidden-character` | `read Frame, Naxes 1, Title "&nbsp;"` | refuse a reference to an entity not declared |
| `std-bare-ampersand`: `a & b` | XML 1.0 §2.3 `[10] AttValue` allows `&` only to start a §4.1 `[67] Reference` | as `std-reference-to-forbidden-character` | `read Frame, Naxes 1, Title "a & b"` | refuse a `&` that starts no reference |
| `std-numeric-reference`: `&#65;&#x42;` | XML 1.0 §4.1 `[66] CharRef` and §3.3.3: a character reference is its character, so the Title is `AB` | as `std-reference-to-forbidden-character` | `read Frame, Naxes 1, Title "&#65;&#x42;"` | decode decimal and hexadecimal character references |
| `std-attribute-value-white-space`: a tab and `&#9;` in a value | XML 1.0 §3.3.3: a tab written as itself becomes a space and `&#9;` a tab, so the Title is `a b`, a tab and `c` | `astXmlAddAttr` normalises only line ends (`CleanText` at 807), and `RemoveEscapes` keeps `&#9;` | `read Frame, Naxes 1, Title "a\tb&#9;c"` | normalise attribute values as §3.3.3 says |
| `std-doctype-with-subset`: `<!ENTITY t "T">` and `&t;` | XML 1.0 §5.1 has a non-validating processor use the internal subset's declarations, and §3.3.3 replaces `&t;` by its replacement text, so the Title is `T` | state 20 (6660) keeps the internal subset as text, which `astXmlSetDTDec` (2814) stores and nothing reads | `read Frame, Naxes 1, Title "&t;"` | apply the internal subset's declarations, or refuse an internal subset as unsupported |
| `std-unbound-prefix`: `<p:Frame>` with `p` declared nowhere | Namespaces in XML 1.0 §5, NSC Prefix Declared | `ResolvePrefix` (5663) gives NULL for a prefix declared nowhere, which `IsUsable` (`xmlchan.c` 5286) takes as no namespace | `read Frame, Naxes 1, Title not set` | refuse a prefix declared nowhere |
| `std-empty-prefixed-uri`: `<p:w xmlns:p="">` around the Frame, Skip 1 | Namespaces in XML 1.0 §5, NSC No Prefix Undeclaring: the declaration of a prefix may not be empty | `astXmlAddURI` (1218) binds the prefix to the empty string, which `ResolvePrefix` returns (5721) and `IsUsable` (5286) takes as a namespace other than AST's, so C passes over the wrapper at Skip 1, and at Skip 0 refuses an element `<p:Frame xmlns:p="">` with `AST__BADIN` `Cannot interpret the input data` | `read Frame, Naxes 1, Title not set` | refuse the declaration of a prefix with an empty value |
| `std-cdata-outside-skip1`: `<![CDATA[x]]>` before the Frame, Skip 1 | XML 1.0 §2.1 `[1] document` and §2.8 `[22] prolog` allow outside the root element only an XML declaration, a DOCTYPE and `[27] Misc` (comments, PIs and white space), and a §2.7 `[18] CDSect` only in §3.1 `[43] content` | state 106 (6913) refuses a CDATA section outside every element only at Skip 0 (6917) | `read Frame, Naxes 1, Title not set` | refuse it at any Skip |
| `std-cdata-end-in-text`: `]]>` in an element passed over, Skip 1 | XML 1.0 §2.4 `[14] CharData` excludes `]]>` | state 1 (6291) reads any text up to `<` | `read Frame, Naxes 1, Title not set` | refuse `]]>` in character data |
| `std-pi-target-not-name`: `<?1x y?>` | XML 1.0 §2.6 `[17] PITarget` is a Name | state 3 (6383) takes any characters before white space as the target, and `InitXmlPI` (5045) refuses only `xml` in any case (5101) | `read Frame, Naxes 1, Title not set` | test the target with `CheckName` |
| `std-pi-target-colon`: `<?a:b y?>` | Namespaces in XML 1.0 §7: no PI target holds a colon | as `std-pi-target-not-name` | `read Frame, Naxes 1, Title not set` | refuse a colon in a target |
| `std-pi-target-empty`: `<??>` | XML 1.0 §2.6 `[16] PI` requires a `[17] PITarget`, a Name, which is never empty | as `std-pi-target-not-name` | `read Frame, Naxes 1, Title not set` | refuse an empty target |
| `std-xml-declaration-without-version`: `<?xml encoding="UTF-8"?>` | XML 1.0 §2.8 `[23] XMLDecl` requires `[24] VersionInfo` | state 100 (6717) stores the declaration's text unread (`astXmlSetXmlDec`, 6728) | `read Frame, Naxes 1, Title not set` | parse the declaration by `[23]` |
| `std-comment-ending-in-dash`: `<!--a--->` | XML 1.0 §2.5 `[15] Comment` does not allow a comment ending in `--->` | state 10 (6500) ends a comment at any `-->`, and `InitXmlComment` (4607) looks for `--` only in what is left, `a-` (4655) | `read Frame, Naxes 1, Title not set` | refuse a comment whose text ends in `-` |
| `std-comment-dash-arrow`: `<!--->-->` | XML 1.0 §2.5 `[15] Comment`: this is the comment `->` | state 10 (6500) tests the last two characters read, which on entry are the last two dashes of `<!--`, so it ends the comment at the first `>`; the `-->` after it is character data, which the prologue refuses | `astXmlAddCharData(xml): Illegal attempt to add non-white character data to the prologue or epilogue of an XML document: "-->".`, `AST__XMLCM` | end a comment only at two dashes read after `<!--` |
| `std-comment-arrow`: `<!-->-->` | XML 1.0 §2.5 `[15] Comment`: this is the comment `>` | as `std-comment-dash-arrow`, with no text yet, so 6502 writes through the null text pointer ([another fault](#readcontent-counts-the-dashes-that-open-a-comment-as-dashes-that-close-it)) | `C: crashed`, after AddressSanitizer's report of a SEGV in `ReadContent` | as `std-comment-dash-arrow` |
| `std-comment-double-dash-skipped`: `<!--a--b-->` in an element passed over, Skip 1 | XML 1.0 §2.5 `[15] Comment` excludes `--` wherever the comment is | state 105 (6871) makes no comment in an element passed over, so `InitXmlComment`'s test (4655) never runs | `read Frame, Naxes 1, Title not set` | test every comment |
| `std-pi-target-xml-skipped`: `<?XML x?>` in an element passed over, Skip 1 | XML 1.0 §2.6 `[17] PITarget` excludes `xml` in any case, wherever the PI is | state 100 (6717) makes no PI in an element passed over, so `InitXmlPI`'s test (5101) never runs | `read Frame, Naxes 1, Title not set` | test every PI |
| `std-slash-in-element-name`: `<Ax/is label="Ax1"/>` | `/` is not a §2.3 `[4a] NameChar`, so this is neither a §3.1 `[40] STag` nor a `[44] EmptyElemTag` | state 6 (6426) drops each `/` from the name (6431) and reads an `Axis` | `read Frame, Naxes 1, Title not set` | refuse a `/` other than that of `/>` |
| `std-space-before-empty-end`: `<_attribute .../ >` | XML 1.0 §3.1: an `[44] EmptyElemTag` ends `/>`, and an `[40] STag` has no `/` | state 12 (6519) drops the `/` (6543), passes over the white space, and takes the `>` as the end of a start tag (6538) | `read Frame, Naxes 1, Title not set` | refuse a `/` not followed at once by `>` |
| `std-leading-colon`: `:name="Naxes"` | Namespaces in XML 1.0 §7 requires an attribute name to be a §4 `[7] QName`, which `:name` is not | `InitXmlAttribute` (4342) splits the name at the colon (4405-4415), `CheckName` accepts the empty prefix (4420), and no prefix is stored for it (4429-4431), so C reads `name` | `read Frame, Naxes 1, Title not set` | refuse a name that is not a QName |
| `std-empty-declared-prefix`: `xmlns:="..."` | `xmlns:` is neither a Namespaces in XML 1.0 §3 `[2] PrefixedAttName` (`xmlns:` and an NCName) nor a §4 `[7] QName` | state 107 (6939) passes the empty prefix to `astXmlAddURI` (6951), which takes a blank prefix as the default namespace (1274, 1278) | `read Frame, Naxes 1, Title not set` | refuse `xmlns:` with no prefix |
| `std-reference-in-namespace`: `xmlns=".../xml&#47;"` | Namespaces in XML 1.0 §3: the namespace name is the attribute's normalised value, in which `&#47;` is `/` (XML 1.0 §3.3.3), so the Frame is in the AST namespace | state 107 passes a declaration's value to `astXmlAddURI` without `RemoveEscapes` (6948, 6951; other attributes 6954), so not even the five predefined entities are replaced | `Cannot interpret the input data: "<Frame xmlns="http://www.starlink.ac.uk/ast/xml&#47;">".`, `AST__BADIN` | normalise a declaration's value as any attribute value |
| `std-doctype-literal-gt`: `SYSTEM "a>b"` | XML 1.0 §2.3 `[11] SystemLiteral` may hold `>`, and the §2.8 `[28] doctypedecl` ends after it | states 19 and 21 (6645, 6682) end the DOCTYPE at the first `>`, quoted or not (6650, 6686); what follows is character data, which the prologue refuses | `astXmlAddCharData(xml): Illegal attempt to add non-white character data to the prologue or epilogue of an XML document: "b">".`, `AST__XMLCM` | read the DOCTYPE by `[28]` and §4.2.2 `[75] ExternalID` |
| `std-doctype-name`: `<!DOCTYPE 1Frame>` | XML 1.0 §2.8 `[28] doctypedecl` requires a Name | state 18 (6634) takes any characters up to white space or `>` as the name, which `InitXmlDTDec` (4764) stores untested | `read Frame, Naxes 1, Title not set` | test the name with `CheckName` |
| `std-doctype-external-id`: `<!DOCTYPE Frame junk>` | XML 1.0 §2.8 `[28] doctypedecl` allows only a §4.2.2 `[75] ExternalID` after the name | states 19 and 21 (6645, 6682) keep any text before `[` or `>`, which `InitXmlDTDec` stores untested | `read Frame, Naxes 1, Title not set` | parse `[75] ExternalID` |
| `std-doctype-system-without-space`: `SYSTEM"frame.dtd"` | XML 1.0 §4.2.2 `[75] ExternalID` requires white space after `SYSTEM` | as `std-doctype-external-id` | `read Frame, Naxes 1, Title not set` | as `std-doctype-external-id` |
| `std-doctype-public-without-system`: `PUBLIC "-//a//b"` | XML 1.0 §4.2.2 `[75] ExternalID` requires a SystemLiteral after the PubidLiteral | as `std-doctype-external-id` | `read Frame, Naxes 1, Title not set` | as `std-doctype-external-id` |
| `std-doctype-pubid-char`: `PUBLIC "a{b" "frame.dtd"` | XML 1.0 §2.3 `[13] PubidChar` excludes `{` from a `[12] PubidLiteral` | as `std-doctype-external-id` | `read Frame, Naxes 1, Title not set` | as `std-doctype-external-id` |
| `std-doctype-system-lower-case`: `<!DOCTYPE Frame system "frame.dtd">` | XML 1.0 §4.2.2 `[75] ExternalID` starts with the literal `SYSTEM` or `PUBLIC`, which matches only as written (§6, Notation), and §2.8 `[28] doctypedecl` allows nothing else after the name | as `std-doctype-external-id` | `read Frame, Naxes 1, Title not set` | as `std-doctype-external-id` |
| `std-doctype-public-without-space`: `PUBLIC"-//a//b" "frame.dtd"` | XML 1.0 §4.2.2 `[75] ExternalID` requires white space after `PUBLIC` | as `std-doctype-external-id` | `read Frame, Naxes 1, Title not set` | as `std-doctype-external-id` |
| `std-doctype-qname-colons`: `<!DOCTYPE a:b:c>` | Namespaces in XML 1.0 §5 `[16] doctypedecl` requires a §4 `[7] QName`, which has at most one colon | as `std-doctype-name` | `read Frame, Naxes 1, Title not set` | test the name as a `[7] QName` |
| `std-doctype-qname-leading-colon`: `<!DOCTYPE :a>` | as `std-doctype-qname-colons`: a `[7] QName` does not start with a colon | as `std-doctype-name` | `read Frame, Naxes 1, Title not set` | as `std-doctype-qname-colons` |
| `std-doctype-qname-trailing-colon`: `<!DOCTYPE a:>` | as `std-doctype-qname-colons`: a `[7] QName` does not end with a colon | as `std-doctype-name` | `read Frame, Naxes 1, Title not set` | as `std-doctype-qname-colons` |
| `std-attribute-repeated-by-namespace`: `a:v="1" b:v="2"`, `a` and `b` both bound to `urn:x` | Namespaces in XML 1.0 §6.3, NSC Attributes Unique: no two attributes with one expanded name | `astXmlAddAttr` compares the prefixes, not the namespace names they are bound to (827-836) | `read Frame, Naxes 1, Title not set` | compare expanded names |
| `std-xmlns-prefix-declared`: `xmlns:xmlns="urn:x"` | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names: `xmlns` must not be declared | `astXmlAddURI` (1218) binds any prefix that `CheckName` accepts | `read Frame, Naxes 1, Title not set` | refuse the bindings the constraint forbids |
| `std-xml-prefix-rebound`: `xmlns:xml="urn:x"` | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names: `xml` must not be bound to another namespace name | as `std-xmlns-prefix-declared` | `read Frame, Naxes 1, Title not set` | as `std-xmlns-prefix-declared` |
| `std-unbound-attribute-prefix`: `p:x="1"` with `p` declared nowhere | Namespaces in XML 1.0 §5, NSC Prefix Declared, for an attribute's prefix as for an element's | `InitXmlAttribute` (4342) keeps the prefix (4429-4431), and nothing resolves an attribute's prefix | `read Frame, Naxes 1, Title not set` | refuse an attribute prefix declared nowhere |
| `std-xml-prefix-undeclared`: `<xml:Frame>` | Namespaces in XML 1.0 §3: the prefix `xml` is bound by definition to `http://www.w3.org/XML/1998/namespace`, so the element is in that namespace and is no Frame | `ResolvePrefix` (5663) finds only declared prefixes (5714-5736), and gives NULL for `xml`, which `IsUsable` (5286) takes as no namespace | `read Frame, Naxes 1, Title not set` | bind `xml` to its namespace name by definition |
| `std-xmlns-element-prefix`: `<xmlns:Frame>` | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names: element names must not have the prefix `xmlns` | `InitXmlElement` (4825) accepts any prefix `CheckName` accepts (4900), and `ResolvePrefix` gives NULL for `xmlns`, which `IsUsable` takes as no namespace | `read Frame, Naxes 1, Title not set` | refuse the prefix `xmlns` on an element |
| `std-xml-namespace-bound`: `xmlns:p` bound to `http://www.w3.org/XML/1998/namespace` | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names: no prefix but `xml` may be bound to it | as `std-xmlns-prefix-declared` | `read Frame, Naxes 1, Title not set` | as `std-xmlns-prefix-declared` |
| `std-xmlns-namespace-bound`: `xmlns:p` bound to `http://www.w3.org/2000/xmlns/` | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names: no prefix may be bound to it | as `std-xmlns-prefix-declared` | `read Frame, Naxes 1, Title not set` | as `std-xmlns-prefix-declared` |
| `std-xml-namespace-default`: a wrapper whose default namespace is `http://www.w3.org/XML/1998/namespace`, Skip 1 | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names: it must not be declared as the default namespace | `astXmlAddURI` (1218) makes any value the default namespace (1278-1284), and `IsUsable` (5286) takes the wrapper as foreign, so C passes over it at Skip 1 | `read Frame, Naxes 1, Title not set` | as `std-xmlns-prefix-declared` |
| `std-xmlns-namespace-default`: a wrapper whose default namespace is `http://www.w3.org/2000/xmlns/`, Skip 1 | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names: it must not be declared as the default namespace | as `std-xml-namespace-default` | `read Frame, Naxes 1, Title not set` | as `std-xmlns-prefix-declared` |
| `std-xml-prefix-empty-uri`: `xmlns:xml=""` | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names, binds `xml` only to its namespace name, and §5, NSC No Prefix Undeclaring, gives no prefix an empty value | as `std-xmlns-prefix-declared` | `read Frame, Naxes 1, Title not set` | as `std-xmlns-prefix-declared` |
| `std-default-namespace-white-space`: `xmlns=" "` | Namespaces in XML 1.0 §6.2: only an empty value undeclares the default namespace; ` ` is not a URI reference (§2.2), which a processor need not check (§8), and is never no namespace, so the Frame is not in AST's namespace | `DefaultURI` (3535) takes a default namespace that `astChrLen` finds blank as none (3596) | `read Frame, Naxes 1, Title not set` | take only an empty value as no default namespace |
| `std-non-ascii-prefix-declared`: `xmlns:é="urn:x"` | Namespaces in XML 1.0 §3 `[2] PrefixedAttName` is `xmlns:` and an `[4] NCName`, which `é` is (XML 1.0 §2.3 `[4] NameStartChar`), so this declares that prefix and the Frame, in no namespace, is a Frame | state 107 (6939) passes the prefix to `astXmlAddURI` (6951), which takes a prefix that `astChrLen` finds blank as the default namespace (1274, 1278); `astChrLen` (`memory.c` 4469) gives the length up to the last character that `isprint` accepts and `isspace` does not (4517), and in the C locale `isprint` accepts no byte of a letter outside ASCII, so the prefix `é` has length 0, `urn:x` becomes the default namespace and `IsUsable` (5286) refuses the Frame as foreign; where `char` is signed, as on macOS AArch64, where the reproducer ran, `isprint( (int) *c )` is given a negative value for such a byte, which is undefined behaviour (C11 §7.4) | `Cannot interpret the input data: "<Frame xmlns:é="urn:x">".`, `AST__BADIN` | take only a missing or empty prefix as the default namespace, and test the prefix's characters as `std-non-ascii-name` |
| `std-pi-target-colon-in-wrapper`: `<?a:b?>` in an element passed over, Skip 1 | Namespaces in XML 1.0 §7: no PI target holds a colon, wherever the PI is | as `std-pi-target-xml-skipped`; inside the Frame C refuses the PI only as an item no loader reads | `read Frame, Naxes 1, Title not set` | as `std-pi-target-colon`, for every PI |
| `std-text-at-end`: `junk` after the Frame, ending the text | XML 1.0 §2.1 `[1] document` allows after the root element only `[27] Misc` (comments, PIs and white space) | state 1 (6291) adds character data to the document only at the `<` after it, where `astXmlAddCharData` (986) refuses it, and at the end of the text `ReadContent` reports an error only inside an element or in markup (6251-6267), so the data is dropped | `read Frame, Naxes 1, Title not set` | refuse character data that is not white space at the end of the text as before a `<` |
| `std-bom`: the bytes EF BB BF, the byte order mark U+FEFF, before the Frame | XML 1.0 §4.3.3 and Appendix F: a document in UTF-8 may start with the byte order mark, which is not part of its text | state 0 (6279) reads the three bytes as character data, which `astXmlAddCharData` (986, called at 6336) refuses outside every element | `astXmlAddCharData(xml): Illegal attempt to add non-white character data to the prologue or epilogue of an XML document: "`, the three bytes, `".`, `AST__XMLCM` | pass over a byte order mark that starts the text |
| `write-white-space`: a KeyMap string `a`, tab, `b`, line feed, `c`, carriage return, `d` | XML 1.0 §3.3.3: a parser reads a tab, line feed or carriage return (a line feed after §2.11) written as itself in an attribute value as a space | `astXmlAddAttr` makes the carriage return a line feed (`CleanText` at 807), `Format` escapes only `<`, `>`, `&`, `"` and `'` (`AddEscapes` at 4042), and `WriteEnd` (`xmlchan.c` 12427) cuts the text at each line feed, the value's own included (12516-12521), while the reader joins lines with nothing between (`GetNextChar`, `xmlchan.c` 4939) | lines `...<_attribute name="Val1" value="a\tb`, `c` and `d"/></KeyMap>`, read back by C as `a\tbcd` | write a tab, line feed and carriage return in an attribute value as `&#9;`, `&#10;` and `&#13;` |
| `write-forbidden-character`: a Title `a`, U+0001, `b` | XML 1.0 §2.2 `[2] Char` excludes U+0001, and §4.1 WFC Legal Character excludes `&#1;`, so no document holds it | `AddEscapes` writes it as it is | one line holding `value="a\x01b"`, read back by C as `a\x01b` | refuse to write a string holding a character that `[2] Char` excludes |
| `write-prefix-xml`: XmlPrefix `xml` | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names: `xml` may be bound only to `http://www.w3.org/XML/1998/namespace`, so no document binds it to AST's namespace | `WriteBegin` (`xmlchan.c` 12156) passes the XmlPrefix (12226) to `astXmlAddElement` (12231) and binds it to AST's namespace with `astXmlAddURI` (12236), which binds any prefix `CheckName` accepts | one line `<xml:Frame xmlns:xml="http://www.starlink.ac.uk/ast/xml/"><xml:_attribute name="Naxes" value="1"/><xml:Axis label="Ax1"/></xml:Frame>`, read back by C as a Frame | refuse the XmlPrefix `xml` and `xmlns` |
| `write-prefix-xmlns`: XmlPrefix `xmlns` | Namespaces in XML 1.0 §3, NSC Reserved Prefixes and Namespace Names: `xmlns` must not be declared | as `write-prefix-xml` | one line `<xmlns:Frame xmlns:xmlns="http://www.starlink.ac.uk/ast/xml/">...</xmlns:Frame>`, read back by C as a Frame | as `write-prefix-xml` |
| `write-prefix-non-ascii`: XmlPrefix `é` | Namespaces in XML 1.0 §3 `[4] NCName` and XML 1.0 §2.3 `[4] NameStartChar` make `é` a prefix a document may declare | `astXmlAddElement` refuses it through `InitXmlElement` (4900), as `std-non-ascii-name` | `InitXmlElement: The illegal XML element name "é" was encountered.`, `AST__XMLNM` | as `std-non-ascii-name` |
| `write-cut-inside-value`: a Title `A new title with several words inside it` at XmlLength 20 | XML 1.0 §2.11 and §3.3.3: a parser given the lines as a file reads a line break inside an attribute value as a space, so the lines are the Frame only if no line breaks inside a value; the JDK's parser reads them as a Frame in the namespace `http://www .starlink.ac.uk/as t/xml/` with the Title `A new  title with  several words  inside it` | `OutputText` (`xmlchan.c` 6031) cuts a line where its byte count reaches XmlLength less 2 (6139): before the piece's last space though a quote is open there (6145, 6151), or, with no space, closing quote or `>` on the piece, at the current byte (6156); only C's reader, which joins the lines with nothing between them (`GetNextChar`, 4939), reads the value back | 15 lines, among them ` xmlns="http://www`, `.starlink.ac.uk/as`, `t/xml/"`, ` value="A new`, ` title with`, ` several words` and ` inside it"`, read back by C as the Frame with that Title | cut a line only where XML ignores a line break: before white space outside every value, after a value's closing quote or after a `>`, a line holding a stretch of markup longer than XmlLength with no place where XML ignores a line break, such as an attribute or a name, being longer than XmlLength, which relaxes XmlLength's documented maximum (`xmlchan.c` 13400-13426, the length of the CHARACTER variable of a Fortran sink); or document that the pieces XmlLength gives are a transport for an XmlChan's reader, to be joined with nothing between them, and not lines of an XML file |
| `write-cut-inside-name`: a Frame with no Title set at XmlLength 12 | XML 1.0 §2.3 `[5] Name` and §3.1 `[40] STag` and `[41] Attribute`: a name holds no white space, so a parser given the lines as a file refuses a line break inside a name; the JDK's parser refuses them, reading the end of the name `_attribute`, on the line after `<_attribu`, as an attribute name with no `=` | as `write-cut-inside-value`: with no space, closing quote or `>` on the piece, the cut is at the current byte (6156), wherever it is | 15 lines, among them `><_attribu` and then the end of that name, and ` name="Nax` and `es"`, read back by C as the Frame | as `write-cut-inside-value` |
| `write-cut-inside-character`: a Title `é日本𝔸 éé日本𝔸é日本𝔸 é日本𝔸é日本𝔸` at XmlLength 10 | XML 1.0 §4.3.3: it is a fatal error if an entity encoded in UTF-8 contains byte sequences that are not legal in that encoding, so the lines, as a file, are a document only if each line break falls between characters | as `write-cut-inside-name`, the cut at the current byte (6156) counting bytes, not characters, so that it falls inside a character of several bytes | 34 lines, of which lines 16, 17, 19, 20 and 21 end inside a character (line 16 with `C3`, the first byte of `é`, whose `A9` starts line 17), so that the lines, each ended by a line feed, are not UTF-8, read back by C as the Frame with that Title | move a cut that falls before a continuation byte to after the character, as Rust does (`write.rs:387-389`), which makes the lines UTF-8 but leaves the cut inside the value (`write-cut-inside-value`); or either fix of `write-cut-inside-value`, the first of which never cuts inside a character |

### `ReadContent` formats a null string in two messages

- C location: `xml.c` `ReadContent` (6037) at the pin, `bd21b6d2`, the same at `9b7bba62`, the newest upstream commit checked: state 101 (6776) checks an end tag's name with `CheckPrefName` (6778) and reports a name that does not match the open element's at 6788, formatting `astXmlGetTag( parent, 1 )` (6789) with `%s`; state 13 (6548) reports a `>` before a value's opening quote at 6556, formatting the attribute's name, `text1`, with `%s`.
- What happens: once `CheckPrefName` has refused the end tag's name the status is set, so `astXmlGetTag` returns NULL at its first test (2134), and 6788 passes the null pointer for `%s`; and a value with no attribute name, as in `<Frame =>`, reaches state 13 from state 12 (6520) with `text1` still null, which 6556 passes for `%s`.
  Passing a null pointer for `%s` is undefined behaviour, which the sanitisers do not check; the C libraries of macOS and glibc print `(null)`.
- Consequence: the open element is named `(null)` in `Start tag "(null)" closed by end tag "</1Frame>".`, which follows the message for every end-tag name that `CheckPrefName` refuses, `</Frame >` included (`std-end-tag-space` in the entry above), and the attribute is named `"(null)"` for `<Frame =>`; with a C library that does not print `(null)`, either may crash.
  The fix: report the mismatch only while the status is clear, since `CheckPrefName` has said what is wrong, and give a value with no name a message of its own in state 13.
- Java: gives the second message with the open element's tag in place of `(null)` (`XmlTokenizerErrorsTest.anIllegalEndTagNameIsAlsoReportedAsNotClosingTheElement`), and the name as empty for a value with no name (`aValueWithNoAttributeNameIsReportedWithAnEmptyName`).
- Rust: not in its quirks file.
- Reproducer: `xml_readcontent_crashes end-tag` gives `astRead(XmlChan): The illegal XML element name "1Frame" was encountered.`, `astRead(XmlChan): Start tag "(null)" closed by end tag "</1Frame>".` and `status 233934066` (`AST__XMLWF`), and `xml_readcontent_crashes value-name` gives `astRead(XmlChan): Illegal value for attribute "(null)" in XML tag "<Frame =>...".` and the same status, with no sanitiser report on the sanitiser build.

### `ReadContent` uses an element it failed to make

- C location: `xml.c` `ReadContent` (6037) at the pin, `bd21b6d2`, the same at `9b7bba62`, the newest upstream commit checked: state 103 (6840) makes the element of an empty-element tag with no attributes with `astXmlAddElement` (6842) and marks it complete at 6843; state 102 (6824) makes that of a start tag with no attributes (6826), and state 200 (7014) makes a start tag's element outside every element the document's root at 7028-7029.
- What happens: `astXmlAddElement` (1077) returns NULL when `CheckName` refuses the name in `InitXmlElement` (4899, called at 1133), deleting the element (1137), and neither 6843 nor 7029 tests it, so an empty-element tag such as `<1a/>` writes through the null pointer at 6843, and a start tag such as `<1Frame>` outside every element at 7029.
  A tag with attributes goes from state 104 (6857) to state 12, and the loop ends at the next character, the status being set (6245); a start tag inside an element reaches neither statement.
- Consequence: a document holding such a tag crashes the program after the message for the name, where it should fail with that message's `AST__XMLNM`.
  The fix: leave the loop when `astXmlAddElement` gives NULL in states 102 and 103, as states 107 and 108 test the element (6941, 6972).
- Java: refuses the name with `CheckName`'s status and message (`XmlTokenizerErrorsTest.eachCRefusalHasCsStatusAndText`, whose cases put white space after each name, so that C gives its message without crashing).
- Rust: not in its quirks file.
- Reproducer: `xml_readcontent_crashes empty-tag-name` gives `InitXmlElement: The illegal XML element name "1a" was encountered.`, then `xml.c:6843:19: runtime error: member access within null pointer of type 'AstXmlElement'` and an AddressSanitizer SEGV in `ReadContent`; `xml_readcontent_crashes start-tag-name` gives the message for `"1Frame"`, then `xml.c:7029:42: runtime error: member access within null pointer of type 'AstXmlObject'` and a SEGV.

### `ReadContent` counts the dashes that open a comment as dashes that close it

- C location: `xml.c` `ReadContent` (6037) at the pin, `bd21b6d2`, the same at `9b7bba62`, the newest upstream commit checked: state 10 (6500) ends a comment at a `>` whose two characters before are dashes, testing `lc` and `lc2`, the last two characters read, and cuts the two dashes off the comment's text with `text1[ nc1 - 2 ] = 0` at 6502.
- What happens: `lc` and `lc2` follow every character read, whatever the state, so on entering state 10 they hold the last two dashes of `<!--`, and a `>` straight after `<!--` or `<!---` ends the comment.
  After `<!--` the text is still null, and 6502 writes through the null pointer, `nc1` being left from the last text read or, if there was none, uninitialised (6161); after `<!---` the text is `-`, `nc1` is 1, and 6502 writes a zero one byte before the text, into the last byte of the header AST's memory functions keep before each allocation, which is why the sanitisers do not see it (on a little-endian machine that byte is the high byte of the allocation's size, already zero).
- Consequence: `<!-->`, the start of the well-formed comment `<!-->-->`, crashes the program anywhere in a document; `<!--->-->`, also well-formed, is read as the comment `-` followed by the text `-->`, which is refused before the root element (`std-comment-dash-arrow` and `std-comment-arrow` in the entry above), and changes a byte of AST's header, the low byte of the size on a big-endian machine.
  The fix: end a comment only at two dashes read in state 10, by testing `text1` in place of `lc` and `lc2`: that `text1` is not null (while it is, `nc1` is left from the last text read, or uninitialised), that `nc1` is at least 2, and that `text1[ nc1 - 2 ]` and `text1[ nc1 - 1 ]` are dashes.
- Java: reads both comments as the standard says (`XmlTokenizerTest.commentsStartingWithADashOrAGreaterThanAreAccepted`).
- Rust: not in its quirks file.
- Reproducer: `xml_readcontent_crashes comment-arrow` gives `xml.c:6502:13: runtime error: applying non-zero offset 18446744073709551615 to null pointer` and an AddressSanitizer SEGV in `ReadContent`; `xml_readcontent_crashes comment-dash-arrow` gives `astXmlAddCharData(xml): Illegal attempt to add non-white character data to the prologue or epilogue of an XML document: "-->".` and `status 233934042` (`AST__XMLCM`), with no sanitiser report, and under a debugger, with a breakpoint at `xml.c:6502`, `nc1` is 1, `text1` is `"-"`, and the eight bytes before `text1` hold the allocation's size, 2.

### The XML reader crashes on a comment, processing instruction or DOCTYPE before the document has a prologue

- C location: `xml.c` `ReadContent` (6037) at the pin, `bd21b6d2`, the same at `9b7bba62`, the newest upstream commit checked: the processing-instruction (6754), comment (6894) and DOCTYPE (6990) branches test `(*doc)->prolog->dtdec` to tell the prologue from the epilogue without testing `(*doc)->prolog`, which the character-data branch tests (6329).
- What happens: the prologue is made only when an XML declaration or white space is added before the root element, so a document whose first item is a comment, a processing instruction other than an XML declaration, or a DOCTYPE reads through a null pointer.
- Consequence: such a document, well-formed XML, crashes the program.
  The fix: test `(*doc)->prolog` before `dtdec` in the three branches, as the character-data branch does.
- Java: the tokenizer reads a comment, PI or DOCTYPE at the start of a document as anywhere else, and the reader is the port of Rust's, as the phase 14 design has it.
- Rust: its quirks file records it ("The XML reader crashes on a comment, processing instruction or DOCTYPE before the document has a prologue", with the lines at upstream `fe003adc`), and the port reads such a document.
- Reproducer: `xml_readcontent_crashes prologue-comment`, `prologue-pi` and `prologue-doctype` give `xml.c:6894:43`, `xml.c:6754:46` and `xml.c:6990:37: runtime error: member access within null pointer of type 'AstXmlPrologue'`, each followed by an AddressSanitizer SEGV in `ReadContent`.

### A read after one that returned an element written as an empty-element tag starts from the freed element

- C location: `xml.c` `ReadContent` (6037) at the pin, `bd21b6d2`, the same at `9b7bba62`, the newest upstream commit checked: state 200 (7014) makes a start tag's element the document's current element (7056) and reads its content with a recursive call (7061); states 103 (6840) and 108 (6971) mark the element of an empty-element tag complete (6843, 6973); the recursive call, finding its parent complete, returns at once (6201, 6206-6207), where state 101 (6776) would have moved the current element to the parent at the end tag (6782-6786); and `xmlchan.c` `Read` (7048) has `Remove` (8900) take the returned element out of the document and free it (`astXmlRemoveItem` and `astXmlAnnul`, 9010-9011, called at 7121).
- What happens: after a read that returns an element written as an empty-element tag, the document's current element is still that element; `astXmlRemoveItem` (2666) clears the document's root (2741) but not its current element, and `astXmlAnnul` frees the element, so the next read of the XmlChan, which goes on with the same document, reads `parent->complete` of the freed element at 6201, and from there whatever the freed memory holds.
  At the top level this is the second read of a source whose first Object is such an element; at Skip 1 it is the same for such an element inside a wrapper.
- Consequence: an XmlChan cannot read the Objects after one written as an empty-element tag, which is how C's own XmlChan writes a default Axis or SkyAxis (`<Axis xmlns="http://www.starlink.ac.uk/ast/xml/"/>`), so a read of what one XmlChan wrote for an Axis and a UnitMap fails or crashes after the Axis; what it does depends on what has reused the memory, and it may even read on correctly.
  The fix: in the early return (6206-6207), move the current element to the complete element's parent, or to none for the root, as the branch that reads on (6213-6217) and state 101 do.
- Java: reads an Object after one written as an empty-element tag as after one with an end tag (`XmlChanReadTest.aReadAfterAnEmptyTopLevelElementFindsTheEnd`, `<Axis/>` and then nothing; `XmlReaderTest.aSecondRootElementIsXmlwf`, `<Frame/><UnitMap/>`; `aWrapperOpenedInOneReadClosesInTheNext`, two empty-element tags in a wrapper at Skip 1).
- Rust: its quirks file records the wrapper case ("The read after an empty element returned from inside a wrapper starts from freed state", with the lines at upstream `fe003adc`), not the top-level one, and the port reads both as it reads the end-tag form (`a_wrapper_opened_in_one_read_closes_in_the_next` and `a_second_root_element_is_xmlwf` in `channel/xmlchan/tree.rs`, 945 and 1156).
- Reproducer: `xml_empty_element_reread top`, `top-twice`, `frame-top`, `wrapper` and `written` each read the first Object, after which AddressSanitizer reports a heap-use-after-free, a read of size 4 in `ReadContent` at `xml.c:6201`, of an element that `astXmlAddElement` made (1130) and `astXmlAnnul` freed (1386) for `Remove` (`xmlchan.c` 9011); `top-end-tag` and `wrapper-end-tag`, the same elements written with end tags, read two Objects and then none, with no report.
  Built without the sanitisers (`SANITIZE=` for `build.sh`, against the default build of the pin), `top` and `frame-top` give `astXmlCheckObject: Invalid pointer supplied; pointer to AstXmlObject required.` and `astRead(XmlChan): End of XML input text reached whilst reading the content of element (null).` with `status 233934066` (`AST__XMLWF`), `written` gives `astXmlCheckElement: Invalid pointer supplied; pointer to AstXmlElement required.` with `status 233933634` (`AST__PTRIN`), and `top-twice` and `wrapper` give that message and end with `SIGSEGV`.
  Built with the sanitisers against the default build, where AddressSanitizer keeps freed memory as it was, `top`, `top-twice`, `frame-top` and `written` read every Object, and `wrapper` gives `Multiple root elements encountered.`, as the Rust quirks file records for that document.

### `OutputText` reads past the end of its text when a cut falls there

- C location: `xmlchan.c` `OutputText` (6031) at the pin, `bd21b6d2`, the same at `9b7bba62`, the newest upstream commit checked: the loop `while( *(++c ) )` (6100), the cuts after the line's last closing quote (`lastend + 1`, 6143, 6149, 6160) and after its last `>` (`lastgt`, 6154), and the restart at the cut, `c = breakat` (6180) and `*c = tt` (6182); `WriteEnd` (12427) calls `OutputText` for each piece of the formatted document between line feeds, putting a zero in place of each line feed (12515-12525).
- What happens: when a cut falls at the end of the text, as it does when the text ends with `>` or a closing quote and the line is full there, `tt` is the text's terminating zero, the line written is the rest of the text, `c` is set to the terminator, and the loop's `++c` steps past it and reads on through whatever follows: at Indent 0, the rest of the buffer that `astXmlFormat` returned and then memory beyond it; at Indent 1, the next piece of the document.
  `f5a2a1cb` added the cut after the last `>`, which every document's last line ends with; the cut after a closing quote and the restart are older.
- Consequence: at Indent 1, an XmlChan with an XmlLength set writes lines that are not part of the document, an empty line and then the start of the document's next line, which C refuses to read back; at Indent 0 the loop reads on past the text's terminating zero, through the rest of the buffer and beyond it, an over-read and undefined behaviour, whose lines depend on what the memory holds: none on the reproducer's build without the sanitisers, where the byte after the text was zero and the read back succeeds, and AddressSanitizer's fill bytes and then its report on the sanitiser build.
  The fix: leave the loop when the cut is at the end of the text (`if( !tt ) break;` after 6182), the final `astPutNextText` (6193) then having nothing to write.
- Java: `XmlWriter.outputText` ends at the end of the text (`XmlChanWriteTest.aOneLineTextWhosePieceEndsAtACutEndsThere`, at Indent 0 and XmlLength 7, 12 and 24, and `aLineWhosePieceEndsAtACutIsNotReadPastItsEnd`, at Indent 1 and XmlLength 12, which reads C's lines from `xmlchan_write_probe`'s case `frameset-indent-len12`).
- Rust: `output_text` in `channel/xmlchan/write.rs` loops only while text is left (321), restarts after the cut (394) and writes what is left at the end (403), so it never passes the end; not in its quirks file.
- Reproducer: `xml_outputtext_overread`, which writes the FrameSet of `testxmlchan.c` with the settings given (default `XmlLength=12`), prints each line and reads the lines back.
  On the sanitiser build, with no argument, `XmlLength=7` and `XmlLength=24`, it writes the document's lines (75 at XmlLength 12), then an empty line and lines of the byte 0xBE with which AddressSanitizer fills new memory, until AddressSanitizer reports a heap-buffer-overflow, a read of size 1 in `OutputText` at `xmlchan.c:6100`, called from `WriteEnd` (12525), 0 bytes after an 888-byte region that `astAppendString` (`memory.c` 658) grew for `Format` (`xml.c` 4015) under `astXmlFormat` (1688, called at `xmlchan.c` 12501); built without the sanitisers, the same three write only the document's lines and read back a FrameSet, the byte after the text being zero.
  With `Indent=1,XmlLength=12`, on every build, it writes ` </UnitMap>`, then an empty line, `t>`, `</FrameSe` and `t>`, 101 lines in all, and reading them back fails with `astRead(XmlChan): The following character data was not recognised as valid input within a FrameSet: t>` and `The read failed, status 233933202` (`AST__BADIN`).

### Five teststc STC-X documents use the prefix `reg` without declaring it

- C location: the test documents `ast_tester/fixtures/programs/teststc/teststc_eg6.xml` to `teststc_eg10.xml`, which `teststc.c` reads in `misc` (195-237), and their copies `ast_tester/fixtures/xml/ivoa/teststc-eg6.xml` to `teststc-eg10.xml`, rows of the XML corpus (`8ddbfbcc`), at `25a8d20c` and the same at the pin, `b8c42f7b`.
  Each root element is `<STCResourceProfile xmlns="http://www.ivoa.net/xml/STC/stc-v1.20.xsd">`, declaring no other namespace, and the documents use `reg:AllSky` (eg6 and eg9, line 42), `reg:Circle` (eg7 and eg8, line 42) and `reg:Box` (eg10, from line 12).
- What happens: Namespaces in XML 1.0 (Third Edition) §5, Namespace constraint: Prefix Declared, says that a prefix other than `xml` and `xmlns` must have been declared in the start tag of the element that uses it or of an element around it, so the ten documents are not namespace-well-formed, and a conforming parser refuses them: `xmllint` gives `namespace error : Namespace prefix reg on AllSky is not defined` for eg6, and the like for the others.
  C's reader takes an element with an unbound prefix as having no namespace (`xml.c` `ResolvePrefix`), and the STC-X readers match elements by their local names, so C reads the documents, and reads each to the same Object with `reg` declared.
  `teststc_eg1.xml` to `teststc_eg5.xml`, and jniast's STC-X documents, declare `xmlns:reg="http://www.ivoa.net/xml/STC/STCregion/v1.20"` on the root element.
- Consequence: the C library's own test documents, and five rows of its XML corpus, are XML that only a reader as lax as C's reads; a port or another reader that applies the standard cannot read them as they are.
  The fix: add `xmlns:reg="http://www.ivoa.net/xml/STC/STCregion/v1.20"` to the root element of each of the ten files; C then reads the same Objects, so `teststc.c` and the corpus's `.native` and `.warnings` files are unchanged.
- Java: refuses each with AST__XMLNM, `The undeclared XML element prefix name "reg" was encountered.` (`docs/rust-c-differences.md`, "An unbound prefix" and "The teststc documents that use the prefix `reg` without declaring it"), and its tests read them with the declaration added (`XmlChanCorpusTest.undeclaredRegRowsAreRefusedAndReadWithTheDeclaration`, `TestStcCTest.misc`).
- Rust: reads the documents as C does; not in its quirks file.
- Reproducer: `teststc_undeclared_reg.sh`, which checks the twenty teststc documents with `xmllint` and gives, for each of the ten named, its first error, and that it is namespace-well-formed with the declaration added; it needs no C build.
  On the sanitiser build of the pin, an `astShow` of what C reads from each of the ten documents is the same with the declaration added as without it.

### STC-X `AstroCoordAreaReader` formats the reference position with the value and axis of `astFormat` swapped

- C location: `xmlchan.c` `AstroCoordAreaReader` (562) at `25a8d20c`, the same at `9b7bba62` and, each a line earlier, at the pin, `b8c42f7b`: `astFormat( fs, raref, 0 )` (964) and `astFormat( fs, decref, 1 )` (969), where `frame.h` declares `astFormat(this,axis,value)` (1178).
- What happens: when the spatial intervals of an `AstroCoordArea` cover one position, the reader converts it to FK5 J2000 and formats it for the `refra=` and `refdec=` settings with the axis and value swapped, so it formats the value 0.0 on axis `(int)raref` and the value 1.0 on axis `(int)decref`.
  The settings go to the spectral, redshift and ancillary Regions through `astRegSetAttrib`, while the coordinate system's SpecFrames get the true `raref` and `decref` through `astSetRefRA` and `astSetRefDec` (985-986, 998-999).
- Consequence: an RA of 2 rad or more fails the read with AST__AXIIN, `astFormat(FrameSet): Axis index (3) invalid - it should be in the range 1 to 2.`, and an RA below 2 rad with a Dec of -1 rad or less with `Axis index (0)`; any other position gives every Region's base Frame a RefRA of 0 and a RefDec of 1/15 rad (or 1 rad for a Dec of 1 rad or more), so the Region's FrameSet holds a SpecMap from the garbled position to the true one, which moves a spectral interval of 1 to 2 GHz by 22 parts per million at RA 30, Dec 40 degrees and by 41 at RA 80, Dec 70, while `astGetRegionFrame` reports the true position.
  The fix: `astFormat( fs, 0, raref )` and `astFormat( fs, 1, decref )`.
- Java: formats the RA on axis 1 and the Dec on axis 2, as C means to (`IvoaCoordArea.setRefPos`; `IvoaCoordAreaTest.aSingleSkyPositionFarFromTheOriginIsTheReferencePosition` and `aSingleSkyPositionOfTheProbeIsTheReferencePosition`; `docs/rust-c-differences.md`, "The reference position of an AstroCoordArea of one sky position").
- Rust: its quirks file records it ("STC-X `AstroCoordAreaReader` formats the reference position with the value and axis of `astFormat` swapped"), with the same probe, and the port formats the position on the right axes.
- Reproducer: `src/test/resources/probes/stcx_refpos_probe.c`, run by `tools/probes.sh run <dir> stcx_refpos_probe`, which reads a document with a `PositionInterval` of one position, at RA 150, Dec -70; RA 30, Dec -70; RA 30, Dec 40; and RA 80, Dec 70 degrees, and prints the status, the Box's bounds and the RefRA and RefDec of its base and current Frames; its output is `src/test/resources/probes/stcx_refpos_probe.out`, from the build without fused multiply-add of the pin, and the sanitiser build gives the same, with no sanitiser report.
  To build it without this repository, from a CMake build tree `<build>` of the C library at that commit: `cc -std=c11 -I<build> -o stcx_refpos_probe stcx_refpos_probe.c <build>/libast.a <build>/libast_pal.a <build>/libast_err.a <build>/libast_grf3d.a <build>/libast_grf_2.0.a <build>/libast_grf_3.2.a <build>/libast_grf_5.6.a <build>/libast_cminpack.a -lyaml -lm`.

### The STC-X readers give a per-axis unit list such as `deg deg` to the unit mapper whole

- C location: `xmlchan.c` `BoxReader` (2599, 2622), `CircleReader` (2772, 2783), `Coord2VecIntervalReader` (3216), `EllipseReader` (3834, 3845) and `PolygonReader` (6284, 6310), and `unit.c` `astUnitMapper` (its prologue, 5420-5423) and `MakeTree` (3846-3847), at `25a8d20c`, the same at `9b7bba62`; at the pin, `b8c42f7b`, each line of `xmlchan.c` is one earlier, and those of `unit.c` are 5427-5430 and 3852-3853.
- What happens: in a SkyFrame each of these readers gives the element's whole `unit` attribute to `astUnitMapper( unit, "rad", NULL, NULL )`, where `Position2DReader` (6664-6694) splits it into a unit per axis with `astChrSplit` first; the unit grammar takes a space between two units as multiplication, so `deg deg` is deg squared, and its mapping to radians is the square root of the area conversion, a MathMap `output_units=sqrt(0.00030461741978670857*input_units)`.
- Consequence: a Circle in a SkyFrame whose `unit` lists a unit per axis, `unit="deg deg"` as in `teststc_eg7.xml` and `teststc_eg8.xml`, is read with its centre and radius converted wrongly: a centre at 90 degrees becomes 0.16557647109660167 rad rather than pi/2, and a radius of 2 degrees 0.024682682989768698 rad rather than 0.034906585039886591; the two conversions agree only at 1.
  The corpus's `teststc-eg7.native` and `teststc-eg8.native` hold these values.
  The fix: split the attribute with `astChrSplit` as `Position2DReader` does, convert the n-th axis value with the n-th unit, the first unit for both axes when there is one, and the radius, an Ellipse's semi-axes and a Box's sides with the unit of the first axis; the two dumps would then hold a Circle centred at (0, pi/2) of radius 2 degrees.
- Java: as C, so that the corpus's rows read to C's dumps (`IvoaRegions`; `IvoaRegionsTest.aDegDegCircleTakesTheOutOfPlaceUnitMapping`; `docs/rust-c-differences.md`, "A per-axis unit list given whole to the unit mapper").
- Rust: its quirks file records it ("STC-X readers give a per-axis unit list such as `deg deg` to the unit mapper whole"), with the same probe, and the port does as C.
- Reproducer: `src/test/resources/probes/stcx_unit_list_probe.c`, run by `tools/probes.sh run <dir> stcx_unit_list_probe`, with the corpus's `teststc-eg7.xml` and `teststc-eg8.xml` as its arguments, prints the two Mappings, the values 90, 2 and 1 through each, and an `astShow` of each document as C reads it; its output is `stcx_unit_list_probe.out` beside it, from the build without fused multiply-add of the pin, and the sanitiser build gives the same lines but for the last digits of some points, from fused multiply-add, with no sanitiser report.
  To build it without this repository, from a CMake build tree `<build>` of the C library at that commit: `cc -std=c11 -I<build> -o stcx_unit_list_probe stcx_unit_list_probe.c <build>/libast.a <build>/libast_pal.a <build>/libast_err.a <build>/libast_grf3d.a <build>/libast_grf_2.0.a <build>/libast_grf_3.2.a <build>/libast_grf_5.6.a <build>/libast_cminpack.a -lyaml -lm`.

### The STC-X readers crash on a `<Name>` with no character data and on an `<Error2PA>` without a `<PosAngle>`

- C location: `xmlchan.c` at `25a8d20c`, the same at `9b7bba62` and, each a line earlier, at the pin, `b8c42f7b`: `SpaceFrameReader` (9687), `SpectralFrameReader` (10220) and `RedshiftFrameReader` (8242) call `astSetTitle( new, astXmlGetValue( name, 0 ) )`, which `frame.c` `SetTitle` (14147) passes to `strlen`; `Position2DReader` (6661), `RedshiftReader` (8500), `SpectralReader` (9915) and `TimeReader` (11415) store `astXmlGetValue( scan->el[0][0], 0 )` under `AST__STCNAME` with `astMapPut0C`, and `MakePos2D` (5634) passes the same value to `astXmlAddCharData`; `Error2PAReader` passes `scan->el[1][0]` to `PosAngleReader` (3974), its scan allowing no `<PosAngle>`.
- What happens: `astXmlGetValue` gives NULL for a `<Name>` that is empty or holds anything but one item of character data, such as `<Name/>`, and the readers pass it on to `strlen` unchecked; `TimeFrameReader` (11183-11186) tests the value first.
  An `<Error2PA>` without a `<PosAngle>` passes the NULL element on, and it is dereferenced.
- Consequence: a document holding such an element crashes the program, where it should be read or fail with an error.
  The fix: test the value of `<Name>` before using it in the three frame readers, the four coordinate readers and `MakePos2D`, as `TimeFrameReader` does, and make `<PosAngle>` required in `Error2PAReader`'s scan.
- Java: leaves the Title unset and stores no name for such a `<Name>`, and fails an `<Error2PA>` without a `<PosAngle>` with AST__BADIN and the scan's message, `contains 0 <PosAngle> elements but at least 1 is needed` (`IvoaCoordsTest.aNameWithNoCharacterDataGivesNoName`, `anError2paWithoutAPosAngleFails`; `docs/rust-c-differences.md`, "C defects the STC-X readers do not mirror").
- Rust: its quirks file records the three ("An STC-X frame element whose `<Name>` holds no character data crashes the reader", "STC-X coordinate readers pass the NULL value of an empty `<Name>` to the KeyMap", "STC-X `Error2PAReader` dereferences a missing `<PosAngle>`"), and the port does as Java does.
- Reproducer: `stcx_reader_defects`, which reads an STC-X document after replacing text in it, with the corpus's `teststc-eg1.xml` (`F` below, `reference/starlink-ast/ast_tester/fixtures/xml/ivoa/teststc-eg1.xml`):
  `docs/c-library-bugs/stcx_reader_defects.c` is built as the two probes above, from `<build>` with `-g -fsanitize=address,undefined` added, against a library built the same way (`cmake -DCMAKE_BUILD_TYPE=Debug -DAST_ENABLE_SANITIZERS=ON`).
  `stcx_reader_defects F '<Name>Space</Name>' '<Name/>'` gives an AddressSanitizer SEGV in `strlen` under `SetTitle` (`frame.c:14147`), called from `SpaceFrameReader` (`xmlchan.c:9687`), and `'<Name>Energy</Name>' '<Name/>'` the same from `SpectralFrameReader` (10220);
  `stcx_reader_defects F '<crd:Name>Position</crd:Name>' '<crd:Name/>'` a SEGV in `strlen` under `MapPut0C` (`keymap.c:5011`), called from `Position2DReader` (6661);
  and `stcx_reader_defects F '<crd:Error2>' '<crd:Error2PA><crd:Size>' '</crd:Error2>' '</crd:Size></crd:Error2PA>'` a SEGV in `Error2PAReader` (3974).

### STC-X `RedshiftSys` tests for an angular unit with its `strstr` arguments the other way round

- C location: `xmlchan.c` `RedshiftSys` (8701), the test at 8770-8780, at `25a8d20c`, the same at `9b7bba62` and, each a line earlier, at the pin, `b8c42f7b`.
- What happens: `RedshiftSys` means to report a `unit` attribute that is not a linear measure, and tests `strstr( "m", punit ) && strstr( "km", punit ) && ...` over `m`, `km`, `mm`, `AU`, `kpc`, `Mpc` and `lyr`; with the haystack and needle swapped the test holds only when the unit is a substring of all seven names, which only the empty string is.
- Consequence: `unit="deg"` on a `RedshiftInterval` or `Redshift` is not reported as angular, and the read goes on until the unit fails elsewhere, while `unit=""` is reported as "contains an angular unit attribute".
  The fix: test that the unit is one of the seven names, with `strcmp`, and report it otherwise.
- Java: as C (`IvoaFrames.redshiftSys`; `docs/rust-c-differences.md`, "C oddities the STC-X readers keep").
- Rust: its quirks file records it ("STC-X `RedshiftSys` tests for an angular unit with its `strstr` arguments the other way round"), and the port does as C.
- Reproducer: `stcx_reader_defects`, with the corpus's `teststc-eg2.xml`: `'<RedshiftInterval unit="km"' '<RedshiftInterval unit=""'` fails with `astRead(XmlChan): Failed to read <RedshiftInterval unit="" vel_time_unit="s"> element: contains an angular unit attribute` (`AST__BADIN`), and `'<RedshiftInterval unit="km"' '<RedshiftInterval unit="deg"'` passes the test and fails later with `astMatch(SpecFrame): Inappropriate units (deg/s) specified for a optical velocity axis.` (`AST__BADUN`); neither gives a sanitiser report.

### STC-X `AstronTimeReader` takes an `<MJDTime>` or `<JDTime>` in the unit of the `<Time>` that holds it

- C location: `xmlchan.c` `AstronTimeReader` (2054), at `25a8d20c`, the same at the pin, `b8c42f7b` (2053), the newest upstream commit checked.
- What happens: the value of an `<MJDTime>` or `<JDTime>` is a number of days, and `AstronTimeReader` gives it to the TimeFrame with the public `astSetD( cfrm, "TimeOrigin", val )`, which takes it in the TimeFrame's current Unit; `TimeReader` has already given the TimeFrame the `unit` of the `<Time>`, so with `unit="s"` the days are taken as seconds.
  An `<ISOTime>` is not affected, as `astUnformat` gives its value in the current Unit.
- Consequence: the time read is wrong, with no error or warning: MJD 53005 in a `<Time unit="s">` gives an Epoch of 1858.8788, and JD 2453005.5 one of -4712.0288, where both are 2003.9986.
  The Epoch goes to every axis of the Region, so it also moves the sky and spectral axes that depend on it.
  The fix: give the TimeOrigin in days, with the protected `astSetTimeOrigin`, for an `<MJDTime>` or `<JDTime>`.
- Java: as C (`IvoaCoords.astronTimeReader`; `IvoaStcTest.anMjdTimeIsTakenInTheUnitOfItsTime`; `docs/rust-c-differences.md`, "C oddities the STC-X readers keep").
- Rust: the port sets the origin in the current Unit as C does (`astron_time_reader`, `coords.rs`); its quirks file does not record it.
- Reproducer: `stcx_reader_values time` reads one instant as an `<MJDTime>`, a `<JDTime>` and an `<ISOTime>`, in days and then in seconds, and prints the Epochs above, with status 0 and no warnings.

### STC-X `PolygonReader` reads a Polygon across longitude zero as the rest of the band

- C location: `xmlchan.c` `PolygonReader` (6369-6395), at `25a8d20c`, the same at the pin, `b8c42f7b` (from 6368), the newest upstream commit checked.
- What happens: a `<Polygon>` of four vertices whose edges follow constant longitude and constant latitude is made as a Box between the least and the greatest value on each axis, with no allowance for a longitude that passes 360 degrees.
- Consequence: a Polygon across longitude zero is read as the rest of its band of latitude, with no error or warning: one with vertices (359,0), (1,0), (1,2) and (359,2) degrees does not hold (0,1) and holds (180,1).
  The same Polygon with -1 for 359 is read correctly.
  The fix: take each longitude to within pi of that of the vertex before it, before finding the least and the greatest.
- Java: as C (`IvoaRegions.polygonReader`; `IvoaStcTest.aPolygonAcrossLongitudeZeroIsABoxOfTheRestOfTheBand`; `docs/rust-c-differences.md`, "C oddities the STC-X readers keep").
- Rust: its quirks file does not record it.
- Reproducer: `stcx_reader_values polygon` reads the two forms of that Polygon and prints whether each holds the two points.

### STC-X `AstroCoordsReader` crashes on a name that is not on the first axis

- C location: `xmlchan.c` `AstroCoordsReader` (1624-1630), at `25a8d20c`, the same at the pin, `b8c42f7b` (from 1623), the newest upstream commit checked.
- What happens: the loop that looks for the first axis with a name frees the name of each axis it passes, and then gives the whole array to `astMapPut1C`, so the names of the axes before the first named one are null pointers.
- Consequence: an `<AstroCoords>` with a named `<Time>` or `<Spectral>` and no name on the first axis, such as one with no `<Position2D>` in a system that has a SpaceFrame, crashes (SEGV in `strlen`, called from `MapPut1C`).
  The fix: free the names in a loop of their own after the first loop.
- Java: stores the names, those of the axes with none being blank (`IvoaCoords`; `IvoaStcTest.aNameOnALaterAxisOnlyIsRead`; `docs/rust-c-differences.md`, "C defects the STC-X readers do not mirror").
- Rust: its quirks file does not record it.
- Reproducer: `stcx_reader_values name`: AddressSanitizer reports a SEGV in `strlen` called from `MapPut1C` (`keymap.c:5260`), from `AstroCoordsReader` (`xmlchan.c:1626`).

### SkyAxis `AxisIn` never returns for an infinite angle

- C location: `skyaxis.c` `AxisIn` (1005), at the pin, `b8c42f7b`, the newest upstream commit checked.
- What happens: the function subtracts or adds whole turns until the angle is within the interval; an infinite angle, or a finite one too large for a turn to change it (about 1e17 and more), is the same after each step, so the loop never ends.
- Consequence: transforming a position with such a longitude or latitude through a Box or an Interval in a SkyFrame hangs the caller.
  The fix: test the angle with `astISFINITE` first, and reduce it with `fmod`.
- Java: takes an angle outside the interval that a turn does not change not to be in it (`SkyAxis.axisIn`; `RegionInfinitePointTest.anAngleThatATurnDoesNotChangeIsInNoInterval`).
- Rust: takes an infinite angle to be in no interval, and hangs as C does for a large finite one; its quirks file records the bug under the same title.
- Reproducer: `skyaxis_infinite_angle`, and `skyaxis_infinite_angle large` for an angle of 1e300: `still in astTran2 after 5 seconds`, where the program stops itself.

### A linear fit whose error is NaN is accepted

- C location: `mapping.c` `LinearApprox`, whose test of the fit at 7007 (at `c0962e3d`) is `if ( sqrt( err ) > (tol*(ndim_out - bad_output))/ndim_out )`; used by `astLinearApprox`, `astTranGrid`, `astResample<X>` and `astRebin<X>`.
- What happens: where the Mapping overflows at the centre of a face of the box, or at a test point, the coefficients of the fit are infinite or NaN and its error is NaN.
  A comparison with NaN is false, so the fit is taken to be within the tolerance.
- Consequence: `astLinearApprox` returns 1 with NaN coefficients, and `astTranGrid` gives NaN for every point of the grid, where many are finite without a tolerance.
  `astResample<X>` with nearest-neighbour interpolation converts the NaN positions to pixel indices, gives every output pixel the value of one input pixel and reports none bad; `astRebin<X>` adds every input pixel to one output pixel.
- Java: a fit whose error is NaN is refused, so the section is divided or transformed exactly (`LinearApprox`; `OverflowStepsCTest`).
- Rust: tests as C does (`mappings/linear_approx.rs` 326); not in its quirks file.
- Reproducer: `linear_fit_nan`: `astLinearApprox returns 1`, and `tolerance 0.5: 0 bad pixels, 3721 with the value of input pixel 1240` where the tolerance 0 gives 3720 bad pixels.

### The XmlChan loader crashes on an `XmlLen` that is not an integer

- C location: `xmlchan.c` `astLoadXmlChan_` (14291) at the pin, `b8c42f7b`: `text = astReadString( channel, "xmlfmt", UNKNOWN_STRING )`, then `strcmp( text, UNKNOWN_STRING )` (14440) with no test of `text`.
- What happens: `astReadInt` reports the value of `XmlLen`, the status is then set, so `astReadString` returns NULL, and `strcmp` reads through it.
- Consequence: reading a dump of an XmlChan with a damaged `XmlLen`, through any class of Channel, crashes the program where it should fail with AST__BADIN.
  The fix: test `text` first, as the loaders of FitsChan (`fitschan.c` 46194), MocChan (`mocchan.c` 2057) and YamlChan (`yamlchan.c` 22406) do.
- Java: reports the value, AST__BADIN (`CorruptInputTest.anXmlChanDumpWithAnXmlLenThatIsNotAnInteger`).
- Rust: not in its quirks file.
- Reproducer: `xmlchan_bad_xmllen` gives `astRead(Channel): The value "xmllen = 6!" cannot be read as an integer.`, then an AddressSanitizer SEGV in `strcmp` from `astLoadXmlChan_ xmlchan.c:14440`.

### A YamlChan crashes on an Object in an entry called `SOURCE_TEXT`

- C location: `yamlchan.c` `GetNextData` (4917) at the pin, `b8c42f7b`: `astMapGet0C( texts, key, &cptr )` and then `strlen( cptr )` (5163) with no test of `cptr`.
- What happens: the reader keeps the texts of a mapping's scalars in a KeyMap under the key `SOURCE_TEXT`, and takes a document's own mapping of that name to be it; an Object there under the name of an item cannot be read as a string, so the status is set, `cptr` stays null, and `strlen` reads through it.
- Consequence: a small NATIVE document crashes the program.
  The fix: return when the status is set, before using `cptr`.
- Java: reports the entry, `AST__MPGER`, "The value of KeyMap key "Zoom" cannot be read using the requested data type." (`YamlChanTest.anObjectAmongTheKeptTextsIsAnError`).
- Rust: not in its quirks file.
- Reproducer: `yamlchan_source_text_object` gives that message and then an AddressSanitizer SEGV in `strlen` from `GetNextData yamlchan.c:5163`.

### A YamlChan scales an `arcsec` celestial axis as `arcmin`

- C location: `yamlchan.c` `ReadCelestialFrame` (8101) at the pin, `b8c42f7b`.
- What happens: the factor for `arcsec` is `AST__DD2R/60.0`, the line for `arcmin` repeated.
- Consequence: positions of such a frame are 60 times too large.
  The fix: divide by 3600.
- Java: as C (`YamlAsdfFrames.toRadians`).
- Rust: the same, in its quirks file, "YamlChan scales an `arcsec` celestial axis as `arcmin`".
- Reproducer: `yamlchan_asdf_read arcsec` gives (0.5, 0.5) arc-seconds as 1.454E-4 radians, which should be 2.424E-6.

### A YamlChan scales a `rad` axis beside a scaled one by an unset value

- C location: `yamlchan.c` `ReadCelestialFrame` (8092 to 8112) at the pin, `b8c42f7b`.
- What happens: `rad` sets no element of `scale`, which the MatrixMap for two different factors then uses.
- Consequence: the axis is scaled by what the stack holds.
  The fix: set the factor to 1.
- Java: refuses the document, `AST__BASDF`, as Rust does (`YamlAsdfTest`, `sky-rad-deg`).
- Rust: refuses it; its quirks file, "YamlChan reads an unset scale factor for a `rad` celestial axis beside a scaled one".
- Reproducer: `yamlchan_asdf_read rad` gives 0.5 radians as a number such as 1.0757E-314.

### A YamlChan reads a Julian or Besselian epoch or a Julian date given as a number as an MJD

- C location: `yamlchan.c` `GetTime` (5818 to 5839) at the pin, `b8c42f7b`.
- What happens: the prefix `B`, `J`, `JD` or `MJD` is left out if the *format* starts with that letter, which it always does; the test should be of the value.
- Consequence: the epoch 2010.5 is read as MJD 2010.5, in 1864, with no error, though astropy writes these formats as numbers.
  The open upstream pull request #91 changes it.
- Java: as C (`YamlAsdfValues.getTime`).
- Rust: the same, in its quirks file, "YamlChan reads a `byear`, `jyear` or `jd` time given as a number as an MJD".
- Reproducer: `yamlchan_asdf_read time-number` gives `Equinox = 1864.38` for an equinox of 2010.5.

### A YamlChan names a time format wrongly after another error

- C location: `yamlchan.c` `GetTime` (5782 to 5803) at the pin, `b8c42f7b`.
- What happens: once the `scale` of a time is found missing, `astFandl` returns 1 for the first character of a string, which it does for any string when the status is set, so `format` is advanced past its first character and then found to be unsupported.
- Consequence: a second message, about a format such as `so` that the document does not have; for an empty format the pointer passes the end of the string, which is then read.
  The fix: return when the status is set.
- Java: gives the first message alone.
- Rust: as Java; not in its quirks file.
- Reproducer: `yamlchan_asdf_read time-no-scale` gives "Supplied ASDF Time uses unsupported format 'so'." for the format `iso`.

### A YamlChan reports a minor version that is too new as one that is too old

- C location: `yamlchan.c` the `MAKE_TEST` macro (6223 to 6226) at the pin, `b8c42f7b`.
- What happens: the class of a leaf is refused if its minor version is greater than the greatest known, with a message that says it "should be at least" that.
- Consequence: a user is told the opposite of what is wrong; a document of a newer gwcs is refused with it.
  The fix: "at most".
  The open upstream pull request #91 changes it.
- Java: as C (`YamlAsdfClass`).
- Rust: the same, in its quirks file, "YamlChan reports a minor version that is too new as one that is too old".
- Reproducer: `yamlchan_asdf_read minor-version` gives "unsupported minor version number 9 (should be at least 4)".

### A YamlChan swaps the two numbers when a property has the wrong length

- C location: `yamlchan.c` `Get1A`, `Get1C`, `Get1D` and `Get1I` (4317, 4434, 4539 and 4639) at the pin, `b8c42f7b`.
- What happens: the arguments of "(is %d, should be %d)" are the wrong way round.
- Consequence: the message is misleading.
  The fix: swap them.
- Java: as C (`YamlAsdfGet`).
- Rust: the same, in its quirks file, "YamlChan reports a property of the wrong length with its two numbers swapped".
- Reproducer: `yamlchan_asdf_read wrong-length` gives "has wrong length (is 3, should be 2)" for a `unit` of two values that should have three.

### A YamlChan refuses a `rotate3d` that does not rotate

- C location: `yamlchan.c` `ReadRotate3d` (10494) at the pin, `b8c42f7b`.
- What happens: if the celestial and native systems are the same, a UnitMap of two axes takes the place of the rotation matrix, but it is joined to SphMaps that need three.
- Consequence: a valid document is refused with `AST__INNCO`.
  The fix: `astUnitMap( 3, ...)`.
- Java: as C (`YamlAsdfSimple.fitsRotation`).
- Rust: the same, in its quirks file, "YamlChan refuses a `rotate3d` that does not rotate".
- Reproducer: `yamlchan_asdf_read rotate3d` gives the error for angles of 0, 90 and 180 degrees.

### A YamlChan loses the domain of an `ortho_polynomial` that has a window

- C location: `yamlchan.c` `ReadPoly` (10047) at the pin, `b8c42f7b`.
- What happens: the corners of the domain are set to -1 and 1, for the ChebyMap, before the WinMap that should map the domain onto the window is made from them.
- Consequence: the polynomial is evaluated at the wrong place, with no error, for any window but [-1, 1].
  The fix: make the WinMap first.
- Java: as C (`YamlAsdfCompound.readPoly`).
- Rust: the same, in its quirks file, "YamlChan loses the domain of an `ortho_polynomial` read with a WinMap".
- Reproducer: `yamlchan_asdf_read ortho-window` gives the polynomial T1 at 0.5, with a domain of [0, 10] and a window of [0, 1], as 0.75, which should be 0.05.

### A YamlChan reads every `ortho_polynomial` as a Chebyshev polynomial

- C location: `yamlchan.c` `ReadOrthoPolynomial` and `ReadPoly` at the pin, `b8c42f7b`.
- What happens: `polynomial_type`, which may be `legendre` or `hermite`, is never read.
- Consequence: such a polynomial gives wrong values with no error.
  The fix: refuse the types AST has no Mapping for.
- Java: as C (`YamlAsdfCompound.readOrthoPolynomial`).
- Rust: the same, in its quirks file, "YamlChan reads every `ortho_polynomial` as a Chebyshev polynomial".
- Reproducer: `yamlchan_asdf_read ortho-legendre` gives the Legendre polynomial P2 at 0.5 as -0.5, which should be -0.125.

### A YamlChan writes a TranMap of one Mapping twice with its forward transformation inverted

- C location: `yamlchan.c` `WriteTranMap` (18915 to 18937) at the pin, `b8c42f7b`.
- What happens: the function sets the Invert attribute of each component to the value the TranMap uses, and then inverts the second, whose inverse transformation ASDF gives as a forward one; if both components are the same Mapping, that inverts the first too.
- Consequence: `astTranMap( map, map )` is written, with no error, with its forward transformation inverted, so positions are wrong when the document is read.
  The fix: copy the second component if it is the first, as `IsAsdfTransform` does for a Mapping that a CmpMap holds twice.
- Java: writes both directions as they are (`YamlAsdfMappings.tranMap`; `YamlChanWriteProgramTest.aTranMapOfOneMappingTwiceIsWrittenInBothItsDirections`).
- Rust: as Java, since its TranMap holds a copy of each component; not in its quirks file.
- Reproducer: `yamlchan_asdf_write same-mapping` prints that the TranMap takes 1 to 2.5, and then a `shift` whose offset is -1.5 in both directions.

### A YamlChan names every `wcs` with an empty string

- C location: `yamlchan.c` `WriteAsdfWcs` (17535) at the pin, `b8c42f7b`.
- What happens: the `name` of the `wcs` is the ID, or with PreserveName the Ident, of the FrameSet that `astFrameChain` makes, which has neither, and not of the FrameSet written.
- Consequence: the name of a FrameSet is lost, though the prologue of the function says that it is written.
  The fix: take the name from the FrameSet that is written.
- Java: as C (`YamlAsdfSteps.writeFrameSet`).
- Rust: the same, in its quirks file, "YamlChan names every `wcs` with an empty string".
- Reproducer: `yamlchan_asdf_write wcs-name` writes `name: ''` twice for a FrameSet with an ID and an Ident.

### A YamlChan overwrites the Proxy of what it writes, and takes any Proxy for its own mark

- C location: `yamlchan.c` `SetNotAsdf` (13286), `WritePermMap` (18187) and `WritePolyMap` (18427) at the pin, `b8c42f7b`.
- What happens: the writer marks a CmpMap that is no single ASDF transform, and a Mapping it writes as the inverse of another, by storing small integers as their Proxy, which `astSetProxy` documents as a pointer for the use of an interface to another language.
- Consequence: a CmpMap that such an interface holds loses the interface's pointer, which is then 0x1 or 0x3; and a PermMap or PolyMap that has any Proxy is written without its inverse.
  The fix: keep the marks elsewhere, and test for the mark and not for any Proxy.
- Java: has no Proxy; the writer keeps what it knows of a Mapping beside it (`YamlAsdfWriter.MapRef`).
- Rust: as Java; its quirks file, "YamlChan keeps its marks in the public Proxy slot of the Objects it writes".
- Reproducer: `yamlchan_asdf_write proxy` writes a PermMap with an `inverse`, and without one once it has a Proxy, and then prints `Proxy of the CmpMap overwritten`.

### A YamlChan overflows the stack writing a Mapping of many axes

- C location: `yamlchan.c` `WriteShiftMap` (18826), `WriteZoomMap` (21163) and `WriteWinMap` (19562) at the pin, `b8c42f7b`.
- What happens: each writes its first axis, or first two, and calls the writer again for the rest, so the calls nest a level for each axis; a chain of CmpMaps nests them in the same way.
- Consequence: a small dump of a Mapping of many axes crashes a program that writes it as ASDF.
  The build with the default flags overflows a 1 MB stack at 2,000 axes (not at 1,000), and the time grows faster than the number of axes: 0.3 s for 1,000 and 3.3 s for 4,000.
- Java: refuses with `AST__YAML` transforms nested more than 132 deep (`YamlAsdfWriteLimitsTest`).
- Rust: as Java; not in its quirks file.
- Reproducer: `yamlchan_asdf_write many-axes` (65,536 axes) ends in a SIGSEGV, and in the sanitiser build in a stack-overflow reported by AddressSanitizer; `yamlchan_asdf_write many-axes 1000` writes the ShiftMap.

### A YamlChan writes the inverse of a projection or a SphMap between scalings to degrees

- C location: `yamlchan.c` `WriteWcsMap` (19442, 19445), `WriteSphMap` (21055, 21060) and `WriteProxyRotate3d` (18554, 18555) at the pin, `b8c42f7b`, with `AddR2D`.
- What happens: ASDF's transforms of angles take degrees, so each is written in a `compose` with scalings from and to radians; an explicit inverse, such as the second component of a TranMap, takes and gives radians, but is stored in the transform within the scalings.
- Consequence: the inverse transformation of the document is wrong, with no error; the forward one is right.
  The fix: store the inverse in the outer `compose`.
- Java: as C (`YamlAsdfMappings.wcsMap`, `sphMap` and the writer of a `rotate3d`).
- Rust: not in its quirks file; its source does the same.
- Reproducer: `yamlchan_asdf_write inverse-in-degrees`, a TranMap of a WcsMap and a ShiftMap, whose inverse takes (0.3, 0.5) to (-0.2, -1.5) as written and to (0.291273, 0.465093) as read back.

### A YamlChan loses a factor when it merges two scalings between degrees and radians

- C location: `yamlchan.c` `MergeAsdf` (7457 to 7463) at the pin, `b8c42f7b`.
- What happens: a `scale` named `AST__DR2D` or `AST__DD2R` is known by its name as a conversion that can be merged into its neighbour; one that has taken another scaling in keeps the name, and is then merged by it as if it were the conversion alone.
- Consequence: positions are wrong by a factor of 57.3, with no error, for a FrameSet with two conversions in the same direction beside another scaling, such as one from a SkyFrame whose Mapping starts with a ZoomMap of pi/180.
  The fix: remove the name from the merged transform.
- Java: as C (`YamlAsdfSimplify.mergeScalings`).
- Rust: not in its quirks file; its source does the same.
- Reproducer: `yamlchan_asdf_write named-scaling` takes (0.3, 0.5) to (0.015708, 0.0261799) as written and to (0.9, 1.5) as read back.

### A YamlChan writes a matrix that is not 2 by 2 as an `affine`

- C location: `yamlchan.c` `FindAffine` (3049 to 3079) at the pin, `b8c42f7b`.
- What happens: the number of inputs of the MatrixMap is tested before its Invert attribute is set to the value the CmpMap uses, so if it has been inverted since the CmpMap was made, the test is of its outputs; four elements are then taken from the matrix, whatever its shape.
- Consequence: the document describes another Mapping, with no error, and a matrix of fewer than four elements is read past its end, so that the document holds whatever number is there.
  The fix: set the Invert attribute first.
- Java: tests the matrix as it is applied, so it writes nothing for one that is not 2 by 2 (`YamlAsdfPatterns.affine`; `YamlChanWriteProgramTest.aMatrixInvertedAfterItsCmpMapWasMadeIsNoAffineUnlessTwoByTwo`).
- Rust: not in its quirks file; its source does the same test.
- Reproducer: `yamlchan_asdf_write affine-axes` writes a Mapping of three inputs as an `affine` of the matrix [[1, 2], [3, 4]].

### A YamlChan reports a null pointer for a SphMap whose inverse it cannot write

- C location: `yamlchan.c` `WriteSphMap` (21055, 21060) and `WriteProxyRotate3d` (18554) at the pin, `b8c42f7b`.
- What happens: neither tests the KeyMap that it gives to `AddR2D`, which is null if the explicit inverse has no equivalent in ASDF; `WriteWcsMap` does.
- Consequence: a write that should give 0 with no error fails with `AST__OBJIN`, "astIsAObject(<NULL>): Invalid Object pointer given (points at address 0x0)."
  The fix: test it, as `WriteWcsMap` does.
- Java: as C (`YamlAsdfLeafTest.aScaledTransformWithAnUnwritableInverseIsAnError`).
- Rust: not in its quirks file.
- Reproducer: `yamlchan_asdf_write unwritable-inverse` gives 0 and no error for a WcsMap, and the error for a SphMap.

### A YamlChan reads a ChebyMap with an output of no terms with the wrong domain

- C location: `yamlchan.c` `IsPolyMap` (6892 to 6950) at the pin, `b8c42f7b`.
- What happens: each output of a ChebyMap is a polynomial of its own in ASDF, and the reader joins them into one ChebyMap on the domain they share; that of a polynomial with no terms is bad, and is taken into the domain as a number.
- Consequence: the other outputs are wrong, with no error.
  The fix: leave a bad bound out.
- Java: as C (`YamlAsdfCompound`).
- Rust: not in its quirks file.
- Reproducer: `yamlchan_asdf_write empty-output` gives -2.06222 for the second output at 0.3 as written, and 1 as read back.

### Checking the lock of a TranMap or CmpMap takes twice as long for each one that holds one Mapping twice

- C location: `tranmap.c` `ManageLock` (659, 660) at the pin, `b8c42f7b`, and the same function of `cmpmap.c`, in a library built with thread support.
- What happens: the function goes to both components of the Object, and so goes twice to a Mapping that is both of them, at every level; `astCheckLock` calls it for each Object given to a public function.
- Consequence: a few tens of TranMaps, each holding the last as both its components, take hours to make or use, writing them included.
- Java: has no locks; a YamlChan writes 131 such TranMaps at once (`YamlAsdfWriteLimitsTest.nestedTranMapsThatShareTheirComponentsAreWrittenInTime`).
  A Native dump holds each component of its own, so its length doubles at each level in both.
- Rust: does not meet it as such, since a TranMap holds a copy of each component; not in its quirks file.
- Reproducer: `yamlchan_asdf_write shared-tranmap 20` takes 0.09 s, and 22 takes 0.34 s, with the default flags; a profile shows the time in `astTranMap`, below `astCheckLock`.

### A YamlChan writes a bad element of a matrix as a number

- C location: `yamlchan.c` `MergeAsdf` (7288) at the pin, `b8c42f7b`.
- What happens: a scaling between degrees and radians is merged into an `affine` by multiplying each element of its matrix, and a bad one is multiplied as if it were a number.
- Consequence: an element written as `.nan` for a MatrixMap alone is written, beside a SkyFrame, as `-.inf`, or as -3.1375664143845866e+306 where the scaling is to radians, with no error, and is not bad when it is read.
  The fix: leave a bad element bad.
- Java: as C (`YamlAsdfSimplify`).
- Rust: not in its quirks file.
- Reproducer: `yamlchan_asdf_write bad-element`.

### The inverse of a TPN projection can fail at the reference pixel

- C location: `wcslib/tpn.c` `astTPNfwd` (258) at the pin, `b8c42f7b`.
- What happens: Newton's method stops when each correction to x and y is no larger than 1e-5 of x and y themselves, and gives up after 50 steps.
  At the reference pixel of an image x and y are zero, so if the polynomial has a constant term (`PVi_0`) the corrections, which are rounding errors, need not be small enough.
- Consequence: the pixel position of the reference point is bad for some positions and right for others that differ in the last bit: 502 of 1681 for the header of the reproducer, where the others are right to 4.5e-13 pixels.
  The fix: also stop when the corrections are negligible beside the size of the terms.
- Java: as C, so which positions are bad depends on the last bit of the elementary functions (`FitsFiducialOracleTest`, header `TPN_at_20_35`).
- Rust: as C; not in its quirks file.
- Reproducer: `tpn_reference_pixel`, with a library compiled with `-ffp-contract=off`; built with fused multiply-add the library finds every position of this header.

### An image centred on the south pole at a longitude of 180 degrees is not written with the SFL projection

- C location: `sphmap.c` `MapMerge` (816-905) at the pin, `b8c42f7b`.
- What happens: a half turn about the polar axis between two SphMaps is replaced by a shift of longitude by pi, which, unlike the SphMaps, does not bring the result into one turn.
  `CelestialAxes` makes the same rotation again with the poles of the header, and the two no longer cancel, so pixels beyond the edge of the projection, more than half a turn from its reference longitude, make the Mapping to intermediate world coordinates look non-linear.
- Consequence: `astWrite` returns 0 for an image with the AIPS GLS projection (or the equal SFL projection) and its reference point at right ascension 180 and declination -90, in every encoding, though it writes one at 179.999999 or 180.000001.
  Whether it does depends on the size of the image, which decides the pixels that are tested.
  The fix: do not make the shift, or test the linearity only at pixels inside the projection.
- Java: as C (`SphMap`; `FitsProjectionsTest.glsIsWrittenWhereTheEncodingHasIt` leaves the case out, as C's `testgls` does).
- Rust: not in its quirks file; not tried.
- Reproducer: `gls_pole_half_turn`.

### A write that returns 0 leaves its table in the FitsChan

- C location: `fitschan.c` `FitsFromStore` (12739-12746) at the pin, `b8c42f7b`.
- What happens: the tables made for `-TAB` axes are moved from the FitsStore to the FitsChan before the return value is looked at, so they are kept when the encoding cannot describe the header.
- Consequence: `astWrite` returns 0 and leaves the cards as they were, but `astGetTables` then returns a table that no card refers to.
  It is still there after a later write that needs no table, so a caller that writes out the tables adds one that belongs to nothing.
- Java: as C (`FitsChan`).
- Rust: not in its quirks file; not tried.
- Reproducer: `fits_write_faults table`.

### The reference position of an offset SkyFrame is written with its axes exchanged

- C location: `fitschan.c` `CelestialAxes` (6382-6430) at the pin, `b8c42f7b`.
- What happens: when each celestial axis changes most along the other's FITS axis, as in an image turned by a quarter of a turn, the values stored for the two axes are exchanged.
  CRVAL, CTYPE, CNAME and the projection parameters are, but SREF, SREFP and the comments of the CTYPE cards are not.
- Consequence: for a SkyFrame that gives offsets from a reference position (`SkyRefIs` of `Origin` or `Pole`), SREF1 holds the latitude and SREF2 the longitude.
  The header is written and read with no error, and gives wrong positions: in the reproducer an offset of (-0.005, 0.007) radians is read back as (-0.889, 0.279).
  The fix: exchange SREF, SREFP and the CTYPE comments too.
- Java: as C (`FitsCelestialAxes.swapAxes`).
- Rust: not in its quirks file; not tried.
- Reproducer: `fits_write_faults sref`.

### A singular matrix has an inverse if the scales of its axes differ enough

- C location: `matrixmap.c` `CompressMatrix` (873-938), with `MTRZERO` at 346, at the pin, `b8c42f7b`.
- What happens: an element off the diagonal is set to zero if it is no more than 1000 times `DBL_EPSILON` of the largest element of both its row and its column.
  In the singular matrix [1, 1e13; 1e-13, 1] that removes the 1e-13, and what is left is not singular.
- Consequence: `TranInverse` is 1, and the inverse transformation gives positions where there are none.
  With scales of 1e12 and 1e-12 the matrix is found singular, as it should be.
  `astMtrSolve` itself is right: it is given the changed matrix.
- Java: as C (`MatrixMap`).
- Rust: its quirks file describes the limit, not this effect; not tried.
- Reproducer: `matrixmap_scaled_singular`.

### Writing a cylindrical image on the equator after a change of system is an error

- C location: `fitschan.c` `WcsNative` (40533, the report at 40783), called by `CelestialAxes`, at the pin, `b8c42f7b`.
- What happens: for an image with the CAR projection and its reference point at (0,0), a change from FK5 to FK4 moves the reference point by a small amount that is not a pure rotation.
  No position of the native pole then satisfies the header, and `WcsNative` reports an error.
- Consequence: `astWrite` ends with `AST__BDFTS`, "ill-conditioned", where it returns 0 and no error for other FrameSets that a header cannot describe.
  Images with the SFL, GLS, AIT and MER projections do the same.
- Java: as C (`FitsWcsCelestial`).
- Rust: not in its quirks file; not tried.
- Reproducer: `fits_write_faults conditioning`.

### The size of a SwitchMap is found by reading past an array

- C location: `switchmap.c` `GetObjSize` (427) at the pin, `b8c42f7b`.
- What happens: the function adds up the sizes of what the SwitchMap holds, and gives `astGetObjSize` its array of the Invert flags of the routes, `routeinv`, as if that were an Object.
- Consequence: getting the ObjSize attribute of a SwitchMap, or asking `astHasAttribute` whether it has one, reads past the array and can crash.
  The fix: use `astTSizeOf`, as other classes do for their arrays.
- Java: gives 0 for the ObjSize of every Object, having no such memory to count.
- Rust: not in its quirks file; it has no ObjSize attribute.
- Reproducer: `switchmap_objsize`: AddressSanitizer reports a heap-buffer-overflow in `astGetObjSize`.

### Downsizing a Polygon whose boundary crosses itself uses the index of a vertex that was never set

- C location: `polygon.c` `FindMax` and `NewSegment` (3026) at the pin, `b8c42f7b`, called by `DownsizePoly` (1463).
- What happens: `FindMax` looks for the vertex furthest to the right of a line, starting from a distance of -1, so where every vertex is more than one unit to the left it finds none and leaves the `imax` of its Segment, which `NewSegment` never set.
  `DownsizePoly` then uses it as the index of a vertex.
- Consequence: `astDownsize` of a Polygon whose boundary crosses itself reads outside the array of vertices, and can crash or give a vertex that is not one of the Polygon's.
  About one in a hundred Polygons of five to seven random vertices does this.
  The fix: start from a distance of `-DBL_MAX`.
- Java: takes the vertex least far to the left where C has none (`PolygonDownsize`; `RegionOutlineOracleTest.downsizeKeepsVerticesOfACrossedPolygon`).
- Rust: takes the first vertex of the Segment, which can give a Polygon of one vertex repeated; not in its quirks file.
- Reproducer: `downsize_unset_vertex`: AddressSanitizer reports a read of an unknown address in `FindMax`.

### The number of points of a quadratic fit overflows

- C location: `mapping.c` `QuadApprox` (8750) at the pin, `b8c42f7b`.
- What happens: the number of grid points is `nx*ny` in an `int`, and overflows.
- Consequence: with 65536 by 65537 points it is 65536, so the array of points is made that long and then written for every point of the grid.
  The fix: work the product out as an `AstDim`, and report an error if it is too many for a PointSet.
- Java: `AST__EXSPIX` for more points than an array holds (`QuadApprox`; `QuadApproxTest.moreThanAnArrayOfPointsIsAnError`).
- Rust: works the product out as a `usize`.
- Reproducer: `quadapprox_overflow`: UndefinedBehaviorSanitizer reports the overflow and AddressSanitizer a heap-buffer-overflow.

### A rebinning sequence is not started by a call with no input

- C location: `mapping.c` `RebinSeq<X>` (`MAKE_REBINSEQ`), whose initialisation at 12731 (at `c0962e3d`) is inside the block at 12493 that runs only when `in` is not null.
- What happens: with a null `in`, `AST__REBININIT` sets nothing to zero, though the prologue says the flag "causes the supplied arrays to be filled with zeros" and that a null `in` only means that no data is added.
- Consequence: a caller who starts a sequence with an empty call adds the data that follow to whatever the arrays held.
- Java: as C: `RebinInit` has no effect with a null `in`, which the Javadoc of `Mapping.rebinSeq` says.
- Rust: as C.
- Reproducer: `rebinseq_null_input_init`: prints `out 7, weights 7, nused 7, status 0`.

### Null bounds with no input crash `astRebinSeq<X>`

- C location: `mapping.c` `astRebinSeq<X>_` (`MAKE_REBINSEQ_`, instantiated from 25122 at `c0962e3d`), the interface that takes `int` bounds, which copies `lbnd_in`, `ubnd_in`, `lbnd` and `ubnd` to `AstDim` arrays whatever `in` is.
- What happens: the prologue says each of these is "Not used if "in" is NULL", but a null pointer for one is read.
- Consequence: a caller who follows the documentation crashes; `astRebinSeq8<X>`, which copies nothing, does not.
- Java: the bounds may be null with a null `in`.
- Rust: its bounds are part of the optional input.
- Reproducer: `rebinseq_null_input_init null`: UndefinedBehaviorSanitizer reports `mapping.c:25122:1: runtime error: load of null pointer of type 'const int'`, and the program ends with a segmentation fault.

### Rebinning sequences sum integer data in the type of the data

- C location: `mapping.c` `SpreadNearest<X>`, `SpreadLinear<X>` and `SpreadKernel1<X>`, whose `out_var[ off_out ] += c*c/pixwt` with `AST__GENVAR` converts the sum to the type of the data, reported at 20321, 19630 and 18799 (at `c0962e3d`), and `RebinSeq<X>`, whose normalisation (12900 to 12907) converts each quotient.
- What happens: the squares of the values are summed in an array of the type of the data, with no check of their range, so a sum of squares above 127 for `signed char` data, or 2147483647 for `int`, is converted out of range, which is undefined.
  The value of an output pixel goes the same way when several inputs add up to more than its type holds, before the sum is divided by the weights.
- Consequence: `AST__GENVAR` gives meaningless variances for `B` data of any value above 11, and `astRebinSeqB` meaningless averages of any inputs whose sum is above 127, with no error.
- Java: as the pinned library on AArch64, by way of `int` for `byte` and saturating for `int` (`PixelArray`).
- Rust: as C; its quirks file has the conversions of the spreading functions ("Rebinning `B` and `UB` data relies on out-of-range conversions wrapping").
- Reproducer: `rebinseq_byte_variance`: the average of 100 and 102 is given as -27, and UndefinedBehaviorSanitizer reports `mapping.c:20321:1: runtime error: 10000 is outside the range of representable values of type 'signed char'`.

### astGetRegionDisc leaves a Region un-negated after an error

- C: `GetRegionDisc` (`region.c`) clears the Negated attribute of the Region it is given, and puts it back only at the end if there has been no error.
  A NullRegion with Negated cleared is bounded, so its boundary mesh is asked for, which the class does not have: the call ends with `AST__INTER` and the Region, which covered everything, now covers nothing.
- Effect: a Region is changed by a function that only reads it, and the error does not say so.
- Java: works on a copy, so the Region is unchanged; the error is the same.
- Reproducer: `regiondisc_negated_error`: Negated is 1 before the call and 0 after it, with status 233933410 (`AST__INTER`).

### A Moc keeps the default uncertainty it had before its cells changed

- C: at `b8c42f7b`, `ClearCache` (`moc.c:3567`), called whenever the cells of a Moc or its MaxOrder change, annuls the default uncertainty in the Moc structure, but not the pointer to the same Region that `astGetUncFrm` (`region.c:4121`) keeps in the parent Region structure as `defunc`, and which it goes on using.
- Effect: once anything has asked for the uncertainty of a Moc, such as `astGetUnc` or an overlap, the size of a cell it gives is that of the Moc as it was then.
  For a Moc that was empty it stays zero.
- Java: discards the default uncertainty when the Moc changes, as Rust does.
- Reproducer: `moc_stale_uncertainty`: a Moc asked for its uncertainty while empty gives a radius of 0 after a cell at order 3 is added, and one not asked gives 0.1279.

### Adding a Moc to itself reads memory that has been freed

- C: at `b8c42f7b`, `AddRegion` (`moc.c:2787`) reads the ranges of a Moc it is given through a pointer while it appends each to the ranges of the Moc it is adding to, which `astGrow` may move, and counts up to the number of ranges of the former.
- Effect: if the two are one Moc, the pointer is left at freed memory, and the count the loop ends at grows with each range added.
- Java: takes the number of ranges first and reads each by its index, so the Moc is combined with itself as it was: `AST__AND` and `AST__OR` leave it as it is and `AST__XOR` empties it.
  Rust's borrowing rules do not allow the call.
- Reproducer: `moc_added_to_itself`, with an argument of 0, 1 or 2 for the way of combining: AddressSanitizer reports a heap-use-after-free at `moc.c:2787` for each.

### A pixel mask fails if the first axis of its cube is not a sky axis

- C: at `b8c42f7b`, `FindSkyAxes` (`moc.c:4533`) makes a PermMap to put the two grid axes on which the sky axes depend in the order that the Mapping split from the FrameSet needs, but gives `astPermMap` the indices of the axes in the grid, not their order.
  It does so if the first of them is not grid axis 1, and then they can only be axes 2 and 3 of a cube, of which 3 is not an input of the PermMap.
- Effect: `astAddPixelMask<X>` with the FrameSet of a cube with axes such as (velocity, RA, Dec) fails with `AST__MBBNF`, "No valid output coordinates", and MaxOrder is left set, to an order found from an undefined conversion of the size of a pixel, which is NaN.
  The same cube with its velocity axis second or third is masked properly.
- Java: gives the PermMap the order of the axes, so the cells do not depend on where the velocity axis is.
  Rust does as C does.
- Reproducer: `moc_mask_axes`: four orders of the axes give MocLength 271, and the two with velocity first give the error; UBSan reports the conversions at `moc.c:10167` and 2578.

### A Moc of a PointList covers most of the sky

- C: at `b8c42f7b`, a point whose first value is bad is inside a PointList (`Transform`, `pointlist.c`; see [`rust-c-differences.md`](rust-c-differences.md)).
  `astAddRegion` tests points of the grid of a projection of the sky, some of which are not on the sky and so have bad coordinates, and `RegionBeyondBox` (`moc.c:8503`) takes one that is inside the Region to show that the Region is the area outside its boundary.
- Effect: the Moc of a PointList holds most of the sky if the search divides cells, as it does by default, and is empty if MinOrder is MaxOrder.
- Java: as C.
- Reproducer: `moc_of_pointlist`: one point at MaxOrder 6 gives a Moc of 1.2E8 square arc-minutes, of the 1.485E8 in the sky.

### A Moc of a very small Region writes past an array on the stack

- C: at `b8c42f7b`, `AddRegion` (`moc.c`) finds a value for MaxOrder from the size of the Region if none is set, and gives it to `astSetMaxOrder`, which reports one above 27, but it then goes on to use it as an index into `maps`, an array on the stack of 28 pointers (`moc.c:2998`).
- Effect: `astAddRegion` with a Region of a radius below about 5.4E-6 radians (1.1 arc-seconds) and a Moc with no MaxOrder reports `AST__INVAR` and corrupts the stack; the program may then crash.
- Java: `AST__INVAR`, and the Moc is unchanged (`MocAddTest.aRegionTooSmallForAnyOrderIsRefused`), as in Rust's source.
- Reproducer: `moc_tiny_region`: AddressSanitizer reports a stack-buffer-overflow at `moc.c:2998`.

### The Moc of a small Polygon may hold the rest of the sky

- C: at `b8c42f7b`, `RegionBeyondBox` (`moc.c:8503`) tests points in a ring round the box that holds the boundary of a Region, and if any one is inside the Region takes the Region to be the area outside its boundary.
  A Polygon misjudges a point if the line to it from the point inside passes too close to a vertex (see [the entry on that](#a-polygon-counts-the-crossings-of-a-line-from-its-reference-point-through-a-vertex-wrongly)), and how close is too close grows as the Polygon gets smaller, so that among the points of the ring there may well be one.
- Effect: the Moc of the Polygon holds the whole sky but the Polygon.
  Of 12,000 random Polygons of three to eight vertices with MaxOrder set, this happened to 1,556 of the 3,043 with a radius of 1E-7 to 3E-7 radians (0.02 to 0.07 arc-seconds), 43 of the 3,005 of ten times that size, 1 of the 2,974 of a hundred times, and none of the 2,978 larger ones.
- Java: as C; of the same Polygons, 1,611, 29, 1 and none.
  Which Polygons they are depends on the last bits of the functions used, and so differs between builds of C too.
- Reproducer: `moc_small_polygon`: at a radius of 2E-7, 81 of 500 Mocs are inverted, and 19 of the Polygons hold one of eight points twice as far from their centres as their vertices are; it takes about half a minute with the sanitisers.

### The intersection of a Moc with nothing may not be empty

- C: at `b8c42f7b`, `CombineRanges` (`moc.c:3727`) leaves the ranges of cells as they are if a Moc and the area combined with it have fewer than two between them, whatever `cmode` is.
  That is right for `AST__OR` and `AST__XOR`, but with `AST__AND` the result should be empty.
- Effect: an area of one range combined by `AST__AND` with an empty Moc becomes the Moc, and an empty area leaves a Moc of one range unchanged.
  So a chain of intersections that has become empty may be filled again by the next: 3/7 AND 3/9,11 AND 3/20 gives 3/20.
  The same areas with two ranges between them correctly give nothing.
- Java: as C, and as Rust's source; the documentation of `Moc` warns of it, and `MocTextTest.anIntersectionWithNothingIsAsInC` holds C's results.
- Reproducer: `moc_and_empty`: of eight intersections that should all be empty, four are not.

### The boundary of a Moc with a high MaxOrder may need any amount of memory

- C: at `b8c42f7b`, the boundary of a Moc is found by dividing each cell that is not known to be inside it into four, order by order.
  A cell is inside if others meet it at all its corners, which are placed 1E-5 of the width of their own cell inside it but must agree to a tenth of a cell at MaxOrder.
  The corners of cells more than about 12 orders above MaxOrder therefore never meet, and all of those cells are divided.
- Effect: time and memory grow by four for each order.
  The bounds of the whole sky but for one cell, a Moc of 68 cells at MaxOrder 19, take 3 seconds and 650 megabytes at `-O3`; at orders 24 to 27 the memory runs out.
  `astGetRegionBounds`, `astGetRegionMesh` and `astOverlap` all find the boundary.
- Java: as C, so that such a call may end with an `OutOfMemoryError`; the documentation of `Moc` warns of it.
- Reproducer: `moc_mesh_memory`, whose argument is the highest MaxOrder to try.

### A Moc keeps the grid of points inside it that it had before its cells changed

- C: at `b8c42f7b`, `RegBaseGrid` (`region.c:8289`) keeps the grid of points it makes in the parent Region structure as `basegrid`, which `ClearCache` (`moc.c:3567`), called whenever the cells of a Moc or its MaxOrder change, does not annul.
- Effect: once `astGetRegionMesh` has been asked for the points inside a Moc, it gives the same ones however the Moc is changed, even if it is emptied.
- Java: makes the grid again when the Moc has changed, as Rust does.
- Reproducer: `moc_stale_grid`: a Moc of one cell gives 197 points, and still 197 when a second has been added and when both have been removed; a Moc of both cells not asked before gives 200.

### The Moc of a Region that covers the whole sky is empty

- C: at `b8c42f7b`, `AddRegion` (`moc.c:2585`) finds the cells of a Region that extends beyond the box round its boundary by finding those of its negation, and negating them.
  `NegateRanges` returns at once if there are none to negate (`moc.c:7543`), so the negation of nothing is nothing, and not the whole sky.
- Effect: the Moc of the STC-S description `AllSky ICRS`, or of any other Region that holds the whole sky, has no cells.
  This is the early return that [Starlink/ast issue 116](https://github.com/Starlink/ast/issues/116) describes for a Region that covers nearly all of it.
- Java: as C, and as Rust's source.
- Reproducer: `stcschan_read allsky`: a Moc of length 0, where the whole sky is 12 cells.

### A StcsChan averages a range of Error values with a value it has not set

- C: at `b8c42f7b`, `Read` (`stcschan.c`) takes a space sub-phrase with more Error values than axes to hold a range for each axis, and uses the mean of its two values (`stcschan.c:3092`).
  With fewer than two for each axis, as in `Error 0.1 0.2 0.3` for a sky position, the second value of the last is an element of an array on the stack that has not been set.
- Effect: the uncertainty of the Region on that axis depends on what the stack held.
- Java: an axis with one value keeps it, as in Rust (`StcsChanReadTest.anAxisWithoutAnUpperErrorKeepsItsLowerOne`).
- Reproducer: `stcschan_read error-range`: the uncertainty has a height of about 0.2 degrees, the mean of 0.2 and a value near zero, which should be 0.4.

### A StcsChan crashes on a redshift that ends with `unit` or with its type

- C: at `b8c42f7b`, `GetNextWord` gives a null pointer at the end of the text once a redshift sub-phrase, the last a description may have, has begun.
  `ReadProps` compares the word after `unit`, and the one after each unit it knows, with those units (`stcschan.c:4544`), and the word after a type with `OPTICAL` (`stcschan.c:4459`), without testing it.
- Effect: a description that ends with the unit of its redshift crashes the program, as `Circle ICRS 1 2 3 Redshift VELOCITY OPTICAL 200 unit m` does.
  So do `RedshiftInterval 1 2 unit` and `Redshift VELOCITY`, neither of which is complete STC-S.
- Java: reads a description that ends with a unit (`StcsChanReadTest.whatCrashesCIsReadOrRefused`).
  As Rust, it reports a unit that is not there as one that is not supported, and reads a redshift with only a type as one with no Doppler definition and no value (`StcsPropsTest.aRedshiftUnitAtTheEndOfTheTextIsAnError`, `StcsChanReadTest.aRedshiftTypeMayEndTheText`).
- Reproducer: `stcschan_read unit-valid`, `stcschan_read unit-end` and `stcschan_read type-end`: a read through a null pointer in `ReadProps`.

### A StcsChan crashes on the flavours it does not support

- C: at `b8c42f7b`, `Read` reports an error for the flavours `SPHER3` and `UNITSPHER` and goes on, as it does after any other error that it finds in a space sub-phrase before it sets the units.
  `astChrSplit` then returns a null pointer without setting the number of words, because there has been an error, and a loop frees that many words, the number being whatever the stack held (`stcschan.c:3051`).
- Effect: a read of `Circle ICRS UNITSPHER 10 20 1` may crash the program after its error has been reported.
  With Strict set, so that a warning is an error, so may a read of `Circle CART2 1 2 3`, whose Frame is not given.
- Java: gives the error (`StcsChanReadTest.anUnsupportedFlavourIsAnError` and `StcsChanReadTest.whatCrashesCIsReadOrRefused`), as Rust does.
- Reproducer: `stcschan_read spher3`, `stcschan_read unitspher` and `stcschan_read strict-flavour`: a read through a null pointer in `Read`.

### A StcsChan crashes on a Position without its values

- C: at `b8c42f7b`, `ReadProps` reports an error for a word after `Position` that is not a number, and goes on to remove a space from the end of the text of the values (`stcschan.c:4437`).
  `astAppendString` adds nothing after an error, so there may be no such text.
- Effect: `Circle ICRS 10 20 1 Position` and `Circle ICRS 10 20 1 Position fred` crash the program after their error has been reported.
- Java: gives the error (`StcsChanReadTest.whatCrashesCIsReadOrRefused`), as Rust does.
- Reproducer: `stcschan_read position-end` and `stcschan_read position-word`: a write through a null pointer in `ReadProps`.

### A StcsChan loses the Error of a StartTime or StopTime

- C: at `b8c42f7b`, `SetUnc` (`stcschan.c:5539`) centres the uncertainty of a Region at the middle of its bounding box, and the range of time that a StartTime or StopTime gives has none.
- Effect: `StartTime TT 1996-01-01 Error 10` gives a Region whose uncertainty is not a number, written as `Error nan`.
  `StopTime TT 1996-01-01 Error 10`, just as valid, cannot be read: "The value of axis 1 is undefined at point 1 of the box."
- Java: centres the uncertainty at the limit there is, so that both are read and written with the Error given (`StcsChanWriteTest.theErrorOfALimitInTimeIsKept`).
  This is a departure of Java alone, by its user's decision, since the descriptions are valid: C should do the same, and so should Rust, which by its source refuses both.
- Reproducer: `stcschan_write start-error` and `stcschan_write stop-error`.

### A StcsChan writes a time without its TimeOrigin

- C: at `b8c42f7b`, `StoreTimeProp` (`stcschan.c:5911`) formats a time with a clone, and not a copy, of the TimeFrame of the Region when that has a Format, and clears its TimeOrigin before it formats the value, which is relative to that TimeOrigin.
- Effect: a day that starts at 1995-10-10 is written as `TimeInterval TT TOPOCENTER 1858-11-17 00:00:00 1858-11-18 00:00:00`.
- Java: converts the time to a copy of the TimeFrame, as Rust does, and gives 1995.
- Reproducer: `stcschan_write time-origin`.

### A StcsChan counts as written what it refuses to write

- C: at `b8c42f7b`, `Write` (`stcschan.c:6248` and `stcschan.c:6216`) gives a warning for an Object that is not a Region or a KeyMap, and for a KeyMap with nothing to write, and goes on to return 1.
- Effect: `astWrite` returns 1 for a SkyFrame and for an empty KeyMap, though it has written nothing.
- Java: as C and Rust; the documentation of `StcsChan.write` says so.
- Reproducer: `stcschan_write refused`.

### The dump of a StcsChan with StcsCoords or StcsProps set cannot be read back

- C: at `b8c42f7b`, `Dump` (`stcschan.c:8076`) writes the attributes as items called `StcsCoords` and `StcsProps`, and a Channel reads names of up to eight characters.
- Effect: the text that `astToString` gives for such a StcsChan is refused by `astFromString`: "Cannot interpret the input data".
- Java: as C and Rust.
- Reproducer: `stcschan_write dump`.

### A StcsChan changes the KeyMaps it writes

- C: at `b8c42f7b`, `Write` (`stcschan.c:6187`) uses the properties it is given and not a copy, and stores in them the properties of the Regions it writes.
  `PutRegionProps` also sets the KeyError attribute of the KeyMap of each space sub-phrase and of each Region in it, and clears it afterwards, whatever it was.
- Effect: the properties given hold others after the write, so that a second write may give another description, and KeyError is 0 in KeyMaps in which it was set to 1.
- Java: writes a copy, as Rust does (`StcsChanWriteTest.keyErrorIsNotChanged`).
- Reproducer: `stcschan_write key-error`.

### A StcsChan writes numbers in the format of another

- C: at `b8c42f7b`, a number is written with as many digits as the one it replaces in the properties, which `GetFmt` finds by its place among several.
  For the last of them it uses the format of the first, since it takes the end of the text to mean that there is no such number (`stcschan.c:1210`).
  `GetRegionProps` asks for the format of the first for every number of a Polygon.
- Effect: digits are lost: `Polygon ICRS 10 22.125 11.5 21.25 10.75 20` is written as `Polygon ICRS TOPOCENTER 10 22 12 21 11 20`, which is another shape.
- Java: as C and Rust (`StcsChanWriteTest.theLastNumberHasTheFormatOfTheFirst`).
- Reproducer: `stcschan_write polygon-format` and `stcschan_write last-format`.

### A StcsChan writes a Position twice

- C: at `b8c42f7b`, the coordinates of a `Position` are written as the arguments of the shape by `PutRegionProps`, and again by `WriteProps` as the `Position` that may follow any other shape.
- Effect: `Position ICRS 10 20` is written as `Position ICRS TOPOCENTER 10 20 10 20`, which a StcsChan cannot read.
- Java: as C and Rust.
- Reproducer: `stcschan_write position`.

### A StcsChan cannot write an AllSky that follows a time

- C: at `b8c42f7b`, an `AllSky` with a time sub-phrase is read as a Prism, whose simplified space part is an Interval without limits.
  `GetRegionProps` (`stcschan.c:1608`) describes any Interval as a `PositionInterval`, which must have limits.
- Effect: what is read of `TimeInterval TT 1996-01-01 1996-01-02 AllSky ICRS` is not written, with the warnings "Spatial axis 1 has an undefined lower limit." and the same for the upper one.
- Java: as C and Rust.
- Reproducer: `stcschan_write allsky-time`.

### A StcsChan reads a redshift without a Doppler definition as a wavelength

- C: at `b8c42f7b`, `Read` sets the System of the SpecFrame only if there is a Doppler definition (`stcschan.c:3317`), and leaves it a wavelength if not.
- Effect: `RedshiftInterval TOPOCENTER 0.5 0.6` is read as a range of wavelength in metres, and cannot be written: "Inappropriate units (km/s) specified for a wavelength axis."
  With a Resolution it is written as `VELOCITY OPTICAL -299787.45800039015 -299786.45800100395`.
- Java: as C and Rust.
- Reproducer: `stcschan_write no-doppler` and `stcschan_write no-doppler-resolution`.

### A StcsChan crashes on properties that no System has

- C: at `b8c42f7b`, if the properties have a Resolution or PixSize, `WriteRegion` converts the Region to the System that their type or units imply.
  It gives a warning if there is none, as for the type `REDSHIFT RADIO`, but goes on to use the variable that should hold the System (`stcschan.c:7594`), which has the value of the spectral sub-phrase, or none if there was no such sub-phrase.
- Effect: writing what is read of `RedshiftInterval REDSHIFT RADIO 0.5 0.6 Resolution 0.1`, which a StcsChan accepts, crashes the program.
- Java: gives the warning and writes nothing (`StcsChanWriteTest.nothingIsWrittenOfUnitsWithoutASystem`).
- Reproducer: `stcschan_write radio-redshift`: a read through a null pointer.

### The StcsProps attribute of a StcsChan cannot be cleared

- C: at `b8c42f7b`, `ClearAttrib` (`stcschan.c:768`) compares the name of the attribute with `stcsprop`, without its last letter.
- Effect: `astClear( chan, "StcsProps" )` gives an error, that the name is invalid for a StcsChan, and leaves the attribute set, and `astClear( chan, "StcsProp" )` clears it.
- Java: clears `StcsProps`, and refuses `StcsProp` (`StcsChanTest.eachAttributeIsSetTestedAndCleared`).
- Reproducer: `stcschan_read clear`.

### Plot3D pairs the Plot that labels an axis with the other Plot's axis

- C: at `b8c42f7b`, `StoreAxisInfo` (`plot3d.c:6491`) makes the Plot that labels a world axis the first of the two that show it, swapping `axis_plot1` and `axis_plot2`, but in place of swapping `axis_index1` and `axis_index2` it puts `axis_index1` back.
- Effect: where the labelling Plot is not the first found, as for a cube whose spectral axis comes first, an attribute set for the axis, such as `Gap(2)`, goes to the other axis of the labelling Plot, and a dump holds the wrong index.
- Java: does the same, as Rust does, since the index is in every dump.
  Rust's `c-library-quirks.md` records it, with the fix, `this->axis_index2[ axis3d ] = temp;`.
- Reproducer: `plot3d_faults index` prints `AxPlY1 = 3` and `AxInY1 = 1`, where the Y axis is axis 0 of the YZ Plot.

### Removing a Frame from a Plot3D uses the old index of its pixel Frame

- C: at `b8c42f7b`, `RemoveFrame` (`plot3d.c:5450`) moves `pix_frame` after calling the parent's method, which calls `astSetCurrent` and so `UpdatePlots` with the index from before the removal.
- Effect: if the Frame removed comes before the pixel Frame, the inner Plots are made from the Frame after the pixel Frame.
  If the pixel Frame was the last, the call fails with `AST__FRMIN` after the Frame has gone, and `pix_frame` names no Frame.
- Java: does the same, as Rust does (`Plot3DTest.aRemovalThatFailsLeavesThePixelFrameIndex`).
  Rust's `c-library-quirks.md` records it.
- Reproducer: `plot3d_faults remove`: 3 Frames become 2, with status 233933362 and `PixFrm = 3`.

### A Plot3D updates its inner Plots before its axes are remapped

- C: at `b8c42f7b`, `RemapFrame` (`frameset.c:8552`) selects the Frame with `astSetCurrent`, which on a Plot3D runs `UpdatePlots`, before it remaps it, and nothing updates the inner Plots afterwards.
- Effect: `astPermAxes` and `astRemapFrame` leave the inner Plots showing the current Frame with its old Mapping until something else updates them.
  Where a grid cannot be made of that, as for the sky axes of some cubes, `astPermAxes` fails with `AST__INTER`, with the Frame permuted and the Mapping as it was.
- Java: does the same, as Rust does (`Plot3DTest.permutingAxesUpdatesThePlotsBeforeTheRemap`).
  Rust's `c-library-quirks.md` records it.
- Reproducer: `plot3d_faults perm` says that the inner Plots were out of date after `astPermAxes`.

### A Plot made from a Plot never examines its last Frame's Domain

- C: at `b8c42f7b`, `astInitPlot_` (`plot.c:31065`) and `astInitPlot3D_` (`plot3d.c:8018`) clear the Domain of each Frame of the Plot or Plot3D they are given that has the Domain `GRAPHICS`, with an index from 0 to one less than the number of Frames.
  Index 0 is the base Frame, so the last Frame is never examined.
- Effect: a last Frame with the Domain `GRAPHICS` keeps it, and the new Plot has two such Frames.
- Java: does the same, as Rust does.
  Rust's `c-library-quirks.md` records it.
- Reproducer: `plot3d_faults last`: Frame 4 has the Domain `GRAPHICS` as well as Frame 1.

### Plot3D reports an unusable RootCorner without its text

- C: at `b8c42f7b`, `SetAttrib` (`plot3d.c:5832`) puts the result of `RootCornerInt`, -1 for a value that is no corner, in `ival`, the offset of the value in the setting, and then reports the text at `setting + ival`.
- Effect: the message quotes the byte before the setting, a null, so it always reads `Unusable value "" given for attribute RootCorner`.
- Java: gives C's message, as Rust's attribute strings do (`Plot3DStringsOracleTest`).
  Rust's `c-library-quirks.md` records it.
- Reproducer: `plot3d_faults corner`.

### Plot3D takes a plane's suffix out of the value of a setting

- C: at `b8c42f7b`, `SetAttrib` (`plot3d.c`) removes the suffix of a plane with `astChrSub( setting, ".*(_xy).*", ... )`, whose first `.*` takes as much as it can, so the last `_xy` in the whole setting goes, not the one after the name.
- Effect: `Title_XY=a_xy` is passed on as `title_xy=a`, which no class knows, and fails with `AST__BADAT`.
- Java: does the same, as Rust does (`Plot3DStringsOracleTest`).
  Rust's `c-library-quirks.md` records it, with the fix: remove the suffix where the scan found it, as getting, testing and clearing do.
- Reproducer: `plot3d_faults suffix`.

### A Plot3D read from a dump has no graphics box

- C: at `b8c42f7b`, `Dump` (`plot3d.c:7587`) does not write `gbox`, the graphics box, and `astLoadPlot3D_` (`plot3d.c:8204`) does not set it, so `Set3DGrf` (`plot3d.c:5740`) gives each face a constant coordinate from memory that was never set.
- Effect: a Plot3D read from a dump draws its three faces wherever the memory happens to say.
- Java: finds the box again from the boxes of the three Plots, as Rust does (`Plot3DSerial.graphicsBox`; `Plot3DDumpTest.graphicsBoxSurvivesADump`).
  Rust's `c-library-quirks.md` records it.
- Reproducer: none, since what is drawn depends on what the memory held; `plot3d.c` writes `gbox` only at line 8134, in `astInitPlot3D_`.

### The Plot3D loader does not check PixFrm

- C: at `b8c42f7b`, `astLoadPlot3D_` (`plot3d.c:8450`) reads `PixFrm`, the index of the Frame the graphics box is mapped onto, without a check, where it checks every other index it reads.
- Effect: a dump that names a Frame the Plot3D does not have, or none, is read, and the Plot3D then fails at the first call that brings its inner Plots up to date.
- Java: refuses the dump with `AST__LDERR`, as Rust does (`Plot3DDumpTest.aPixelFrameThatIsNotThereIsRefused`).
  Rust's `c-library-quirks.md` records it, with the check.
- Reproducer: `plot3d_faults pixfrm`: the dump is read with status 0 and `PixFrm = 9`, and the `astSet` after it fails.

### Plot3D draws three edges of the box after an error

- C: at `b8c42f7b`, `Border` (`plot3d.c:1685`) reports a base or current Frame that does not have three axes and goes on, as it does when the border of an inner Plot fails; with the status set, the inner borders return zero, which reads as "no bad coordinates met", and `astG3DLine` is the graphics module's own function, which does not test the status.
- Effect: `astBorder` reports an error and draws three edges of the graphics box all the same, with no style, meeting at the corner opposite `LLL` whatever the root corner is.
- Java: draws nothing after an error, as Rust does (`Plot3DDrawTest.errorsMatchC`).
  Rust's `c-library-quirks.md` records it.
- Reproducer: `plot3d_draw_faults border` prints `AST__NAXIN`'s message and then three `G3DLine` calls.

### A Plot3D's grid that fails leaves tick values in an inner Plot

- C: at `b8c42f7b`, `Grid` (`plot3d.c:3546`) gives an inner Plot the tick values of its neighbour, draws its grid and clears them again, and `GridExterior` (`plot3d.c:2921`) does the same with ForceExterior; the calls that put things back do nothing once the grid has failed.
- Effect: the inner Plot keeps the tick values and a set ForceExterior, uses them in its next grid, and they are written in a dump.
- Java: puts both back whether or not the grid fails, as Rust does (`Plot3DDrawTest.aFailedGridLeavesThePlotsAsTheyWere`).
  Rust's `c-library-quirks.md` records it, with the fix.
- Reproducer: `plot3d_draw_faults ticks` prints `FrcExt = 1` and `NMjTk1 = 8` from the dump after a grid that failed.

### A Plot3D read from a dump loses the settings of single planes

- C: at `b8c42f7b`, `astLoadPlot3D_` (`plot3d.c:8482`) sets each attribute that is set in the Plot3D itself again, which sets it in the three inner Plots, after it has read those Plots with their own values.
- Effect: with `Colour(Border)=3,Colour_XY(Border)=2` the dump holds both, but `Colour_XY(Border)` is 3 once it is read; a copy keeps 2.
- Java: does the same, as Rust does (`Plot3DDumpTest.loadingPassesThePlotAttributesOn`); the Javadoc of `Plot3D` says so.
- Reproducer: `plot3d_draw_faults reload` prints 2, and then 3.

### An outline that fails leaves its Region in a Plot3D

- C: at `b8c42f7b`, `RegionOutline` (`plot.c:24736`) adds the Region to the Plot as its current Frame, draws the border and removes the Region, and the calls that remove it do nothing once an error has been reported.
  On a Plot3D adding the Region is itself an error if three Plots cannot show it, such as a Circle on the sky for a cube of sky and frequency.
- Effect: the Region stays as the current Frame, every later `astSet` fails with `AST__3DFSET`, and `astGrid` crashes.
- Java: removes the Region and makes the old Frame current again, whether adding it or drawing it failed (`Plot.regionOutline`; `Plot3DDrawTest.aFailedOutlineLeavesThePlot3DAsItWas`).
  Rust removes it if drawing fails, but not if adding it does (`plot3d/draw.rs`, `draw_region_outline`).
- Reproducer: `plot3d_draw_faults outline`: 3 Frames become 4, and `astSet` fails.

### A Plot3D has no values for attributes its grid works out

- C: at `b8c42f7b`, reading an unset attribute such as `Gap(1)` (`plot.c:1242` and `:1417`) runs `astGrid` without ink and reads what the grid recorded; the `Grid` of a Plot3D (`plot3d.c:3546`) draws the grids of the inner Plots and records nothing for the Plot3D.
- Effect: `Gap(1)` is `AST__BAD`, `Edge(1)` is `<bad>`, `Grid` is -1 and `Labelling` is `interior` for a Plot3D labelled outside; the same names with a plane, such as `Gap_XY(1)`, have the right values.
- Java: does the same, as Rust does (`Plot3DStringsOracleTest`); the Javadoc of `Plot3D` says so.
  Rust's `c-library-quirks.md` records it, with two ways to put it right.
- Reproducer: `plot3d_draw_faults unset`.

### A Plot3D draws labels of a mirrored face towards the plot

- C: at `b8c42f7b`, `Plot3DText` and `Plot3DTxExt` (`plot3d.c:5155` and `:5321`) take the up vector's x component as it is, where a Plot whose x axis runs from right to left gives it for the screen, and `Plot3DScales` (`plot3d.c:5045`) says that both axes have a scale of 1.
- Effect: on a face seen with its x axis reversed, which the X-Y and Y-Z faces are at the default root corner, the label at the left or right edge is drawn from its reference point towards the plot, over the numerical labels; and the pieces of a text with escape sequences are laid out in reverse order.
- Java: does the same, as Rust does (`Plot3DDrawTest.logsMatchC`); the Javadoc of `Plot3D` says so.
  Rust's `c-library-quirks.md` records it, with a patch.
- Reproducer: `plot3d_draw_faults labels`: "Declination", left of the box at x = -1.104, has the up vector (1, 0, 0), towards the box.

## For discussion upstream, not a bug: Regions with infinite bounds

This is a question for upstream, not a fault, and a list of the places where C and the Rust port do not yet agree on it, so that they can be made consistent there first.
`astInitBox`, `astInitCircle`, `astInitEllipse` and `astInitPolygon` refuse only `AST__BAD`, so a Region can be made with an infinite coordinate, and the Java port, by its user's decision, now accepts one, as C does.
What such a Region then gives is mostly a consequence of IEEE arithmetic rather than a designed behaviour: a Box from (0, 0) to (inf, 1) has its centre at infinity, NaN bounds on that axis, no boundary mesh (`AST__INTER`, the entry above) and a default uncertainty of NaN width; a Circle of infinite radius has a NaN point on its circumference; an Ellipse with an infinite axis reads uninitialised values (the entry above); a Polygon with a vertex at infinity leaves out positions inside it; overlaps between such Regions end at `AST__INTER`; and a dump of any of them holds `inf`, which the reader refuses (the entries above and `docs/rust-c-differences.md`).
Upstream may wish to consider whether accepting infinite bounds is what users expect, and if so to give them defined behaviour.
The Java port's user thinks accepting them is right, since the IVOA Simple Image Access protocol accepts infinite bounds: the SIA 2.0 Recommendation (2015-12-23), §2.1.1, gives `POS=RANGE 0 360.0 89.0 +Inf` (the north pole) and `POS=RANGE -Inf +Inf -Inf +Inf` (the whole sky), and §2.1 makes an unspecified bound of a range open-ended, written `-Inf` or `+Inf`.
Those are ranges of longitude and latitude, which a client could clamp to the sphere, so SIA by itself does not require a Region with infinite coordinates; but a Box built from such a constraint as given would have infinite corners.
If upstream agrees, the cases above suggest what would need defining: the centre and width of a Box with an infinite side, the mesh of a Region with an infinite edge, the circumference of a Circle of infinite radius, the axes of an Ellipse with an infinite axis, the overlap of two such Regions, and a dump format that can be read back.

Where C and the Rust port (`reference/starlink-ast-rs` at `c767069a`) disagree now:

- Rust's Ellipse refuses every value that is not finite (`ellipse.rs` 466, `is_bad`), and its `cache` every half-axis that is not finite (609), where C accepts infinities; this is a remaining instance of the `is_bad` checks the Rust port is replacing with C's tests (its `PLAN.md` 54; `b08409fa` changed the Ellipse's `reg_centre_set` and overlap box), not a recorded departure.
- Rust's Circle refuses the NaN that an infinite centre or radius makes of its circumference point (`circle.rs` 279-282), so it refuses every Circle given by an infinite centre or radius, where C accepts them; this is recorded nowhere in Rust and goes against its own rule that NaN from arithmetic on infinities passes as in C.
- Both refuse a NaN coordinate in Rust (its rule that a NaN input is bad, `c-library-quirks.md` 2720-2728), where C accepts it; the Java port follows Rust here.
- Two Rust-port bugs found while comparing them (a copy of the Rust tree at `c767069a`): a `CmpRegion` AND of the Circle given by its centre (0, 0) and the circumference point (inf, 0) with a unit Box panics ("PointSet::from_rows requires at least one row"), and, for the Box from (0, 0) to (inf, 1) given a Circle uncertainty, its overlap with a unit Box overflows an 8 MB stack in a debug build (it finishes with `AST__INTER` given a 2 GB stack), where C gives 5.

## C quirks recorded with the differences from Rust

[`rust-c-differences.md`](rust-c-differences.md) is the other half of this record: its entries marked **C quirk** or **C bug** describe C behaviour that is at fault and that the Java port follows, or departs from, with what C, Rust and Java each do.
Many of those are wrong results with no memory error, found where the Java and Rust ports disagree, and some are among the entries above.
A bug found while porting that changes a result the Java port must match goes in both files: here, as an open bug for upstream, and there, as a difference that the port's behaviour depends on.
