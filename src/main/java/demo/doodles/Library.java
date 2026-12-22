package demo.doodles;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import io.micronaut.context.annotation.Value;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Doodles that people drew for Google's Quick, Draw! game, in 345 categories. Published by Google under CC BY 4.0.
 * The first start downloads the beginning of each category's file.
 */
@Singleton
class Library {

    private static final Logger LOG = LoggerFactory.getLogger("Library");
    private static final String SOURCE = "https://storage.googleapis.com/quickdraw_dataset/full/numpy_bitmap/";
    private static final int HEADER = 80; // bytes before the first doodle

    private final List<String> categories;
    private final int each;
    private final Path folder;
    private final AtomicInteger ready = new AtomicInteger();
    private MemorySegment[] files;

    Library(@Value("${doodles.each}") int each, @Value("${doodles.folder}") String folder) throws IOException {
        this.each = Math.clamp(each, Match.BLOCK, 60_000) / Match.BLOCK * Match.BLOCK;
        this.folder = Path.of(folder);
        try (var in = Library.class.getResourceAsStream("/categories.txt")) {
            categories = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.isBlank()).toList();
        }
    }

    int size() {
        return categories.size() * each;
    }

    int categories() {
        return categories.size();
    }

    int each() {
        return each;
    }

    /** From 0 to 1 while files are fetched. */
    double progress() {
        return (double) ready.get() / categories.size();
    }

    String category(int doodle) {
        return categories.get(doodle / each);
    }

    /** The doodle as it was published: 784 grey values. */
    byte[] doodle(int doodle) {
        return files[doodle / each].asSlice((long) (doodle % each) * Match.DOTS, Match.DOTS).toArray(ValueLayout.JAVA_BYTE);
    }

    /** All doodles of a category. */
    byte[] all(int category) {
        return files[category].asSlice(0, (long) each * Match.DOTS).toArray(ValueLayout.JAVA_BYTE);
    }

    /** Fetches what is missing and maps the files. */
    void open() throws Exception {
        Files.createDirectories(folder);
        long bytes = (long) each * Match.DOTS;
        long missing = categories.stream().filter(name -> !complete(name, bytes)).count();
        if (missing > 0) {
            LOG.info("downloading {} MB of doodles to {}, once", missing * bytes / 1_000_000, folder);
        }
        try (var pool = Executors.newFixedThreadPool(12); var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build()) {
            var fetches = categories.stream().map(name -> (Callable<Void>) () -> {
                if (!complete(name, bytes)) {
                    fetch(client, name, bytes);
                }
                ready.incrementAndGet();
                return null;
            }).toList();
            for (var fetch : pool.invokeAll(fetches)) {
                fetch.get();
            }
        }
        files = new MemorySegment[categories.size()];
        for (int i = 0; i < files.length; i++) {
            try (var file = FileChannel.open(file(categories.get(i)))) {
                files[i] = file.map(FileChannel.MapMode.READ_ONLY, 0, bytes, Arena.global());
            }
        }
    }

    private Path file(String name) {
        return folder.resolve(name + ".bin");
    }

    private boolean complete(String name, long bytes) {
        try {
            return Files.exists(file(name)) && Files.size(file(name)) >= bytes;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Continues where an earlier download stopped. */
    private void fetch(HttpClient client, String name, long bytes) throws IOException, InterruptedException {
        var uri = URI.create(SOURCE + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20") + ".npy");
        for (int attempt = 1;; attempt++) {
            long have = Files.exists(file(name)) ? Files.size(file(name)) : 0;
            var request = HttpRequest.newBuilder(uri).header("Range", "bytes=" + (HEADER + have) + "-" + (HEADER + bytes - 1)).timeout(Duration.ofMinutes(5)).build();
            try {
                var response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (var body = response.body(); var out = Files.newOutputStream(file(name), StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                    if (response.statusCode() != 206) {
                        throw new IOException("HTTP " + response.statusCode() + " for " + uri);
                    }
                    body.transferTo(out);
                }
                if (complete(name, bytes)) {
                    return;
                }
                throw new IOException(uri + " ended early");
            } catch (IOException e) {
                if (attempt == 4) {
                    throw e;
                }
                Thread.sleep(1000L * attempt);
            }
        }
    }
}
