package com.kshitiz.taskforge.task.application;

import com.kshitiz.taskforge.common.exception.BusinessRuleViolationException;
import com.kshitiz.taskforge.common.exception.DuplicateResourceException;
import com.kshitiz.taskforge.common.exception.ResourceNotFoundException;
import com.kshitiz.taskforge.common.security.CurrentUser;
import com.kshitiz.taskforge.common.security.Role;
import com.kshitiz.taskforge.project.application.ProjectService;
import com.kshitiz.taskforge.project.domain.event.ProjectMemberRemovedEvent;
import com.kshitiz.taskforge.project.domain.model.Project;
import com.kshitiz.taskforge.task.application.dto.AssignUserCommand;
import com.kshitiz.taskforge.task.application.dto.AssignmentResponse;
import com.kshitiz.taskforge.task.domain.model.Task;
import com.kshitiz.taskforge.task.domain.model.TaskAssignment;
import com.kshitiz.taskforge.task.domain.port.TaskAssignmentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link TaskAssignmentService}: only project members can be assigned, no
 * duplicates, and leaving a project removes the user's assignments.
 */
@ExtendWith(MockitoExtension.class)
class TaskAssignmentServiceTest {

    @Mock
    private TaskAssignmentRepository assignmentRepository;
    @Mock
    private TaskService taskService;
    @Mock
    private ProjectService projectService;
    @InjectMocks
    private TaskAssignmentService assignmentService;

    private final CurrentUser manager = new CurrentUser(UUID.randomUUID(), "manager@test.dev", Role.MANAGER);
    private final UUID assigneeId = UUID.randomUUID();
    private final Project project = Project.create("TF", "TaskForge", null, manager.id());
    private final Task task = Task.create(project.getId(), "Build login", null, manager.id(), null, null, null, null);

    /** Makes the task manageable by the actor. */
    private void taskIsManageable() {
        when(taskService.loadManageableTask(task.getId(), manager)).thenReturn(new AccessibleTask(task, project));
    }

    @Test
    void assignsAProjectMember() {
        taskIsManageable();
        when(projectService.isMember(project.getId(), assigneeId)).thenReturn(true);
        when(assignmentRepository.exists(task.getId(), assigneeId)).thenReturn(false);
        when(assignmentRepository.save(any())).thenAnswer(call -> call.getArgument(0));

        AssignmentResponse response = assignmentService.assignUser(task.getId(), new AssignUserCommand(assigneeId), manager);

        assertThat(response.userId()).isEqualTo(assigneeId);
        assertThat(response.taskId()).isEqualTo(task.getId());
    }

    @Test
    void rejectsUsersOutsideTheProject() {
        taskIsManageable();
        when(projectService.isMember(project.getId(), assigneeId)).thenReturn(false);

        assertThatThrownBy(() -> assignmentService.assignUser(task.getId(), new AssignUserCommand(assigneeId), manager))
                .isInstanceOf(BusinessRuleViolationException.class);
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    void rejectsDuplicateAssignment() {
        taskIsManageable();
        when(projectService.isMember(project.getId(), assigneeId)).thenReturn(true);
        when(assignmentRepository.exists(task.getId(), assigneeId)).thenReturn(true);

        assertThatThrownBy(() -> assignmentService.assignUser(task.getId(), new AssignUserCommand(assigneeId), manager))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void unassignsAnAssignedUser() {
        taskIsManageable();
        when(assignmentRepository.exists(task.getId(), assigneeId)).thenReturn(true);

        assignmentService.unassignUser(task.getId(), assigneeId, manager);

        verify(assignmentRepository).delete(task.getId(), assigneeId);
    }

    @Test
    void unassigningSomeoneNotAssignedIsNotFound() {
        taskIsManageable();
        when(assignmentRepository.exists(task.getId(), assigneeId)).thenReturn(false);

        assertThatThrownBy(() -> assignmentService.unassignUser(task.getId(), assigneeId, manager))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(assignmentRepository, never()).delete(any(), any());
    }

    @Test
    void listsAssigneesOfAVisibleTask() {
        when(assignmentRepository.findByTaskId(task.getId())).thenReturn(List.of(TaskAssignment.of(task.getId(), assigneeId)));

        assertThat(assignmentService.listAssignees(task.getId(), manager))
                .extracting(AssignmentResponse::userId).containsExactly(assigneeId);
        verify(taskService).loadAccessibleTask(task.getId(), manager);
    }

    @Test
    void leavingAProjectRemovesTheUsersAssignments() {
        assignmentService.onProjectMemberRemoved(new ProjectMemberRemovedEvent(project.getId(), assigneeId));

        verify(assignmentRepository).deleteByProjectAndUser(project.getId(), assigneeId);
    }
}
