package com.eclanarena.membership;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("joinRequests")
public class JoinRequest {
    @Id
    public String id;
    public String clanId;
    public String userId;
    public String message;
    public String status = "PENDING"; // PENDING | APPROVED | DECLINED | WITHDRAWN
    public String decidedBy;
    public Instant decidedAt;
    public String membershipId;
    public Instant createdAt;
}
