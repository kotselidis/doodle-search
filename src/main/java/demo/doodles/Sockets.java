package demo.doodles;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import io.micronaut.scheduling.annotation.Scheduled;
import io.micronaut.serde.ObjectMapper;
import io.micronaut.websocket.WebSocketSession;
import io.micronaut.websocket.annotation.OnClose;
import io.micronaut.websocket.annotation.OnMessage;
import io.micronaut.websocket.annotation.OnOpen;
import io.micronaut.websocket.annotation.ServerWebSocket;

/** Two WebSockets: /search takes a drawing and answers with its lookalikes, /status tells how the searches go. */
class Sockets {

    private Sockets() {
    }

    /** One page's drawings. While a search runs, only the newest waits. */
    private static final class Pen {
        final AtomicReference<String> waiting = new AtomicReference<>();
        boolean busy;
    }

    @ServerWebSocket("/search")
    static class Search {

        private final Desk desk;
        private final ObjectMapper json;
        private final Map<String, Pen> pens = new ConcurrentHashMap<>();

        Search(Desk desk, ObjectMapper json) {
            this.desk = desk;
            this.json = json;
        }

        @OnOpen
        void open(WebSocketSession session) {
            pens.put(session.getId(), new Pen());
        }

        /** Lines apart by |, numbers by spaces: x y x y ... */
        @OnMessage(maxPayloadLength = 60_000)
        void draw(String message, WebSocketSession session) {
            Pen pen = pens.get(session.getId());
            if (pen == null) {
                return;
            }
            pen.waiting.set(message);
            synchronized (pen) {
                if (pen.busy) {
                    return;
                }
                pen.busy = true;
            }
            Thread.startVirtualThread(() -> work(pen, session));
        }

        private void work(Pen pen, WebSocketSession session) {
            while (true) {
                String message = pen.waiting.getAndSet(null);
                if (message == null) {
                    synchronized (pen) {
                        if (pen.waiting.get() == null) {
                            pen.busy = false;
                            return;
                        }
                    }
                    continue;
                }
                try {
                    var answer = desk.look(lines(message));
                    if (answer != null) {
                        session.sendSync(json.writeValueAsString(answer));
                    }
                } catch (NumberFormatException e) {
                    // not a drawing
                } catch (IOException | RuntimeException e) {
                    synchronized (pen) {
                        pen.busy = false;
                    }
                    return; // the page was closed
                }
            }
        }

        static List<float[]> lines(String message) {
            var lines = new ArrayList<float[]>();
            for (String line : message.split("\\|")) {
                String[] numbers = line.trim().split(" ");
                var points = new float[numbers.length / 2 * 2];
                for (int i = 0; i < points.length; i++) {
                    points[i] = Float.parseFloat(numbers[i]);
                }
                lines.add(points);
            }
            return lines;
        }

        @OnClose
        void close(WebSocketSession session) {
            pens.remove(session.getId());
        }
    }

    @ServerWebSocket("/status")
    static class Status {

        private final Desk desk;
        private final ObjectMapper json;
        private final Map<String, WebSocketSession> pages = new ConcurrentHashMap<>();

        Status(Desk desk, ObjectMapper json) {
            this.desk = desk;
            this.json = json;
        }

        @OnOpen
        void open(WebSocketSession session) {
            pages.put(session.getId(), session);
        }

        @OnMessage
        void message(String message) {
            // pages only listen
        }

        @OnClose
        void close(WebSocketSession session) {
            pages.remove(session.getId());
        }

        @Scheduled(fixedRate = "400ms")
        void tell() throws IOException {
            if (pages.isEmpty()) {
                return;
            }
            String status = json.writeValueAsString(desk.status());
            for (var page : pages.values()) {
                page.sendAsync(status);
            }
        }
    }
}
