package com.kshitiz.taskforge.user.application.dto;

import com.kshitiz.taskforge.common.security.Role;
import jakarta.validation.constraints.NotNull;

/**
 * Request body for {@code PUT /api/users/{id}/role} (admins only).
 *
 * @param role the user's new role
 */
public record ChangeRoleCommand(@NotNull Role role) {
}
