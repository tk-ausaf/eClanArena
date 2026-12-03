package com.eclanarena.notification;

import com.eclanarena.auth.CurrentUser;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * GET /api/v1/me/notifications/stream: Server-Sent Events for the signed-in user (access cookie).
 * Without a valid access token it answers 401 with an empty body, so the browser's EventSource errors out and
 * the client refreshes its session through the normal API call path before reconnecting.
 */
@RestController
public class NotificationStreamController {
    private final NotificationStream stream;

    public NotificationStreamController(NotificationStream stream) {
        this.stream = stream;
    }

    @GetMapping(path = "/api/v1/me/notifications/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(HttpServletResponse res) {
        String uid = CurrentUser.idOrNull();
        if (uid == null) {
            res.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return null;
        }
        // tell nginx (and any other proxy) not to buffer this response
        res.setHeader("X-Accel-Buffering", "no");
        res.setHeader("Cache-Control", "no-cache");
        return stream.open(uid);
    }
}
