package demo.doodles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import io.micronaut.context.annotation.Value;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.core.version.VersionUtils;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Put;
import io.micronaut.runtime.event.annotation.EventListener;
import io.micronaut.runtime.server.event.ServerStartupEvent;
import io.micronaut.serde.annotation.Serdeable;
import org.slf4j.LoggerFactory;

@Controller("/api")
class DoodleApi {

    /** Whatever is present changes. */
    @Serdeable
    record Controls(@Nullable Boolean gpu) {
    }

    @Serdeable
    record Server(String name, String version, int java, long pid, long startMillis) {
    }

    private final Desk desk;
    private final int port;
    private volatile long startMillis;

    DoodleApi(Desk desk, @Value("${micronaut.server.port}") int port) {
        this.desk = desk;
        this.port = port;
    }

    @EventListener
    void started(ServerStartupEvent event) {
        startMillis = System.currentTimeMillis() - Main.LAUNCHED;
        var log = LoggerFactory.getLogger("Micronaut");
        log.info("Micronaut {} is running on Java {}, started in {} ms", VersionUtils.getMicronautVersion(), Runtime.version().feature(), startMillis);
        log.info("open http://localhost:{}", port);
    }

    @Get("/info")
    Server info() {
        return new Server("Micronaut", VersionUtils.getMicronautVersion(), Runtime.version().feature(), ProcessHandle.current().pid(), startMillis);
    }

    @Get("/status")
    Desk.Status status() {
        return desk.status();
    }

    @Put("/controls")
    void control(@Body Controls controls) {
        if (controls.gpu != null) {
            desk.useGpu(controls.gpu);
        }
    }

    /** The kernels, as written and as TornadoVM compiled them, and the network. */
    @Get("/kernel")
    Map<String, String> kernel() throws IOException {
        return Map.of("java", source("Match", "kernels"), "cuda", desk.cuda(), "network", source("Network", "network"));
    }

    /** The part of a source file between two marks. */
    private static String source(String file, String part) throws IOException {
        try (var in = DoodleApi.class.getResourceAsStream("/kernel/" + file + ".java")) {
            String source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            source = source.substring(source.indexOf('\n', source.indexOf("// tag::" + part)) + 1, source.indexOf("// end::" + part));
            return source.stripTrailing().stripIndent();
        }
    }
}
