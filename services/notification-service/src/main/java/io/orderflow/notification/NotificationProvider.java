package io.orderflow.notification;

import io.orderflow.domain.Message;
import io.orderflow.runtime.EventCodec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Local synthetic notification sink. No actual email or SMS is sent. */
@Component
public final class NotificationProvider {
    private final URI endpoint;
    private final EventCodec codec;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1)).build();

    public NotificationProvider(@Value("${orderflow.notification-provider:http://notification-provider:8080}")
                                String base, EventCodec codec) {
        URI uri = URI.create(base);
        if (!"http".equals(uri.getScheme()) || !"notification-provider".equals(uri.getHost())
                || uri.getPort() != 8080 || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null
                || !(uri.getPath().isEmpty() || "/".equals(uri.getPath()))) {
            throw new IllegalArgumentException("Only the synthetic notification provider is supported");
        }
        this.endpoint = uri.resolve("/notification");
        this.codec = codec;
    }

    public void deliver(Message message) {
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(2))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", message.id().toString())
                .POST(HttpRequest.BodyPublishers.ofString(codec.encode(message))).build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Synthetic notification not acknowledged");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Notification interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Synthetic notification provider unavailable", ex);
        }
    }
}
