package nico.syncy.util;

import com.google.gson.JsonElement;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public final class HttpJsonUtil {

    private HttpJsonUtil() {}

    public static void sendJson(HttpExchange exchange, int statusCode, JsonElement json)
            throws IOException {

        byte[] body = json.toString().getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type",
                "application/json; charset=utf-8"
        );

        exchange.sendResponseHeaders(statusCode, body.length);

        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
    }

    public static void sendEmpty(HttpExchange exchange, int statusCode)
            throws IOException {
        exchange.sendResponseHeaders(statusCode, -1);
    }
}