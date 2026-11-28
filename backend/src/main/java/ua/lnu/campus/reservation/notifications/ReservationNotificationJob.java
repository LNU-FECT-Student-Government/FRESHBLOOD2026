package ua.lnu.campus.reservation.notifications;

import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ua.lnu.campus.reservation.persistence.DbTime;

@Component
public class ReservationNotificationJob {
    private static final Logger log=LoggerFactory.getLogger(ReservationNotificationJob.class);
    private final JdbcTemplate jdbc; private final EmailNotificationService email; private final boolean enabled; private final Duration reminderWindow;
    public ReservationNotificationJob(JdbcTemplate jdbc,EmailNotificationService email,@Value("${app.notifications.enabled}") boolean enabled,@Value("${app.notifications.reminder-window}") Duration reminderWindow){this.jdbc=jdbc;this.email=email;this.enabled=enabled;this.reminderWindow=reminderWindow;}
    @Scheduled(fixedDelayString="${app.notifications.poll-interval:60000}")
    public void sendNotifications(){
        if(!enabled) return;
        if(!email.isAvailable()){log.warn("Email notifications are enabled, but SMTP is not configured");return;}
        Instant now=Instant.now();
        jdbc.query("select b.id,b.starts_at,b.ends_at,b.status,b.conflict_reason,u.email,u.display_name,r.name room_name from reservation b join app_user u on u.id=b.user_id join room r on r.id=b.room_id where b.status='ACTIVE' and b.reminder_sent_at is null and b.starts_at>? and b.starts_at<=?",
            (r,n)->new Reminder(r.getObject("id",java.util.UUID.class),r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),r.getString("email"),r.getString("display_name"),r.getString("room_name")),DbTime.utc(now),DbTime.utc(now.plus(reminderWindow)))
            .forEach(this::sendReminder);
        jdbc.query("select b.id,b.starts_at,b.ends_at,b.status,b.conflict_reason,u.email,u.display_name,r.name room_name from reservation b join app_user u on u.id=b.user_id join room r on r.id=b.room_id where b.status='CONFLICTED' and b.conflict_notified_at is null",
            (r,n)->new Conflict(r.getObject("id",java.util.UUID.class),r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),r.getString("email"),r.getString("display_name"),r.getString("room_name"),r.getString("conflict_reason")))
            .forEach(this::sendConflict);
    }
    private void sendReminder(Reminder r){
        try {email.send(r.email,"Campus reservation reminder","Hi "+r.name+",\n\nYour reservation for "+r.room+" starts at "+r.start+" and ends at "+r.end+".\n\nCampus Reservation");jdbc.update("update reservation set reminder_sent_at=? where id=? and reminder_sent_at is null",DbTime.utc(Instant.now()),r.id);}
        catch(Exception e){log.warn("Could not send reservation reminder {}: {}",r.id,e.getMessage());}
    }
    private void sendConflict(Conflict r){
        try {email.send(r.email,"Campus reservation schedule conflict","Hi "+r.name+",\n\nYour reservation for "+r.room+" ("+r.start+" to "+r.end+") now overlaps a class in the updated timetable. Please edit or cancel it. Details: "+r.reason+"\n\nCampus Reservation");jdbc.update("update reservation set conflict_notified_at=? where id=? and conflict_notified_at is null",DbTime.utc(Instant.now()),r.id);}
        catch(Exception e){log.warn("Could not send reservation conflict notice {}: {}",r.id,e.getMessage());}
    }
    private record Reminder(java.util.UUID id,Instant start,Instant end,String email,String name,String room){}
    private record Conflict(java.util.UUID id,Instant start,Instant end,String email,String name,String room,String reason){}
}
