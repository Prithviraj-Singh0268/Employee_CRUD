package com.erpProject.teamforge.service;

import com.erpProject.teamforge.dto.JobRoleRequest;
import com.erpProject.teamforge.dto.JobRoleResponse;
import com.erpProject.teamforge.entity.AuditAction;
import com.erpProject.teamforge.entity.JobRole;
import com.erpProject.teamforge.exception.ResourceNotFoundException;
import com.erpProject.teamforge.repository.EmployeeRepository;
import com.erpProject.teamforge.repository.JobRoleRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class JobRoleService {

    private final JobRoleRepository repository;
    private final EmployeeRepository employeeRepository;
    private final AuditService audit;

    public JobRoleService(JobRoleRepository repository,
                          EmployeeRepository employeeRepository,
                          AuditService audit) {
        this.repository = repository;
        this.employeeRepository = employeeRepository;
        this.audit = audit;
    }

    @Transactional
    public JobRoleResponse create(JobRoleRequest req) {
        validateBand(req);
        String title = req.title().trim();
        if (repository.existsByTitleIgnoreCase(title)) {
            throw new IllegalArgumentException("Job role already exists: " + title);
        }
        JobRole role = new JobRole();
        apply(role, req);
        JobRole saved = repository.save(role);
        audit.record(AuditAction.CREATE, "JobRole", saved.getId(),
            AuditService.describe(snapshot(saved)));
        return toResponse(saved);
    }

    public List<JobRoleResponse> getAll() {
        return repository.findAll(Sort.by("title")).stream().map(this::toResponse).toList();
    }

    public JobRoleResponse getById(Long id) {
        return toResponse(findOrThrow(id));
    }

    @Transactional
    public JobRoleResponse update(Long id, JobRoleRequest req) {
        JobRole role = findOrThrow(id);
        validateBand(req);
        String title = req.title().trim();
        if (!role.getTitle().equalsIgnoreCase(title) && repository.existsByTitleIgnoreCase(title)) {
            throw new IllegalArgumentException("Job role already exists: " + title);
        }
        Map<String, Object> before = snapshot(role);
        apply(role, req);
        JobRole saved = repository.save(role);
        audit.record(AuditAction.UPDATE, "JobRole", saved.getId(),
            AuditService.diff(before, snapshot(saved)));
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        JobRole role = findOrThrow(id);
        if (employeeRepository.existsByJobRoleId(id)) {
            throw new IllegalArgumentException("Cannot delete a job role that employees still hold");
        }
        String details = AuditService.describe(snapshot(role));
        repository.delete(role);
        audit.record(AuditAction.DELETE, "JobRole", id, details);
    }

    private void validateBand(JobRoleRequest req) {
        if (req.minSalary() != null && req.maxSalary() != null
                && req.minSalary().compareTo(req.maxSalary()) > 0) {
            throw new IllegalArgumentException("Minimum salary cannot exceed maximum salary");
        }
    }

    private void apply(JobRole role, JobRoleRequest req) {
        role.setTitle(req.title().trim());
        role.setDescription(req.description());
        role.setMinSalary(req.minSalary());
        role.setMaxSalary(req.maxSalary());
    }

    private JobRole findOrThrow(Long id) {
        return repository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Job role not found with id " + id));
    }

    private Map<String, Object> snapshot(JobRole r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", r.getTitle());
        m.put("description", r.getDescription());
        m.put("minSalary", r.getMinSalary());
        m.put("maxSalary", r.getMaxSalary());
        return m;
    }

    private JobRoleResponse toResponse(JobRole r) {
        return new JobRoleResponse(r.getId(), r.getTitle(), r.getDescription(),
            r.getMinSalary(), r.getMaxSalary());
    }
}