package com.kshitiz.taskforge.auth.adapter.security;

import com.kshitiz.taskforge.auth.adapter.rest.AuthController;
import com.kshitiz.taskforge.auth.application.AuthService;
import com.kshitiz.taskforge.auth.application.dto.AuthResponse;
import com.kshitiz.taskforge.project.adapter.rest.ProjectController;
import com.kshitiz.taskforge.project.application.ProjectService;
import com.kshitiz.taskforge.support.TestResponses;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import com.kshitiz.taskforge.task.adapter.rest.TaskController;
import com.kshitiz.taskforge.task.application.TaskService;
import com.kshitiz.taskforge.user.adapter.rest.UserController;
import com.kshitiz.taskforge.user.application.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the cross-cutting security rules (tokens, public URLs) through the real filter chain.
 * Endpoint-specific rules (who may call what) are in each controller's own web test.
 */
@WebMvcTest(controllers = {AuthController.class, UserController.class, TaskController.class,
        ProjectController.class})
class SecurityRulesWebTest extends WebSliceTestSupport {

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private AuthService authService;
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private TaskService taskService;
    @MockitoBean
    private ProjectService projectService;

    @Test
    void protectedEndpointWithoutTokenIs401ProblemJson() throws Exception {
        mockMvc.perform(get("/api/tasks/{id}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(problem(401))
                .andExpect(jsonPath("$.detail").value("Authentication required. Send a Bearer access token."));
        verifyNoInteractions(taskService);
    }

    @Test
    void invalidTokenIs401WithClearMessage() throws Exception {
        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid or expired token. Log in again or refresh your token."));
    }

    @Test
    void refreshTokenCannotBeUsedForApiCalls() throws Exception {
        String refreshToken = tokenProvider.issueTokens(member).refreshToken();

        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginIsPublic() throws Exception {
        when(authService.login(any())).thenReturn(new AuthResponse("a", "r", "Bearer", 900, TestResponses.user(member)));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"member@test.dev\", \"password\": \"secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("a"));
    }

    @Test
    void tokenOwnerBecomesTheCurrentUser() throws Exception {
        when(userService.getUser(member.id())).thenReturn(TestResponses.user(member));

        mockMvc.perform(as(member, get("/api/users/me")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("member@test.dev"));
    }
}
