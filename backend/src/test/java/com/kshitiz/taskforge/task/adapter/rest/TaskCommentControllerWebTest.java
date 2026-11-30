package com.kshitiz.taskforge.task.adapter.rest;

import com.kshitiz.taskforge.common.exception.ForbiddenOperationException;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import com.kshitiz.taskforge.task.application.TaskCommentService;
import com.kshitiz.taskforge.task.application.dto.AddCommentCommand;
import com.kshitiz.taskforge.task.application.dto.CommentResponse;
import com.kshitiz.taskforge.task.application.dto.EditCommentCommand;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web tests for {@link TaskCommentController}.
 */
@WebMvcTest(TaskCommentController.class)
class TaskCommentControllerWebTest extends WebSliceTestSupport {

    @MockitoBean
    private TaskCommentService commentService;

    private final UUID taskId = UUID.randomUUID();
    private final UUID commentId = UUID.randomUUID();

    /** A comment by {@code member} with the given text. */
    private CommentResponse comment(String content) {
        return new CommentResponse(commentId, taskId, member.id(), content, Instant.now(), Instant.now());
    }

    @Test
    void addReturns201WithLocationOfTheComment() throws Exception {
        when(commentService.addComment(taskId, new AddCommentCommand("Looks good"), member)).thenReturn(comment("Looks good"));

        mockMvc.perform(asWithJson(member, post("/api/tasks/{taskId}/comments", taskId), "{\"content\": \"Looks good\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/comments/" + commentId))
                .andExpect(jsonPath("$.authorId").value(member.id().toString()));
    }

    @Test
    void blankCommentIs400() throws Exception {
        mockMvc.perform(asWithJson(member, post("/api/tasks/{taskId}/comments", taskId), "{\"content\": \"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.content").exists());
        verifyNoInteractions(commentService);
    }

    @Test
    void listsComments() throws Exception {
        when(commentService.listComments(taskId, member)).thenReturn(List.of(comment("First")));

        mockMvc.perform(as(member, get("/api/tasks/{taskId}/comments", taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content").value("First"));
    }

    @Test
    void editReturnsTheNewText() throws Exception {
        when(commentService.editComment(commentId, new EditCommentCommand("Edited"), member)).thenReturn(comment("Edited"));

        mockMvc.perform(asWithJson(member, put("/api/comments/{id}", commentId), "{\"content\": \"Edited\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Edited"));
    }

    @Test
    void deletingSomeoneElsesCommentIs403() throws Exception {
        doThrow(new ForbiddenOperationException("Only the author or an admin can delete a comment"))
                .when(commentService).deleteComment(commentId, manager);

        mockMvc.perform(as(manager, delete("/api/comments/{id}", commentId)))
                .andExpect(status().isForbidden())
                .andExpect(problem(403));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(as(member, delete("/api/comments/{id}", commentId))).andExpect(status().isNoContent());
        verify(commentService).deleteComment(commentId, member);
    }
}
