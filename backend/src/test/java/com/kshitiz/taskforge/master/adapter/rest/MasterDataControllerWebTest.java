package com.kshitiz.taskforge.master.adapter.rest;

import com.kshitiz.taskforge.master.application.MasterDataService;
import com.kshitiz.taskforge.master.domain.model.MasterItem;
import com.kshitiz.taskforge.master.domain.model.MasterType;
import com.kshitiz.taskforge.support.WebSliceTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web tests for {@link MasterDataController}.
 */
@WebMvcTest(MasterDataController.class)
class MasterDataControllerWebTest extends WebSliceTestSupport {

    private static final MasterItem HIGH = new MasterItem("HIGH", "High", null, 3, "#F59E0B", true);

    @MockitoBean
    private MasterDataService masterDataService;

    @Test
    void returnsAllTypesInOneCall() throws Exception {
        when(masterDataService.getAllActiveItems()).thenReturn(Map.of("priorities", List.of(HIGH)));

        mockMvc.perform(as(member, get("/api/master")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.priorities[0].code").value("HIGH"))
                .andExpect(jsonPath("$.priorities[0].color").value("#F59E0B"))
                // "active" is internal: only active items are returned anyway
                .andExpect(jsonPath("$.priorities[0].active").doesNotExist());
    }

    @Test
    void returnsOneTypeByItsUrlName() throws Exception {
        when(masterDataService.getActiveItems(MasterType.PRIORITY)).thenReturn(List.of(HIGH));

        mockMvc.perform(as(member, get("/api/master/priorities")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].label").value("High"));
    }

    @Test
    void unknownTypeIs404() throws Exception {
        mockMvc.perform(as(member, get("/api/master/colours")))
                .andExpect(status().isNotFound())
                .andExpect(problem(404));
        verifyNoInteractions(masterDataService);
    }

    @Test
    void requiresLogin() throws Exception {
        mockMvc.perform(get("/api/master")).andExpect(status().isUnauthorized());
    }
}
