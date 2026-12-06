package com.insure.platform.engine.rate;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;

/** 按表编码和因子键缓存基础费率；缺失行不缓存，以便补录后立即生效。 */
@Repository
public class RateFactorRepository {
    private record Key(String tableCode, String factorKey) {}

    private final JdbcTemplate jdbc;
    private final Cache<Key, BigDecimal> rates = Caffeine.newBuilder()
            .maximumSize(2048).expireAfterWrite(Duration.ofMinutes(5)).build();

    public RateFactorRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<BigDecimal> find(String tableCode, String factorKey) {
        return Optional.ofNullable(rates.get(new Key(tableCode, factorKey), this::load));
    }

    private BigDecimal load(Key key) {
        try {
            return jdbc.queryForObject("""
                    SELECT base_rate FROM t_rate_factor WHERE table_code = ? AND factor_key = ?
                    """, BigDecimal.class, key.tableCode(), key.factorKey());
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }
}
