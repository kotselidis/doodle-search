package demo.doodles;

import java.util.Map;

import io.micronaut.runtime.Micronaut;

public class Main {

    static final long LAUNCHED = System.currentTimeMillis();

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");
        System.setProperty("tornado.device.memory", System.getenv().getOrDefault("GPU_MEMORY", "6GB"));
        String folder = System.getenv().getOrDefault("DOODLES_FOLDER", System.getProperty("user.home") + "/.cache/doodle-search");
        Micronaut.build(args).mainClass(Main.class).banner(false).properties(Map.of("doodles.folder", folder)).start();
    }
}
