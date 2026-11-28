package com.kshitiz.taskforge.common.security;

/**
 * What a user is allowed to do across the application.
 *
 * <p>The codes must match the rows of the {@code master_role} table. It lives in
 * {@code common} because every feature's permission checks (and {@link CurrentUser}) use it,
 * and shared code must not depend on any one feature.
 */
public enum Role {
    ADMIN,
    MANAGER,
    MEMBER
}
