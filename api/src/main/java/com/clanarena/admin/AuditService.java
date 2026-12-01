package com.clanarena.admin;

import com.clanarena.auth.CurrentUser;
import com.clanarena.common.Repos;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class AuditService {
    private final Repos.AuditRepo audits;

    public AuditService(Repos.AuditRepo audits) {
        this.audits = audits;
    }

    public void log(String action, String targetType, String targetId, String targetLabel, String clanId,
                    Object before, Object after, String note) {
        AuditLog a = new AuditLog();
        a.actorId = CurrentUser.idOrNull();
        a.action = action;
        a.targetType = targetType;
        a.targetId = targetId;
        a.targetLabel = targetLabel;
        a.clanId = clanId;
        a.before = before;
        a.after = after;
        a.note = note;
        a.at = Instant.now();
        audits.save(a);
    }
}
