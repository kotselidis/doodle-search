package demo.doodles;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.util.List;

/** Turns the lines someone drew into a doodle like those in the library: centred, 28 x 28 dots. */
final class Sketch {

    private static final int SIDE = 28;
    private static final int FINE = 4; // draw larger, then shrink

    private Sketch() {
    }

    /** @param lines each line as x, y, x, y, ... in any unit. Null when there is nothing to see */
    static byte[] draw(List<float[]> lines) {
        float left = Float.MAX_VALUE;
        float right = -Float.MAX_VALUE;
        float top = Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        for (float[] line : lines) {
            for (int i = 0; i + 1 < line.length; i += 2) {
                left = Math.min(left, line[i]);
                right = Math.max(right, line[i]);
                top = Math.min(top, line[i + 1]);
                bottom = Math.max(bottom, line[i + 1]);
            }
        }
        float size = Math.max(right - left, bottom - top);
        if (!(size > 0) || !Float.isFinite(size)) {
            return null;
        }
        // the library's own recipe: 255 units across, lines 16 wide, a margin of 24
        float scale = 255f / size;
        var image = new BufferedImage(SIDE * FINE, SIDE * FINE, BufferedImage.TYPE_BYTE_GRAY);
        var pen = image.createGraphics();
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        pen.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        pen.scale(SIDE * FINE / 304.0, SIDE * FINE / 304.0);
        pen.translate(152, 152);
        pen.scale(scale, scale);
        pen.translate(-(left + right) / 2, -(top + bottom) / 2);
        pen.setColor(Color.WHITE);
        pen.setStroke(new BasicStroke(16 / scale, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (float[] line : lines) {
            if (line.length >= 2) {
                var path = new Path2D.Float();
                path.moveTo(line[0], line[1]);
                path.lineTo(line[0], line[1]);
                for (int i = 2; i + 1 < line.length; i += 2) {
                    path.lineTo(line[i], line[i + 1]);
                }
                pen.draw(path);
            }
        }
        pen.dispose();
        byte[] fine = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
        var doodle = new byte[Match.DOTS];
        for (int y = 0; y < SIDE; y++) {
            for (int x = 0; x < SIDE; x++) {
                int sum = 0;
                for (int i = 0; i < FINE * FINE; i++) {
                    sum += fine[(y * FINE + i / FINE) * SIDE * FINE + x * FINE + i % FINE] & 255;
                }
                doodle[y * SIDE + x] = (byte) (sum / (FINE * FINE));
            }
        }
        return doodle;
    }

    /** Softens a doodle, so that lines need not match to the dot. */
    static void soften(byte[] from, int at, byte[] to) {
        for (int y = 0; y < SIDE; y++) {
            for (int x = 0; x < SIDE; x++) {
                int sum = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (x + dx >= 0 && x + dx < SIDE && y + dy >= 0 && y + dy < SIDE) {
                            sum += (2 - Math.abs(dx)) * (2 - Math.abs(dy)) * (from[at + (y + dy) * SIDE + x + dx] & 255);
                        }
                    }
                }
                to[y * SIDE + x] = (byte) (sum / 16);
            }
        }
    }
}
