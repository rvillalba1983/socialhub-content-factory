package com.socialhub.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class OffsetLimitUnitTest {

    @Test
    void offsetAndLimitHaveExactBounds() {
        assertThat(new OffsetLimit(0, 1, null).getOffset()).isZero();
        assertThatThrownBy(() -> new OffsetLimit(-1, 10, null)).hasMessage("offset no puede ser negativo");
        assertThatThrownBy(() -> new OffsetLimit(0, 0, null)).hasMessage("limit debe ser al menos 1");
        assertThatThrownBy(() -> new OffsetLimit(0, -5, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aMissingSortMeansUnsortedAndAGivenOneIsKept() {
        assertThat(new OffsetLimit(0, 10, null).getSort()).isEqualTo(Sort.unsorted());
        Sort by = Sort.by("name");
        assertThat(new OffsetLimit(0, 10, by).getSort()).isSameAs(by);
    }

    @Test
    void ofUsesZeroAndOneHundredByDefault() {
        OffsetLimit defaults = OffsetLimit.of(null, null, null);
        assertThat(defaults.getOffset()).isZero();
        assertThat(defaults.getPageSize()).isEqualTo(100);
        OffsetLimit given = OffsetLimit.of(30, 15, Sort.by("a"));
        assertThat(given.getOffset()).isEqualTo(30);
        assertThat(given.getPageSize()).isEqualTo(15);
        assertThat(given.getSort()).isEqualTo(Sort.by("a"));
    }

    @Test
    void thePageNumberIsTheOffsetDividedByTheLimit() {
        assertThat(new OffsetLimit(0, 10, null).getPageNumber()).isZero();
        assertThat(new OffsetLimit(9, 10, null).getPageNumber()).isZero();
        assertThat(new OffsetLimit(10, 10, null).getPageNumber()).isEqualTo(1);
        assertThat(new OffsetLimit(25, 10, null).getPageNumber()).isEqualTo(2);
    }

    @Test
    void nextPreviousFirstAndWithPageMoveByWholeLimits() {
        Sort by = Sort.by("x");
        OffsetLimit page = new OffsetLimit(25, 10, by);
        Pageable next = page.next();
        assertThat(next.getOffset()).isEqualTo(35);
        assertThat(next.getPageSize()).isEqualTo(10);
        assertThat(next.getSort()).isEqualTo(by);
        Pageable previous = page.previousOrFirst();
        assertThat(previous.getOffset()).isEqualTo(15);
        assertThat(previous.getSort()).isEqualTo(by);
        assertThat(new OffsetLimit(4, 10, by).previousOrFirst().getOffset()).isZero();
        assertThat(new OffsetLimit(10, 10, by).previousOrFirst().getOffset()).isZero();
        assertThat(new OffsetLimit(0, 10, by).previousOrFirst().getOffset()).isZero();
        Pageable first = page.first();
        assertThat(first.getOffset()).isZero();
        assertThat(first.getPageSize()).isEqualTo(10);
        assertThat(first.getSort()).isEqualTo(by);
        Pageable third = page.withPage(3);
        assertThat(third.getOffset()).isEqualTo(30);
        assertThat(third.getPageSize()).isEqualTo(10);
        assertThat(third.getSort()).isEqualTo(by);
        assertThat(page.withPage(Integer.MAX_VALUE).getOffset()).isEqualTo((long) Integer.MAX_VALUE * 10);
    }

    @Test
    void hasPreviousOnlyAfterTheFirstItem() {
        assertThat(new OffsetLimit(0, 10, null).hasPrevious()).isFalse();
        assertThat(new OffsetLimit(1, 10, null).hasPrevious()).isTrue();
        assertThat(new OffsetLimit(0, 10, null).isPaged()).isTrue();
    }
}
