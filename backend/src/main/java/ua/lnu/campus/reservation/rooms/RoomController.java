package ua.lnu.campus.reservation.rooms;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import ua.lnu.campus.reservation.persistence.DbTime;

@RestController @RequestMapping("/api/rooms")
@Tag(name="Rooms", description="Browse rooms and view room schedules.")
public class RoomController {
    private final JdbcTemplate jdbc;
    public RoomController(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public record RoomView(UUID id, String name, String building, Integer floor, Integer capacity, boolean projector, boolean outlets, boolean board, String notes, boolean active) {}
    public record CalendarItem(String kind, Instant startsAt, Instant endsAt, String title, String weekType, String status) {}
    private RoomView map(java.sql.ResultSet r, int n) throws java.sql.SQLException {
        return new RoomView(r.getObject("id",UUID.class),r.getString("name"),r.getString("building"),(Integer)r.getObject("floor"),(Integer)r.getObject("capacity"),r.getBoolean("projector"),r.getBoolean("outlets"),r.getBoolean("board"),r.getString("notes"),r.getBoolean("active"));
    }
    @GetMapping @Operation(summary="Search active rooms") public List<RoomView> list(@RequestParam(required=false) String building, @RequestParam(required=false) Integer minCapacity,
            @RequestParam(required=false) Boolean projector, @RequestParam(required=false) Boolean outlets, @RequestParam(required=false) Boolean board) {
        StringBuilder sql=new StringBuilder("select * from room where active=true");
        var args=new java.util.ArrayList<Object>();
        if(building!=null&&!building.isBlank()){sql.append(" and lower(building)=lower(?)");args.add(building.trim());}
        if(minCapacity!=null){sql.append(" and capacity>=?");args.add(minCapacity);}
        if(projector!=null){sql.append(" and projector=?");args.add(projector);}
        if(outlets!=null){sql.append(" and outlets=?");args.add(outlets);}
        if(board!=null){sql.append(" and board=?");args.add(board);}
        sql.append(" order by building,name");
        return jdbc.query(sql.toString(),this::map,args.toArray());
    }
    @GetMapping("/{id}") @Operation(summary="Get a room by ID") public RoomView get(@PathVariable UUID id) {
        return jdbc.query("select * from room where id=? and active=true",this::map,id).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Room not found"));
    }
    @GetMapping("/{id}/calendar") @Operation(summary="View a room's timetable and reservations") public List<CalendarItem> calendar(@PathVariable UUID id, @RequestParam Instant from, @RequestParam Instant to) {
        if (!to.isAfter(from)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"to must be after from");
        get(id);
        var lessons=jdbc.query("select starts_at,ends_at,title,week_type from class_meeting where room_id=? and starts_at<? and ends_at>? order by starts_at",(r,n)->new CalendarItem("CLASS",r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),r.getString("title"),r.getString("week_type"),null),id,DbTime.utc(to),DbTime.utc(from));
        var reservations=jdbc.query("select starts_at,ends_at,status from reservation where room_id=? and status<>'CANCELLED' and starts_at<? and ends_at>? order by starts_at",(r,n)->new CalendarItem("RESERVATION",r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),"Reserved",null,r.getString("status")),id,DbTime.utc(to),DbTime.utc(from));
        return java.util.stream.Stream.concat(lessons.stream(),reservations.stream()).sorted(java.util.Comparator.comparing(CalendarItem::startsAt)).toList();
    }
}
