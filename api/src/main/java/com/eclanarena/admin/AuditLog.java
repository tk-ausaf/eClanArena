package com.eclanarena.admin;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Document("auditLogs")
public class AuditLog {
    @Id
    public String id;
    public String actorId;
    public String action;
    public String targetType;
    public String targetId;
    public String targetLabel;
    public String clanId;
    public Object before;
    public Object after;
    public String note;
    public Instant at;
}
