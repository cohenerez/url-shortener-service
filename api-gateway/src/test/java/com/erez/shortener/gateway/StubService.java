package com.erez.shortener.gateway;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;

/** Stands in for a service: says who it is and what it received. Answers "/moved" with a redirect. */
public class StubService {

    private final String name;
    private int port = 0;
    private HttpServer server;

    public StubService(String name) {
        this.name = name;
        start();
    }

    /** Uses the same port each time, so the gateway finds it again after a stop. */
    void start() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        port = server.getAddress().getPort();
        server.createContext("/", this::answer);
        server.start();
    }

    void stop() {
        server.stop(0);
    }

    public String url() {
        return "http://127.0.0.1:" + port;
    }

    private void answer(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        var request = exchange.getRequestHeaders();
        var response = exchange.getResponseHeaders();
        response.set("X-Service", name);
        response.set("X-Received", exchange.getRequestURI() + " key=" + request.getFirst("X-API-Key")
                + " referer=" + request.getFirst("Referer"));
        boolean moved = exchange.getRequestURI().getPath().equals("/moved");
        if (moved) {
            response.set("Location", "https://example.com/target?a=b%7Cc");
            response.set("Cache-Control", "no-store");
        }
        exchange.sendResponseHeaders(moved ? 302 : 200, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            exchange.getResponseBody().write(body);
        }
        exchange.close();
    }
}
