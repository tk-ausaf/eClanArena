package com.eclanarena.notification;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Map;

@Document("notifications")
public class Notification {
    @Id
    public String id;
    public String userId;
    public String type;
    public Map<String, Object> payload;
    public String text;
    public String link;
    public boolean read;
    public Instant createdAt;
}
