package com.cpdts.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.cpdts.security.CpdtsPrincipal;
import com.cpdts.security.Permissions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Read-only, minimized company audit history. No access to raw snapshots or sensitive reasons. */
@Service
public class AuditLogService {
    private final JdbcTemplate jdbc;
    private final AccessControlService access;
    public AuditLogService(JdbcTemplate jdbc, AccessControlService access) { this.jdbc=jdbc; this.access=access; }
    public record Event(long id, Long actorId, String actorName, String action, String entityType, Long entityId, Instant occurredAt) {}
    public record Page(List<Event> items, int page, int size, long totalElements, long totalPages) {}

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Page list(long companyId, Integer requestedPage, Integer requestedSize, String action) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth==null || !(auth.getPrincipal() instanceof CpdtsPrincipal actor)) throw new AccessDeniedException("no authenticated actor");
        // Deliberately conservative: only administrators already allowed to manage
        // users AND review financial reports. No new role grants or permission expansion.
        access.requirePermission(actor.userId(),companyId,Permissions.USER_MANAGE);
        access.requirePermission(actor.userId(),companyId,Permissions.REPORT_VIEW);
        int page=requestedPage==null?0:requestedPage, size=requestedSize==null?20:requestedSize;
        if(page<0||size<1||size>100) throw new IllegalArgumentException("Invalid paging");
        String where=" WHERE a.company_id=?";
        List<Object> args=new ArrayList<>(List.of(companyId));
        if(action!=null&&!action.isBlank()) {
            String value=action.trim().toUpperCase(java.util.Locale.ROOT);
            if(!value.matches("[A-Z0-9_]{1,64}")) throw new IllegalArgumentException("Invalid action");
            where+=" AND a.action=?";args.add(value);
        }
        long count=jdbc.queryForObject("SELECT count(*) FROM audit_logs a"+where,Long.class,args.toArray());
        args.add(size);args.add((long)page*size);
        List<Event> events=jdbc.query("""
            SELECT a.id,a.actor_user_id,u.full_name,a.action,a.entity_type,a.entity_id,a.occurred_at
            FROM audit_logs a LEFT JOIN users u ON u.id=a.actor_user_id
            """+where+" ORDER BY a.occurred_at DESC,a.id DESC LIMIT ? OFFSET ?",
            (rs,n)->new Event(rs.getLong("id"),rs.getObject("actor_user_id",Long.class),rs.getString("full_name"),
                rs.getString("action"),rs.getString("entity_type"),rs.getObject("entity_id",Long.class),rs.getTimestamp("occurred_at").toInstant()),args.toArray());
        return new Page(events,page,size,count,(count+size-1)/size);
    }
}
