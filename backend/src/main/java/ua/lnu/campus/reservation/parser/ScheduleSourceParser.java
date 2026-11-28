package ua.lnu.campus.reservation.parser;

import java.time.Instant;
import java.util.List;

/** Implement this adapter to fetch and normalize the dean's office timetable. */
public interface ScheduleSourceParser {
    ParsedSchedule fetchAndParse() throws Exception;

    record ParsedSchedule(List<ParsedRoom> rooms, List<ParsedMeeting> meetings) {}
    record ParsedRoom(String sourceKey, String name, String building, Integer floor) {}
    record ParsedMeeting(String sourceKey, String roomSourceKey, Instant startsAt, Instant endsAt, String weekType, String title) {}
}
