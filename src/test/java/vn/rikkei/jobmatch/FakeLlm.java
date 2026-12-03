package vn.rikkei.jobmatch;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Máy chủ HTTP giả lập OpenAI Chat Completions chạy cục bộ phục vụ kiểm thử. */
public class FakeLlm {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HttpServer server;
    private final ExecutorService executor;
    private final Queue<QueuedResponse> queue = new ConcurrentLinkedQueue<>();
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private final AtomicInteger callCount = new AtomicInteger();

    public FakeLlm() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.executor = Executors.newCachedThreadPool();
        this.server.setExecutor(this.executor);
        this.server.createContext("/", this::handle);
        this.server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void reset() {
        queue.clear();
        requests.clear();
        callCount.set(0);
    }

    public void stop() {
        server.stop(0);
        executor.shutdownNow();
    }

    public void enqueueChatContent(String content) {
        try {
            String body = MAPPER.writeValueAsString(Map.of(
                    "id", "chatcmpl-fake",
                    "choices", List.of(Map.of(
                            "index", 0,
                            "message", Map.of("role", "assistant", "content", content)
                    ))
            ));
            enqueue(200, body);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    public void enqueue(int status, String body) {
        enqueue(status, body, 0L, Map.of());
    }

    public void enqueue(int status, String body, long delayMillis, Map<String, String> headers) {
        queue.add(new QueuedResponse(status, body == null ? "" : body, delayMillis,
                headers == null ? Map.of() : Map.copyOf(headers)));
    }

    public int getCallCount() {
        return callCount.get();
    }

    public List<RecordedRequest> getRequests() {
        return List.copyOf(requests);
    }

    public RecordedRequest getLastRequest() {
        if (requests.isEmpty()) {
            return null;
        }
        return requests.get(requests.size() - 1);
    }

    private void handle(HttpExchange exchange) {
        try {
            String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Headers copiedHeaders = new Headers();
            copiedHeaders.putAll(exchange.getRequestHeaders());
            requests.add(new RecordedRequest(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getRawPath(),
                    copiedHeaders,
                    requestBody
            ));
            callCount.incrementAndGet();

            QueuedResponse next = queue.poll();
            if (next == null) {
                send(exchange, 500, "{\"error\":\"No queued fake response\"}", Map.of());
                return;
            }
            if (next.delayMillis() > 0) {
                try {
                    Thread.sleep(next.delayMillis());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            send(exchange, next.status(), next.body(), next.headers());
        } catch (IOException ignored) {
            // Bỏ qua lỗi ghi stream khi client đã chủ động đóng kết nối do timeout
        } finally {
            exchange.close();
        }
    }

    private void send(HttpExchange exchange, int status, String body, Map<String, String> headers)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            exchange.getResponseHeaders().set(entry.getKey(), entry.getValue());
        }
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    public record QueuedResponse(int status, String body, long delayMillis, Map<String, String> headers) {
    }

    public record RecordedRequest(String method, String path, Headers headers, String body) {
    }
}
