package com.erez.shortener.gateway;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stands in for a service: says who it is and what it received. Answers "/moved" with a redirect, "/error"
 * with a 500, "/slow" after a moment, and "/hangs" much too late.
 */
public class StubService {

    private final String name;
    private int port = 0;
    private HttpServer server;
    private final AtomicInteger requests = new AtomicInteger();
    private volatile CountDownLatch answers = new CountDownLatch(0);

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
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", this::answer);
        server.start();
    }

    void stop() {
        server.stop(0);
    }

    void hang() {
        answers = new CountDownLatch(1);
    }

    void recover() {
        answers.countDown();
    }

    int requests() {
        return requests.get();
    }

    public String url() {
        return "http://127.0.0.1:" + port;
    }

    private void answer(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        requests.incrementAndGet();
        String path = exchange.getRequestURI().getPath();
        try {
            answers.await();
            Thread.sleep(switch (path) {
                case "/slow" -> 300;
                case "/hangs" -> 60_000;
                default -> 0;
            });
        } catch (InterruptedException e) {
            return;
        }
        var request = exchange.getRequestHeaders();
        var response = exchange.getResponseHeaders();
        response.set("X-Service", name);
        response.set("X-Received", exchange.getRequestURI() + " key=" + request.getFirst("X-API-Key")
                + " referer=" + request.getFirst("Referer"));
        boolean moved = path.equals("/moved");
        if (moved) {
            response.set("Location", "https://example.com/target?a=b%7Cc");
            response.set("Cache-Control", "no-store");
        }
        int status = moved ? 302 : path.equals("/error") ? 500 : 200;
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            exchange.getResponseBody().write(body);
        }
        exchange.close();
    }
}
