package uk.ac.starlink.ast.demo;

/** A reason, worded for the person using the tool, that a case could not be drawn. */
public final class DrawException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message what to tell the user
     * @param cause what went wrong, or null
     */
    public DrawException(String message, Throwable cause) {
        super(message, cause);
    }
}
