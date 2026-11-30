package com.kshitiz.taskforge.user.adapter.rest;

import com.kshitiz.taskforge.common.domain.PageQuery;
import com.kshitiz.taskforge.common.domain.PageResult;
import com.kshitiz.taskforge.common.exception.BusinessRuleViolationException;
import com.kshitiz.taskforge.common.exception.ResourceNotFoundException;
import com.kshitiz.taskforge.common.security.CurrentUser;
import com.kshitiz.taskforge.common.security.Role;
import com.kshitiz.taskforge.support.TestResponses;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import com.kshitiz.taskforge.user.application.UserService;
import com.kshitiz.taskforge.user.application.dto.AssignManagerCommand;
import com.kshitiz.taskforge.user.application.dto.ChangeRoleCommand;
import com.kshitiz.taskforge.user.domain.model.UserSearchCriteria;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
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
 * Web tests for {@link UserController}: admin-only operations, search parameters, validation.
 */
@WebMvcTest(UserController.class)
class UserControllerWebTest extends WebSliceTestSupport {

    private static final String NEW_USER = """
            {"fullName": "New", "email": "new@test.dev", "password": "password123", "role": "MANAGER"}
            """;

    @MockitoBean
    private UserService userService;

    @Test
    void onlyAdminsCreateUsers() throws Exception {
        mockMvc.perform(asWithJson(member, post("/api/users"), NEW_USER))
                .andExpect(status().isForbidden())
                .andExpect(problem(403));
        verifyNoInteractions(userService);

        CurrentUser created = new CurrentUser(UUID.randomUUID(), "new@test.dev", Role.MANAGER);
        when(userService.createUser(any())).thenReturn(TestResponses.user(created));
        mockMvc.perform(asWithJson(admin, post("/api/users"), NEW_USER))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/users/" + created.id()));
    }

    @Test
    void createUserRequiresARole() throws Exception {
        mockMvc.perform(asWithJson(admin, post("/api/users"),
                        "{\"fullName\": \"New\", \"email\": \"new@test.dev\", \"password\": \"password123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.role").exists());
    }

    @Test
    void searchPassesFiltersAndPaging() throws Exception {
        when(userService.searchUsers(any(), any()))
                .thenReturn(new PageResult<>(List.of(TestResponses.user(member)), 1, 5, 6, 2));

        mockMvc.perform(as(member, get("/api/users")
                        .param("name", "ravi").param("role", "MEMBER")
                        .param("page", "1").param("size", "5").param("sort", "email").param("direction", "asc")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value("member@test.dev"))
                .andExpect(jsonPath("$.totalPages").value(2));
        verify(userService).searchUsers(new UserSearchCriteria("ravi", Role.MEMBER), new PageQuery(1, 5, "email", true));
    }

    @Test
    void unknownUserIs404() throws Exception {
        UUID id = UUID.randomUUID();
        when(userService.getUser(id)).thenThrow(ResourceNotFoundException.of("User", id));

        mockMvc.perform(as(member, get("/api/users/{id}", id)))
                .andExpect(status().isNotFound())
                .andExpect(problem(404));
    }

    @Test
    void changeRoleIsAdminOnlyAndProtectsTheLastAdmin() throws Exception {
        UUID id = UUID.randomUUID();
        mockMvc.perform(asWithJson(manager, put("/api/users/{id}/role", id), "{\"role\": \"ADMIN\"}"))
                .andExpect(status().isForbidden());

        when(userService.changeRole(id, new ChangeRoleCommand(Role.MEMBER)))
                .thenThrow(new BusinessRuleViolationException("The last admin cannot be removed or demoted"));
        mockMvc.perform(asWithJson(admin, put("/api/users/{id}/role", id), "{\"role\": \"MEMBER\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(problem(422));
    }

    @Test
    void adminAssignsAManager() throws Exception {
        UUID id = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        when(userService.assignManager(id, new AssignManagerCommand(managerId))).thenReturn(TestResponses.user(member));

        mockMvc.perform(asWithJson(admin, put("/api/users/{id}/manager", id), "{\"managerId\": \"%s\"}".formatted(managerId)))
                .andExpect(status().isOk());
        verify(userService).assignManager(id, new AssignManagerCommand(managerId));
    }

    @Test
    void listsDirectReports() throws Exception {
        when(userService.getDirectReports(manager.id())).thenReturn(List.of(TestResponses.user(member)));

        mockMvc.perform(as(member, get("/api/users/{id}/direct-reports", manager.id())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(member.id().toString()));
    }

    @Test
    void deleteIsAdminOnlyAndReturns204() throws Exception {
        UUID id = UUID.randomUUID();
        mockMvc.perform(as(manager, delete("/api/users/{id}", id))).andExpect(status().isForbidden());

        mockMvc.perform(as(admin, delete("/api/users/{id}", id))).andExpect(status().isNoContent());
        verify(userService).deleteUser(id);
    }
}
