package demo.doodles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Reads drawings with the network that comes with the program. Skipped on machines without an NVIDIA driver. */
class NetworkTest {

    private static final List<float[]> STAR = List.of(new float[] {50, 10, 74, 86, 10, 38, 90, 38, 26, 86, 50, 10});
    private static final List<float[]> HOUSE = List.of(new float[] {20, 45, 20, 90, 80, 90, 80, 45, 20, 45, 50, 15, 80, 45}, new float[] {43, 90, 43, 65, 57, 65, 57, 90});

    @Test
    void namesSimpleDrawings() throws Exception {
        assumeTrue(Files.exists(Path.of("/proc/driver/nvidia/version")));
        List<String> names = Files.readAllLines(Path.of("src/main/resources/categories.txt"));
        try (var network = new Network(names.size())) {
            assertEquals("star", names.get(best(network.read(Sketch.draw(STAR)))));
            assertEquals("house", names.get(best(network.read(Sketch.draw(HOUSE)))));
        }
    }

    private static int best(float[] likely) {
        int best = 0;
        float sum = 0;
        for (int i = 0; i < likely.length; i++) {
            best = likely[i] > likely[best] ? i : best;
            sum += likely[i];
        }
        assertEquals(1f, sum, 1e-3f);
        assertTrue(likely[best] > 0.5f);
        return best;
    }
}
