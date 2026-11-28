package com.kshitiz.taskforge.support;

import com.kshitiz.taskforge.auth.adapter.security.JwtTokenProvider;
import com.kshitiz.taskforge.auth.adapter.security.SecurityConfig;
import com.kshitiz.taskforge.auth.config.SecurityProperties;
import com.kshitiz.taskforge.common.adapter.rest.ProblemDetailWriter;
import com.kshitiz.taskforge.common.security.CurrentUser;
import com.kshitiz.taskforge.common.security.Role;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * Shared setup for controller tests ({@code @WebMvcTest}).
 *
 * <p>A subclass adds {@code @WebMvcTest(SomeController.class)} and {@code @MockitoBean}s for
 * the services that controller uses. This class brings in the real security chain (JWT
 * filter, method security, 401/403 handlers), so every test runs through the same rules as
 * production, plus a few ready-made users and helpers. No database or Docker is needed.
 */
@Import({SecurityConfig.class, JwtTokenProvider.class, ProblemDetailWriter.class})
@EnableConfigurationProperties(SecurityProperties.class)
@ActiveProfiles("test")
public abstract class WebSliceTestSupport {

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider tokenProvider;

    protected final CurrentUser member = new CurrentUser(UUID.randomUUID(), "member@test.dev", Role.MEMBER);
    protected final CurrentUser manager = new CurrentUser(UUID.randomUUID(), "manager@test.dev", Role.MANAGER);
    protected final CurrentUser admin = new CurrentUser(UUID.randomUUID(), "admin@test.dev", Role.ADMIN);

    /**
     * Returns an Authorization header value with a fresh access token for {@code user}.
     *
     * @param user the user to log in as
     * @return "Bearer &lt;token&gt;"
     */
    protected String bearer(CurrentUser user) {
        return "Bearer " + tokenProvider.issueTokens(user).accessToken();
    }

    /**
     * Sends {@code request} as {@code user} (adds their access token).
     *
     * @param user    the user to log in as
     * @param request the request to send
     * @return the same request, with the Authorization header set
     */
    protected MockHttpServletRequestBuilder as(CurrentUser user, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, bearer(user));
    }

    /**
     * Sends {@code request} as {@code user} with a JSON body.
     *
     * @param user    the user to log in as
     * @param request the request to send
     * @param json    the request body
     * @return the same request, with token, content type and body set
     */
    protected MockHttpServletRequestBuilder asWithJson(CurrentUser user, MockHttpServletRequestBuilder request,
                                                       String json) {
        return as(user, request).contentType(MediaType.APPLICATION_JSON).content(json);
    }

    /**
     * Checks that the response is an RFC 7807 problem with the given status.
     *
     * @param status expected HTTP status code
     * @return a matcher for {@code andExpect}
     */
    protected static ResultMatcher problem(int status) {
        return result -> {
            content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON).match(result);
            jsonPath("$.status").value(status).match(result);
        };
    }
}
