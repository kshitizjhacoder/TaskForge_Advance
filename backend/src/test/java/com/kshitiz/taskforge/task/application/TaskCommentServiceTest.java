package com.kshitiz.taskforge.task.application;

import com.kshitiz.taskforge.common.exception.ForbiddenOperationException;
import com.kshitiz.taskforge.common.exception.ResourceNotFoundException;
import com.kshitiz.taskforge.common.security.CurrentUser;
import com.kshitiz.taskforge.common.security.Role;
import com.kshitiz.taskforge.task.application.dto.AddCommentCommand;
import com.kshitiz.taskforge.task.application.dto.CommentResponse;
import com.kshitiz.taskforge.task.application.dto.EditCommentCommand;
import com.kshitiz.taskforge.task.domain.model.TaskComment;
import com.kshitiz.taskforge.task.domain.port.TaskCommentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link TaskCommentService}: task visibility and author-only rules.
 * The task service's visibility check is mocked; here it simply passes.
 */
@ExtendWith(MockitoExtension.class)
class TaskCommentServiceTest {

    @Mock
    private TaskCommentRepository commentRepository;
    @Mock
    private TaskService taskService;
    @InjectMocks
    private TaskCommentService commentService;

    private final CurrentUser author = new CurrentUser(UUID.randomUUID(), "author@test.dev", Role.MEMBER);
    private final CurrentUser otherMember = new CurrentUser(UUID.randomUUID(), "other@test.dev", Role.MEMBER);
    private final CurrentUser admin = new CurrentUser(UUID.randomUUID(), "admin@test.dev", Role.ADMIN);
    private final UUID taskId = UUID.randomUUID();
    private final TaskComment comment = TaskComment.write(taskId, author.id(), "First!");

    /** Makes {@code comment} exist. */
    private void commentExists() {
        when(commentRepository.findById(comment.getId())).thenReturn(Optional.of(comment));
    }

    @Test
    void addsCommentAsTheActorAfterCheckingTheTask() {
        when(commentRepository.save(any(TaskComment.class))).thenAnswer(call -> call.getArgument(0));

        CommentResponse response = commentService.addComment(taskId, new AddCommentCommand("  Looks good "), author);

        verify(taskService).loadAccessibleTask(taskId, author);
        assertThat(response.authorId()).isEqualTo(author.id());
        assertThat(response.content()).isEqualTo("Looks good");
    }

    @Test
    void listsCommentsOfAVisibleTask() {
        when(commentRepository.findByTaskId(taskId)).thenReturn(List.of(comment));

        assertThat(commentService.listComments(taskId, otherMember))
                .extracting(CommentResponse::content).containsExactly("First!");
        verify(taskService).loadAccessibleTask(taskId, otherMember);
    }

    @Test
    void authorCanEdit() {
        commentExists();
        when(commentRepository.save(comment)).thenReturn(comment);

        CommentResponse response = commentService.editComment(comment.getId(), new EditCommentCommand("Edited"), author);

        assertThat(response.content()).isEqualTo("Edited");
    }

    @Test
    void othersCannotEditEvenAdmins() {
        commentExists();

        assertThatThrownBy(() -> commentService.editComment(comment.getId(), new EditCommentCommand("x"), admin))
                .isInstanceOf(ForbiddenOperationException.class);
        verify(commentRepository, never()).save(any());
    }

    @Test
    void adminCanDelete() {
        commentExists();

        commentService.deleteComment(comment.getId(), admin);

        verify(commentRepository).deleteById(comment.getId());
    }

    @Test
    void otherMembersCannotDelete() {
        commentExists();

        assertThatThrownBy(() -> commentService.deleteComment(comment.getId(), otherMember))
                .isInstanceOf(ForbiddenOperationException.class);
        verify(commentRepository, never()).deleteById(any());
    }

    @Test
    void unknownCommentIsNotFound() {
        UUID id = UUID.randomUUID();
        when(commentRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> commentService.deleteComment(id, author)).isInstanceOf(ResourceNotFoundException.class);
    }
}
