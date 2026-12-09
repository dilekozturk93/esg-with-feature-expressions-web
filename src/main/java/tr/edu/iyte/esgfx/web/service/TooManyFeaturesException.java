package tr.edu.iyte.esgfx.web.service;

/**
 * All-products was asked for a model too large to answer in one response. The
 * bound is on the number of features that label an event, since the number of
 * products grows with it.
 */
public class TooManyFeaturesException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int featureCount;
    private final int limit;

    public TooManyFeaturesException(String message, int featureCount, int limit) {
        super(message);
        this.featureCount = featureCount;
        this.limit = limit;
    }

    public int getFeatureCount() {
        return featureCount;
    }

    public int getLimit() {
        return limit;
    }
}
