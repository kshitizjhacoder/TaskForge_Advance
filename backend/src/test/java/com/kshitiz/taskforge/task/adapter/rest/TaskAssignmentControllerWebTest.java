package com.kshitiz.taskforge.task.adapter.rest;

import com.kshitiz.taskforge.common.exception.DuplicateResourceException;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import com.kshitiz.taskforge.task.application.TaskAssignmentService;
import com.kshitiz.taskforge.task.application.dto.AssignUserCommand;
import com.kshitiz.taskforge.task.application.dto.AssignmentResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web tests for {@link TaskAssignmentController}.
 */
@WebMvcTest(TaskAssignmentController.class)
class TaskAssignmentControllerWebTest extends WebSliceTestSupport {

    @MockitoBean
    private TaskAssignmentService assignmentService;

    private final UUID taskId = UUID.randomUUID();

    @Test
    void assignReturns201() throws Exception {
        when(assignmentService.assignUser(taskId, new AssignUserCommand(member.id()), manager))
                .thenReturn(new AssignmentResponse(taskId, member.id(), Instant.now()));

        mockMvc.perform(asWithJson(manager, post("/api/tasks/{taskId}/assignees", taskId),
                        "{\"userId\": \"%s\"}".formatted(member.id())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(member.id().toString()));
    }

    @Test
    void assignRequiresAUserId() throws Exception {
        mockMvc.perform(asWithJson(manager, post("/api/tasks/{taskId}/assignees", taskId), "{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.userId").exists());
        verifyNoInteractions(assignmentService);
    }

    @Test
    void assigningTwiceIs409() throws Exception {
        when(assignmentService.assignUser(taskId, new AssignUserCommand(member.id()), manager))
                .thenThrow(new DuplicateResourceException("This user is already assigned to the task"));

        mockMvc.perform(asWithJson(manager, post("/api/tasks/{taskId}/assignees", taskId),
                        "{\"userId\": \"%s\"}".formatted(member.id())))
                .andExpect(status().isConflict());
    }

    @Test
    void listsAssignees() throws Exception {
        when(assignmentService.listAssignees(taskId, member))
                .thenReturn(List.of(new AssignmentResponse(taskId, member.id(), Instant.now())));

        mockMvc.perform(as(member, get("/api/tasks/{taskId}/assignees", taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].taskId").value(taskId.toString()));
    }

    @Test
    void unassignReturns204() throws Exception {
        mockMvc.perform(as(manager, delete("/api/tasks/{taskId}/assignees/{userId}", taskId, member.id())))
                .andExpect(status().isNoContent());
        verify(assignmentService).unassignUser(taskId, member.id(), manager);
    }

    @Test
    void malformedIdIs400() throws Exception {
        mockMvc.perform(as(member, get("/api/tasks/{taskId}/assignees", "not-a-uuid")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(assignmentService);
    }
}
