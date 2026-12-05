package com.claimflow.notification.infrastructure;

import com.claimflow.notification.application.port.NotificationRepository;
import com.claimflow.notification.domain.Notification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

@Repository
class JdbcNotificationRepository implements NotificationRepository {

    private final JdbcTemplate jdbc;

    JdbcNotificationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(Notification n) {
        jdbc.update("""
                insert into notification (id, event_id, claim_id, claim_number, claimant_id, event_type, channel,
                                          message, created_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, n.id(), n.eventId(), n.claimId(), n.claimNumber(), n.claimantId(), n.eventType(),
                n.channel().name(), n.message(), Timestamp.from(n.createdAt()));
    }

    @Override
    public List<Notification> latestFor(UUID claimantId, int limit) {
        return jdbc.query("""
                        select * from notification where claimant_id = ? order by created_at desc, id limit ?
                        """,
                (rs, i) -> new Notification(rs.getObject("id", UUID.class), rs.getObject("event_id", UUID.class),
                        rs.getObject("claim_id", UUID.class), rs.getString("claim_number"),
                        rs.getObject("claimant_id", UUID.class), rs.getString("event_type"),
                        Notification.Channel.valueOf(rs.getString("channel")), rs.getString("message"),
                        rs.getTimestamp("created_at").toInstant()),
                claimantId, limit);
    }
}
