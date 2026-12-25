package uk.ac.starlink.ast;

/**
 * The flags that control {@link Mapping#rebinSeq}, which C combines into one {@code int} by OR-ing
 * the values of {@code AST__REBININIT}, {@code AST__REBINEND}, {@code AST__USEBAD}, {@code
 * AST__USEVAR}, {@code AST__GENVAR}, {@code AST__VARWGT}, {@code AST__DISVAR}, {@code AST__NONORM},
 * {@code AST__PARWGT} and {@code AST__CONSERVEFLUX}. Each flag is false unless set.
 */
public class RebinFlags {

    /** C's {@code AST__REBININIT} (mapping.h). */
    static final int AST__REBININIT = 128;

    /** C's {@code AST__REBINEND} (mapping.h). */
    static final int AST__REBINEND = 256;

    /** C's {@code AST__USEBAD} (mapping.h). */
    static final int AST__USEBAD = ResampleFlags.AST__USEBAD;

    /** C's {@code AST__USEVAR} (mapping.h). */
    static final int AST__USEVAR = 16;

    /** C's {@code AST__GENVAR} (mapping.h). */
    static final int AST__GENVAR = 512;

    /** C's {@code AST__VARWGT} (mapping.h). */
    static final int AST__VARWGT = 1024;

    /** C's {@code AST__DISVAR} (mapping.h). */
    static final int AST__DISVAR = 4096;

    /** C's {@code AST__NONORM} (mapping.h). */
    static final int AST__NONORM = 8192;

    /** C's {@code AST__PARWGT} (mapping.h). */
    static final int AST__PARWGT = 16384;

    /** C's {@code AST__CONSERVEFLUX} (mapping.h). */
    static final int AST__CONSERVEFLUX = ResampleFlags.AST__CONSERVEFLUX;

    private boolean rebinInit;
    private boolean rebinEnd;
    private boolean useBad;
    private boolean useVar;
    private boolean genVar;
    private boolean varWgt;
    private boolean disVar;
    private boolean noNorm;
    private boolean parWgt;
    private boolean conserveFlux;
    private double inputWeight = 1.0;

    /** Constructs a set of flags, all false, with an input weight of 1. */
    public RebinFlags() {
        // Every flag starts as false.
    }

    /**
     * Sets the RebinInit flag: whether this is the first call of a sequence, so that the output
     * arrays, the weights and the count of input pixels used are set to zero before the input is
     * added.
     *
     * @param rebinInit the flag
     */
    public void setRebinInit(boolean rebinInit) {
        this.rebinInit = rebinInit;
    }

    /**
     * Gets the RebinInit flag.
     *
     * @return the flag
     */
    public boolean getRebinInit() {
        return rebinInit;
    }

    /**
     * Sets the RebinEnd flag: whether this is the last call of a sequence, so that the sums are
     * normalised into the output values and variances once the input is added.
     *
     * @param rebinEnd the flag
     */
    public void setRebinEnd(boolean rebinEnd) {
        this.rebinEnd = rebinEnd;
    }

    /**
     * Gets the RebinEnd flag.
     *
     * @return the flag
     */
    public boolean getRebinEnd() {
        return rebinEnd;
    }

    /**
     * Sets the UseBad flag: whether input pixels whose value, or variance where it is used,
     * equals the bad value are left out.
     *
     * @param useBad the flag
     */
    public void setUseBad(boolean useBad) {
        this.useBad = useBad;
    }

    /**
     * Gets the UseBad flag.
     *
     * @return the flag
     */
    public boolean getUseBad() {
        return useBad;
    }

    /**
     * Sets the UseVar flag: whether output variances are formed from the input variances.
     *
     * @param useVar the flag
     */
    public void setUseVar(boolean useVar) {
        this.useVar = useVar;
    }

    /**
     * Gets the UseVar flag.
     *
     * @return the flag
     */
    public boolean getUseVar() {
        return useVar;
    }

    /**
     * Sets the GenVar flag: whether output variances are formed from the spread of the input
     * values that contribute to each output pixel. It is set on every call of a sequence or on
     * none, needs a weights array of twice the size, and cannot be used with UseVar or NoNorm.
     *
     * @param genVar the flag
     */
    public void setGenVar(boolean genVar) {
        this.genVar = genVar;
    }

    /**
     * Gets the GenVar flag.
     *
     * @return the flag
     */
    public boolean getGenVar() {
        return genVar;
    }

    /**
     * Sets the VarWgt flag: whether each input pixel is weighted by the reciprocal of its
     * variance. It cannot be used with NoNorm.
     *
     * @param varWgt the flag
     */
    public void setVarWgt(boolean varWgt) {
        this.varWgt = varWgt;
    }

    /**
     * Gets the VarWgt flag.
     *
     * @return the flag
     */
    public boolean getVarWgt() {
        return varWgt;
    }

    /**
     * Sets the DisVar flag: whether the variances that GenVar forms are of the distribution the
     * input values come from, rather than of their mean.
     *
     * @param disVar the flag
     */
    public void setDisVar(boolean disVar) {
        this.disVar = disVar;
    }

    /**
     * Gets the DisVar flag.
     *
     * @return the flag
     */
    public boolean getDisVar() {
        return disVar;
    }

    /**
     * Sets the NoNorm flag: whether the sums are left as they are at the end of the sequence. The
     * weights array and the count of input pixels used are not then needed.
     *
     * @param noNorm the flag
     */
    public void setNoNorm(boolean noNorm) {
        this.noNorm = noNorm;
    }

    /**
     * Gets the NoNorm flag.
     *
     * @return the flag
     */
    public boolean getNoNorm() {
        return noNorm;
    }

    /**
     * Sets the ParWgt flag: whether every input pixel of the call is given the weight that {@link
     * #setInputWeight} sets. It cannot be used with NoNorm.
     *
     * @param parWgt the flag
     */
    public void setParWgt(boolean parWgt) {
        this.parWgt = parWgt;
    }

    /**
     * Gets the ParWgt flag.
     *
     * @return the flag
     */
    public boolean getParWgt() {
        return parWgt;
    }

    /**
     * Sets the ConserveFlux flag: whether each input value is scaled by the ratio of the sizes of
     * the output and input pixels, so that the total data value in a feature is kept. It cannot
     * be used with NoNorm.
     *
     * @param conserveFlux the flag
     */
    public void setConserveFlux(boolean conserveFlux) {
        this.conserveFlux = conserveFlux;
    }

    /**
     * Gets the ConserveFlux flag.
     *
     * @return the flag
     */
    public boolean getConserveFlux() {
        return conserveFlux;
    }

    /**
     * Sets the weight given to every input pixel when the ParWgt flag is set, which C takes from
     * the front of its array of spreading parameters.
     *
     * @param inputWeight the weight, 1 unless set
     */
    public void setInputWeight(double inputWeight) {
        this.inputWeight = inputWeight;
    }

    /**
     * Gets the weight given to every input pixel when the ParWgt flag is set.
     *
     * @return the weight
     */
    public double getInputWeight() {
        return inputWeight;
    }

    /**
     * Returns the flags as C combines them: the OR of the values of the flags that are set.
     *
     * @return the combined flags
     */
    public int getFlagsInt() {
        int flags = 0;
        if (rebinInit) {
            flags |= AST__REBININIT;
        }
        if (rebinEnd) {
            flags |= AST__REBINEND;
        }
        if (useBad) {
            flags |= AST__USEBAD;
        }
        if (useVar) {
            flags |= AST__USEVAR;
        }
        if (genVar) {
            flags |= AST__GENVAR;
        }
        if (varWgt) {
            flags |= AST__VARWGT;
        }
        if (disVar) {
            flags |= AST__DISVAR;
        }
        if (noNorm) {
            flags |= AST__NONORM;
        }
        if (parWgt) {
            flags |= AST__PARWGT;
        }
        if (conserveFlux) {
            flags |= AST__CONSERVEFLUX;
        }
        return flags;
    }
}
