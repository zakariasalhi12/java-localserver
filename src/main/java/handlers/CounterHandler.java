package handlers;

import java.io.IOException;

import http.HttpHandler;
import http.Request;
import http.Response;

/**
 * Handler that maintains a counter in a cookie named "counter".
 * Each request increments the counter by 1 and sends it back in the response.
 */
public class CounterHandler implements HttpHandler {

    private static final String COUNTER_COOKIE_NAME = "counter";

    @Override
    public void handle(Request request, Response response) throws IOException {
        // Get current counter value from cookie
        String counterValue = request.getCookie(COUNTER_COOKIE_NAME);
        int counter = 0;

        if (counterValue != null && !counterValue.isEmpty()) {
            try {
                counter = Integer.parseInt(counterValue);
            } catch (NumberFormatException e) {
                // If cookie value is invalid, start from 0
                counter = 0;
            }
        }

        // Increment counter
        counter++;

        // Set the updated counter in the response cookie
        response.setCookie(COUNTER_COOKIE_NAME, String.valueOf(counter));

        // Set response body with counter information
        String body = "<!DOCTYPE html>\n" +
                "<html>\n" +
                "<head>\n" +
                "    <title>Counter</title>\n" +
                "    <style>\n" +
                "        body { font-family: Arial, sans-serif; text-align: center; padding: 50px; }\n" +
                "        h1 { color: #333; }\n" +
                "        .counter { font-size: 48px; color: #007bff; font-weight: bold; margin: 20px 0; }\n" +
                "    </style>\n" +
                "</head>\n" +
                "<body>\n" +
                "    <h1>Visit Counter</h1>\n" +
                "    <div class=\"counter\">" + counter + "</div>\n" +
                "    <p>This page has been visited <strong>" + counter + "</strong> time(s).</p>\n" +
                "    <p>Refresh the page to increment the counter!</p>\n" +
                "</body>\n" +
                "</html>";

        response.setHeader("Content-Type", "text/html; charset=utf-8");
        response.setBody(body.getBytes("UTF-8"));
        response.setStatus(200);
    }
}
