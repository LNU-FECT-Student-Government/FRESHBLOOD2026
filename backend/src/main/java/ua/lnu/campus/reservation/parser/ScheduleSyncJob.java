package ua.lnu.campus.reservation.parser;

import java.time.Instant;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ua.lnu.campus.reservation.persistence.DbTime;

/** Scheduler shell. Add a ScheduleSourceParser bean when the source HTML parser is ready. */
@Component
public class ScheduleSyncJob {
    private final JdbcTemplate jdbc; private final ObjectProvider<ScheduleSourceParser> parsers; private final ScheduleImportService importer; private final boolean enabled;
    public ScheduleSyncJob(JdbcTemplate jdbc,ObjectProvider<ScheduleSourceParser> parsers,ScheduleImportService importer,@Value("${app.schedule.sync-enabled}") boolean enabled){this.jdbc=jdbc;this.parsers=parsers;this.importer=importer;this.enabled=enabled;}
    @Scheduled(cron="${app.schedule.sync-cron}")
    public void sync(){
        if(!enabled) return;
        var parser=parsers.getIfAvailable(); Instant attempted=Instant.now();
        jdbc.update("update source_sync_state set last_attempt_at=?, status=?, message=? where id=1",DbTime.utc(attempted),parser==null?"NOT_CONFIGURED":"RUNNING",parser==null?"Parser adapter is not configured yet":"Fetching source timetable");
        if(parser==null) return;
        try {
            var parsed=parser.fetchAndParse();
            importer.apply(parsed);
            jdbc.update("update source_sync_state set status='OK',last_success_at=?,message=? where id=1",DbTime.utc(Instant.now()),"Timetable synchronized");
        } catch(Exception e) {
            jdbc.update("update source_sync_state set status='ERROR',message=? where id=1",safeMessage(e));
        }
    }
    private String safeMessage(Exception e){String s=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();return s.length()>490?s.substring(0,490):s;}
}
