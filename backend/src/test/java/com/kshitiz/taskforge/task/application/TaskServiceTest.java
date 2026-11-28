package com.kshitiz.taskforge.task.application;

import com.kshitiz.taskforge.common.domain.PageQuery;
import com.kshitiz.taskforge.common.domain.PageResult;
import com.kshitiz.taskforge.common.exception.BusinessRuleViolationException;
import com.kshitiz.taskforge.common.exception.ForbiddenOperationException;
import com.kshitiz.taskforge.common.exception.InvalidRequestException;
import com.kshitiz.taskforge.common.exception.ResourceNotFoundException;
import com.kshitiz.taskforge.common.security.CurrentUser;
import com.kshitiz.taskforge.common.security.Role;
import com.kshitiz.taskforge.project.application.ProjectService;
import com.kshitiz.taskforge.project.domain.model.Project;
import com.kshitiz.taskforge.task.application.dto.ChangeTaskStatusCommand;
import com.kshitiz.taskforge.task.application.dto.CreateSubtasksCommand;
import com.kshitiz.taskforge.task.application.dto.CreateTaskCommand;
import com.kshitiz.taskforge.task.application.dto.TaskResponse;
import com.kshitiz.taskforge.task.application.dto.UpdateTaskCommand;
import com.kshitiz.taskforge.task.domain.model.Priority;
import com.kshitiz.taskforge.task.domain.model.Task;
import com.kshitiz.taskforge.task.domain.model.TaskSearchCriteria;
import com.kshitiz.taskforge.task.domain.model.TaskStatus;
import com.kshitiz.taskforge.task.domain.port.TaskAssignmentRepository;
import com.kshitiz.taskforge.task.domain.port.TaskRepository;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link TaskService}: project access, subtask rules, search limits and
 * task-level permissions. Repositories and the project service are mocks.
 */
@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private TaskAssignmentRepository assignmentRepository;
    @Mock
    private ProjectService projectService;
    @InjectMocks
    private TaskService taskService;

    private final CurrentUser creator = new CurrentUser(UUID.randomUUID(), "creator@test.dev", Role.MEMBER);
    private final CurrentUser otherMember = new CurrentUser(UUID.randomUUID(), "other@test.dev", Role.MEMBER);
    private final UUID projectOwnerId = UUID.randomUUID();
    private final Project project = Project.create("TF", "TaskForge", null, projectOwnerId);
    private final Task task = Task.create(project.getId(), "Build login", null, creator.id(), null, null, null, null);

    /** Makes {@code task} exist and its project visible to {@code actor}. */
    private void taskIsVisibleTo(CurrentUser actor) {
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));
        when(projectService.requireAccessibleProject(project.getId(), actor)).thenReturn(project);
    }

    /** Makes the repository return whatever task it is asked to save. */
    private void saveReturnsArgument() {
        when(taskRepository.save(any(Task.class))).thenAnswer(call -> call.getArgument(0));
    }

    /** Builds a create command in {@code project}, optionally under a parent task. */
    private CreateTaskCommand createCommand(UUID projectId, UUID parentTaskId) {
        return new CreateTaskCommand(projectId, parentTaskId, "New task", null, null, null, Priority.HIGH, null);
    }

    @Nested
    class Create {

        @Test
        void createsTopLevelTaskOwnedByActor() {
            saveReturnsArgument();

            TaskResponse response = taskService.createTask(createCommand(project.getId(), null), creator);

            verify(projectService).requireAccessibleProject(project.getId(), creator);
            assertThat(response.createdBy()).isEqualTo(creator.id());
            assertThat(response.projectId()).isEqualTo(project.getId());
            assertThat(response.parentTaskId()).isNull();
            assertThat(response.priority()).isEqualTo(Priority.HIGH);
        }

        @Test
        void createsSubtaskWhenParentIsGiven() {
            taskIsVisibleTo(creator);
            saveReturnsArgument();

            TaskResponse response = taskService.createTask(createCommand(project.getId(), task.getId()), creator);

            assertThat(response.parentTaskId()).isEqualTo(task.getId());
        }

        @Test
        void rejectsParentFromAnotherProject() {
            Project otherProject = Project.create("OP", "Other project", null, projectOwnerId);
            when(projectService.requireAccessibleProject(otherProject.getId(), creator)).thenReturn(otherProject);
            taskIsVisibleTo(creator);

            assertThatThrownBy(() -> taskService.createTask(createCommand(otherProject.getId(), task.getId()), creator))
                    .isInstanceOf(BusinessRuleViolationException.class)
                    .hasMessageContaining("same project");
            verify(taskRepository, never()).save(any());
        }

        @Test
        void createsSeveralSubtasksInOrder() {
            taskIsVisibleTo(creator);
            saveReturnsArgument();
            var command = new CreateSubtasksCommand(List.of(
                    new CreateSubtasksCommand.Item("Design form", null, Priority.HIGH),
                    new CreateSubtasksCommand.Item("Write tests", "unit + web", null)));

            List<TaskResponse> created = taskService.createSubtasks(task.getId(), command, creator);

            assertThat(created).extracting(TaskResponse::title).containsExactly("Design form", "Write tests");
            assertThat(created).allSatisfy(subtask -> assertThat(subtask.parentTaskId()).isEqualTo(task.getId()));
        }
    }

    @Nested
    class Read {

        @Test
        void returnsVisibleTask() {
            taskIsVisibleTo(creator);

            assertThat(taskService.getTask(task.getId(), creator).title()).isEqualTo("Build login");
        }

        @Test
        void unknownTaskIsNotFound() {
            UUID id = UUID.randomUUID();
            when(taskRepository.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> taskService.getTask(id, creator)).isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void searchIsLimitedToTheActorsProjects() {
            List<UUID> myProjects = List.of(project.getId());
            PageQuery pageQuery = new PageQuery(0, 20, "createdAt", false);
            when(projectService.visibleProjectIds(creator)).thenReturn(Optional.of(myProjects));
            when(taskRepository.search(any(), any())).thenReturn(new PageResult<>(List.of(task), 0, 20, 1, 1));

            PageResult<TaskResponse> page = taskService.searchTasks(
                    TaskSearchCriteria.of("login", null, null, null, null, null, null, null, null), pageQuery, creator);

            ArgumentCaptor<TaskSearchCriteria> sent = ArgumentCaptor.forClass(TaskSearchCriteria.class);
            verify(taskRepository).search(sent.capture(), any());
            assertThat(sent.getValue().visibleProjectIds()).isEqualTo(myProjects);
            assertThat(sent.getValue().text()).isEqualTo("login");
            assertThat(page.content()).extracting(TaskResponse::id).containsExactly(task.getId());
        }

        @Test
        void filteringByProjectRequiresAccessToIt() {
            when(projectService.requireAccessibleProject(project.getId(), otherMember))
                    .thenThrow(ResourceNotFoundException.of("Project", project.getId()));
            var criteria = TaskSearchCriteria.of(null, null, null, project.getId(), null, null, null, null, null);

            assertThatThrownBy(() -> taskService.searchTasks(criteria, new PageQuery(0, 20, null, true), otherMember))
                    .isInstanceOf(ResourceNotFoundException.class);
            verify(taskRepository, never()).search(any(), any());
        }

        @Test
        void rejectsDueRangeInTheWrongOrder() {
            var criteria = TaskSearchCriteria.of(null, null, null, null, null, null, null,
                    LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 1));

            assertThatThrownBy(() -> taskService.searchTasks(criteria, new PageQuery(0, 20, null, true), creator))
                    .isInstanceOf(InvalidRequestException.class);
        }
    }

    @Nested
    class Change {

        @Test
        void creatorCanEditDetails() {
            taskIsVisibleTo(creator);
            saveReturnsArgument();

            TaskResponse response = taskService.updateTask(task.getId(),
                    new UpdateTaskCommand("Renamed", null, null, null, Priority.LOW, List.of("ui")), creator);

            assertThat(response.title()).isEqualTo("Renamed");
            assertThat(response.tags()).containsExactly("ui");
        }

        @Test
        void otherMembersCannotEdit() {
            taskIsVisibleTo(otherMember);

            assertThatThrownBy(() -> taskService.updateTask(task.getId(),
                    new UpdateTaskCommand("Renamed", null, null, null, Priority.LOW, null), otherMember))
                    .isInstanceOf(ForbiddenOperationException.class);
            verify(taskRepository, never()).save(any());
        }

        @Test
        void projectOwnerCanEditAnyTaskInTheProject() {
            CurrentUser owner = new CurrentUser(projectOwnerId, "owner@test.dev", Role.MEMBER);
            taskIsVisibleTo(owner);
            saveReturnsArgument();

            taskService.updateTask(task.getId(),
                    new UpdateTaskCommand("By owner", null, null, null, Priority.LOW, null), owner);

            verify(taskRepository).save(task);
        }

        @Test
        void assigneeCanChangeStatus() {
            taskIsVisibleTo(otherMember);
            when(assignmentRepository.exists(task.getId(), otherMember.id())).thenReturn(true);
            saveReturnsArgument();

            TaskResponse response = taskService.changeStatus(task.getId(),
                    new ChangeTaskStatusCommand(TaskStatus.IN_PROGRESS), otherMember);

            assertThat(response.status()).isEqualTo(TaskStatus.IN_PROGRESS);
        }

        @Test
        void nonAssigneeCannotChangeStatus() {
            taskIsVisibleTo(otherMember);
            when(assignmentRepository.exists(task.getId(), otherMember.id())).thenReturn(false);

            assertThatThrownBy(() -> taskService.changeStatus(task.getId(),
                    new ChangeTaskStatusCommand(TaskStatus.IN_PROGRESS), otherMember))
                    .isInstanceOf(ForbiddenOperationException.class);
        }

        @Test
        void deleteRemovesSubtasksThenTheTask() {
            UUID subtaskId = UUID.randomUUID();
            taskIsVisibleTo(creator);
            when(taskRepository.findSubtaskIds(task.getId())).thenReturn(List.of(subtaskId));

            taskService.deleteTask(task.getId(), creator);

            InOrder order = inOrder(taskRepository);
            order.verify(taskRepository).deleteById(subtaskId);
            order.verify(taskRepository).deleteById(task.getId());
        }

        @Test
        void otherMembersCannotDelete() {
            taskIsVisibleTo(otherMember);

            assertThatThrownBy(() -> taskService.deleteTask(task.getId(), otherMember))
                    .isInstanceOf(ForbiddenOperationException.class);
            verify(taskRepository, never()).deleteById(any());
        }
    }
}
