package com.kshitiz.taskforge.common.domain;

import com.kshitiz.taskforge.common.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for the shared paging types {@link PageQuery} and {@link PageResult}.
 */
class PagingTest {

    @Test
    void pageQueryRejectsNegativePage() {
        assertThatThrownBy(() -> new PageQuery(-1, 20, null, true)).isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void pageQueryRejectsSizeOutsideTheAllowedRange() {
        assertThatThrownBy(() -> new PageQuery(0, 0, null, true)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> new PageQuery(0, PageQuery.MAX_SIZE + 1, null, true))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(String.valueOf(PageQuery.MAX_SIZE));
    }

    @Test
    void pageResultMapKeepsThePagingNumbers() {
        PageResult<Integer> page = new PageResult<>(List.of(1, 2), 3, 2, 8, 4);

        PageResult<String> mapped = page.map(n -> "#" + n);

        assertThat(mapped).isEqualTo(new PageResult<>(List.of("#1", "#2"), 3, 2, 8, 4));
    }
}
