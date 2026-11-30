package com.kshitiz.taskforge.project.application;

import com.kshitiz.taskforge.common.domain.PageQuery;
import com.kshitiz.taskforge.common.domain.PageResult;
import com.kshitiz.taskforge.common.exception.BusinessRuleViolationException;
import com.kshitiz.taskforge.common.exception.DuplicateResourceException;
import com.kshitiz.taskforge.common.exception.ForbiddenOperationException;
import com.kshitiz.taskforge.common.exception.ResourceNotFoundException;
import com.kshitiz.taskforge.common.security.CurrentUser;
import com.kshitiz.taskforge.project.application.dto.AddMemberCommand;
import com.kshitiz.taskforge.project.application.dto.CreateProjectCommand;
import com.kshitiz.taskforge.project.application.dto.ProjectMemberResponse;
import com.kshitiz.taskforge.project.application.dto.ProjectResponse;
import com.kshitiz.taskforge.project.application.dto.UpdateProjectCommand;
import com.kshitiz.taskforge.project.domain.event.ProjectMemberRemovedEvent;
import com.kshitiz.taskforge.project.domain.model.Project;
import com.kshitiz.taskforge.project.domain.model.ProjectMember;
import com.kshitiz.taskforge.project.domain.port.ProjectMemberRepository;
import com.kshitiz.taskforge.project.domain.port.ProjectRepository;
import com.kshitiz.taskforge.user.application.UserService;
import com.kshitiz.taskforge.common.security.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProjectService} with mocked repositories.
 */
@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectMemberRepository memberRepository;
    @Mock
    private UserService userService;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @InjectMocks
    private ProjectService projectService;

    private final CurrentUser owner = new CurrentUser(UUID.randomUUID(), "owner@test.dev", Role.MANAGER);
    private final CurrentUser member = new CurrentUser(UUID.randomUUID(), "member@test.dev", Role.MEMBER);

    @Test
    void createAddsOwnerAsFirstMember() {
        when(projectRepository.existsByKey("TF")).thenReturn(false);
        when(projectRepository.save(any(Project.class))).thenAnswer(call -> call.getArgument(0));

        projectService.createProject(new CreateProjectCommand("tf", "TaskForge", null), owner);

        ArgumentCaptor<ProjectMember> membership = ArgumentCaptor.forClass(ProjectMember.class);
        verify(memberRepository).save(membership.capture());
        assertThat(membership.getValue().userId()).isEqualTo(owner.id());
    }

    @Test
    void duplicateKeyIsRejected() {
        when(projectRepository.existsByKey("TF")).thenReturn(true);

        assertThatThrownBy(() -> projectService.createProject(new CreateProjectCommand("TF", "Again", null), owner))
                .isInstanceOf(DuplicateResourceException.class);
        verify(projectRepository, never()).save(any());
    }

    @Test
    void nonMemberCannotSeeProject() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        when(projectRepository.findById(project.getId())).thenReturn(Optional.of(project));
        when(memberRepository.exists(project.getId(), member.id())).thenReturn(false);

        assertThatThrownBy(() -> projectService.getProject(project.getId(), member))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void ownerCannotBeRemoved() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        when(projectRepository.findById(project.getId())).thenReturn(Optional.of(project));
        when(memberRepository.exists(project.getId(), owner.id())).thenReturn(true);

        assertThatThrownBy(() -> projectService.removeMember(project.getId(), owner.id(), owner))
                .isInstanceOf(BusinessRuleViolationException.class);
    }

    @Test
    void removingMemberPublishesEvent() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        when(projectRepository.findById(project.getId())).thenReturn(Optional.of(project));
        when(memberRepository.exists(project.getId(), owner.id())).thenReturn(true);
        when(memberRepository.exists(project.getId(), member.id())).thenReturn(true);

        projectService.removeMember(project.getId(), member.id(), owner);

        verify(memberRepository).delete(project.getId(), member.id());
        verify(eventPublisher).publishEvent(new ProjectMemberRemovedEvent(project.getId(), member.id()));
    }

    /** Stores {@code project} and records which users are its members. */
    private void projectExistsWithMembers(Project project, CurrentUser... members) {
        when(projectRepository.findById(project.getId())).thenReturn(Optional.of(project));
        for (CurrentUser user : members) {
            when(memberRepository.exists(project.getId(), user.id())).thenReturn(true);
        }
    }

    @Test
    void adminSeesAnyProjectWithoutBeingAMember() {
        CurrentUser admin = new CurrentUser(UUID.randomUUID(), "admin@test.dev", Role.ADMIN);
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        projectExistsWithMembers(project);

        assertThat(projectService.getProject(project.getId(), admin).key()).isEqualTo("TF");
    }

    @Test
    void unknownProjectIsNotFound() {
        UUID id = UUID.randomUUID();
        when(projectRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> projectService.getProject(id, owner)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listsAllProjectsForAdminsAndOwnProjectsForOthers() {
        CurrentUser admin = new CurrentUser(UUID.randomUUID(), "admin@test.dev", Role.ADMIN);
        PageQuery pageQuery = new PageQuery(0, 20, "name", true);
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        PageResult<Project> page = new PageResult<>(List.of(project), 0, 20, 1, 1);
        when(projectRepository.findAll(pageQuery)).thenReturn(page);
        when(projectRepository.findByMember(member.id(), pageQuery)).thenReturn(page);

        assertThat(projectService.listProjects(admin, pageQuery).content()).hasSize(1);
        assertThat(projectService.listProjects(member, pageQuery).content())
                .extracting(ProjectResponse::key).containsExactly("TF");
    }

    @Test
    void ownerCanUpdateDetails() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        projectExistsWithMembers(project, owner);
        when(projectRepository.save(project)).thenReturn(project);

        ProjectResponse updated = projectService.updateProject(project.getId(),
                new UpdateProjectCommand("TaskForge v2", "New description"), owner);

        assertThat(updated.name()).isEqualTo("TaskForge v2");
        assertThat(updated.description()).isEqualTo("New description");
    }

    @Test
    void membersCannotUpdateOrDelete() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        projectExistsWithMembers(project, member);

        assertThatThrownBy(() -> projectService.updateProject(project.getId(),
                new UpdateProjectCommand("Mine now", null), member))
                .isInstanceOf(ForbiddenOperationException.class);
        assertThatThrownBy(() -> projectService.deleteProject(project.getId(), member))
                .isInstanceOf(ForbiddenOperationException.class);
        verify(projectRepository, never()).deleteById(any());
    }

    @Test
    void ownerCanDelete() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        projectExistsWithMembers(project, owner);

        projectService.deleteProject(project.getId(), owner);

        verify(projectRepository).deleteById(project.getId());
    }

    @Test
    void listsMembersWithTheOwnerFlagged() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        projectExistsWithMembers(project, member);
        when(memberRepository.findByProjectId(project.getId())).thenReturn(List.of(
                ProjectMember.of(project.getId(), owner.id()), ProjectMember.of(project.getId(), member.id())));

        List<ProjectMemberResponse> members = projectService.listMembers(project.getId(), member);

        assertThat(members).extracting(ProjectMemberResponse::owner).containsExactly(true, false);
    }

    @Test
    void ownerCanAddAnExistingUser() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        projectExistsWithMembers(project, owner);
        when(memberRepository.exists(project.getId(), member.id())).thenReturn(false);
        when(memberRepository.save(any())).thenAnswer(call -> call.getArgument(0));

        ProjectMemberResponse added = projectService.addMember(project.getId(), new AddMemberCommand(member.id()), owner);

        verify(userService).ensureUserExists(member.id());
        assertThat(added.userId()).isEqualTo(member.id());
        assertThat(added.owner()).isFalse();
    }

    @Test
    void addingAnExistingMemberIsADuplicate() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        projectExistsWithMembers(project, owner, member);

        assertThatThrownBy(() -> projectService.addMember(project.getId(), new AddMemberCommand(member.id()), owner))
                .isInstanceOf(DuplicateResourceException.class);
        verify(memberRepository, never()).save(any());
    }

    @Test
    void removingANonMemberIsNotFound() {
        Project project = Project.create("TF", "TaskForge", null, owner.id());
        projectExistsWithMembers(project, owner);

        assertThatThrownBy(() -> projectService.removeMember(project.getId(), member.id(), owner))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void isMemberAsksTheRepository() {
        UUID projectId = UUID.randomUUID();
        when(memberRepository.exists(projectId, member.id())).thenReturn(true);

        assertThat(projectService.isMember(projectId, member.id())).isTrue();
    }

    @Test
    void adminsSearchAllProjectsOthersOnlyTheirs() {
        CurrentUser admin = new CurrentUser(UUID.randomUUID(), "admin@test.dev", Role.ADMIN);
        List<UUID> memberProjects = List.of(UUID.randomUUID());
        when(memberRepository.findProjectIdsByUserId(member.id())).thenReturn(memberProjects);

        assertThat(projectService.visibleProjectIds(admin)).isEmpty();
        assertThat(projectService.visibleProjectIds(member)).contains(memberProjects);
    }
}
