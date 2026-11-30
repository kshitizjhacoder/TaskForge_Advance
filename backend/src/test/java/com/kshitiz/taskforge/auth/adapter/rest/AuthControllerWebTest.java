package com.kshitiz.taskforge.auth.adapter.rest;

import com.kshitiz.taskforge.auth.application.AuthService;
import com.kshitiz.taskforge.auth.application.dto.AuthResponse;
import com.kshitiz.taskforge.auth.application.dto.RefreshTokenCommand;
import com.kshitiz.taskforge.common.exception.AuthenticationFailedException;
import com.kshitiz.taskforge.common.exception.DuplicateResourceException;
import com.kshitiz.taskforge.support.TestResponses;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web tests for {@link AuthController}: public endpoints, validation and error mapping.
 */
@WebMvcTest(AuthController.class)
class AuthControllerWebTest extends WebSliceTestSupport {

    @MockitoBean
    private AuthService authService;

    /** Builds a public (no token) JSON POST to an auth endpoint. */
    private static MockHttpServletRequestBuilder postJson(String path, String json) {
        return post("/api/auth" + path).contentType(MediaType.APPLICATION_JSON).content(json);
    }

    /** Builds the tokens returned for {@code member}. */
    private AuthResponse tokens() {
        return new AuthResponse("access", "refresh", "Bearer", 900, TestResponses.user(member));
    }

    @Test
    void registerReturns201WithLocationOfTheNewUser() throws Exception {
        when(authService.register(any())).thenReturn(tokens());

        mockMvc.perform(postJson("/register",
                        "{\"fullName\": \"Ravi\", \"email\": \"ravi@test.dev\", \"password\": \"secret123\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/users/" + member.id()))
                .andExpect(jsonPath("$.accessToken").value("access"))
                .andExpect(jsonPath("$.user.role").value("MEMBER"));
    }

    @Test
    void registerValidatesEveryField() throws Exception {
        mockMvc.perform(postJson("/register", "{\"fullName\": \"\", \"email\": \"not-an-email\", \"password\": \"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(problem(400))
                .andExpect(jsonPath("$.errors.fullName").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
        verifyNoInteractions(authService);
    }

    @Test
    void registerWithTakenEmailIs409() throws Exception {
        when(authService.register(any())).thenThrow(new DuplicateResourceException("A user with this email already exists"));

        mockMvc.perform(postJson("/register",
                        "{\"fullName\": \"Ravi\", \"email\": \"ravi@test.dev\", \"password\": \"secret123\"}"))
                .andExpect(status().isConflict())
                .andExpect(problem(409))
                .andExpect(jsonPath("$.detail").value("A user with this email already exists"));
    }

    @Test
    void wrongPasswordIs401() throws Exception {
        when(authService.login(any())).thenThrow(new AuthenticationFailedException("Invalid email or password"));

        mockMvc.perform(postJson("/login", "{\"email\": \"ravi@test.dev\", \"password\": \"wrong-password\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(problem(401));
    }

    @Test
    void refreshExchangesTheRefreshToken() throws Exception {
        when(authService.refresh(new RefreshTokenCommand("old-refresh"))).thenReturn(tokens());

        mockMvc.perform(postJson("/refresh", "{\"refreshToken\": \"old-refresh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").value("refresh"));
        verify(authService).refresh(new RefreshTokenCommand("old-refresh"));
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mockMvc.perform(postJson("/login", "{not json"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(authService);
    }
}
