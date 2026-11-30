package com.kshitiz.taskforge.ai.adapter.rest;

import com.kshitiz.taskforge.ai.application.TaskBreakdownService;
import com.kshitiz.taskforge.ai.application.dto.AiStatusResponse;
import com.kshitiz.taskforge.ai.application.dto.BreakdownResponse;
import com.kshitiz.taskforge.ai.domain.model.SubtaskSuggestion;
import com.kshitiz.taskforge.common.exception.AiInvalidResponseException;
import com.kshitiz.taskforge.common.exception.AiQuotaExceededException;
import com.kshitiz.taskforge.common.exception.AiUnavailableException;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import com.kshitiz.taskforge.task.domain.model.Priority;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web tests for {@link AiController}: suggestions and the AI-specific error codes
 * (429 quota, 503 unavailable, 502 unusable answer).
 */
@WebMvcTest(AiController.class)
class AiControllerWebTest extends WebSliceTestSupport {

    @MockitoBean
    private TaskBreakdownService breakdownService;

    private final UUID taskId = UUID.randomUUID();

    /** Sends a breakdown request for {@code taskId} as {@code member}. */
    private ResultActions requestBreakdown() throws Exception {
        return mockMvc.perform(as(member, post("/api/tasks/{taskId}/ai/breakdown", taskId)));
    }

    @Test
    void returnsSuggestionsAndRemainingQuota() throws Exception {
        when(breakdownService.suggestBreakdown(taskId, member)).thenReturn(new BreakdownResponse(taskId,
                List.of(new SubtaskSuggestion("Design form", "Fields and errors", Priority.HIGH)), 9));

        requestBreakdown()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suggestions[0].title").value("Design form"))
                .andExpect(jsonPath("$.suggestions[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.remainingToday").value(9));
    }

    @Test
    void quotaExceededIs429() throws Exception {
        when(breakdownService.suggestBreakdown(taskId, member))
                .thenThrow(new AiQuotaExceededException("Daily AI limit reached"));

        requestBreakdown().andExpect(status().isTooManyRequests()).andExpect(problem(429));
    }

    @Test
    void disabledAiIs503() throws Exception {
        when(breakdownService.suggestBreakdown(taskId, member))
                .thenThrow(new AiUnavailableException("AI features are turned off"));

        requestBreakdown().andExpect(status().isServiceUnavailable()).andExpect(problem(503));
    }

    @Test
    void unusableAnswerIs502() throws Exception {
        when(breakdownService.suggestBreakdown(taskId, member))
                .thenThrow(new AiInvalidResponseException("The AI answer could not be used"));

        requestBreakdown().andExpect(status().isBadGateway()).andExpect(problem(502));
    }

    @Test
    void statusShowsProviderAndQuota() throws Exception {
        when(breakdownService.status(member)).thenReturn(new AiStatusResponse(true, "fake", 10, 7));

        mockMvc.perform(as(member, get("/api/ai/status")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.remainingToday").value(7));
    }
}
