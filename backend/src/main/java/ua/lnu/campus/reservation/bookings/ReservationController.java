package ua.lnu.campus.reservation.bookings;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ua.lnu.campus.reservation.persistence.DbTime;

@RestController @RequestMapping("/api/reservations")
@SecurityRequirement(name="bearerAuth")
@Tag(name="Reservations", description="Create and manage your own room reservations. Authenticate with a JWT first.")
public class ReservationController {
    private final JdbcTemplate jdbc;
    private final ReservationTimePolicy timePolicy;
    public ReservationController(JdbcTemplate jdbc, ReservationTimePolicy timePolicy) { this.jdbc=jdbc; this.timePolicy=timePolicy; }
    public record ReservationRequest(@NotNull UUID roomId,@NotNull Instant startsAt,@NotNull Instant endsAt,@Size(max=500) String purpose) {}
    public record ReservationView(UUID id,UUID roomId,String roomName,Instant startsAt,Instant endsAt,String status,String purpose,String conflictReason,Instant createdAt) {}
    private ReservationView map(java.sql.ResultSet r,int n)throws java.sql.SQLException {
        return new ReservationView(r.getObject("id",UUID.class),r.getObject("room_id",UUID.class),r.getString("room_name"),r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),r.getString("status"),r.getString("purpose"),r.getString("conflict_reason"),r.getTimestamp("created_at").toInstant());
    }
    private static final String SELECT="select b.*,r.name room_name from reservation b join room r on r.id=b.room_id ";
    @GetMapping @Operation(summary="List my reservations") public List<ReservationView> mine(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.query(SELECT+"where b.user_id=(select id from app_user where email=?) order by b.starts_at desc",this::map,jwt.getSubject());
    }
    @PostMapping @Transactional @Operation(summary="Reserve a room") public ReservationView create(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody ReservationRequest req) {
        timePolicy.validate(req.startsAt(),req.endsAt()); UUID userId=userId(jwt.getSubject()); lockActiveRoom(req.roomId());
        ensureNoClass(req.roomId(),req.startsAt(),req.endsAt()); UUID id=UUID.randomUUID();
        jdbc.update("insert into reservation(id,room_id,user_id,starts_at,ends_at,purpose) values(?,?,?,?,?,?)",id,req.roomId(),userId,DbTime.utc(req.startsAt()),DbTime.utc(req.endsAt()),req.purpose());
        return findOwned(id,userId);
    }
    @PutMapping("/{id}") @Transactional @Operation(summary="Edit one of my reservations") public ReservationView update(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@Valid @RequestBody ReservationRequest req) {
        timePolicy.validate(req.startsAt(),req.endsAt()); UUID userId=userId(jwt.getSubject());
        jdbc.query("select id from reservation where id=? and user_id=? and status in ('ACTIVE','CONFLICTED') for update",(r,n)->r.getObject(1,UUID.class),id,userId).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Reservation not found"));
        lockActiveRoom(req.roomId()); ensureNoClass(req.roomId(),req.startsAt(),req.endsAt());
        jdbc.update("update reservation set room_id=?,starts_at=?,ends_at=?,purpose=?,status='ACTIVE',conflict_reason=null,reminder_sent_at=null,conflict_notified_at=null,updated_at=now() where id=?",req.roomId(),DbTime.utc(req.startsAt()),DbTime.utc(req.endsAt()),req.purpose(),id);
        return findOwned(id,userId);
    }
    @DeleteMapping("/{id}") @Transactional @Operation(summary="Cancel one of my reservations") public ReservationView cancel(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id) {
        UUID userId=userId(jwt.getSubject());
        int changed=jdbc.update("update reservation set status='CANCELLED',updated_at=now() where id=? and user_id=? and status in ('ACTIVE','CONFLICTED')",id,userId);
        if(changed==0) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Reservation not found");
        return findOwned(id,userId);
    }
    private UUID userId(String email) { return jdbc.query("select id from app_user where email=?",(r,n)->r.getObject(1,UUID.class),email).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Account no longer exists")); }
    private void lockActiveRoom(UUID roomId) {
        if(jdbc.query("select id from room where id=? and active=true for update",(r,n)->r.getObject(1,UUID.class),roomId).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Room not found or inactive");
    }
    private void ensureNoClass(UUID roomId,Instant start,Instant end) {
        String weekType=timePolicy.weekTypeFor(start);
        Boolean conflict=jdbc.queryForObject("select exists(select 1 from class_meeting where room_id=? and starts_at<? and ends_at>? and (week_type='BOTH' or week_type=?))",Boolean.class,roomId,DbTime.utc(end),DbTime.utc(start),weekType);
        if(Boolean.TRUE.equals(conflict)) throw new ResponseStatusException(HttpStatus.CONFLICT,"This time overlaps a class on the room schedule.");
    }
    private ReservationView findOwned(UUID id,UUID userId) {
        return jdbc.query(SELECT+"where b.id=? and b.user_id=?",this::map,id,userId).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Reservation not found"));
    }
}
