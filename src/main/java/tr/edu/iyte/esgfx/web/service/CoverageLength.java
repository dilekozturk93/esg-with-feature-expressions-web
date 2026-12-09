package tr.edu.iyte.esgfx.web.service;

/**
 * The coverage criterion of a request, as the length of the event sequences
 * that have to be covered: 1 for event, 2 for event-couple, 3 for
 * event-triple and 4 for event-quadruple coverage.
 */
final class CoverageLength {

    static final int MIN = 1;
    static final int MAX = 4;

    private CoverageLength() {
    }

    static void require(int coverageLength) {
        if (coverageLength < MIN || coverageLength > MAX) {
            throw new IllegalArgumentException(
                    "coverageLength must be in [" + MIN + ", " + MAX + "], got " + coverageLength);
        }
    }
}
