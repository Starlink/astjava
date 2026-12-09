package uk.ac.starlink.ast.internal.pal;

import uk.ac.starlink.ast.internal.erfa.Erfa;
import uk.ac.starlink.ast.internal.erfa.Pmat06;
import uk.ac.starlink.ast.internal.erfa.Rxr;
import uk.ac.starlink.ast.internal.erfa.Tr;

/**
 * Julian (FK5) precession matrix, IAU 2006: {@code palPrec}.
 *
 * <p>Ported from Rust {@code pal/prec.rs}, itself ported from PAL's {@code palPrec} ({@code
 * pal/palPrec.c}, PAL v0.9.10-9-g75017db as vendored with AST, with AST's change of commit 9000ab94
 * that always forms PB(EP1) * transpose(PB(EP0))), derived from SLALIB with permission: Copyright
 * Science and Technology Facilities Council, Rutherford Appleton Laboratory, Tim Jenness and Patrick
 * T. Wallace; GNU Lesser General Public License version 3 or later.
 */
public final class Prec {

    private Prec() {}

    /**
     * The Julian (FK5) precession matrix from Julian epoch {@code ep0} to Julian epoch {@code ep1},
     * from the IAU 2006 model.
     *
     * <p>The matrix is formed from the IAU 2006 bias-precession matrices for the two epochs, from
     * GCRS to the mean equator and equinox of each, as PB(ep1) * transpose(PB(ep0)). The frame bias
     * cancels, so the result is precession alone, and the identity matrix when the two epochs are
     * equal.
     */
    public static double[][] prec(double ep0, double ep1) {
        // Convert supplied dates to days since J2000.
        double ep0Days = (ep0 - 2000.0) * Erfa.ERFA_DJY;
        double ep1Days = (ep1 - 2000.0) * Erfa.ERFA_DJY;

        // C: palPrec. The bias-precession matrices from GCRS to the mean equator and equinox of
        // each epoch. Each includes the frame bias, which is all of the matrix at J2000.
        double[][] rmatq = Pmat06.pmat06(Erfa.ERFA_DJ00, ep0Days);
        double[][] rmatp = Pmat06.pmat06(Erfa.ERFA_DJ00, ep1Days);

        // Rotate from the mean of EP0 to GCRS (the transpose of the first matrix) and then from
        // GCRS to the mean of EP1. The frame bias cancels.
        return Rxr.rxr(rmatp, Tr.tr(rmatq));
    }
}
