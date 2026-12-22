package demo.doodles;

import java.lang.foreign.ValueLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;
import uk.ac.manchester.tornado.tc.codegen.CEmitter;
import uk.ac.manchester.tornado.tc.ir.Function;
import uk.ac.manchester.tornado.tc.runtime.TcTrace;

/** Compares a drawing with every doodle, on the GPU or on all threads of the CPU. No index, no shortcut. One search at a time. */
final class Finder implements AutoCloseable {

    record Found(int doodle, float score) {
    }

    private final int size;
    private final IntArray forGpu; // interleaved in blocks of 64
    private final IntArray forCpu; // one doodle after the other
    private final FloatArray drawing = new FloatArray(Match.DOTS);
    private final FloatArray scores;
    private final FloatArray bestScores;
    private final IntArray bestDoodles;
    private final TornadoExecutionPlan plan;
    /** TornadoVM keeps state for each thread that calls it, so all searches run on this one. */
    private final ExecutorService gpu = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("gpu").daemon().factory());
    private final StringBuilder cuda = new StringBuilder();

    Finder(Library library) {
        size = library.size();
        int blocks = size / Match.BLOCK;
        forGpu = new IntArray(size * Match.WORDS);
        forCpu = new IntArray(size * Match.WORDS);
        scores = new FloatArray(size);
        bestScores = new FloatArray(blocks);
        bestDoodles = new IntArray(blocks);
        IntStream.range(0, library.categories()).parallel().forEach(category -> {
            byte[] from = library.all(category);
            var soft = new byte[Match.DOTS];
            for (int i = 0; i < library.each(); i++) {
                Sketch.soften(from, i * Match.DOTS, soft);
                int doodle = category * library.each() + i;
                for (int word = 0; word < Match.WORDS; word++) {
                    int dots = soft[4 * word] & 255 | (soft[4 * word + 1] & 255) << 8 | (soft[4 * word + 2] & 255) << 16 | soft[4 * word + 3] << 24;
                    forCpu.set(doodle * Match.WORDS + word, dots);
                    forGpu.set(doodle / Match.BLOCK * Match.BLOCK * Match.WORDS + word * Match.BLOCK + doodle % Match.BLOCK, dots);
                }
            }
        });

        // tag::host[]
        var context = new KernelContext();
        var graph = new TaskGraph("search")
                .transferToDevice(DataTransferMode.FIRST_EXECUTION, forGpu, scores) // the library stays on the GPU
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, drawing)
                .task("compare", Match::compare, context, forGpu, drawing, scores)
                .task("best", Match::best, context, scores, bestScores, bestDoodles)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, bestScores, bestDoodles);
        // end::host[]
        var perDoodle = new WorkerGrid1D(size);
        perDoodle.setLocalWork(Match.BLOCK, 1, 1);
        var perBlock = new WorkerGrid1D(blocks);
        perBlock.setLocalWork(1, 1, 1);
        var grids = new GridScheduler("search.compare", perDoodle);
        grids.addWorkerGrid("search.best", perBlock);
        plan = new TornadoExecutionPlan(graph.snapshot()).withGridScheduler(grids);
        drawing.init(1f);
        onGpuThread(() -> TcTrace.with(new GeneratedCode(), () -> plan.execute()));
    }

    String cuda() {
        return cuda.toString();
    }

    /** The doodles most like this one, best first; at most one from each block of 64. */
    synchronized List<Found> find(byte[] doodle, int most, boolean onGpu) {
        var soft = new byte[Match.DOTS];
        Sketch.soften(doodle, 0, soft);
        double sum = 0;
        double squares = 1;
        for (byte dot : soft) {
            sum += dot & 255;
            squares += (dot & 255) * (dot & 255);
        }
        double mean = sum / Match.DOTS;
        double length = Math.sqrt(squares - sum * mean);
        for (int i = 0; i < Match.DOTS; i++) { // around zero and of length one
            drawing.set(i, (float) (((soft[i] & 255) - mean) / length));
        }
        if (onGpu) {
            onGpuThread(plan::execute);
        } else {
            IntStream.range(0, bestScores.getSize()).parallel().forEach(this::searchBlock);
        }
        return top(most);
    }

    private void onGpuThread(Runnable work) {
        CompletableFuture.runAsync(work, gpu).join();
    }

    private void searchBlock(int block) {
        float best = -1;
        int found = 0;
        for (int i = block * Match.BLOCK; i < (block + 1) * Match.BLOCK; i++) {
            float score = Match.alike(forCpu, i * Match.WORDS, 1, drawing);
            if (score > best) {
                best = score;
                found = i;
            }
        }
        bestScores.set(block, best);
        bestDoodles.set(block, found);
    }

    private List<Found> top(int most) {
        var from = bestScores.getSegment();
        var top = new ArrayList<Found>(most + 1);
        float least = -1;
        for (int i = 0; i < bestScores.getSize(); i++) {
            float score = from.getAtIndex(ValueLayout.JAVA_FLOAT, i);
            if (score > least) {
                top.add(new Found(bestDoodles.get(i), score));
                if (top.size() == 4 * most) {
                    top.sort(Comparator.comparingDouble(found -> -found.score));
                    top.subList(most, top.size()).clear();
                    least = top.getLast().score;
                }
            }
        }
        top.sort(Comparator.comparingDouble(found -> -found.score));
        return List.copyOf(top.subList(0, Math.min(most, top.size())));
    }

    @Override
    public synchronized void close() {
        onGpuThread(() -> {
            try {
                plan.close();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        gpu.shutdown();
    }

    /** Listens to TornadoVM's compiler for the CUDA C++ it writes. */
    private final class GeneratedCode implements TcTrace {

        @Override
        public void ir(String stage, String pass, boolean changed, long nanos, Function function) {
            // only the final source is shown
        }

        @Override
        public void emitted(Function function, CEmitter.Result result) {
            cuda.append(result.source()).append('\n');
        }
    }
}
