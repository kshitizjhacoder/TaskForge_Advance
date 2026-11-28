package com.kshitiz.taskforge.project.adapter.rest;

import com.kshitiz.taskforge.common.domain.PageQuery;
import com.kshitiz.taskforge.common.domain.PageResult;
import com.kshitiz.taskforge.common.exception.DuplicateResourceException;
import com.kshitiz.taskforge.common.exception.ForbiddenOperationException;
import com.kshitiz.taskforge.project.application.ProjectService;
import com.kshitiz.taskforge.project.application.dto.AddMemberCommand;
import com.kshitiz.taskforge.project.application.dto.ProjectMemberResponse;
import com.kshitiz.taskforge.project.application.dto.ProjectResponse;
import com.kshitiz.taskforge.project.application.dto.UpdateProjectCommand;
import com.kshitiz.taskforge.support.TestResponses;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
 * Web tests for {@link ProjectController}: who may create projects, validation, status
 * codes and paging defaults.
 */
@WebMvcTest(ProjectController.class)
class ProjectControllerWebTest extends WebSliceTestSupport {

    @MockitoBean
    private ProjectService projectService;

    private final UUID projectId = UUID.randomUUID();

    @Test
    void membersCannotCreateProjects() throws Exception {
        mockMvc.perform(asWithJson(member, post("/api/projects"), "{\"key\": \"TF\", \"name\": \"TaskForge\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(projectService);
    }

    @Test
    void managerCreatesProjectWithLocation() throws Exception {
        when(projectService.createProject(any(), eq(manager))).thenReturn(TestResponses.project(projectId, manager.id()));

        mockMvc.perform(asWithJson(manager, post("/api/projects"), "{\"key\": \"TF\", \"name\": \"TaskForge\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/projects/" + projectId))
                .andExpect(jsonPath("$.ownerId").value(manager.id().toString()));
    }

    @Test
    void projectKeyMustMatchThePattern() throws Exception {
        mockMvc.perform(asWithJson(manager, post("/api/projects"), "{\"key\": \"1-bad\", \"name\": \"TaskForge\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.key").value("must be 2-10 letters or digits, starting with a letter"));
    }

    @Test
    void listSortsByNameByDefault() throws Exception {
        when(projectService.listProjects(any(), any())).thenReturn(new PageResult<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(as(member, get("/api/projects"))).andExpect(status().isOk());

        verify(projectService).listProjects(member, new PageQuery(0, 20, "name", false));
    }

    @Test
    void getAndUpdateUseThePathId() throws Exception {
        ProjectResponse response = TestResponses.project(projectId, manager.id());
        when(projectService.getProject(projectId, member)).thenReturn(response);
        when(projectService.updateProject(projectId, new UpdateProjectCommand("New name", null), manager))
                .thenReturn(response);

        mockMvc.perform(as(member, get("/api/projects/{id}", projectId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value("TF"));
        mockMvc.perform(asWithJson(manager, put("/api/projects/{id}", projectId), "{\"name\": \"New name\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void nonOwnerDeleteIs403() throws Exception {
        doThrow(new ForbiddenOperationException("Only the project owner or an admin can do this"))
                .when(projectService).deleteProject(projectId, member);

        mockMvc.perform(as(member, delete("/api/projects/{id}", projectId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Only the project owner or an admin can do this"));
    }

    @Test
    void ownerDeleteIs204() throws Exception {
        mockMvc.perform(as(manager, delete("/api/projects/{id}", projectId))).andExpect(status().isNoContent());
        verify(projectService).deleteProject(projectId, manager);
    }

    @Test
    void membersCanBeListedAddedAndRemoved() throws Exception {
        ProjectMemberResponse membership = new ProjectMemberResponse(projectId, member.id(), false, Instant.now());
        when(projectService.listMembers(projectId, manager)).thenReturn(List.of(membership));
        when(projectService.addMember(projectId, new AddMemberCommand(member.id()), manager)).thenReturn(membership);

        mockMvc.perform(as(manager, get("/api/projects/{id}/members", projectId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].owner").value(false));
        mockMvc.perform(asWithJson(manager, post("/api/projects/{id}/members", projectId),
                        "{\"userId\": \"%s\"}".formatted(member.id())))
                .andExpect(status().isCreated());
        mockMvc.perform(as(manager, delete("/api/projects/{id}/members/{userId}", projectId, member.id())))
                .andExpect(status().isNoContent());
        verify(projectService).removeMember(projectId, member.id(), manager);
    }

    @Test
    void addingAnExistingMemberIs409() throws Exception {
        when(projectService.addMember(any(), any(), any()))
                .thenThrow(new DuplicateResourceException("This user is already a member of the project"));

        mockMvc.perform(asWithJson(manager, post("/api/projects/{id}/members", projectId),
                        "{\"userId\": \"%s\"}".formatted(member.id())))
                .andExpect(status().isConflict())
                .andExpect(problem(409));
    }
}
