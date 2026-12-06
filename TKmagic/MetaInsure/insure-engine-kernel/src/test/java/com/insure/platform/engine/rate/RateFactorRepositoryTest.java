package com.insure.platform.engine.rate;

import org.junit.jupiter.api.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RateFactorRepositoryTest {
    @Test
    void cachesAnExistingFactorAndAllowsMissingRowsToBeAddedLater() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(BigDecimal.class), eq("MED"), eq("ADULT")))
                .thenThrow(new EmptyResultDataAccessException(1)).thenReturn(new BigDecimal("220.00"));
        RateFactorRepository factors = new RateFactorRepository(jdbc);

        assertThat(factors.find("MED", "ADULT")).isEmpty();
        assertThat(factors.find("MED", "ADULT")).contains(new BigDecimal("220.00"));
        assertThat(factors.find("MED", "ADULT")).contains(new BigDecimal("220.00"));
        verify(jdbc, times(2)).queryForObject(anyString(), eq(BigDecimal.class), eq("MED"), eq("ADULT"));
    }
}
