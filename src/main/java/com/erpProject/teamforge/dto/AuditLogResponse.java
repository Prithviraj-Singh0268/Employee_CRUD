package com.erpProject.teamforge.dto;

import com.erpProject.teamforge.entity.AuditAction;
import java.time.LocalDateTime;

public record AuditLogResponse(
    Long id,
    LocalDateTime createdAt,
    String actor,
    AuditAction action,
    String entityType,
    Long entityId,
    String details
) {}