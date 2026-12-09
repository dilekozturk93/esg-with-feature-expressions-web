package tr.edu.iyte.esgfx.web.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;

/** The bounds one address has on the API. */
class ClientLimitsFilterTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final ClientLimitsFilter filter = new ClientLimitsFilter(now::get);

    private static MockHttpServletRequest request(String address, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr(address);
        return request;
    }

    private int statusOf(String address, String path, FilterChain chain)
            throws java.io.IOException, jakarta.servlet.ServletException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request(address, path), response, chain);
        return response.getStatus();
    }

    @Test
    void anAddressMayHaveThreeGenerationsRunningOrWaiting() throws Exception {
        int[] innermost = new int[1];
        // Each generation, while it runs, asks for one more: the fourth is refused.
        FilterChain fourth = (req, res) -> innermost[0] = statusOf("10.0.0.1", "/api/generate/all", new MockFilterChain());
        FilterChain third = (req, res) -> statusOf("10.0.0.1", "/api/generate", fourth);
        FilterChain second = (req, res) -> statusOf("10.0.0.1", "/api/generate/sampled", third);

        assertThat(statusOf("10.0.0.1", "/api/generate", second)).isEqualTo(200);
        assertThat(innermost[0]).isEqualTo(429);

        // They have all ended: the address may generate again.
        assertThat(statusOf("10.0.0.1", "/api/generate", new MockFilterChain())).isEqualTo(200);
    }

    @Test
    void theGenerationsOfOneAddressDoNotCountForAnother() throws Exception {
        int[] other = new int[1];
        FilterChain whileThreeRun = (req, res) -> other[0] = statusOf("10.0.0.2", "/api/generate", new MockFilterChain());
        FilterChain third = (req, res) -> statusOf("10.0.0.1", "/api/generate", whileThreeRun);
        FilterChain second = (req, res) -> statusOf("10.0.0.1", "/api/generate", third);

        statusOf("10.0.0.1", "/api/generate", second);

        assertThat(other[0]).isEqualTo(200);
    }

    @Test
    void anAddressHasABoundOnItsRequestsInAMinuteAndMaySendAgainInTheNext() throws Exception {
        for (int i = 0; i < ClientLimitsFilter.REQUESTS_OF_AN_ADDRESS_IN_A_MINUTE; i++) {
            assertThat(statusOf("10.0.0.3", "/api/config/validate", new MockFilterChain())).isEqualTo(200);
        }
        MockHttpServletResponse refused = new MockHttpServletResponse();
        filter.doFilter(request("10.0.0.3", "/api/config/validate"), refused, new MockFilterChain());
        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(refused.getContentAsString()).contains("Too many requests from this address");

        // Another address is not affected, and neither is the page itself.
        assertThat(statusOf("10.0.0.4", "/api/config/validate", new MockFilterChain())).isEqualTo(200);
        assertThat(statusOf("10.0.0.3", "/", new MockFilterChain())).isEqualTo(200);

        now.addAndGet(60_000);
        assertThat(statusOf("10.0.0.3", "/api/config/validate", new MockFilterChain())).isEqualTo(200);
    }
}
