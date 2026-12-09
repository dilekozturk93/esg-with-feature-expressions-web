package tr.edu.iyte.esgfx.web.service;

import java.util.List;
import java.util.Map;

import tr.edu.iyte.esgfx.api.SingleProductTestResult;

/**
 * The test suite of one product, as it is answered to the page.
 *
 * @param splShortName the short name of a built-in model, or {@code Uploaded}
 * @param testSequences the sequences as the engine gives them: one event per
 *        step at event and event-couple coverage, one tuple of events per step
 *        at event-triple and event-quadruple coverage; the page needs these to
 *        find the vertices on the graph
 * @param totalEventCount the number of steps of {@code testSequences}, which
 *        at event-triple and event-quadruple coverage is a number of tuples
 * @param eventSequences the same sequences as the events a tester executes
 * @param eventCount the number of events of {@code eventSequences}; this is
 *        the count the page, the exported file and the measurements report
 */
public record TestGenerationResult(
        String splShortName,
        int productId,
        Map<String, Boolean> featureSelection,
        int coverageLength,
        String coverageType,
        double coveragePercentage,
        List<List<String>> testSequences,
        int sequenceCount,
        int totalEventCount,
        long generationTimeMs,
        List<List<String>> eventSequences,
        int eventCount) {

    /** The engine's result for one product, under the name of the model it came from. */
    static TestGenerationResult from(String modelName, SingleProductTestResult result) {
        return from(modelName, result, result.getSelection());
    }

    static TestGenerationResult from(String modelName, SingleProductTestResult result,
            Map<String, Boolean> selection) {
        List<List<String>> sequences = result.getTestSequencesAsEventNames();
        List<List<String>> eventSequences = EventSequences.eventsOfAll(sequences);
        int eventCount = 0;
        for (List<String> events : eventSequences) {
            eventCount += events.size();
        }
        return new TestGenerationResult(
                modelName,
                result.getProductId(),
                selection,
                result.getCoverageLength(),
                result.getCoverageType(),
                result.getCoveragePercentage(),
                sequences,
                result.getSequenceCount(),
                result.getTotalEventCount(),
                result.getGenerationTimeMs(),
                eventSequences,
                eventCount);
    }
}
