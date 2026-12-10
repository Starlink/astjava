package uk.ac.starlink.ast;

/**
 * A source of the FITS binary tables that a FITS-WCS header using the {@code -TAB} algorithm (FITS-WCS
 * paper III) refers to, which {@link FitsChan#setTableSource} registers with a FitsChan.
 *
 * <p>When a read of such a header (with the FitsChan's TabOK attribute positive) needs the table held
 * in a binary table extension, it calls {@link #readTable} with the extension's name ({@code
 * EXTNAME}), version ({@code EXTVER}) and level ({@code EXTLEVEL}), as the header gives them. The
 * source should read the whole binary table, headers and data, from that extension of the FITS file,
 * and return it as a {@link FitsTable}, made from the extension's header with {@link
 * FitsTable#FitsTable(FitsChan)} and holding the column values put with the {@code putColumnData}
 * methods. The FitsChan stores a copy of the table it returns under the extension name asked for,
 * replacing any table stored there, and uses it; when the source returns null, a table already
 * stored under that name is used, and the read fails if there is none.
 *
 * <p>Since the interface has one method, a source can be given as a lambda expression.
 *
 * <p>This is C's {@code astTableSource}, whose table source function stores the table it reads with
 * {@code astPutTable} and reports failure through its status argument; a TableSource returns the
 * table, as in the Rust port.
 */
@FunctionalInterface
public interface TableSource {

    /**
     * Returns the binary table held in a FITS extension.
     *
     * @param extname the name of the extension ({@code EXTNAME})
     * @param extver the version of the extension ({@code EXTVER})
     * @param extlevel the level of the extension ({@code EXTLEVEL})
     * @return the table in the extension, or null if it cannot be supplied
     * @throws AstException to end the read with that error; any other exception thrown here also ends
     *     the read and reaches its caller unchanged
     */
    FitsTable readTable(String extname, int extver, int extlevel);
}
