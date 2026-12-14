package com.railway.concessionsystem.security;

import java.util.List;
import java.util.Locale;

/**
 * Resolves a staff department code into the full list of normalized (uppercase)
 * student department codes belonging to that cohort.
 */
public final class DepartmentResolver {

    private static final List<String> IT_DEPARTMENTS = List.of("IT", "FEIT", "SEIT", "TEIT", "BEIT");
    private static final List<String> MECH_DEPARTMENTS = List.of("MECH", "FEMECH", "SEMECH", "TEMECH", "BEMECH");

    private DepartmentResolver() {
    }

    public static List<String> resolveAllowedDepartments(String staffDepartment) {
        if (staffDepartment == null || staffDepartment.isBlank()) {
            throw new IllegalArgumentException("Staff department is required");
        }

        String normalized = staffDepartment.trim().toUpperCase(Locale.ROOT);
        if ("IT".equals(normalized)) {
            return IT_DEPARTMENTS;
        }
        if ("MECH".equals(normalized)) {
            return MECH_DEPARTMENTS;
        }
        return List.of(normalized);
    }

    public static boolean isSameCohort(String staffDepartment, String studentDepartment) {
        if (staffDepartment == null || staffDepartment.isBlank()
                || studentDepartment == null || studentDepartment.isBlank()) {
            return false;
        }
        String normalizedStudent = studentDepartment.trim().toUpperCase(Locale.ROOT);
        return resolveAllowedDepartments(staffDepartment).contains(normalizedStudent);
    }
}
