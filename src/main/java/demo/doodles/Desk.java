package demo.doodles;

import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import io.micronaut.context.event.ApplicationEventListener;
import io.micronaut.runtime.server.event.ServerStartupEvent;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Takes drawings, lets the network name them and the finder look for similar ones. */
@Singleton
class Desk implements ApplicationEventListener<ServerStartupEvent> {

    private static final Logger LOG = LoggerFactory.getLogger("Desk");
    static final int SHOWN = 24;
    private static final int VOTERS = 60;

    /** @param share how likely the network finds this name, from 0 to 1 */
    @Serdeable
    record Guess(String name, double share) {
    }

    /** @param dots the doodle, 784 grey values in base64 */
    @Serdeable
    record Lookalike(String name, String dots) {
    }

    /** @param closest the name that most of the lookalikes carry */
    @Serdeable
    record Answer(List<Guess> guesses, String closest, List<Lookalike> lookalikes) {
    }

    /** @param gpuMillis,cpuMillis for one search. 0: not measured yet
     *  @param networkMillis for one drawing, always on the GPU */
    @Serdeable
    record Status(boolean ready, String problem, double progress, int doodles, boolean onGpu, double gpuMillis, double cpuMillis, double networkMillis, int cores, long searches, double perSecond) {
    }

    private final Library library;
    private volatile Finder finder;
    private Network network;
    private volatile String problem = "";
    private volatile boolean gpu = true;
    private volatile double gpuMillis;
    private volatile double cpuMillis;
    private volatile double networkMillis;
    private final ArrayDeque<Long> recent = new ArrayDeque<>();
    private long searches;

    Desk(Library library) {
        this.library = library;
    }

    @Override
    public void onApplicationEvent(ServerStartupEvent event) {
        Thread.ofPlatform().name("library").daemon().start(() -> {
            try {
                library.open();
                network = new Network(library.categories());
                long start = System.nanoTime();
                finder = new Finder(library); // from here on drawings are answered
                LOG.info("{} doodles are on the GPU after {} ms", "%,d".formatted(library.size()), (System.nanoTime() - start) / 1_000_000);
            } catch (Throwable e) { // TornadoVM reports a missing GPU as an Error
                LOG.error("no search", e);
                problem = String.valueOf(e.getMessage());
            }
        });
    }

    void useGpu(boolean gpu) {
        this.gpu = gpu;
        LOG.info("searches now run on the {}", gpu ? "GPU" : "CPU, all threads");
    }

    String cuda() {
        return finder == null ? "" : finder.cuda();
    }

    /** Null while the library loads, or when there is nothing to see in the drawing. */
    Answer look(List<float[]> lines) {
        byte[] doodle = Sketch.draw(lines);
        Finder now = finder;
        if (doodle == null || now == null) {
            return null;
        }
        boolean onGpu = gpu;
        List<Finder.Found> found;
        float[] likely;
        synchronized (this) { // the GPU answers one after the other, and the clock measures one search only
            long start = System.nanoTime();
            found = now.find(doodle, VOTERS, onGpu);
            long end = System.nanoTime();
            double millis = (end - start) / 1e6;
            if (onGpu) {
                gpuMillis = smooth(gpuMillis, millis);
            } else {
                cpuMillis = smooth(cpuMillis, millis);
            }
            likely = network.read(doodle);
            networkMillis = smooth(networkMillis, (System.nanoTime() - end) / 1e6);
            searches++;
            recent.addLast(end);
        }
        var lookalikes = found.stream().limit(SHOWN).map(match -> new Lookalike(library.category(match.doodle()), base64(library.doodle(match.doodle())))).toList();
        return new Answer(guesses(likely), vote(found), lookalikes);
    }

    private List<Guess> guesses(float[] likely) {
        return IntStream.range(0, likely.length).boxed().sorted(Comparator.comparingDouble(name -> -likely[name])).limit(5)
                .map(name -> new Guess(library.name(name), likely[name])).toList();
    }

    /** Every lookalike votes for its own name; closer ones count more. */
    private String vote(List<Finder.Found> found) {
        Map<String, Double> votes = new HashMap<>();
        for (var match : found) {
            votes.merge(library.category(match.doodle()), Math.pow(Math.max(0, match.score()), 8), Double::sum);
        }
        return Collections.max(votes.entrySet(), Map.Entry.comparingByValue()).getKey();
    }

    synchronized Status status() {
        long now = System.nanoTime();
        while (!recent.isEmpty() && now - recent.peekFirst() > 2_000_000_000L) {
            recent.removeFirst();
        }
        return new Status(finder != null, problem, library.progress(), library.size(), gpu, gpuMillis, cpuMillis, networkMillis, Runtime.getRuntime().availableProcessors(), searches, recent.size() / 2.0);
    }

    private static double smooth(double average, double sample) {
        return average == 0 ? sample : average + 0.2 * (sample - average);
    }

    private static String base64(byte[] dots) {
        return Base64.getEncoder().encodeToString(dots);
    }

    @PreDestroy
    void close() {
        if (finder != null) {
            finder.close();
            network.close();
        }
    }
}
