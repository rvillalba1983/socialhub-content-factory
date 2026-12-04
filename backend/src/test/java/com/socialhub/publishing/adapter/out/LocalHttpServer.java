package com.socialhub.publishing.adapter.out;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Servidor HTTP de mentira en 127.0.0.1 para probar los gateways sin Spring y sin salir de la máquina: apunta lo que
 * recibe y contesta lo que diga {@link #answer}. Cada petición se atiende en su propio hilo, así que una respuesta puede
 * quedarse esperando sin bloquear a las siguientes.
 */
public final class LocalHttpServer implements AutoCloseable {

    /** Un puerto en el que no escucha nadie: la conexión se rechaza. */
    public static final String UNREACHABLE = "http://127.0.0.1:1";

    /** Lo recibido. Los nombres de las cabeceras no distinguen mayúsculas. */
    public record Request(String method, String path, @Nullable String query, Map<String, String> headers, byte[] body) {

        public @Nullable String header(String name) { return headers.get(name); }

        public String text() { return new String(body, StandardCharsets.UTF_8); }

        /** El cuerpo como formulario {@code application/x-www-form-urlencoded}, ya descodificado. */
        public Map<String, String> form() { return decode(text()); }

        /** Los parámetros de la dirección, ya descodificados. */
        public Map<String, String> params() { return decode(query == null ? "" : query); }

        private static Map<String, String> decode(String encoded) {
            Map<String, String> fields = new LinkedHashMap<>();
            if (encoded.isEmpty()) return fields;
            for (String pair : encoded.split("&")) {
                int at = pair.indexOf('=');
                fields.put(URLDecoder.decode(pair.substring(0, at), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(at + 1), StandardCharsets.UTF_8));
            }
            return fields;
        }
    }

    /** Lo que se contesta. */
    public record Reply(int status, String body, Map<String, String> headers) {
        public static Reply ok(String body) { return new Reply(200, body, Map.of()); }
        public static Reply of(int status, String body) { return new Reply(status, body, Map.of()); }
        public static Reply redirect(String location) { return new Reply(302, "", Map.of("Location", location)); }
    }

    private final HttpServer server;
    private final ExecutorService threads = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "http-de-mentira");
        thread.setDaemon(true);
        return thread;
    });
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private volatile Function<Request, Reply> answers = request -> Reply.ok("{}");

    public LocalHttpServer() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.setExecutor(threads);
        server.createContext("/", exchange -> {
            Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name, String.join(",", values)));
            Request request = new Request(exchange.getRequestMethod(), exchange.getRequestURI().getRawPath(),
                    exchange.getRequestURI().getRawQuery(), headers, exchange.getRequestBody().readAllBytes());
            requests.add(request);
            Reply reply = answers.apply(request);
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            reply.headers().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
            exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    public String url() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    public void answer(Function<Request, Reply> answers) { this.answers = answers; }

    public void answer(Reply reply) { this.answers = request -> reply; }

    public List<Request> requests() { return requests; }

    public Request only() {
        if (requests.size() != 1) throw new AssertionError("Se esperaba una sola petición y llegaron " + requests.size());
        return requests.getFirst();
    }

    @Override
    public void close() {
        server.stop(0);
        threads.shutdownNow();
    }
}
