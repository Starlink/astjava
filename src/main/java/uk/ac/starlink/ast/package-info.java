/**
 * A pure-Java port of the Starlink AST library for handling world coordinate systems.
 *
 * <p>The public classes and their methods follow those of jniast, the JNI interface to the C
 * library, so applications written against jniast can use this library in its place. Behaviour
 * follows the C library.
 *
 * <p>Beyond jniast, the package has some classes of the C library that jniast lacks, among them
 * {@link uk.ac.starlink.ast.Table}, a {@link uk.ac.starlink.ast.KeyMap} holding the cells of named
 * columns, and {@link uk.ac.starlink.ast.FitsTable}, a Table that also holds the header of a FITS
 * binary table extension. A {@link uk.ac.starlink.ast.FitsChan} reads and writes FITS-WCS axes that
 * use the {@code -TAB} algorithm (FITS-WCS paper III) with FitsTables: a read takes the tables
 * stored with {@code putTable} or supplied by a {@link uk.ac.starlink.ast.TableSource}, and a write
 * with TabOK positive stores the tables it makes, which {@code getTables} returns. The library never
 * reads FITS files itself; the program reading the file decodes the binary table and puts its
 * column values into a FitsTable.
 *
 * <p>No object may be used by two threads at once. A thread that needs an object another thread
 * is using should take its own {@code copy()}.
 */
package uk.ac.starlink.ast;
