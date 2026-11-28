package ua.lnu.campus.reservation.parser;

import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController @RequestMapping("/api/source-status")
@Tag(name="Timetable source", description="Timetable parser and synchronization status.")
public class SourceStatusController {
    private final JdbcTemplate jdbc;
    public SourceStatusController(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public record Status(String status, Instant lastAttemptAt, Instant lastSuccessAt, String message){}
    @GetMapping @Operation(summary="Get the last timetable synchronization status") public Status get(){
        return jdbc.queryForObject("select status,last_attempt_at,last_success_at,message from source_sync_state where id=1",(r,n)->new Status(r.getString("status"),r.getTimestamp("last_attempt_at")==null?null:r.getTimestamp("last_attempt_at").toInstant(),r.getTimestamp("last_success_at")==null?null:r.getTimestamp("last_success_at").toInstant(),r.getString("message")));
    }
}
