package com.eclanarena.notification;

import com.eclanarena.config.AppProperties;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Emails go through a Mongo-backed queue with retries, so a slow or failing SMTP provider never
 * blocks a request. Without SMTP_HOST the mail is logged instead of sent (local development).
 */
@Component
public class EmailQueue {
    private static final Logger log = LoggerFactory.getLogger(EmailQueue.class);
    private static final String COLLECTION = "emailQueue";
    private static final int MAX_ATTEMPTS = 8;

    private final MongoTemplate mongo;
    private final ObjectProvider<JavaMailSender> sender;
    private final AppProperties props;
    private final String smtpHost;

    public EmailQueue(MongoTemplate mongo, ObjectProvider<JavaMailSender> sender, AppProperties props,
                      org.springframework.core.env.Environment env) {
        this.mongo = mongo;
        this.sender = sender;
        this.props = props;
        this.smtpHost = env.getProperty("spring.mail.host", "");
    }

    /** One outgoing email. */
    public record Mail(String to, String subject, String body) {}

    public void enqueue(String to, String subject, String body) {
        enqueueAll(List.of(new Mail(to, subject, body)));
    }

    /** Queues many emails with a single insert. */
    public void enqueueAll(List<Mail> mails) {
        Date now = new Date();
        List<Document> docs = new ArrayList<>();
        for (Mail m : mails) {
            if (m.to() == null || m.to().isBlank()) continue;
            docs.add(new Document("to", m.to()).append("subject", m.subject()).append("body", m.body())
                    .append("status", "QUEUED").append("attempts", 0)
                    .append("createdAt", now).append("nextAttemptAt", now));
        }
        if (!docs.isEmpty()) mongo.getCollection(COLLECTION).insertMany(docs);
    }

    @Scheduled(fixedDelay = 15_000, initialDelay = 20_000)
    public void drain() {
        List<Document> due = mongo.getCollection(COLLECTION)
                .find(new Document("status", "QUEUED").append("nextAttemptAt", new Document("$lte", new Date())))
                .limit(50).into(new ArrayList<>());
        for (Document d : due) {
            int attempts = d.getInteger("attempts", 0) + 1;
            try {
                send(d.getString("to"), d.getString("subject"), d.getString("body"));
                mongo.getCollection(COLLECTION).updateOne(new Document("_id", d.get("_id")),
                        new Document("$set", new Document("status", "SENT").append("attempts", attempts)
                                .append("sentAt", new Date()).append("finishedAt", new Date())));
            } catch (RuntimeException e) {
                boolean giveUp = attempts >= MAX_ATTEMPTS;
                long backoffSec = (long) Math.min(3600, 30 * Math.pow(2, attempts - 1));
                log.warn("Email send failed (attempt {}): {}", attempts, e.getMessage());
                Document set = new Document("status", giveUp ? "FAILED" : "QUEUED")
                        .append("attempts", attempts).append("lastError", e.getMessage())
                        .append("nextAttemptAt", Date.from(Instant.now().plusSeconds(backoffSec)));
                // failed emails stay 30 days for troubleshooting, then the TTL index removes them
                if (giveUp) set.append("finishedAt", new Date());
                mongo.getCollection(COLLECTION).updateOne(new Document("_id", d.get("_id")), new Document("$set", set));
            }
        }
        alertIfBackedUp();
    }

    private void send(String to, String subject, String body) {
        JavaMailSender mail = sender.getIfAvailable();
        if (smtpHost == null || smtpHost.isBlank() || mail == null) {
            log.info("[email not sent: SMTP not configured] subject='{}'\n{}", subject, body);
            return;
        }
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(props.mailFrom());
        m.setTo(to);
        m.setSubject(subject);
        m.setText(body);
        mail.send(m);
    }

    /** Monitoring hook: an ERROR log line when mail waits more than 10 minutes. */
    private void alertIfBackedUp() {
        Date tenMinAgo = Date.from(Instant.now().minus(Duration.ofMinutes(10)));
        long stuck = mongo.getCollection(COLLECTION)
                .countDocuments(new Document("status", "QUEUED").append("createdAt", new Document("$lt", tenMinAgo)));
        if (stuck > 0) log.error("ALERT email queue backed up: {} message(s) older than 10 minutes", stuck);
    }
}
