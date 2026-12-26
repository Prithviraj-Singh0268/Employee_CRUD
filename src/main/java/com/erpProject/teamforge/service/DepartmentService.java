package com.erpProject.teamforge.service;

import com.erpProject.teamforge.dto.DepartmentRequest;
import com.erpProject.teamforge.dto.DepartmentResponse;
import com.erpProject.teamforge.entity.AuditAction;
import com.erpProject.teamforge.entity.Department;
import com.erpProject.teamforge.exception.ResourceNotFoundException;
import com.erpProject.teamforge.repository.DepartmentRepository;
import com.erpProject.teamforge.repository.EmployeeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class DepartmentService {

    private final DepartmentRepository repository;
    private final EmployeeRepository employeeRepository;
    private final AuditService audit;

    public DepartmentService(DepartmentRepository repository,
                             EmployeeRepository employeeRepository,
                             AuditService audit) {
        this.repository = repository;
        this.employeeRepository = employeeRepository;
        this.audit = audit;
    }

    @Transactional
    public DepartmentResponse create(DepartmentRequest req) {
        if (repository.existsByName(req.name())) {
            throw new IllegalArgumentException("Department name already exists");
        }
        Department department = new Department();
        department.setName(req.name());
        department.setDescription(req.description());
        Department saved = repository.save(department);
        audit.record(AuditAction.CREATE, "Department", saved.getId(),
            AuditService.describe(snapshot(saved)));
        return toResponse(saved);
    }

    public List<DepartmentResponse> getAll() {
        return repository.findAll().stream().map(this::toResponse).toList();
    }

    public DepartmentResponse getById(Long id) {
        return toResponse(findOrThrow(id));
    }

    @Transactional
    public DepartmentResponse update(Long id, DepartmentRequest req) {
        Department department = findOrThrow(id);
        if (!department.getName().equals(req.name()) && repository.existsByName(req.name())) {
            throw new IllegalArgumentException("Department name already exists");
        }
        Map<String, Object> before = snapshot(department);
        department.setName(req.name());
        department.setDescription(req.description());
        Department saved = repository.save(department);
        audit.record(AuditAction.UPDATE, "Department", saved.getId(),
            AuditService.diff(before, snapshot(saved)));
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        Department department = findOrThrow(id);
        if (employeeRepository.existsByDepartmentId(id)) {
            throw new IllegalArgumentException("Cannot delete a department that still has employees");
        }
        String details = AuditService.describe(snapshot(department));
        repository.delete(department);
        audit.record(AuditAction.DELETE, "Department", id, details);
    }

    private Department findOrThrow(Long id) {
        return repository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Department not found with id " + id));
    }

    private Map<String, Object> snapshot(Department d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", d.getName());
        m.put("description", d.getDescription());
        return m;
    }

    private DepartmentResponse toResponse(Department d) {
        return new DepartmentResponse(d.getId(), d.getName(), d.getDescription());
    }
}