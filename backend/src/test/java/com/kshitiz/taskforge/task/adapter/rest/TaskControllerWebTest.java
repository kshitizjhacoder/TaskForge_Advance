package com.kshitiz.taskforge.task.adapter.rest;

import com.kshitiz.taskforge.common.domain.PageQuery;
import com.kshitiz.taskforge.common.domain.PageResult;
import com.kshitiz.taskforge.common.exception.BusinessRuleViolationException;
import com.kshitiz.taskforge.support.TestResponses;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import com.kshitiz.taskforge.task.application.TaskService;
import com.kshitiz.taskforge.task.application.dto.ChangeTaskStatusCommand;
import com.kshitiz.taskforge.task.application.dto.TaskResponse;
import com.kshitiz.taskforge.task.domain.model.Priority;
import com.kshitiz.taskforge.task.domain.model.TaskSearchCriteria;
import com.kshitiz.taskforge.task.domain.model.TaskStatus;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web tests for {@link TaskController}: request mapping, validation, search parameters and
 * the error codes tasks can produce (422, 409, 500).
 */
@WebMvcTest(TaskController.class)
class TaskControllerWebTest extends WebSliceTestSupport {

    @MockitoBean
    private TaskService taskService;

    private final UUID taskId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();

    /** A task created by {@code member}. */
    private TaskResponse task() {
        return TestResponses.task(taskId, projectId, member.id());
    }

    @Test
    void createUsesTheLoggedInUserAndReturnsLocation() throws Exception {
        when(taskService.createTask(any(), eq(member))).thenReturn(task());

        mockMvc.perform(asWithJson(member, post("/api/tasks"), "{\"title\": \"T\", \"projectId\": \"%s\"}".formatted(projectId)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/tasks/" + taskId))
                .andExpect(jsonPath("$.createdBy").value(member.id().toString()));
        verify(taskService).createTask(any(), eq(member));
    }

    @Test
    void createWithoutProjectIsABadRequest() throws Exception {
        mockMvc.perform(asWithJson(member, post("/api/tasks"), "{\"title\": \"T\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.projectId").exists());
        verifyNoInteractions(taskService);
    }

    @Test
    void createSubtasksReturns201() throws Exception {
        when(taskService.createSubtasks(eq(taskId), any(), eq(member))).thenReturn(List.of(task()));

        mockMvc.perform(asWithJson(member, post("/api/tasks/{id}/subtasks", taskId),
                        "{\"subtasks\": [{\"title\": \"Step 1\", \"priority\": \"HIGH\"}]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].id").value(taskId.toString()));
    }

    @Test
    void createSubtasksNeedsAtLeastOne() throws Exception {
        mockMvc.perform(asWithJson(member, post("/api/tasks/{id}/subtasks", taskId), "{\"subtasks\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.subtasks").exists());
    }

    @Test
    void searchMapsEveryFilterAndPaging() throws Exception {
        UUID assigneeId = UUID.randomUUID();
        when(taskService.searchTasks(any(), any(), eq(member))).thenReturn(new PageResult<>(List.of(task()), 0, 10, 1, 1));

        mockMvc.perform(as(member, get("/api/tasks")
                        .param("q", "login").param("status", "IN_PROGRESS").param("priority", "HIGH")
                        .param("projectId", projectId.toString()).param("assigneeId", assigneeId.toString())
                        .param("dueFrom", "2026-12-01").param("dueTo", "2026-12-31")
                        .param("size", "10").param("direction", "asc")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        verify(taskService).searchTasks(
                TaskSearchCriteria.of("login", TaskStatus.IN_PROGRESS, Priority.HIGH, projectId, null, null, assigneeId,
                        LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)),
                new PageQuery(0, 10, "createdAt", true), member);
    }

    @Test
    void unknownStatusFilterIs400() throws Exception {
        mockMvc.perform(as(member, get("/api/tasks").param("status", "SOMEDAY")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(taskService);
    }

    @Test
    void getReturnsTheTask() throws Exception {
        when(taskService.getTask(taskId, member)).thenReturn(task());

        mockMvc.perform(as(member, get("/api/tasks/{id}", taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TO_DO"));
    }

    @Test
    void updateRequiresPriority() throws Exception {
        mockMvc.perform(asWithJson(member, put("/api/tasks/{id}", taskId), "{\"title\": \"T\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.priority").exists());
    }

    @Test
    void concurrentEditIs409() throws Exception {
        when(taskService.updateTask(eq(taskId), any(), eq(member)))
                .thenThrow(new ObjectOptimisticLockingFailureException("TaskJpaEntity", taskId));

        mockMvc.perform(asWithJson(member, put("/api/tasks/{id}", taskId), "{\"title\": \"T\", \"priority\": \"LOW\"}"))
                .andExpect(status().isConflict())
                .andExpect(problem(409));
    }

    @Test
    void invalidStatusMoveIs422() throws Exception {
        when(taskService.changeStatus(taskId, new ChangeTaskStatusCommand(TaskStatus.DONE), member))
                .thenThrow(new BusinessRuleViolationException("Cannot move a task from TO_DO to DONE"));

        mockMvc.perform(asWithJson(member, patch("/api/tasks/{id}/status", taskId), "{\"status\": \"DONE\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Cannot move a task from TO_DO to DONE"));
    }

    @Test
    void unexpectedErrorsAre500WithoutDetails() throws Exception {
        when(taskService.getTask(taskId, member)).thenThrow(new IllegalStateException("db password is wrong"));

        mockMvc.perform(as(member, get("/api/tasks/{id}", taskId)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Something went wrong on our side. Please try again later."));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(as(member, delete("/api/tasks/{id}", taskId))).andExpect(status().isNoContent());
        verify(taskService).deleteTask(taskId, member);
    }
}
