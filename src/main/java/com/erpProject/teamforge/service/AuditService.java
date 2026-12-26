package com.erpProject.teamforge.service;

import com.erpProject.teamforge.dto.AuditLogResponse;
import com.erpProject.teamforge.dto.PageResponse;
import com.erpProject.teamforge.entity.AuditAction;
import com.erpProject.teamforge.entity.AuditLog;
import com.erpProject.teamforge.repository.AuditLogRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class AuditService {

    private static final int MAX_DETAILS = 2000;

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    /**
     * MANDATORY: this must be called from inside a transaction that is already open,
     * so the audit entry commits or rolls back together with the change it describes.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AuditAction action, String entityType, Long entityId, String details) {
        String text = (details == null) ? "" : details;
        if (text.length() > MAX_DETAILS) {
            text = text.substring(0, MAX_DETAILS - 3) + "...";
        }
        repository.save(new AuditLog(LocalDateTime.now(), currentActor(),
            action, entityType, entityId, text));
    }

    public PageResponse<AuditLogResponse> search(String actor, String entityType, Long entityId,
                                                 AuditAction action, LocalDate from, LocalDate to,
                                                 int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be >= 0 and size must be between 1 and 100");
        }
        LocalDate end = (to != null) ? to : LocalDate.now();
        LocalDate start = (from != null) ? from : end.minusDays(30);
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("'from' date cannot be after 'to' date");
        }

        Page<AuditLog> result = repository.search(
            actor == null ? "" : actor.trim(),
            entityType == null ? "" : entityType.trim(),
            entityId, action,
            start.atStartOfDay(), end.plusDays(1).atStartOfDay(),
            PageRequest.of(page, size,
                Sort.by("createdAt").descending().and(Sort.by("id").descending())));

        return new PageResponse<>(
            result.getContent().stream().map(this::toResponse).toList(),
            result.getNumber(), result.getSize(),
            result.getTotalElements(), result.getTotalPages(), result.isLast());
    }

    // --- helpers other services use to build the details text ---

    /** Lists only the fields whose value changed, e.g. "salary: 60000.00 -> 65000". */
    public static String diff(Map<String, Object> before, Map<String, Object> after) {
        List<String> changes = new ArrayList<>();
        for (Map.Entry<String, Object> entry : after.entrySet()) {
            Object oldValue = before.get(entry.getKey());
            Object newValue = entry.getValue();
            if (!same(oldValue, newValue)) {
                changes.add(entry.getKey() + ": " + oldValue + " -> " + newValue);
            }
        }
        return changes.isEmpty() ? "no field changes" : String.join("; ", changes);
    }

    /** Lists every non-null field, e.g. "name=Engineering; description=Software team". */
    public static String describe(Map<String, Object> snapshot) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Object> entry : snapshot.entrySet()) {
            if (entry.getValue() != null) {
                parts.add(entry.getKey() + "=" + entry.getValue());
            }
        }
        return String.join("; ", parts);
    }

    // BigDecimal needs compareTo: 60000 and 60000.00 are the same salary but not equal()
    private static boolean same(Object a, Object b) {
        if (a instanceof BigDecimal x && b instanceof BigDecimal y) {
            return x.compareTo(y) == 0;
        }
        return Objects.equals(a, b);
    }

    private String currentActor() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return "system";
        }
        return auth.getName();
    }

    private AuditLogResponse toResponse(AuditLog a) {
        return new AuditLogResponse(a.getId(), a.getCreatedAt(), a.getActor(), a.getAction(),
            a.getEntityType(), a.getEntityId(), a.getDetails());
    }
}