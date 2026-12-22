package demo.doodles;

import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** A doodle is 28 x 28 grey dots, a list of 784 numbers. Two doodles look alike when they are light and dark in the same places. */
final class Match {

    static final int DOTS = 784;
    static final int WORDS = DOTS / 4; // four dots in an int
    static final int BLOCK = 64;

    private Match() {
    }

    // tag::kernels[]
    /** On the GPU: one thread for every doodle in the library. */
    static void compare(KernelContext context, IntArray doodles, FloatArray drawing, FloatArray scores) {
        int i = context.globalIdx;
        // doodles lie interleaved in blocks of 64, so that 64 threads read neighbours
        scores.set(i, alike(doodles, i / BLOCK * BLOCK * WORDS + i % BLOCK, BLOCK, drawing));
    }

    /** How alike a doodle and the drawing are: 1 for the same, 0 for unrelated. The GPU and the CPU both run this method. */
    static float alike(IntArray doodles, int start, int stride, FloatArray drawing) {
        float product = 0f;
        float sum = 0f;
        float squares = 1f;
        for (int word = 0; word < WORDS; word++) {
            int dots = doodles.get(start + word * stride);
            float a = dots & 255;
            float b = dots >> 8 & 255;
            float c = dots >> 16 & 255;
            float d = dots >>> 24;
            product += a * drawing.get(4 * word) + b * drawing.get(4 * word + 1) + c * drawing.get(4 * word + 2) + d * drawing.get(4 * word + 3);
            sum += a + b + c + d;
            squares += a * a + b * b + c * c + d * d;
        }
        return product / TornadoMath.sqrt(squares - sum * sum / DOTS); // the correlation: a page full of scribbles resembles nothing
    }

    /** One thread for every block: the best of its 64. Only these go back to the CPU. */
    static void best(KernelContext context, FloatArray scores, FloatArray bestScores, IntArray bestDoodles) {
        int block = context.globalIdx;
        float best = -1f;
        int doodle = 0;
        for (int i = block * BLOCK; i < (block + 1) * BLOCK; i++) {
            float score = scores.get(i);
            if (score > best) {
                best = score;
                doodle = i;
            }
        }
        bestScores.set(block, best);
        bestDoodles.set(block, doodle);
    }
    // end::kernels[]
}
