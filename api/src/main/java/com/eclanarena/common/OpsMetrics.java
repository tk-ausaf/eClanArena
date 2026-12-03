package com.eclanarena.common;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Business gauges for Prometheus (scraped at /actuator/prometheus). Counts are refreshed every 30 seconds so a
 * scrape never queries MongoDB itself. Alert rules on these live in ops/prometheus/alerts.yml.
 */
@Component
public class OpsMetrics {
    private static final Logger log = LoggerFactory.getLogger(OpsMetrics.class);

    private final MongoTemplate mongo;
    private final AtomicLong emailQueued = new AtomicLong();
    private final AtomicLong emailStuck = new AtomicLong();
    private final AtomicLong emailFailed24h = new AtomicLong();
    private final AtomicLong resultsAwaitingApproval = new AtomicLong();
    private final AtomicLong resultsDisputed = new AtomicLong();

    public OpsMetrics(MongoTemplate mongo, MeterRegistry registry) {
        this.mongo = mongo;
        Gauge.builder("eclanarena.email.queued", emailQueued, AtomicLong::get)
                .description("Emails waiting to be sent").register(registry);
        Gauge.builder("eclanarena.email.stuck", emailStuck, AtomicLong::get)
                .description("Queued emails older than 10 minutes").register(registry);
        Gauge.builder("eclanarena.email.failed.24h", emailFailed24h, AtomicLong::get)
                .description("Emails that gave up after all retries in the last 24 hours").register(registry);
        Gauge.builder("eclanarena.results.pending", resultsAwaitingApproval, AtomicLong::get)
                .description("Recorded results waiting for super admin approval").register(registry);
        Gauge.builder("eclanarena.results.disputed", resultsDisputed, AtomicLong::get)
                .description("Results disputed and not yet settled by the host").register(registry);
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 5_000)
    public void refresh() {
        try {
            Date tenMinAgo = Date.from(Instant.now().minus(Duration.ofMinutes(10)));
            Date dayAgo = Date.from(Instant.now().minus(Duration.ofHours(24)));
            var email = mongo.getCollection("emailQueue");
            emailQueued.set(email.countDocuments(new Document("status", "QUEUED")));
            emailStuck.set(email.countDocuments(new Document("status", "QUEUED")
                    .append("createdAt", new Document("$lt", tenMinAgo))));
            emailFailed24h.set(email.countDocuments(new Document("status", "FAILED")
                    .append("createdAt", new Document("$gte", dayAgo))));
            var matches = mongo.getCollection(mongo.getCollectionName(com.eclanarena.results.Match.class));
            resultsAwaitingApproval.set(matches.countDocuments(new Document("approval", "PENDING")
                    .append("status", new Document("$in", java.util.List.of("COMPLETED", "WALKOVER")))));
            resultsDisputed.set(matches.countDocuments(new Document("approval", "DISPUTED")));
        } catch (RuntimeException e) {
            log.warn("Could not refresh operational metrics: {}", e.getMessage());
        }
    }
}
