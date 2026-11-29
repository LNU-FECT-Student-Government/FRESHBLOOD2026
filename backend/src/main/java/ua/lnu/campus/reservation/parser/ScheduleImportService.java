package ua.lnu.campus.reservation.parser;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.lnu.campus.reservation.persistence.DbTime;

/** Idempotent persistence boundary for parser output; local room metadata is deliberately untouched. */
@Service
public class ScheduleImportService {
    private final JdbcTemplate jdbc;
    public ScheduleImportService(JdbcTemplate jdbc){this.jdbc=jdbc;}
    @Transactional
    public void apply(ScheduleSourceParser.ParsedSchedule data){
        validate(data);
        for(var room:data.rooms()){
            jdbc.update("insert into room(source_key,name,building,floor,source_seen_at,active) values(?,?,?,?,now(),true) on conflict(source_key) do update set name=excluded.name,building=excluded.building,floor=excluded.floor,source_seen_at=now(),active=true,updated_at=now()",room.sourceKey(),room.name(),room.building(),room.floor());
        }
        for(var meeting:data.meetings()){
            jdbc.update("insert into class_meeting(room_id,starts_at,ends_at,week_type,title,source_key) select id,?,?,?,?,? from room where source_key=? on conflict(source_key) do update set room_id=excluded.room_id,starts_at=excluded.starts_at,ends_at=excluded.ends_at,week_type=excluded.week_type,title=excluded.title,updated_at=now()",DbTime.utc(meeting.startsAt()),DbTime.utc(meeting.endsAt()),meeting.weekType(),meeting.title(),meeting.sourceKey(),meeting.roomSourceKey());
        }
        var roomKeys=data.rooms().stream().map(ScheduleSourceParser.ParsedRoom::sourceKey).distinct().toList();
        jdbc.update("update room set active=false,updated_at=now() where source_key is not null and source_key not in ("+String.join(",",java.util.Collections.nCopies(roomKeys.size(),"?"))+")",roomKeys.toArray());
        var keys=data.meetings().stream().map(ScheduleSourceParser.ParsedMeeting::sourceKey).filter(java.util.Objects::nonNull).distinct().toList();
        if(keys.isEmpty()) jdbc.update("delete from class_meeting where source_key is not null");
        else jdbc.update("delete from class_meeting where source_key is not null and source_key not in ("+String.join(",",java.util.Collections.nCopies(keys.size(),"?"))+")",keys.toArray());
        // Preserve the reservation and make schedule collisions visible for the user to resolve.
        jdbc.update("update reservation b set status='ACTIVE',conflict_reason=null,conflict_notified_at=null,updated_at=now() where b.status='CONFLICTED' and not exists(select 1 from class_meeting c where c.room_id=b.room_id and c.starts_at<b.ends_at and c.ends_at>b.starts_at and (c.week_type='BOTH' or (c.week_type='NUMERATOR' and mod(extract(week from c.starts_at)::int,2)=1) or (c.week_type='DENOMINATOR' and mod(extract(week from c.starts_at)::int,2)=0)))");
        jdbc.update("update reservation b set status='CONFLICTED',conflict_reason='A newly synchronized class overlaps this reservation',updated_at=now() where b.status='ACTIVE' and exists(select 1 from class_meeting c where c.room_id=b.room_id and c.starts_at<b.ends_at and c.ends_at>b.starts_at and (c.week_type='BOTH' or (c.week_type='NUMERATOR' and mod(extract(week from c.starts_at)::int,2)=1) or (c.week_type='DENOMINATOR' and mod(extract(week from c.starts_at)::int,2)=0)))");
    }

    private void validate(ScheduleSourceParser.ParsedSchedule data) {
        if (data == null || data.rooms() == null || data.meetings() == null)
            throw new IllegalArgumentException("Parser output must include rooms and meetings arrays");
        if (data.rooms().isEmpty())
            throw new IllegalArgumentException("Parser returned no rooms; refusing to replace the saved timetable with an empty result");
        var roomKeys = new java.util.HashSet<String>();
        for (var room : data.rooms()) {
            if (room == null || blank(room.sourceKey()) || blank(room.name()))
                throw new IllegalArgumentException("Each room must include sourceKey and name");
            if (!roomKeys.add(room.sourceKey()))
                throw new IllegalArgumentException("Room sourceKey values must be unique");
        }
        var meetingKeys = new java.util.HashSet<String>();
        for (var meeting : data.meetings()) {
            if (meeting == null || blank(meeting.sourceKey()) || blank(meeting.roomSourceKey()) ||
                    meeting.startsAt() == null || meeting.endsAt() == null || blank(meeting.title()))
                throw new IllegalArgumentException("Each meeting must include its source key, room, title, and times");
            if (!roomKeys.contains(meeting.roomSourceKey()))
                throw new IllegalArgumentException("Meeting references a room missing from this parser result");
            if (!meeting.startsAt().isBefore(meeting.endsAt()))
                throw new IllegalArgumentException("Meeting end time must be after its start time");
            if (meeting.weekType() == null || !java.util.Set.of("BOTH", "NUMERATOR", "DENOMINATOR").contains(meeting.weekType()))
                throw new IllegalArgumentException("Meeting weekType must be BOTH, NUMERATOR, or DENOMINATOR");
            if (!meetingKeys.add(meeting.sourceKey()))
                throw new IllegalArgumentException("Meeting sourceKey values must be unique");
        }
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }
}
