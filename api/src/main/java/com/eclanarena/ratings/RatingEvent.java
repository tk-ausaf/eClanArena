package com.eclanarena.ratings;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("ratingEvents")
public class RatingEvent {
    @Id
    public String id;
    public String subjectType; // PLAYER | CLAN
    public String subjectId;
    public String matchId;
    public String tournamentId;
    public int gameOrder; // 0 for clan team results
    public double before;
    public double after;
    public double delta;
    public Instant occurredAt;
}
