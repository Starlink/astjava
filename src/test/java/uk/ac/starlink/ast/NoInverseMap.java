package uk.ac.starlink.ast;

/**
 * A 1-dimensional Mapping whose inverse transformation is not defined and whose forward
 * transformation doubles each value, for tests that need a Mapping defined in one direction only.
 */
final class NoInverseMap extends Mapping {

    NoInverseMap() {
        super(1, 1, true, false);
    }

    @Override
    void kernel(double[][] in, int npoint, boolean forward, double[][] out, double bad) {
        for (int p = 0; p < npoint; p++) {
            out[0][p] = isBad(in[0][p]) ? bad : 2.0 * in[0][p];
        }
    }
}
