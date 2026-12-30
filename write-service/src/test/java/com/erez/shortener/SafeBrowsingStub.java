package com.erez.shortener;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Stands in for Google. Knows one dangerous website, and fails, hangs or refuses the question for others. */
public class SafeBrowsingStub {

    public static final String DANGEROUS = "https://malware.example/";
    public static final String FAILS = "https://fails.example/";
    public static final String HANGS = "https://hangs.example/";
    public static final String REFUSED = "https://refused.example/";

    public record Request(String address, String apiKey) {}

    /** While true, it fails for every website. */
    public volatile boolean down;

    public final List<Request> requests = new CopyOnWriteArrayList<>();
    private final HttpServer server;

    SafeBrowsingStub() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/v5/urls:search", this::answer);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void answer(HttpExchange exchange) throws IOException {
        String query = exchange.getRequestURI().getQuery();
        requests.add(new Request(
                exchange.getRequestURI().toString(), exchange.getRequestHeaders().getFirst("X-Goog-Api-Key")));
        if (query.contains(HANGS)) {
            return;
        }
        String threat = query.contains(DANGEROUS)
                ? "\"threats\": [{\"url\": \"malware.example/\", \"threatTypes\": [\"MALWARE\"]}], " : "";
        boolean wrongKey = !"test-key".equals(exchange.getRequestHeaders().getFirst("X-Goog-Api-Key"));
        byte[] body = (wrongKey ? "{\"error\": {\"details\": [{\"reason\": \"API_KEY_INVALID\"}]}}"
                : "{" + threat + "\"cacheDuration\": \"300s\"}").getBytes();
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(
                down || query.contains(FAILS) ? 500 : wrongKey || query.contains(REFUSED) ? 400 : 200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
