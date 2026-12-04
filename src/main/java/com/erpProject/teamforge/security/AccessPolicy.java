package com.erpProject.teamforge.security;

import com.erpProject.teamforge.entity.AppUser;
import com.erpProject.teamforge.entity.Employee;
import com.erpProject.teamforge.repository.EmployeeRepository;
import com.erpProject.teamforge.repository.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class AccessPolicy {

    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;

    public AccessPolicy(UserRepository userRepository, EmployeeRepository employeeRepository) {
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
    }

    // --- who is calling ---

    private Authentication auth() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !a.isAuthenticated() || a instanceof AnonymousAuthenticationToken) {
            throw new AccessDeniedException("Authentication required");
        }
        return a;
    }

    private boolean hasRole(String role) {
        return auth().getAuthorities().stream().anyMatch(g -> g.getAuthority().equals(role));
    }

    public boolean isAdmin() {
        return hasRole("ROLE_ADMIN");
    }

    public boolean isManager() {
        return hasRole("ROLE_MANAGER");
    }

    /** The employee record linked to the logged-in account, or null (e.g. an admin with no link). */
    public Long currentEmployeeId() {
        return userRepository.findByUsername(auth().getName())
            .map(AppUser::getEmployee)
            .map(Employee::getId)
            .orElse(null);
    }

    // --- list scoping: pass these two values into the repository queries ---

    /** null means "no restriction" (admin). Otherwise the logged-in employee's id. */
    public Long viewerId() {
        if (isAdmin()) return null;
        Long me = currentEmployeeId();
        if (me == null) {
            throw new AccessDeniedException("Your account is not linked to an employee");
        }
        return me;
    }

    /** True when the viewer should also see their direct reports (managers only). */
    public boolean includeReports() {
        return isManager() && !isAdmin();
    }

    // --- single-record rules ---

    public boolean canAccess(Long targetEmployeeId) {
        if (isAdmin()) return true;
        Long me = currentEmployeeId();
        if (me == null || targetEmployeeId == null) return false;
        if (me.equals(targetEmployeeId)) return true;
        return isManager() && employeeRepository.existsByIdAndManagerId(targetEmployeeId, me);
    }

    /** Self, a direct report (managers), or anyone (admin). */
    public void requireAccess(Long targetEmployeeId) {
        if (!canAccess(targetEmployeeId)) {
            throw new AccessDeniedException("You can only access your own data or your team's data");
        }
    }

    /** Actions that only the person themselves (or an admin) may perform. */
    public void requireSelfOrAdmin(Long employeeId) {
        if (isAdmin()) return;
        Long me = currentEmployeeId();
        if (me == null || !me.equals(employeeId)) {
            throw new AccessDeniedException("You can only do this for yourself");
        }
    }

    /** Approving or rejecting: admin, or the direct manager (never for their own request). */
    public void requireCanApprove(Long ownerEmployeeId) {
        if (isAdmin()) return;
        Long me = currentEmployeeId();
        if (isManager() && me != null && !me.equals(ownerEmployeeId)
                && employeeRepository.existsByIdAndManagerId(ownerEmployeeId, me)) {
            return;
        }
        throw new AccessDeniedException("Only the employee's manager or an admin can do this");
    }
}