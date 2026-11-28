package com.kshitiz.taskforge.master.application;

import com.kshitiz.taskforge.master.domain.model.MasterItem;
import com.kshitiz.taskforge.master.domain.model.MasterType;
import com.kshitiz.taskforge.master.domain.port.MasterDataRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link MasterDataService} (active filtering, the "all types" view and the
 * start-up consistency check) and its runner {@link MasterDataConsistencyCheck}.
 */
@ExtendWith(MockitoExtension.class)
class MasterDataServiceTest {

    @Mock
    private MasterDataRepository repository;
    @InjectMocks
    private MasterDataService service;

    /** Builds a master row with the given code and active flag. */
    private static MasterItem item(String code, boolean active) {
        return new MasterItem(code, code.toLowerCase(), null, 1, null, active);
    }

    /** Makes every master table contain exactly the codes its Java enum expects. */
    private void tablesMatchEnums() {
        for (MasterType type : MasterType.values()) {
            when(repository.findAll(type)).thenReturn(type.expectedCodes().stream().map(code -> item(code, true)).toList());
        }
    }

    @Test
    void returnsOnlyActiveItems() {
        when(repository.findAll(MasterType.PRIORITY)).thenReturn(List.of(item("LOW", true), item("OLD", false)));

        assertThat(service.getActiveItems(MasterType.PRIORITY)).extracting(MasterItem::code).containsExactly("LOW");
    }

    @Test
    void returnsEveryTypeKeyedByItsUrlName() {
        when(repository.findAll(any())).thenReturn(List.of(item("X", true)));

        Map<String, List<MasterItem>> all = service.getAllActiveItems();

        assertThat(all).containsOnlyKeys("priorities", "task-statuses", "roles");
    }

    @Test
    void consistencyCheckPassesWhenTablesMatchEnums() {
        tablesMatchEnums();

        assertThatCode(service::verifyConsistency).doesNotThrowAnyException();
    }

    @Test
    void consistencyCheckListsMissingAndUnknownCodes() {
        tablesMatchEnums();
        when(repository.findAll(MasterType.PRIORITY))
                .thenReturn(List.of(item("LOW", true), item("MEDIUM", true), item("HIGH", true), item("URGENT", true)));

        assertThatThrownBy(service::verifyConsistency)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("missing in database [CRITICAL]")
                .hasMessageContaining("not defined in Java enum [URGENT]");
    }

    @Test
    void startupRunnerDelegatesToTheService() {
        MasterDataService mockedService = mock(MasterDataService.class);

        new MasterDataConsistencyCheck(mockedService).run(null);

        verify(mockedService).verifyConsistency();
    }

    @Test
    void masterTypesResolveFromUrlNames() {
        assertThat(MasterType.fromSlug("task-statuses")).contains(MasterType.TASK_STATUS);
        assertThat(MasterType.fromSlug("colours")).isEmpty();
        assertThat(MasterType.ROLE.expectedCodes()).isEqualTo(Set.of("ADMIN", "MANAGER", "MEMBER"));
    }
}
