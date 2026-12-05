package com.claimflow.shared.security.dev;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stand-in for an identity provider's user directory (local profile only). */
@Component
@ConditionalOnProperty(name = "claimflow.security.dev-tokens.enabled", havingValue = "true")
public class DevUserDirectory {

    private static final RowMapper<DevUser> ROW = (rs, i) -> new DevUser(rs.getObject("id", UUID.class),
            rs.getString("name"), rs.getString("role"), rs.getString("market"), rs.getString("description"));

    private final JdbcTemplate jdbc;

    public DevUserDirectory(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<DevUser> all() {
        return jdbc.query("""
                select id, name, role, market, description from dev_user
                order by case role when 'CLAIMANT' then 0 when 'HANDLER' then 1 else 2 end, market nulls last, name
                """, ROW);
    }

    public Optional<DevUser> find(UUID id) {
        return jdbc.query("select id, name, role, market, description from dev_user where id = ?", ROW, id)
                .stream().findFirst();
    }

    public List<DevUser> byRole(String role) {
        return all().stream().filter(u -> u.role().equals(role)).toList();
    }
}
