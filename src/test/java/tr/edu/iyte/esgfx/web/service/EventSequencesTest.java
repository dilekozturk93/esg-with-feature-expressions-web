package tr.edu.iyte.esgfx.web.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Sequences are reported as the events a tester executes, at every coverage
 * criterion.
 */
class EventSequencesTest {

    private final SplModelResolver resolver = new SplModelResolver(new EsgFxModelLoader(new UvlConverter()));

    @Test
    void aSequenceOfSingleEventsIsItself() {
        assertThat(EventSequences.eventsOf("pay change soda")).containsExactly("pay", "change", "soda");
        assertThat(EventSequences.eventsOf(List.of())).isEmpty();
    }

    @Test
    void theNumberThatTellsRepeatedEventNamesApartIsDropped() {
        assertThat(EventSequences.eventsOf("open take_7 close take_12")).containsExactly("open", "take", "close", "take");
    }

    @Test
    void overlappingTuplesAreUnfoldedToTheEventsExecuted() {
        // Couples: three steps, four events.
        assertThat(EventSequences.eventsOf("pay:change change:soda soda:serveSoda"))
                .containsExactly("pay", "change", "soda", "serveSoda");
        // Triples: two steps, four events.
        assertThat(EventSequences.eventsOf("pay:change:soda change:soda:serveSoda_3"))
                .containsExactly("pay", "change", "soda", "serveSoda");
        // One tuple alone is its own events.
        assertThat(EventSequences.eventsOf("pay:change:soda")).containsExactly("pay", "change", "soda");
    }

    @Test
    void tuplesThatDoNotOverlapAreKeptWhole() {
        assertThat(EventSequences.eventsOf("pay:change tea:serveTea")).containsExactly("pay", "change", "tea", "serveTea");
    }

    @Test
    void theEventCountIsThatOfTheEventsAtEveryCriterion() throws Exception {
        AllProductsTestGenerator generator = new AllProductsTestGenerator(resolver);
        // Sequences and events of every product of the Elevator, as in the
        // results of 7 December 2026 (results/suite-sizes-2026-12-07.csv).
        int[][] expected = {{168, 494}, {651, 1994}, {2063, 6507}, {3780, 13414}};

        for (int length = 1; length <= 4; length++) {
            List<TestGenerationResult> products = generator.generate(new ModelSource("El", null, null), length);

            int sequences = products.stream().mapToInt(TestGenerationResult::sequenceCount).sum();
            int events = products.stream().mapToInt(TestGenerationResult::eventCount).sum();
            assertThat(new int[] {sequences, events}).as("coverage length " + length).isEqualTo(expected[length - 1]);

            for (TestGenerationResult product : products) {
                assertThat(product.eventSequences()).hasSameSizeAs(product.testSequences());
                assertThat(product.eventSequences()).allSatisfy(events1 ->
                        assertThat(events1).noneMatch(event -> event.contains(":")));
                if (length <= 2) {
                    // One event per step: the engine's count is the event count.
                    assertThat(product.eventCount()).isEqualTo(product.totalEventCount());
                } else {
                    assertThat(product.eventCount()).isGreaterThan(product.totalEventCount());
                }
            }
        }
    }
}
