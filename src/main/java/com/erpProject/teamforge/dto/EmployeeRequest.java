package com.erpProject.teamforge.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;

public record EmployeeRequest(
    @NotBlank String firstName,
    @NotBlank String lastName,
    @Email @NotBlank String email,
    Long jobRoleId,
    @PositiveOrZero BigDecimal salary,
    LocalDate hireDate,
    Long departmentId,
    Long managerId
) {}