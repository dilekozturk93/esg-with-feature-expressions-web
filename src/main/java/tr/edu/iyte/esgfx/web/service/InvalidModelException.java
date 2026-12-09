package tr.edu.iyte.esgfx.web.service;

/** An uploaded model could not be read. Reported to the caller, not logged as a fault. */
public class InvalidModelException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvalidModelException(String message) {
        super(message);
    }
}
