# Performance of AST in Java, Rust and C

This report compares the speed of this library with that of the Rust port and the C library, when all three follow version 9.7.0 of AST.
It was measured on 2026-12-30 with the cases and by the method of [the Rust port's report](../../reference/starlink-ast-rs/docs/reports/2026-12-29-performance-rust-c-javascript.md), on the same laptop, and is not updated for later versions.

## Summary

- **Java takes 1.16 to 1.45 times as long as C, and 1.18 to 1.55 times as long as Rust, for a whole image of two real cameras.**
  Finding the position on the sky of every pixel of a detector takes one thread 0.98 seconds for the Wide Field Instrument of the Roman Space Telescope, and 0.98 for LSSTCam at the Rubin Observatory.
  From the sky to pixels it takes 0.96 and 2.45.
- **The sync with 9.7.0 made these images 1.4 to 6.7 times faster in Java**, LSSTCam most.
- **Java is 4 to 8 times faster than C for a single position of these cameras**, and takes 1.03 to 1.32 times as long as Rust.
  It stays faster than C up to about 1000 Roman positions in a call, and about 30 to 60 LSSTCam ones.
- **Java reads an image in 0.47 to 0.83 of the time that C takes.**
- Over the eleven images tested, Java takes 1.09 to 1.63 times as long as C for large calls.
  [The Mappings with the largest gaps](#where-java-is-slowest) are the inverse of a SplineMap, matrices, and those that do almost nothing.
- The three agree on every position to within 2.2E-10 arcseconds on the sky, and 5E-10 pixels.

| Seconds for every pixel of one detector | Direction | Java | Rust | C | Java / Rust | Java / C |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Roman WFI, 16.7 million pixels | To sky | 0.98 | 0.81 | 0.83 | 1.20 | 1.17 |
| | To pixels | 0.96 | 0.81 | 0.83 | 1.18 | 1.16 |
| LSSTCam, 16.3 million pixels | To sky | 0.98 | 0.73 | 0.73 | 1.33 | 1.34 |
| | To pixels | 2.45 | 1.59 | 1.69 | 1.55 | 1.45 |

The Rust port's report gives 1.42, 1.38, 1.30 and 2.99 seconds for its npm package, which is the Rust library in WebAssembly, so Java is faster than JavaScript for all four.

## How the times were measured

- **Java** is this library at commit `6a639cb7`, on OpenJDK 25.0.5.1 with its ordinary options but for the size of the heap (`-Xmx8g`).
  "Java" is the public `Mapping.tranP`, which returns new arrays.
- **Rust** is `starlink-ast` at commit `508f0f87`, in its release build, by its ordinary path, which tests for `AST__BAD` as C and Java do.
  Its second path, which uses NaN, takes 2 to 5 percent less time for these cameras by its own report; Java has no public counterpart.
- **C** is AST 9.7.0, built by Apple Clang 21 with CMake's ordinary release options (`-O3 -DNDEBUG`).
- The computer is a laptop with an Apple M4 Max processor, on mains power in macOS's High Power Mode, with a load average of 3 to 5.
- The engines were run in turn, five times each, and each time in the tables is the median.
  Half of the times varied by less than 5 percent over the five runs, and 90 percent by less than 17, so smaller differences mean little.
- One thread is used.
- Each transform of an image is the simplified Mapping between the pixels and the sky, as a program that transforms many positions should use.
  The positions are a square grid that covers the image.
- Java ran each transform for 0.3 seconds before it was timed, so that it had been compiled.
  [The first calls](#the-first-calls) are slower.

Unless stated otherwise, times are nanoseconds for each position when 65536 are transformed in one call.

Rust and C were timed again here instead of taking the times from the Rust port's report, so that all three met the same conditions.
The two sets agree: the new times are 0.98 of the published ones in the median, and nine in ten are between 0.94 and 1.01.

| Seconds for every pixel of one detector | Direction | Rust, here | Rust, its report | C, here | C, Rust's report |
| --- | --- | ---: | ---: | ---: | ---: |
| Roman WFI, 16.7 million pixels | To sky | 0.81 | 0.84 | 0.83 | 0.87 |
| | To pixels | 0.81 | 0.84 | 0.83 | 0.86 |
| LSSTCam, 16.3 million pixels | To sky | 0.73 | 0.76 | 0.73 | 0.74 |
| | To pixels | 1.59 | 1.63 | 1.69 | 1.72 |

## Two real cameras

- **The Wide Field Instrument of the Roman Space Telescope** (`roman_wfi01_l2.ast`): 4088 x 4088 pixels, with a distortion that is a polynomial of degree 5.
- **LSSTCam, the camera of the Vera C. Rubin Observatory** (`lsst2.ast`): one of its 189 detectors, with 4072 x 4000 pixels, whose distortion is a polynomial and a cubic spline.
  The spline has to be inverted by iteration to go from the sky to pixels.

![Four charts of the millions of positions transformed each second by Java, Rust and C against the number in a call, which rise up to about 4096 positions and are then nearly constant up to 16 million, where Java, Rust and C reach 17.1, 20.6 and 20.1 for Roman to the sky, 17.4, 20.6 and 20.1 to pixels, 16.7, 22.2 and 22.4 for LSSTCam to the sky, and 6.6, 10.3 and 9.6 to pixels](2026-12-30-performance-cameras.svg)

- **The speed is nearly the same for 4096 positions as for 16 million**, so a program does not have to divide an image to make Java efficient.
- **A program that shows the coordinates under the pointer asks for one position at a time**, and there Java is close to Rust.

| Microseconds for one call | Positions | Java | Rust | C |
| --- | ---: | ---: | ---: | ---: |
| Roman, to sky | 1 | 1.4 | 1.3 | 10.9 |
| | 16 | 2.6 | 2.1 | 11.9 |
| | 64 | 5.7 | 4.4 | 13.7 |
| | 256 | 17.6 | 14.2 | 23.6 |
| | 1024 | 61.3 | 51.6 | 60.7 |
| LSSTCam, to sky | 1 | 0.70 | 0.53 | 3.7 |
| | 16 | 2.4 | 2.5 | 4.5 |
| | 64 | 6.9 | 4.9 | 7.0 |
| | 256 | 21.9 | 15.1 | 16.3 |
| | 1024 | 71.8 | 52.0 | 51.8 |
| LSSTCam, to pixels | 1 | 1.1 | 0.96 | 5.0 |
| | 16 | 4.7 | 4.2 | 6.8 |
| | 64 | 13.9 | 9.2 | 12.0 |
| | 256 | 47.0 | 30.0 | 32.4 |
| | 1024 | 171.8 | 107.3 | 114.0 |

## What the sync changed

These are the times of Java alone, from five more runs in which this library and the one before the sync (`3737b71f`) took turns.

| | Before, ns a position | After | Times faster | Before, µs for one position | After | Times faster |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Roman, to sky | 81.5 | 59.9 | 1.4 | 2.63 | 1.32 | 2.0 |
| Roman, to pixels | 83.8 | 59.5 | 1.4 | 2.52 | 1.33 | 1.9 |
| LSSTCam, to sky | 275 | 64.7 | 4.2 | 1.30 | 0.64 | 2.0 |
| LSSTCam, to pixels | 1066 | 158 | 6.7 | 2.63 | 1.08 | 2.4 |

- LSSTCam gains most because the sync brought the block code for SplineMap, whose inverse is most of the work from the sky to pixels.
- The time to read the two images did not change.

## FITS headers and FrameSets

These are whole transformations for a grid of 256 x 256 positions that covers the image.

| Pixels to sky | Java | Rust | C | Java / Rust | Java / C |
| --- | ---: | ---: | ---: | ---: | ---: |
| Roman WFI (`roman`) | 57.5 | 48.6 | 49.9 | 1.18 | 1.15 |
| LSSTCam, with a SplineMap (`lsst2`) | 64.6 | 46.2 | 45.5 | 1.40 | 1.42 |
| LSSTCam, with PolyMaps alone (`lsst`) | 45.4 | 32.4 | 33.7 | 1.40 | 1.34 |
| Spitzer IRAC, SIP distortion (`sip`) | 39.4 | 29.9 | 31.6 | 1.32 | 1.25 |
| Mosaic camera, SIP distortion (`sip-mosaic`) | 44.7 | 30.7 | 32.1 | 1.45 | 1.39 |
| KPNO mosaic camera, TNX distortion (`tnx`) | 45.7 | 31.3 | 31.6 | 1.46 | 1.44 |
| Mosaic camera, ZPX distortion (`zpx`) | 79.8 | 63.0 | 54.8 | 1.27 | 1.46 |
| JCMT spectral cube (`cube`) | 40.2 | 28.7 | 31.1 | 1.40 | 1.29 |
| DSS photographic plate (`dss`) | 42.9 | 31.5 | 31.9 | 1.36 | 1.35 |
| Plain TAN projection, rotated (`tan-rotated`) | 38.3 | 27.4 | 29.3 | 1.40 | 1.31 |
| Whole sky in HEALPix (`hpx-wholesky`) | 10.6 | 6.08 | 6.46 | 1.74 | 1.63 |

| Sky to pixels | Java | Rust | C | Java / Rust | Java / C |
| --- | ---: | ---: | ---: | ---: | ---: |
| Roman WFI (`roman`) | 57.6 | 48.6 | 50.1 | 1.18 | 1.15 |
| LSSTCam, with a SplineMap (`lsst2`) | 156 | 99.2 | 106 | 1.57 | 1.48 |
| LSSTCam, with PolyMaps alone (`lsst`) | 89.9 | 62.8 | 73.0 | 1.43 | 1.23 |
| Spitzer IRAC, SIP distortion (`sip`) | 55.9 | 33.7 | 46.6 | 1.66 | 1.20 |
| Mosaic camera, SIP distortion (`sip-mosaic`) | 55.0 | 32.1 | 46.6 | 1.72 | 1.18 |
| KPNO mosaic camera, TNX distortion (`tnx`) | 88.6 | 71.1 | 80.2 | 1.25 | 1.10 |
| Mosaic camera, ZPX distortion (`zpx`) | 42.5 | 26.3 | 32.3 | 1.62 | 1.32 |
| JCMT spectral cube (`cube`) | 53.4 | 29.9 | 45.0 | 1.78 | 1.19 |
| DSS photographic plate (`dss`) | 85.6 | 69.6 | 78.4 | 1.23 | 1.09 |
| Plain TAN projection, rotated (`tan-rotated`) | 51.0 | 28.3 | 41.6 | 1.81 | 1.23 |
| Whole sky in HEALPix (`hpx-wholesky`) | 14.6 | 9.00 | 11.2 | 1.62 | 1.30 |

Rust gains most over both of the others where a plain projection is most of the work, because its WcsMap works on many positions at once and those of C and Java work on one.

## Mappings

| Forward | Java | Rust | C | Java / Rust | Java / C |
| --- | ---: | ---: | ---: | ---: | ---: |
| PolyMap, 2 axes, degree 1 | 1.43 | 0.865 | 0.745 | 1.65 | 1.92 |
| PolyMap, 2 axes, degree 2 | 2.30 | 1.71 | 1.51 | 1.35 | 1.52 |
| PolyMap, 2 axes, degree 5 | 6.40 | 5.66 | 5.15 | 1.13 | 1.24 |
| ChebyMap, 2 axes, degree 3 | 3.06 | 2.44 | 2.60 | 1.25 | 1.18 |
| SplineMap, cubic, 30 x 30 coefficients | 16.7 | 13.0 | 11.1 | 1.29 | 1.51 |
| MatrixMap, 2 x 2 | 1.51 | 0.614 | 0.576 | 2.45 | 2.61 |
| MatrixMap, 3 x 3 | 2.58 | 1.17 | 1.27 | 2.21 | 2.03 |
| SphMap | 9.43 | 8.40 | 8.75 | 1.12 | 1.08 |
| WcsMap, TAN | 26.3 | 12.1 | 25.0 | 2.18 | 1.05 |
| UnitMap, 2 axes | 0.578 | 0.258 | 0.190 | 2.24 | 3.04 |

| Inverse | Java | Rust | C | Java / Rust | Java / C |
| --- | ---: | ---: | ---: | ---: | ---: |
| PolyMap, 2 axes, degree 1 | 11.1 | 7.27 | 5.28 | 1.53 | 2.11 |
| PolyMap, 2 axes, degree 2 | 21.8 | 15.9 | 12.2 | 1.37 | 1.78 |
| PolyMap, 2 axes, degree 5 | 42.0 | 32.9 | 29.8 | 1.28 | 1.41 |
| ChebyMap, 2 axes, degree 3 | 47.1 | 37.5 | 30.3 | 1.26 | 1.55 |
| SplineMap, cubic, 30 x 30 coefficients | 106 | 57.9 | 51.1 | 1.83 | 2.07 |
| MatrixMap, 2 x 2 | 1.51 | 0.611 | 0.575 | 2.47 | 2.63 |
| MatrixMap, 3 x 3 | 2.58 | 1.21 | 1.41 | 2.13 | 1.83 |
| SphMap | 8.70 | 5.67 | 5.53 | 1.53 | 1.57 |
| WcsMap, TAN | 15.0 | 11.1 | 12.0 | 1.35 | 1.24 |
| UnitMap, 2 axes | 0.599 | 0.260 | 0.190 | 2.31 | 3.16 |

The forward transformation of a SphMap is from Cartesian to spherical coordinates, and that of a WcsMap from the sky to the plane of the projection.

## Where Java is slowest

- **The inverse of a SplineMap** takes 2.07 times as long as in C, 55 nanoseconds more for each position.
  LSSTCam to pixels takes 50 more, so the SplineMap can account for all of that difference.
- **Matrices** take 1.8 to 2.6 times as long, and **a UnitMap**, which only copies, 3.0 to 3.2.
  These are differences of 0.4 to 1.3 nanoseconds for each position, which matter only for a Mapping that does nothing else.
- **A PolyMap of degree 1 or 2** takes 1.5 to 2.1 times as long.

Why has not been measured for this report.
Compilers of C and Rust use vector instructions, and fuse multiplications and additions in some of these loops, where Java 8 has no way to ask for either and depends on what the JIT compiler makes of a loop.
[`docs/issues/transform-performance.md`](../issues/transform-performance.md) has what could be made faster.

**A public call of a simple Mapping with one position takes about 0.1 microseconds, of which the arithmetic is 0.01 to 0.08.**
Most of the rest goes on making the new arrays: the same transform into arrays made once takes less time than in Rust for 14 of the 20 cases here.

## Reading an image

This is the time to read the text, take the Mapping from its FrameSet, and simplify it.

| Image | Java | Rust | C |
| --- | ---: | ---: | ---: |
| Roman WFI | 1.13 ms | 1.36 ms | 2.02 ms |
| LSSTCam, with a SplineMap | 1.93 ms | 1.45 ms | 2.39 ms |
| LSSTCam, with PolyMaps alone | 0.18 ms | 0.21 ms | 0.27 ms |
| Spitzer IRAC, SIP distortion | 2.09 ms | 2.35 ms | 2.54 ms |
| Mosaic camera, SIP distortion | 0.66 ms | 1.14 ms | 0.79 ms |
| KPNO mosaic camera, TNX distortion | 0.54 ms | 0.52 ms | 1.15 ms |
| Mosaic camera, ZPX distortion | 0.60 ms | 0.51 ms | 1.03 ms |
| JCMT spectral cube | 0.21 ms | 0.27 ms | 0.38 ms |
| DSS photographic plate | 0.14 ms | 0.13 ms | 0.22 ms |
| Plain TAN projection, rotated | 0.10 ms | 0.14 ms | 0.19 ms |
| Whole sky in HEALPix | 0.08 ms | 0.13 ms | 0.16 ms |

## The first calls

Java starts by interpreting the library, and compiles it as the program runs.
In a new JVM, the median over five runs was:

| | Roman, to sky | LSSTCam, to sky |
| --- | ---: | ---: |
| Reading the FrameSet and simplifying its Mapping | 48 ms | 51 ms |
| The first 65536 positions, for each | 587 ns | 600 ns |
| The next 65536 | 128 ns | 124 ns |
| The sixth | 74 ns | 70 ns |
| The fortieth | 57 ns | 58 ns |

A program that transforms one detector and ends therefore takes about 0.05 seconds more than the tables say, and the time to read the image.

## Accuracy

The coordinates from each engine were compared with those from C, for 65536 positions in each image and both directions.
For the way back, every engine was given the same positions.

| Largest difference from C | Java | Rust |
| --- | ---: | ---: |
| On the sky, any image | 2.2E-10 arcseconds | 2.2E-10 arcseconds |
| In pixels, any image | 4.7E-10 | 4.7E-10 |

- The same positions have no value in all of them.
- The C library here fuses multiplications and additions, which Java cannot.

## Limits of this report

- The times are for one computer and one Java runtime.
  Other runtimes compile the same library differently, and Java 8 was not tried.
- On x86-64 the ratios may differ, since C and Rust choose wider vector instructions there.

## Repeating it

Build the Rust port's `ast-bench` and its C library in a checkout of the port, as its report says, and then:

    mvn test-compile
    tools/bench/engines.py time -o cameras.tsv --only roman,lsst2,unit --rust <checkout>
    tools/bench/engines.py time -o cases.tsv --sides 1,8,256 --rust <checkout>
    tools/bench/engines.py tables cases.tsv cameras.tsv
    tools/bench/engines.py figure cameras.tsv cameras.svg
    tools/bench/engines.py values --rust <checkout>

The two `time` commands took 7 and 5 minutes.
The computer should have nothing else to do.
Every time behind the tables is in [`docs/perf`](../perf), in the files `2026-12-30-macos-aarch64-engines-cameras.tsv`, `-cases.tsv` and, for the library before the sync, `-java-sync.tsv`; those of the first calls are only here.
