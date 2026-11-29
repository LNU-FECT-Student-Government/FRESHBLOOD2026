package ua.lnu.campus.reservation.parser;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ua.lnu.campus.reservation.persistence.DbTime;

/** Receives the parser's normalized JSON webhook. */
@RestController
@RequestMapping("/api/schedule")
public class ScheduleImportController {
    public record SchedulePayload(List<ScheduleSourceParser.ParsedRoom> rooms,
                                  List<ScheduleSourceParser.ParsedMeeting> meetings) {}

    private final ScheduleImportService importer;
    private final JdbcTemplate jdbc;
    private final byte[] webhookSecret;

    public ScheduleImportController(ScheduleImportService importer, JdbcTemplate jdbc,
                                    @Value("${app.schedule.webhook-secret:}") String webhookSecret) {
        this.importer = importer;
        this.jdbc = jdbc;
        this.webhookSecret = webhookSecret.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/import")
    public void importSchedule(@RequestHeader(value = "X-Parser-Token", required = false) String token,
                               @RequestBody SchedulePayload payload) {
        if (webhookSecret.length < 32 || token == null ||
                !MessageDigest.isEqual(webhookSecret, token.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid parser credentials");
        }
        Instant attempted = Instant.now();
        jdbc.update("update source_sync_state set last_attempt_at=?,status='RUNNING',message=? where id=1",
                DbTime.utc(attempted), "Importing parser timetable");
        try {
            importer.apply(new ScheduleSourceParser.ParsedSchedule(payload.rooms(), payload.meetings()));
            jdbc.update("update source_sync_state set status='OK',last_success_at=?,message=? where id=1",
                    DbTime.utc(Instant.now()), "Timetable synchronized");
        } catch (IllegalArgumentException e) {
            jdbc.update("update source_sync_state set status='ERROR',message=? where id=1", safeMessage(e));
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, safeMessage(e));
        } catch (RuntimeException e) {
            jdbc.update("update source_sync_state set status='ERROR',message=? where id=1", safeMessage(e));
            throw e;
        }
    }

    private String safeMessage(Exception e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return message.length() > 490 ? message.substring(0, 490) : message;
    }
}
