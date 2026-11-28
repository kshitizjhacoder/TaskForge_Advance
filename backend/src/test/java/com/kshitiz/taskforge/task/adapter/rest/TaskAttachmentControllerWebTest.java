package com.kshitiz.taskforge.task.adapter.rest;

import com.kshitiz.taskforge.common.exception.StorageUnavailableException;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import com.kshitiz.taskforge.task.application.TaskAttachmentService;
import com.kshitiz.taskforge.task.application.dto.AttachmentDownload;
import com.kshitiz.taskforge.task.application.dto.AttachmentResponse;
import com.kshitiz.taskforge.task.application.dto.UploadedFile;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web tests for {@link TaskAttachmentController}: multipart upload, streamed download
 * headers and the 503 when file storage is down.
 */
@WebMvcTest(TaskAttachmentController.class)
class TaskAttachmentControllerWebTest extends WebSliceTestSupport {

    @MockitoBean
    private TaskAttachmentService attachmentService;

    private final UUID taskId = UUID.randomUUID();
    private final UUID attachmentId = UUID.randomUUID();

    /** Metadata of an uploaded "notes.txt". */
    private AttachmentResponse attachment() {
        return new AttachmentResponse(attachmentId, taskId, "notes.txt", "text/plain", 5, member.id(), Instant.now());
    }

    @Test
    void uploadPassesTheFileToTheServiceAndReturns201() throws Exception {
        when(attachmentService.upload(eq(taskId), any(), eq(member))).thenReturn(attachment());
        MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain",
                "hello".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(as(member, multipart("/api/tasks/{taskId}/attachments", taskId).file(file)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("notes.txt"));

        ArgumentCaptor<UploadedFile> sent = ArgumentCaptor.forClass(UploadedFile.class);
        verify(attachmentService).upload(eq(taskId), sent.capture(), eq(member));
        assertThat(sent.getValue().fileName()).isEqualTo("notes.txt");
        assertThat(sent.getValue().contentType()).isEqualTo("text/plain");
        assertThat(sent.getValue().sizeBytes()).isEqualTo(5);
    }

    @Test
    void storageOutageIs503() throws Exception {
        when(attachmentService.upload(eq(taskId), any(), eq(member)))
                .thenThrow(new StorageUnavailableException("File storage is unavailable", null));
        MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain", new byte[5]);

        mockMvc.perform(as(member, multipart("/api/tasks/{taskId}/attachments", taskId).file(file)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(problem(503));
    }

    @Test
    void listsAttachments() throws Exception {
        when(attachmentService.listAttachments(taskId, member)).thenReturn(List.of(attachment()));

        mockMvc.perform(as(member, get("/api/tasks/{taskId}/attachments", taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(attachmentId.toString()));
    }

    @Test
    void downloadStreamsTheFileAsAnAttachment() throws Exception {
        byte[] bytes = "hello".getBytes(StandardCharsets.UTF_8);
        when(attachmentService.download(attachmentId, member)).thenReturn(
                new AttachmentDownload("notes.txt", "text/plain", bytes.length, new ByteArrayInputStream(bytes)));

        mockMvc.perform(as(member, get("/api/attachments/{id}/content", attachmentId)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("attachment")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("notes.txt")))
                .andExpect(header().longValue(HttpHeaders.CONTENT_LENGTH, bytes.length))
                .andExpect(content().contentType("text/plain"))
                .andExpect(content().bytes(bytes));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(as(member, delete("/api/attachments/{id}", attachmentId))).andExpect(status().isNoContent());
        verify(attachmentService).deleteAttachment(attachmentId, member);
    }
}
