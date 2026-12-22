package demo.doodles;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class SketchTest {

    @Test
    void sizeAndPlaceDoNotMatter() {
        byte[] small = Sketch.draw(List.of(new float[] {0, 0, 10, 0, 10, 10, 0, 10, 0, 0}));
        byte[] large = Sketch.draw(List.of(new float[] {300, 200, 500, 200, 500, 400, 300, 400, 300, 200}));
        assertArrayEquals(small, large);
        assertEquals(0, small[0]);
        assertEquals(0, small[14 * 28 + 14]);
        assertTrue((small[14 * 28 + 2] & 255) > 100, "the left side of the square");
    }

    @Test
    void nothingToSee() {
        assertNull(Sketch.draw(List.of()));
        assertNull(Sketch.draw(List.of(new float[] {5, 5})));
        assertNull(Sketch.draw(List.of(new float[] {Float.NaN, 5, 7, 8})));
        assertNull(Sketch.draw(List.of(new float[] {-3e38f, 0, 3e38f, 0})));
    }

    @Test
    void linesArriveAsText() {
        var lines = Sockets.Search.lines("1 2 3 4|5 6");
        assertArrayEquals(new float[] {1, 2, 3, 4}, lines.get(0));
        assertArrayEquals(new float[] {5, 6}, lines.get(1));
    }
}
