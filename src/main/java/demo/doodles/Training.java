package demo.doodles;

import java.nio.file.Path;

import ai.beestream.jitnn.F;
import ai.beestream.jitnn.Grad;
import ai.beestream.jitnn.Tensor;
import ai.beestream.jitnn.data.DataLoader;
import ai.beestream.jitnn.data.Dataset;
import ai.beestream.jitnn.nn.Module;
import ai.beestream.jitnn.nn.optim.Adam;
import ai.beestream.jitnn.nn.optim.LRScheduler;

/** Trains the network on the GPU, from random weights to doodles.safetensors. Not needed to run the demo. */
final class Training {

    private static final int BATCH = 512;
    private static final int UNSEEN = 100; // of each category, to score with

    private Training() {
    }

    /** @param epochs how often to look at every doodle in the library */
    static void run(Library library, int epochs, Path result) throws Exception {
        library.open();
        Dataset doodles = dataset(library.size(), library.each(), library::doodle);
        byte[][] fresh = library.unseen(UNSEEN);
        Dataset unseen = dataset(fresh.length, UNSEEN, i -> fresh[i]);

        // tag::training[]
        Module layers = Network.layers(library.categories());
        var optimizer = Adam.adamW(layers.parameters(), 2e-3f, 0.01f);
        int steps = doodles.count() / BATCH * epochs;
        var rate = LRScheduler.warmupCosine(optimizer, Math.min(500, steps / 10), steps, 0.01f);
        System.out.printf("%,d parameters, %,d doodles, %,d steps%n", layers.parameterCount(), doodles.count(), steps);
        try (var loader = DataLoader.builder(doodles, BATCH).shuffle(42).dropLast(true).workers(12).prefetch(12).build()) {
            for (int epoch = 1; epoch <= epochs; epoch++) {
                long start = System.nanoTime();
                double sum = 0;
                for (DataLoader.Batch batch : loader.epoch(epoch)) {
                    // the first step compiles forward, backward and AdamW into one GPU plan; the others replay it
                    Tensor loss = F.crossEntropy(layers.forward(batch.x()), batch.y());
                    loss.backward();
                    optimizer.step();
                    sum += loss.item();
                    optimizer.zeroGrad();
                    rate.step();
                }
                System.out.printf("epoch %d of %d: loss %.3f, %.0f s. %s%n", epoch, epochs, sum / loader.batches(), (System.nanoTime() - start) / 1e9, score(layers, unseen));
            }
        }
        // end::training[]
        layers.train(false);
        layers.stateDict().save(result);
        System.out.println("saved " + result.toAbsolutePath());
    }

    private static String score(Module layers, Dataset doodles) {
        layers.train(false);
        int size = 500;
        int first = 0;
        int five = 0;
        int all = 0;
        try (var loader = DataLoader.builder(doodles, size).dropLast(true).build()) {
            for (DataLoader.Batch batch : loader.epoch(0)) {
                float[] scores = Grad.inference(() -> layers.forward(batch.x())).toFloatArray();
                int[] names = batch.y().toIntArray();
                int width = scores.length / size;
                for (int i = 0; i < size; i++, all++) {
                    int better = 0;
                    for (int name = 0; name < width; name++) {
                        better += scores[i * width + name] > scores[i * width + names[i]] ? 1 : 0;
                    }
                    first += better == 0 ? 1 : 0;
                    five += better < 5 ? 1 : 0;
                }
            }
        }
        layers.train(true);
        return "Of %,d doodles never seen: %.1f%% right, %.1f%% in the top five".formatted(all, 100.0 * first / all, 100.0 * five / all);
    }

    private interface Doodles {
        byte[] get(int doodle);
    }

    private static Dataset dataset(int count, int each, Doodles doodles) {
        return new Dataset() {
            @Override
            public int count() {
                return count;
            }

            @Override
            public int[] sampleShape() {
                return new int[] {1, 28, 28};
            }

            @Override
            public void batch(int batch, int size, float[] x, int[] y) {
                for (int i = 0; i < size; i++) {
                    sample(batch * size + i, x, i * Match.DOTS, y, i);
                }
            }

            @Override
            public void sample(int doodle, float[] x, int xAt, int[] y, int yAt) {
                byte[] dots = doodles.get(doodle);
                for (int i = 0; i < Match.DOTS; i++) {
                    x[xAt + i] = (dots[i] & 255) / 255f;
                }
                y[yAt] = doodle / each;
            }
        };
    }
}
