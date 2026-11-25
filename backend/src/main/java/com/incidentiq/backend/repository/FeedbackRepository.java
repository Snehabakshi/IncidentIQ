package com.incidentiq.backend.repository;

import com.incidentiq.backend.dto.FeedbackSummary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class FeedbackRepository {
    private final JdbcTemplate jdbcTemplate;
    public FeedbackRepository(JdbcTemplate jdbcTemplate){
        this.jdbcTemplate=jdbcTemplate;
    }
    public void upsert(UUID tenantId,UUID suggestionId,UUID userId,String rating,String comment){
        jdbcTemplate.update("""
                INSERT INTO suggestion_feedback (tenant_id,suggestion_id,user_id,rating,comment)
                VALUES(?,?,?,?,?)
                ON CONFLICT(suggestion_id,user_id)
                DO UPDATE SET rating=EXCLUDED.rating,
                              comment=EXCLUDED.comment,
                              updated_at=now()
                """,tenantId,suggestionId,userId,rating,comment);
    }
    public FeedbackSummary summary(UUID tenantId){
        return jdbcTemplate.queryForObject("""
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE rating= 'HELPFUL') AS helpful,
                       count(*) FILTER (WHERE rating= 'WRONG')   AS wrong
                FROM suggestion_feedback
                WHERE tenant_id = ?
                """,
                (rs, rowNum) -> {
                    long total = rs.getLong("total");
                    long helpful = rs.getLong("helpful");
                    long wrong=  rs.getLong("wrong");
                    double percent= total== 0?0.0 : Math.round(helpful * 1000.0 / total) / 10.0;
                    return new FeedbackSummary(total,helpful,wrong,percent);
                },
                tenantId);
    }

}
