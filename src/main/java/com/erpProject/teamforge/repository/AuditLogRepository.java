package com.erpProject.teamforge.repository;

import com.erpProject.teamforge.entity.AuditAction;
import com.erpProject.teamforge.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("""
        SELECT a FROM AuditLog a
        WHERE (:actor = '' OR LOWER(a.actor) = LOWER(:actor))
          AND (:entityType = '' OR LOWER(a.entityType) = LOWER(:entityType))
          AND (:entityId IS NULL OR a.entityId = :entityId)
          AND (:action IS NULL OR a.action = :action)
          AND a.createdAt >= :fromTime
          AND a.createdAt < :toTime
        """)
    Page<AuditLog> search(@Param("actor") String actor,
                          @Param("entityType") String entityType,
                          @Param("entityId") Long entityId,
                          @Param("action") AuditAction action,
                          @Param("fromTime") LocalDateTime fromTime,
                          @Param("toTime") LocalDateTime toTime,
                          Pageable pageable);
}