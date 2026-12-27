# Reproducers of the open C library bugs

Each program here reproduces one or more entries of [`../c-library-bugs.md`](../c-library-bugs.md), which names the program, its arguments and what it shows.

| Program | Arguments | Entry |
| --- | --- | --- |
| `resample_rebin` | `blockave_zero_variance.txt` | Block averaging with a zero variance converts NaN to an integer type |
| `resample_rebin` | `conserve_S_conv.txt`, `conserve_B_conv.txt` | Flux conservation converts out-of-range products to an integer type |
| `resample_rebin` | `spreadkernel_I_overflow.txt` | Rebinning `int` data overflows `int` addition |
| `resample_rebin` | `spreadnearest_I_conv.txt` | Nearest-neighbour rebinning of `int` data converts out-of-range doubles to `int` |
| `pointlist_mapped_grid` | none | The grid of a Region with more base Frame axes than current Frame axes fails |
| `pointlist_subset_overlap` | none | The overlap of a PointList and a PointList holding some of its points fails |
| `polygon_far_vertices` | none | A Polygon with vertices near 1e308 contains positions outside it |
| `cmpregion_regtrace` | none | CmpRegion `RegTrace` tests its first component twice; CmpRegion `RegSplit` maps an unsplit CmpRegion into its own Frame again; CmpRegion `RegSplit` ignores the CmpRegion's own Negated |
| `ellipse_nan_axis` | none | An Ellipse whose primary axis has a length that is not a number reads uninitialised values |
| `infinite_region_inter` | none, `cannot` or `neither` | A Region with a coordinate at infinity reaches `AST__INTER` |
| `polygon_vertex_ray` | none | A Polygon counts the crossings of a line from its reference point through a vertex wrongly |
| `polygon_infinite_vertex` | none | The boundary mesh of a Polygon with a vertex at infinity converts NaN to `int` |
| `polygon_infinite_vertex` | `dump` | A Channel writes an infinite value that it refuses to read |
| `polygon_box_overlap` | none, or `circle` | The overlap of a Region with no boundary mesh and a Region about the origin recurses without end |
| `pointlist_grid_growth` | none, or a MeshSize such as `2500` | The grid of a PointList grows to about the cube of its MeshSize |
| `selectormap_merge` | none | Two equal 1-D SelectorMaps in series simplify to a UnitMap |
| `tab_missing_table` | none, or `first` | Reading a `-TAB` header whose table is missing annuls a UnitMap twice |
| `switchmap_selector` | none | SwitchMap converts selector values outside the `int` range to `int` |
| `unitnormmap_bad_centre` | none | A UnitNormMap with a bad centre writes outside its output |
| `chebymap_polymap_cancel` | none | A ChebyMap cancels with a PolyMap of the same coefficients |
| `skyaxis_infinite_angle` | none, or `large` | SkyAxis `AxisIn` never returns for an infinite angle |
| `polymap_empty_jacobian` | none | The Jacobian of a PolyMap whose forward transformation has no terms is written through a null pointer |
| `merge_invert` | none | Simplifying a CmpMap changes the Invert attribute of a component it holds |
| `cmpmap_equal_shared` | none | Comparing two CmpMaps that share a component gives a wrong answer and changes the component |
| `fitsdigits_int_min` | none | A FitsDigits of `INT_MIN` overflows `int` |
| `specframe_top_recursion` | none, or `time` | A Top, Bottom or Direction that is not a number set on a SpecFrame or TimeFrame recurses without end |
| `fuzz_entry` | `fits ../../src/test/resources/fuzz/open/fitschan_read_write/slow-write-of-ten-axes` | Writing a FITS header takes about eight times as long for each axis WCSAXES adds |
| `fuzz_entry` | `native ../../src/test/resources/fuzz/open/native_read/polymap-niterinverse-that-never-converges` | A PolyMap's NiterInverse has no upper limit, so a dump can make its inverse run for hours |
| `fuzz_entry` | `fits ../../src/test/resources/fuzz/open/fitschan_read_write/write-of-99-axes-with-a-velocity-axis-and-car-cards` | Writing a FITS header with a spectral axis takes minutes for some tens of WCS axes |
| `fuzz_entry` | `fits ../../src/test/resources/fuzz/open/fitschan_read_write/cd-keyword-with-a-last-index-of-300` | The last index of one CD keyword sets the size of the CD matrix a FITS read translates |
| `fuzz_entry` | `native ../../src/test/resources/fuzz/regressions/native_read/wcsmap-of-a-bad-type-with-one-axis-and-a-parameter` | A WcsMap with no projection whose latitude axis lies outside it reads past its parameters |
| `fuzz_entry` | `fits ../../src/test/resources/fuzz/regressions/fitschan_read_write/qv-card-with-a-string-value` | A QV card with a string value crashes `SpecTrans` |
| `frameset_chain` | none, `40000`, or `cmpmap 50000` | A FrameSet whose nodes form a long chain overflows the stack |
| `linear_fit_nan` | none | A linear fit whose error is NaN is accepted |
| `lutmap_tree` | none, or a depth such as `2` | A dump of a few kilobytes of large LutMaps needs gigabytes of memory |
| `cmpframe_centre_format` | none | CmpFrame `Centre` lends the Format of the wrong axis |
| `grf_colours` | none | The PLplot and logging graphics modules draw a Colour index in colours other than PGPLOT's |
| `grf_svg_aspect` | none | The logging module's SVG draws every circle as an ellipse |
| `grf_svg_label_gap` | none | The logging module's SVG blanks the curve beside a numerical label |
| `border_tiny_tol` | `HEADER [TOL]`, with `aitoff.head` | The border of a Plot with an invalid-coordinate boundary takes a time that grows as 1/Tol |
| `grid_huge_mintick` | `HEADER [MINTICK]`, with `car3.head` | A grid with a huge MinTick draws millions of tick marks and its time grows as the square of MinTick |
| `grid_nonfinite_ticklen` | `HEADER [ATTRIBUTE [VALUE [SECONDS]]]`, with `car3.head` | A grid whose MajTickLen or MinTickLen is not a finite number never ends |
| `axisgap_nan_gap` | none | `AxisGap` converts a NaN to an `int` and reads its table before the start |
| `table_purge_row_zero` | none | `PurgeRows` counts a value of row 0 before the start of its array |
| `table_column_length_overflow` | none | The length of a Table column whose element count an `int` cannot hold overflows |
| `table_put1a_bypass` | none | The public `astMapPut1A` skips a Table's checks of the cell |
| `table_get_a_bypass` | none | The public `astMapGet0A`, `astMapGet1A` and `astMapGetElemA` skip a Table's checks of the key |
| `xml_conformance` | none | XmlChan reads and writes XML that breaks XML 1.0 and Namespaces in XML |
| `xml_readcontent_crashes` | `end-tag` or `value-name` | `ReadContent` formats a null string in two messages |
| `xml_readcontent_crashes` | `empty-tag-name` or `start-tag-name` | `ReadContent` uses an element it failed to make |
| `xml_readcontent_crashes` | `comment-arrow` or `comment-dash-arrow` | `ReadContent` counts the dashes that open a comment as dashes that close it |
| `xml_readcontent_crashes` | `prologue-comment`, `prologue-pi` or `prologue-doctype` | The XML reader crashes on a comment, processing instruction or DOCTYPE before the document has a prologue |
| `xml_empty_element_reread` | `top`, `top-twice`, `frame-top`, `wrapper`, `written`, `top-end-tag` or `wrapper-end-tag` | A read after one that returned an element written as an empty-element tag starts from the freed element |
| `xml_outputtext_overread` | none, `XmlLength=7`, `XmlLength=24` or `Indent=1,XmlLength=12` | `OutputText` reads past the end of its text when a cut falls there |
| `xmlchan_bad_xmllen` | none | The XmlChan loader crashes on an `XmlLen` that is not an integer |
| `yamlchan_source_text_object` | none | A YamlChan crashes on an Object in an entry called `SOURCE_TEXT` |
| `yamlchan_asdf_read` | `arcsec` | A YamlChan scales an `arcsec` celestial axis as `arcmin` |
| `yamlchan_asdf_read` | `rad` | A YamlChan scales a `rad` axis beside a scaled one by an unset value |
| `yamlchan_asdf_read` | `time-number` | A YamlChan reads a Julian or Besselian epoch or a Julian date given as a number as an MJD |
| `yamlchan_asdf_read` | `time-no-scale` | A YamlChan names a time format wrongly after another error |
| `yamlchan_asdf_read` | `minor-version` | A YamlChan reports a minor version that is too new as one that is too old |
| `yamlchan_asdf_read` | `wrong-length` | A YamlChan swaps the two numbers when a property has the wrong length |
| `yamlchan_asdf_read` | `rotate3d` | A YamlChan refuses a `rotate3d` that does not rotate |
| `yamlchan_asdf_read` | `ortho-window` | A YamlChan loses the domain of an `ortho_polynomial` that has a window |
| `yamlchan_asdf_read` | `ortho-legendre` | A YamlChan reads every `ortho_polynomial` as a Chebyshev polynomial |
| `yamlchan_asdf_write` | `same-mapping` | A YamlChan writes a TranMap of one Mapping twice with its forward transformation inverted |
| `yamlchan_asdf_write` | `wcs-name` | A YamlChan names every `wcs` with an empty string |
| `yamlchan_asdf_write` | `proxy` | A YamlChan overwrites the Proxy of what it writes, and takes any Proxy for its own mark |
| `yamlchan_asdf_write` | `many-axes`, or `many-axes 1000` | A YamlChan overflows the stack writing a Mapping of many axes |
| `yamlchan_asdf_write` | `inverse-in-degrees` | A YamlChan writes the inverse of a projection or a SphMap between scalings to degrees |
| `yamlchan_asdf_write` | `named-scaling` | A YamlChan loses a factor when it merges two scalings between degrees and radians |
| `yamlchan_asdf_write` | `affine-axes` | A YamlChan writes a matrix that is not 2 by 2 as an `affine` |
| `yamlchan_asdf_write` | `unwritable-inverse` | A YamlChan reports a null pointer for a SphMap whose inverse it cannot write |
| `yamlchan_asdf_write` | `empty-output` | A YamlChan reads a ChebyMap with an output of no terms with the wrong domain |
| `yamlchan_asdf_write` | `shared-tranmap`, or `shared-tranmap 20` | Checking the lock of a TranMap or CmpMap takes twice as long for each one that holds one Mapping twice |
| `yamlchan_asdf_write` | `bad-element` | A YamlChan writes a bad element of a matrix as a number |
| `tpn_reference_pixel` | none | The inverse of a TPN projection can fail at the reference pixel |
| `gls_pole_half_turn` | none | An image centred on the south pole at a longitude of 180 degrees is not written with the SFL projection |
| `fits_write_faults` | `table` | A write that returns 0 leaves its table in the FitsChan |
| `fits_write_faults` | `sref` | The reference position of an offset SkyFrame is written with its axes exchanged |
| `matrixmap_scaled_singular` | none | A singular matrix has an inverse if the scales of its axes differ enough |
| `fits_write_faults` | `conditioning` | Writing a cylindrical image on the equator after a change of system is an error |
| `teststc_undeclared_reg.sh` | none, or the C library's `ast_tester/fixtures` | Five teststc STC-X documents use the prefix `reg` without declaring it |
| `../../src/test/resources/probes/stcx_refpos_probe.c` | none (built and run by `tools/probes.sh`) | STC-X `AstroCoordAreaReader` formats the reference position with the value and axis of `astFormat` swapped |
| `../../src/test/resources/probes/stcx_unit_list_probe.c` | the corpus's `teststc-eg7.xml` and `teststc-eg8.xml` (built and run by `tools/probes.sh`) | The STC-X readers give a per-axis unit list such as `deg deg` to the unit mapper whole |
| `stcx_reader_defects` | an STC-X document, then pairs of texts to replace in it | The STC-X readers crash on a `<Name>` with no character data and on an `<Error2PA>` without a `<PosAngle>`; STC-X `RedshiftSys` tests for an angular unit with its `strstr` arguments the other way round |
| `stcx_reader_values` | `time` | STC-X `AstronTimeReader` takes an `<MJDTime>` or `<JDTime>` in the unit of the `<Time>` that holds it |
| `stcx_reader_values` | `polygon` | STC-X `PolygonReader` reads a Polygon across longitude zero as the rest of the band |
| `stcx_reader_values` | `name` | STC-X `AstroCoordsReader` crashes on a name that is not on the first axis |
| `switchmap_objsize` | none | The size of a SwitchMap is found by reading past an array |
| `downsize_unset_vertex` | none | Downsizing a Polygon whose boundary crosses itself uses the index of a vertex that was never set |
| `quadapprox_overflow` | none | The number of points of a quadratic fit overflows |
| `rebinseq_null_input_init` | none | A rebinning sequence is not started by a call with no input |
| `rebinseq_null_input_init` | `null` | Null bounds with no input crash `astRebinSeq<X>` |
| `rebinseq_byte_variance` | none | Rebinning sequences sum integer data in the type of the data |
| `regiondisc_negated_error` | none | astGetRegionDisc leaves a Region un-negated after an error |
| `moc_stale_uncertainty` | none | A Moc keeps the default uncertainty it had before its cells changed |
| `moc_added_to_itself` | `0`, `1` or `2` | Adding a Moc to itself reads memory that has been freed |
| `moc_mask_axes` | none | A pixel mask fails if the first axis of its cube is not a sky axis |
| `moc_of_pointlist` | none | A Moc of a PointList covers most of the sky |
| `moc_tiny_region` | none | A Moc of a very small Region writes past an array on the stack |
| `moc_small_polygon` | none | The Moc of a small Polygon may hold the rest of the sky |
| `moc_and_empty` | none | The intersection of a Moc with nothing may not be empty |
| `moc_mesh_memory` | highest MaxOrder, 18 by default | The boundary of a Moc with a high MaxOrder may need any amount of memory |
| `moc_stale_grid` | none | A Moc keeps the grid of points inside it that it had before its cells changed |
| `stcschan_read` | `allsky` | The Moc of a Region that covers the whole sky is empty |
| `stcschan_read` | `error-range` | A StcsChan averages a range of Error values with a value it has not set |
| `stcschan_read` | `unit-valid`, `unit-end`, `type-end` | A StcsChan crashes on a redshift that ends with `unit` or with its type |
| `stcschan_read` | `spher3`, `unitspher`, `strict-flavour` | A StcsChan crashes on the flavours it does not support |
| `stcschan_read` | `position-end`, `position-word` | A StcsChan crashes on a Position without its values |
| `stcschan_read` | `clear` | The StcsProps attribute of a StcsChan cannot be cleared |
| `stcschan_write` | `start-error`, `stop-error` | A StcsChan loses the Error of a StartTime or StopTime |
| `stcschan_write` | `time-origin` | A StcsChan writes a time without its TimeOrigin |
| `stcschan_write` | `refused` | A StcsChan counts as written what it refuses to write |
| `stcschan_write` | `dump` | The dump of a StcsChan with StcsCoords or StcsProps set cannot be read back |
| `stcschan_write` | `key-error` | A StcsChan changes the KeyMaps it writes |
| `stcschan_write` | `polygon-format`, `last-format` | A StcsChan writes numbers in the format of another |
| `stcschan_write` | `position` | A StcsChan writes a Position twice |
| `stcschan_write` | `allsky-time` | A StcsChan cannot write an AllSky that follows a time |
| `stcschan_write` | `no-doppler`, `no-doppler-resolution` | A StcsChan reads a redshift without a Doppler definition as a wavelength |
| `stcschan_write` | `radio-redshift` | A StcsChan crashes on properties that no System has |
| `plot3d_faults` | `index` | Plot3D pairs the Plot that labels an axis with the other Plot's axis |
| `plot3d_faults` | `remove` | Removing a Frame from a Plot3D uses the old index of its pixel Frame |
| `plot3d_faults` | `perm` | A Plot3D updates its inner Plots before its axes are remapped |
| `plot3d_faults` | `last` | A Plot made from a Plot never examines its last Frame's Domain |
| `plot3d_faults` | `corner` | Plot3D reports an unusable RootCorner without its text |
| `plot3d_faults` | `suffix` | Plot3D takes a plane's suffix out of the value of a setting |
| `plot3d_faults` | `pixfrm` | The Plot3D loader does not check PixFrm |
| `plot3d_draw_faults` | `border` | Plot3D draws three edges of the box after an error |
| `plot3d_draw_faults` | `ticks` | A Plot3D's grid that fails leaves tick values in an inner Plot |
| `plot3d_draw_faults` | `unset` | A Plot3D has no values for attributes its grid works out |
| `plot3d_draw_faults` | `labels` | A Plot3D draws labels of a mirrored face towards the plot |
| `plot3d_draw_faults` | `outline` | An outline that fails leaves its Region in a Plot3D |
| `plot3d_draw_faults` | `reload` | A Plot3D read from a dump loses the settings of single planes |

`resample_rebin` reads the cases of a file, one per line; its header comment describes the fields.
`teststc_undeclared_reg.sh` is a shell script that needs only `xmllint`, and the two probes are built and run with `tools/probes.sh` (`tools/probes.sh build <commit> <dir>`, then `tools/probes.sh run <dir> stcx_refpos_probe stcx_unit_list_probe`), which reads the recipe at the end of each; `build.sh` builds `stcx_reader_defects` and `stcx_reader_values` with the other programs.
`fuzz_entry` does with an input what the fuzz targets of the Java tests (`FuzzEntry`) do, and prints the time of each step; it is the way to see what C does with an input the fuzz driver finds.
For an entry about time or memory, which the sanitisers do not see, the times and sizes come from the build of the pin with the default flags (`build-ast-o3` of `tools/probes.sh build`), with the reproducer built without the sanitisers (`SANITIZE= docs/c-library-bugs/build.sh ...`): the AddressSanitizer runtime replaces `malloc` and `free` in the library too, which makes these runs three to four times slower, and uses more stack for each call.

## Building

Build the C library, at the pinned commit (`b8c42f7b`, the `reference/starlink-ast` submodule) or at an upstream commit, with the sanitisers, so that they see inside the library (`tools/probes.sh build <commit> <dir>` makes this build as `<dir>/build-ast-san`, with the builds the probes use):

```sh
cmake -S reference/starlink-ast -B /path/to/build-ast-san -DCMAKE_BUILD_TYPE=Debug -DAST_ENABLE_SANITIZERS=ON
cmake --build /path/to/build-ast-san -j8
```

Then compile every reproducer with ASan and UBSan against that build, into a directory outside the repository:

```sh
docs/c-library-bugs/build.sh /path/to/build-ast-san /path/to/out
```

`build.sh` links the shared `libast` and the whole of the static error and graphics archives (`-force_load` on macOS, `--whole-archive` elsewhere), the logging module's in place of the other graphics archives for a reproducer that says so (`grf_colours`, `grf_svg_aspect`, `grf_svg_label_gap`, `border_tiny_tol`, `grid_huge_mintick`); `CC` chooses the compiler, clang by default.
It also builds against a library built without the sanitisers, but the sanitisers then see only the reproducer's own code.

## Running

Run each program from this directory, so that `resample_rebin` finds its case files:

```sh
cd docs/c-library-bugs
ASAN_OPTIONS=detect_leaks=0 UBSAN_OPTIONS=print_stacktrace=1 /path/to/out/resample_rebin blockave_zero_variance.txt
ASAN_OPTIONS=detect_leaks=0 UBSAN_OPTIONS=print_stacktrace=1 /path/to/out/tab_missing_table
```

AST's error messages go to standard error, and each program prints its results and the final status to standard output.
The sanitiser reports given in the entries come from clang on macOS AArch64.
