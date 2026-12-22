package demo.doodles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ai.beestream.jitnn.Grad;
import ai.beestream.jitnn.Tensor;
import ai.beestream.jitnn.io.StateDict;
import ai.beestream.jitnn.nn.BatchNorm2d;
import ai.beestream.jitnn.nn.Conv2d;
import ai.beestream.jitnn.nn.Dropout;
import ai.beestream.jitnn.nn.Flatten;
import ai.beestream.jitnn.nn.Linear;
import ai.beestream.jitnn.nn.MaxPool2d;
import ai.beestream.jitnn.nn.Module;
import ai.beestream.jitnn.nn.ReLU;
import ai.beestream.jitnn.nn.Sequential;

/** Names a drawing: a convolutional network, built, trained and run in Java with jitNN. {@link Training} made its weights. */
final class Network implements AutoCloseable {

    private static final int SIDE = 28;

    // tag::network[]
    /** Three stages that see ever larger parts of the drawing in ever more ways, then a vote over all names. */
    static Module layers(int names) {
        return new Sequential(
                convolution(1, 64, 1), convolution(64, 64, 2), new MaxPool2d(2), // 28 x 28 dots become 14 x 14
                convolution(64, 128, 3), convolution(128, 128, 4), new MaxPool2d(2), // 7 x 7
                convolution(128, 256, 5), convolution(256, 256, 6), new MaxPool2d(2), // 3 x 3
                new Flatten(), new Dropout(0.2f, 9),
                new Linear(256 * 3 * 3, 512, 7), new ReLU(),
                new Linear(512, names, 8));
    }

    private static Module convolution(int in, int out, long seed) {
        return new Sequential(new Conv2d(in, out, 3, 1, 1, seed), new BatchNorm2d(out), new ReLU());
    }
    // end::network[]

    private final Module layers;
    /** jitNN records what a thread computes, so the network has a thread of its own. */
    private final ExecutorService gpu = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("network").daemon().factory());

    /** The trained network that comes with the program. */
    Network(int names) throws IOException {
        layers = layers(names);
        layers.train(false);
        Path file = Files.createTempFile("doodles", ".safetensors");
        try (var in = Network.class.getResourceAsStream("/doodles.safetensors")) {
            Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
            layers.loadStateDict(StateDict.load(file));
        } finally {
            Files.delete(file);
        }
        read(new byte[Match.DOTS]); // the first run compiles the layers into one GPU plan; the others replay it
    }

    /** How likely each name is for a doodle, from 0 to 1. */
    float[] read(byte[] doodle) {
        var dots = new float[Match.DOTS];
        for (int i = 0; i < dots.length; i++) {
            dots[i] = (doodle[i] & 255) / 255f;
        }
        return CompletableFuture.supplyAsync(() -> Grad.inference(() -> layers.forward(Tensor.of(dots, 1, 1, SIDE, SIDE)).softmax()).toFloatArray(), gpu).join();
    }

    @Override
    public void close() {
        CompletableFuture.runAsync(layers::close, gpu).join();
        gpu.shutdown();
    }
}
