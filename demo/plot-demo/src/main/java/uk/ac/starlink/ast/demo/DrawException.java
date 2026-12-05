package uk.ac.starlink.ast.demo;

/** A reason, worded for the person using the tool, that a case could not be drawn. */
public final class DrawException extends Exception {

    private static final long serialVersionUID = 1L;

    private final int status;

    /**
     * Creates the exception.
     *
     * @param message what to tell the user
     * @param cause what went wrong, or null
     */
    public DrawException(String message, Throwable cause) {
        this(message, cause, 0);
    }

    /**
     * Creates the exception with an AST status.
     *
     * @param message what to tell the user
     * @param cause what went wrong, or null
     * @param status the AST status the failure corresponds to, or 0 for none
     */
    public DrawException(String message, Throwable cause, int status) {
        super(message, cause);
        this.status = status;
    }

    /** Returns the AST status the failure corresponds to, or 0 for none. */
    public int status() {
        return status;
    }
}
