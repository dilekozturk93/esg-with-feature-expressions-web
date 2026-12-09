package tr.edu.iyte.esgfx.web.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Test sequences as the events a tester executes.
 *
 * <p>At event and event-couple coverage the engine's sequence has one event
 * per step. At event-triple and event-quadruple coverage it is a walk over
 * tuples of events ({@code pay:change}, {@code change:soda}), in which
 * consecutive tuples share all but one event; the executed sequence is the
 * first tuple followed by the last event of every tuple after it. The engine
 * also numbers a repeated event name ({@code take_7}); the number tells two
 * vertices apart and is not part of the event.
 */
public final class EventSequences {

    private static final Pattern VERTEX_SUFFIX = Pattern.compile("_\\d+$");

    private EventSequences() {
    }

    /** The events of one sequence of the engine, in the order they are executed. */
    public static List<String> eventsOf(List<String> sequence) {
        List<String> events = new ArrayList<>();
        List<String> previous = null;
        for (String token : sequence) {
            List<String> tuple = new ArrayList<>();
            for (String part : token.split(":", -1)) {
                tuple.add(VERTEX_SUFFIX.matcher(part).replaceFirst(""));
            }
            boolean overlaps = previous != null && tuple.size() > 1
                    && previous.subList(1, previous.size()).equals(tuple.subList(0, tuple.size() - 1));
            if (overlaps) {
                events.add(tuple.get(tuple.size() - 1));
            } else {
                events.addAll(tuple);
            }
            previous = tuple;
        }
        return events;
    }

    public static List<List<String>> eventsOfAll(List<List<String>> sequences) {
        List<List<String>> all = new ArrayList<>(sequences.size());
        for (List<String> sequence : sequences) {
            all.add(eventsOf(sequence));
        }
        return all;
    }

    /** For the tests: a sequence written with spaces between its steps. */
    static List<String> eventsOf(String sequence) {
        return eventsOf(Arrays.asList(sequence.trim().split("\\s+")));
    }
}
