package tr.edu.iyte.esgfx.web.service;

import java.math.BigInteger;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import tr.edu.iyte.esgfx.api.GanakCounter;
import tr.edu.iyte.esgfx.api.LoadedSplModel;
import tr.edu.iyte.esgfx.api.ProductCounter;
import tr.edu.iyte.esgfx.api.SingleProductTestGenerationAPI;

/**
 * How many products a model has, by the best means this server has.
 *
 * <p>With Ganak installed the count is exact whatever the size of the line,
 * because a model counter does not list what it counts. Without it the
 * products are walked one by one, which is exact for the small lines and has
 * to be cut short on the large ones. Ganak is an external program, so its
 * presence is probed rather than assumed, and a count it fails to give is
 * taken by walking instead: counting never fails for want of the tool.
 */
@Service
public class ProductCounts {

    /** Walking stops here when the count is only wanted for display. */
    public static final long DISPLAY_CAP = 5000;

    private static final Logger LOG = LoggerFactory.getLogger(ProductCounts.class);

    private final List<String> ganakCommand;
    private Boolean ganakAvailable;

    public ProductCounts(@Value("${esgfx.ganak.command}") List<String> ganakCommand) {
        this.ganakCommand = ganakCommand;
    }

    /**
     * @param count the number of products, or the cap when {@code capped}
     * @param capped whether walking was cut short, so that there are more than {@code count}
     */
    public record Count(BigInteger count, boolean capped) {
    }

    /** Probing starts a process, so the answer is settled once rather than per request. */
    public synchronized boolean isGanakAvailable() {
        if (ganakAvailable == null) {
            try {
                ganakAvailable = new GanakCounter(ganakCommand).isAvailable();
            } catch (RuntimeException e) {
                LOG.debug("Ganak could not be probed with {}", ganakCommand, e);
                ganakAvailable = Boolean.FALSE;
            }
            LOG.info("Ganak ({}) is {}", String.join(" ", ganakCommand),
                    ganakAvailable ? "available: products are counted exactly"
                            : "not available: products are counted by walking them, up to " + DISPLAY_CAP);
        }
        return ganakAvailable;
    }

    /** The count to show next to a model: exact with Ganak, otherwise exact up to the cap. */
    public Count forDisplay(LoadedSplModel model) throws Exception {
        BigInteger exact = byGanak(model);
        if (exact != null) {
            return new Count(exact, false);
        }
        long walked = SingleProductTestGenerationAPI.countValidConfigurations(model, DISPLAY_CAP + 1);
        boolean capped = walked > DISPLAY_CAP;
        return new Count(BigInteger.valueOf(capped ? DISPLAY_CAP : walked), capped);
    }

    /** An exact counter for the enumeration sampler, which draws positions out of the count. */
    public ProductCounter exactCounter() {
        return model -> {
            BigInteger exact = byGanak(model);
            return exact != null ? exact : ProductCounter.BY_ENUMERATION.count(model);
        };
    }

    private BigInteger byGanak(LoadedSplModel model) throws InterruptedException {
        if (!isGanakAvailable()) {
            return null;
        }
        try {
            return new GanakCounter(ganakCommand).count(model);
        } catch (InterruptedException e) {
            throw e;
        } catch (Exception e) {
            LOG.warn("Ganak failed on a model; its products are counted by walking them instead", e);
            return null;
        }
    }
}
