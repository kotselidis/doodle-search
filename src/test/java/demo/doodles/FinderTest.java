package demo.doodles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Searches made-up doodles on the GPU and on the CPU. Skipped on machines without an NVIDIA driver. */
class FinderTest {

    @Test
    void gpuAndCpuFindTheSame(@TempDir Path folder) throws Exception {
        assumeTrue(Files.exists(Path.of("/proc/driver/nvidia/version")));
        var random = new Random(1);
        for (String category : Files.readAllLines(Path.of("src/main/resources/categories.txt"))) {
            byte[] dots = new byte[Match.BLOCK * Match.DOTS];
            random.nextBytes(dots);
            Files.write(folder.resolve(category + ".bin"), dots);
        }
        var library = new Library(Match.BLOCK, folder.toString());
        library.open();
        try (var finder = new Finder(library)) {
            for (int wanted : new int[] {0, 63, 64, 5000, library.size() - 1}) {
                var onGpu = finder.find(library.doodle(wanted), 10, true);
                var onCpu = finder.find(library.doodle(wanted), 10, false);
                assertEquals(wanted, onGpu.getFirst().doodle());
                assertEquals(1f, onGpu.getFirst().score(), 1e-3f);
                for (int i = 0; i < 10; i++) {
                    assertEquals(onCpu.get(i).doodle(), onGpu.get(i).doodle());
                    assertEquals(onCpu.get(i).score(), onGpu.get(i).score(), 1e-4f);
                }
            }
        }
    }
}
