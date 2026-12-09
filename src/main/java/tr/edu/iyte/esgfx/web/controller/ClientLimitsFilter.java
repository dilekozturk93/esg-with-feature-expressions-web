package tr.edu.iyte.esgfx.web.controller;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Keeps one address from taking the server for itself.
 *
 * <p>Generations run one at a time and a few wait their turn
 * ({@link GenerationRunner}); without a bound for each address, one client
 * could hold every place in that queue. An address may have a small number of
 * generations running or waiting, and a number of requests to the API in a
 * minute that is far above what the page sends. Several people behind one
 * address, as in a lecture room, share these bounds, which is why they are
 * not lower.
 *
 * <p>The address is the one the servlet container reports. Behind a reverse
 * proxy that is the client's address only when the container is told to read
 * the forwarded headers ({@code server.forward-headers-strategy}).
 */
@Component
class ClientLimitsFilter extends OncePerRequestFilter {

    /** Generations of one address that may run or wait at the same time. */
    static final int GENERATIONS_OF_AN_ADDRESS = 3;

    /**
     * Requests to the API of one address in a minute. The page sends a few for
     * each change of a selection; the check against the recorded suites
     * (scripts/compare_with_recorded_suites.py) sends about four hundred in a
     * few seconds, and has to pass.
     */
    static final int REQUESTS_OF_AN_ADDRESS_IN_A_MINUTE = 1200;

    private static final long MINUTE_MS = 60_000;

    /** Beyond this many addresses the counters of minutes that have passed are dropped. */
    private static final int ADDRESSES_KEPT = 10_000;

    private final ConcurrentHashMap<String, MinuteCount> requests = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> generations = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    @Autowired
    ClientLimitsFilter() {
        this(System::currentTimeMillis);
    }

    /** For the tests: with a clock that can be moved. */
    ClientLimitsFilter(LongSupplier clock) {
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String address = String.valueOf(request.getRemoteAddr());

        if (!withinTheMinute(address)) {
            refuse(response, "Too many requests from this address in a minute. Wait a moment and try again.");
            return;
        }
        if (!request.getRequestURI().startsWith(request.getContextPath() + "/api/generate")) {
            chain.doFilter(request, response);
            return;
        }

        AtomicInteger inFlight = generations.computeIfAbsent(address, key -> new AtomicInteger());
        if (inFlight.incrementAndGet() > GENERATIONS_OF_AN_ADDRESS) {
            inFlight.decrementAndGet();
            refuse(response, "This address already has " + GENERATIONS_OF_AN_ADDRESS
                    + " generations running or waiting. Wait for one of them to end.");
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            if (inFlight.decrementAndGet() == 0) {
                // Dropped only while still zero, so a request that has just
                // arrived keeps its count.
                generations.remove(address, inFlight);
            }
        }
    }

    private boolean withinTheMinute(String address) {
        long minute = clock.getAsLong() / MINUTE_MS;
        if (requests.size() > ADDRESSES_KEPT) {
            requests.values().removeIf(count -> count.minute != minute);
        }
        MinuteCount count = requests.compute(address, (key, current) ->
                current == null || current.minute != minute ? new MinuteCount(minute) : current);
        return count.requests.incrementAndGet() <= REQUESTS_OF_AN_ADDRESS_IN_A_MINUTE;
    }

    private static void refuse(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }

    private static final class MinuteCount {

        private final long minute;
        private final AtomicInteger requests = new AtomicInteger();

        MinuteCount(long minute) {
            this.minute = minute;
        }
    }
}
