package com.erpProject.teamforge.service;

import com.erpProject.teamforge.dto.EmployeeRequest;
import com.erpProject.teamforge.dto.EmployeeResponse;
import com.erpProject.teamforge.dto.PageResponse;
import com.erpProject.teamforge.entity.AuditAction;
import com.erpProject.teamforge.entity.Department;
import com.erpProject.teamforge.entity.Employee;
import com.erpProject.teamforge.entity.JobRole;
import com.erpProject.teamforge.exception.ResourceNotFoundException;
import com.erpProject.teamforge.repository.AttendanceRepository;
import com.erpProject.teamforge.repository.DepartmentRepository;
import com.erpProject.teamforge.repository.EmployeeRepository;
import com.erpProject.teamforge.repository.JobRoleRepository;
import com.erpProject.teamforge.repository.LeaveRequestRepository;
import com.erpProject.teamforge.repository.UserRepository;
import com.erpProject.teamforge.security.AccessPolicy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Service
public class EmployeeService {

    private static final Set<String> SORTABLE_FIELDS =
        Set.of("id", "firstName", "lastName", "email", "salary", "hireDate");

    private final EmployeeRepository repository;
    private final DepartmentRepository departmentRepository;
    private final JobRoleRepository jobRoleRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AttendanceRepository attendanceRepository;
    private final UserRepository userRepository;
    private final AccessPolicy access;
    private final AuditService audit;

    public EmployeeService(EmployeeRepository repository,
                           DepartmentRepository departmentRepository,
                           JobRoleRepository jobRoleRepository,
                           LeaveRequestRepository leaveRequestRepository,
                           AttendanceRepository attendanceRepository,
                           UserRepository userRepository,
                           AccessPolicy access,
                           AuditService audit) {
        this.repository = repository;
        this.departmentRepository = departmentRepository;
        this.jobRoleRepository = jobRoleRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.attendanceRepository = attendanceRepository;
        this.userRepository = userRepository;
        this.access = access;
        this.audit = audit;
    }

    @Transactional
    public EmployeeResponse create(EmployeeRequest req) {
        if (repository.existsByEmail(req.email())) {
            throw new IllegalArgumentException("Email already in use");
        }
        Employee employee = new Employee();
        applyRequest(employee, req);
        Employee saved = repository.save(employee);
        audit.record(AuditAction.CREATE, "Employee", saved.getId(),
            AuditService.describe(snapshot(saved)));
        return toResponse(saved);
    }

    public PageResponse<EmployeeResponse> search(String keyword, Long departmentId,
                                                 int page, int size,
                                                 String sortBy, String direction) {
        if (!SORTABLE_FIELDS.contains(sortBy)) {
            throw new IllegalArgumentException("Cannot sort by: " + sortBy);
        }
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be >= 0 and size must be between 1 and 100");
        }

        Sort sort = direction.equalsIgnoreCase("desc")
            ? Sort.by(sortBy).descending()
            : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);

        String kw = (keyword == null) ? "" : keyword.trim();
        Page<Employee> result = repository.search(
            kw, departmentId, access.viewerId(), access.includeReports(), pageable);

        boolean admin = access.isAdmin();
        Long me = admin ? null : access.currentEmployeeId();

        return new PageResponse<>(
            result.getContent().stream().map(e -> toResponse(e, admin, me)).toList(),
            result.getNumber(),
            result.getSize(),
            result.getTotalElements(),
            result.getTotalPages(),
            result.isLast()
        );
    }

    public EmployeeResponse getById(Long id) {
        access.requireAccess(id);
        return toResponse(findOrThrow(id));
    }

    @Transactional
    public EmployeeResponse update(Long id, EmployeeRequest req) {
        Employee employee = findOrThrow(id);
        if (!employee.getEmail().equals(req.email()) && repository.existsByEmail(req.email())) {
            throw new IllegalArgumentException("Email already in use");
        }
        Map<String, Object> before = snapshot(employee);
        applyRequest(employee, req);
        Employee saved = repository.save(employee);
        audit.record(AuditAction.UPDATE, "Employee", saved.getId(),
            AuditService.diff(before, snapshot(saved)));
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        Employee employee = findOrThrow(id);
        if (leaveRequestRepository.existsByEmployeeId(id)) {
            throw new IllegalArgumentException("Cannot delete an employee who has leave requests");
        }
        if (attendanceRepository.existsByEmployeeId(id)) {
            throw new IllegalArgumentException("Cannot delete an employee who has attendance records");
        }
        if (userRepository.existsByEmployeeId(id)) {
            throw new IllegalArgumentException("Cannot delete an employee who has a login account");
        }
        if (repository.existsByManagerId(id)) {
            throw new IllegalArgumentException("Cannot delete an employee who manages other employees");
        }
        String details = AuditService.describe(snapshot(employee));
        repository.delete(employee);
        audit.record(AuditAction.DELETE, "Employee", id, details);
    }

    // --- helpers ---
    private Employee findOrThrow(Long id) {
        return repository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Employee not found with id " + id));
    }

    private Department findDepartment(Long id) {
        if (id == null) return null;
        return departmentRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Department not found with id " + id));
    }

    private JobRole findJobRole(Long id) {
        if (id == null) return null;
        return jobRoleRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Job role not found with id " + id));
    }

    private Employee findManager(Long managerId, Employee self) {
        if (managerId == null) return null;
        if (self.getId() != null && self.getId().equals(managerId)) {
            throw new IllegalArgumentException("An employee cannot be their own manager");
        }
        Employee manager = repository.findById(managerId)
            .orElseThrow(() -> new ResourceNotFoundException("Manager not found with id " + managerId));

        // walk up the manager's own chain: if it reaches this employee, the reporting line would loop
        if (self.getId() != null) {
            Employee cursor = manager.getManager();
            int guard = 0;
            while (cursor != null && guard++ < 100) {
                if (cursor.getId().equals(self.getId())) {
                    throw new IllegalArgumentException("This would create a circular reporting line");
                }
                cursor = cursor.getManager();
            }
        }
        return manager;
    }

    private void validateSalaryBand(JobRole role, BigDecimal salary) {
        if (role == null || salary == null) return;
        if (role.getMinSalary() != null && salary.compareTo(role.getMinSalary()) < 0) {
            throw new IllegalArgumentException(
                "Salary is below the minimum for " + role.getTitle() + " (" + role.getMinSalary() + ")");
        }
        if (role.getMaxSalary() != null && salary.compareTo(role.getMaxSalary()) > 0) {
            throw new IllegalArgumentException(
                "Salary is above the maximum for " + role.getTitle() + " (" + role.getMaxSalary() + ")");
        }
    }

    private void applyRequest(Employee e, EmployeeRequest r) {
        JobRole role = findJobRole(r.jobRoleId());
        validateSalaryBand(role, r.salary());
        Employee manager = findManager(r.managerId(), e);

        e.setFirstName(r.firstName());
        e.setLastName(r.lastName());
        e.setEmail(r.email());
        e.setJobRole(role);
        e.setSalary(r.salary());
        e.setHireDate(r.hireDate());
        e.setDepartment(findDepartment(r.departmentId()));
        e.setManager(manager);
    }

    // The fields we track for the audit log
    private Map<String, Object> snapshot(Employee e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("firstName", e.getFirstName());
        m.put("lastName", e.getLastName());
        m.put("email", e.getEmail());
        m.put("jobRoleId", e.getJobRole() != null ? e.getJobRole().getId() : null);
        m.put("salary", e.getSalary());
        m.put("hireDate", e.getHireDate());
        m.put("departmentId", e.getDepartment() != null ? e.getDepartment().getId() : null);
        m.put("managerId", e.getManager() != null ? e.getManager().getId() : null);
        return m;
    }

    private EmployeeResponse toResponse(Employee e) {
        boolean admin = access.isAdmin();
        return toResponse(e, admin, admin ? null : access.currentEmployeeId());
    }

    // Salary is shown to admins and to the employee themselves, hidden from everyone else
    private EmployeeResponse toResponse(Employee e, boolean admin, Long viewerEmployeeId) {
        boolean showSalary = admin || e.getId().equals(viewerEmployeeId);
        Department d = e.getDepartment();
        JobRole j = e.getJobRole();
        Employee m = e.getManager();
        return new EmployeeResponse(e.getId(), e.getFirstName(), e.getLastName(), e.getEmail(),
            j != null ? j.getId() : null,
            j != null ? j.getTitle() : null,
            showSalary ? e.getSalary() : null,
            e.getHireDate(),
            d != null ? d.getId() : null,
            d != null ? d.getName() : null,
            m != null ? m.getId() : null,
            m != null ? m.getFirstName() + " " + m.getLastName() : null);
    }
}