package com.kshitiz.taskforge.support;

import com.kshitiz.taskforge.common.security.CurrentUser;
import com.kshitiz.taskforge.project.application.dto.ProjectResponse;
import com.kshitiz.taskforge.task.application.dto.TaskResponse;
import com.kshitiz.taskforge.task.domain.model.Priority;
import com.kshitiz.taskforge.task.domain.model.TaskStatus;
import com.kshitiz.taskforge.user.application.dto.UserResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Ready-made response DTOs for tests that mock a service, so each test only states the
 * values it actually checks.
 */
public final class TestResponses {

    private TestResponses() {
    }

    /**
     * Builds the response for a user.
     *
     * @param user the user
     * @return a user response with that ID, email and role
     */
    public static UserResponse user(CurrentUser user) {
        return new UserResponse(user.id(), "Name", user.email(), user.role(), null, Instant.now(), Instant.now());
    }

    /**
     * Builds the response for a to-do task.
     *
     * @param id        task ID
     * @param projectId project ID
     * @param createdBy creator ID
     * @return a task response titled "Task"
     */
    public static TaskResponse task(UUID id, UUID projectId, UUID createdBy) {
        return new TaskResponse(id, projectId, null, "Task", null, createdBy, null, null, Priority.MEDIUM,
                TaskStatus.TO_DO, List.of(), Instant.now(), Instant.now(), 0L);
    }

    /**
     * Builds the response for a project.
     *
     * @param id      project ID
     * @param ownerId owner ID
     * @return a project response with key "TF"
     */
    public static ProjectResponse project(UUID id, UUID ownerId) {
        return new ProjectResponse(id, "TF", "TaskForge", null, ownerId, Instant.now(), Instant.now());
    }
}
