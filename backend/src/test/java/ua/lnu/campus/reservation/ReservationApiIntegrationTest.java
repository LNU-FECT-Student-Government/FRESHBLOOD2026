package ua.lnu.campus.reservation;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import ua.lnu.campus.reservation.bookings.ReservationController;
import ua.lnu.campus.reservation.parser.ScheduleImportService;
import ua.lnu.campus.reservation.parser.ScheduleSourceParser;
import ua.lnu.campus.reservation.persistence.DbTime;

@SpringBootTest
@AutoConfigureMockMvc
class ReservationApiIntegrationTest {
    private static final String JWT_SECRET="integration-tests-use-this-secret-with-32-bytes-minimum";
    private static final ZoneId KYIV=ZoneId.of("Europe/Kyiv");

    @DynamicPropertySource static void testDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",()->env("TEST_DATABASE_URL","jdbc:postgresql://localhost:5432/campus_test"));
        registry.add("spring.datasource.username",()->env("TEST_DATABASE_USER",env("DATABASE_USER","campus")));
        registry.add("spring.datasource.password",()->env("TEST_DATABASE_PASSWORD",env("DATABASE_PASSWORD","")));
        registry.add("app.jwt.secret",()->JWT_SECRET);
        registry.add("app.notifications.enabled",()->"false");
        registry.add("app.schedule.webhook-secret",()->"integration-parser-secret-with-32-bytes");
    }
    private static String env(String key,String fallback){String value=System.getenv(key);return value==null||value.isBlank()?fallback:value;}

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired ReservationController reservations;
    @Autowired ScheduleImportService importer;
    UUID roomId;

    @BeforeEach void resetDatabase(){
        jdbc.update("delete from class_meeting");
        jdbc.update("delete from reservation");
        jdbc.update("delete from room");
        jdbc.update("delete from app_user");
        jdbc.update("update source_sync_state set status='NOT_CONFIGURED',last_attempt_at=null,last_success_at=null,message='Waiting for parser webhook' where id=1");
        roomId=UUID.randomUUID();
        jdbc.update("insert into room(id,source_key,name,building,floor,capacity,projector,outlets,board,notes,active) values(?,?,?,?,?,?,?,?,?,?,true)",
            roomId,"room-main","101","Main",1,30,true,true,true,"Room notes");
    }

    @Test void registrationNormalizesEmailHashesPasswordAndIssuesUsableJwt() throws Exception {
        MvcResult result=mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"Student@Example.test\",\"password\":\"LongTestPass123\",\"displayName\":\" Test Student \"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty())
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.user.email").value("student@example.test"))
            .andExpect(jsonPath("$.user.displayName").value("Test Student")).andReturn();
        String token=json.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
        String stored=jdbc.queryForObject("select password_hash from app_user where email='student@example.test'",String.class);
        assertNotEquals("LongTestPass123",stored);
        mvc.perform(get("/api/reservations").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$",org.hamcrest.Matchers.hasSize(0)));
    }

    @Test void registrationRejectsDuplicateEmailRegardlessOfCaseAndWhitespace() throws Exception {
        register("student@example.test");
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"STUDENT@Example.test\",\"password\":\"LongTestPass123\",\"displayName\":\"Other\"}"))
            .andExpect(status().isConflict());
        assertEquals(1,jdbc.queryForObject("select count(*) from app_user",Integer.class));
    }

    @Test void registrationValidatesEmailPasswordAndDisplayName() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"bad-email\",\"password\":\"short\",\"displayName\":\"\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors").isArray());
        assertEquals(0,jdbc.queryForObject("select count(*) from app_user",Integer.class));
    }

    @Test void loginIsCaseInsensitiveAndRejectsWrongPassword() throws Exception {
        register("student@example.test");
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"STUDENT@EXAMPLE.TEST\",\"password\":\"LongTestPass123\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"student@example.test\",\"password\":\"wrong-password\"}"))
            .andExpect(status().isUnauthorized());
    }

    @Test void reservationEndpointsRequireAuthentication() throws Exception {
        mvc.perform(get("/api/reservations")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test void publicRoomSearchSupportsFiltersAndCalendarShowsNonPrivateReservationDetails() throws Exception {
        mvc.perform(get("/api/rooms").param("building","main").param("minCapacity","30").param("projector","true"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(roomId.toString()));
        mvc.perform(get("/api/rooms").param("minCapacity","31"))
            .andExpect(status().isOk()).andExpect(jsonPath("$",org.hamcrest.Matchers.hasSize(0)));
        String token=register("student@example.test");
        Instant start=futureStart();
        var request=new ReservationController.ReservationRequest(roomId,start,start.plusSeconds(3600),"private study details");
        var jwt=jwt("student@example.test");
        var reservation=reservations.create(jwt,request);
        mvc.perform(get("/api/rooms/{id}/calendar",roomId).param("from",start.minusSeconds(1).toString()).param("to",start.plusSeconds(7200).toString()))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].kind").value("RESERVATION"))
            .andExpect(jsonPath("$[0].title").value("Reserved")).andExpect(jsonPath("$[0].title").value(org.hamcrest.Matchers.not("private study details")));
        assertNotNull(reservation.id());
        mvc.perform(get("/api/rooms/{id}/calendar",roomId).param("from",start.toString()).param("to",start.toString()))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/source-status")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NOT_CONFIGURED"));
    }

    @Test void createRejectsInvalidPastInactiveAndMissingRoomRequests() throws Exception {
        String token=register("student@example.test");
        Instant start=futureStart();
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start,start,"empty"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,Instant.now().minusSeconds(600),Instant.now().plusSeconds(600),"past"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(UUID.randomUUID(),start,start.plusSeconds(600),"missing"))).andExpect(status().isNotFound());
        jdbc.update("update room set active=false where id=?",roomId);
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start,start.plusSeconds(600),"inactive"))).andExpect(status().isNotFound());
    }

    @Test void rejectsClassOverlapButAllowsTheOppositeWeekType() throws Exception {
        String token=register("student@example.test");
        Instant start=futureStartOfWeekType("NUMERATOR");
        jdbc.update("insert into class_meeting(room_id,starts_at,ends_at,week_type,title,source_key) values(?,?,?,?,?,?)",
            roomId,DbTime.utc(start),DbTime.utc(start.plusSeconds(1800)),"DENOMINATOR","Alternating lecture","opposite-week");
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start,start.plusSeconds(1800),"allowed opposite week"))).andExpect(status().isOk());

        Instant matching=futureStartOfWeekType("NUMERATOR").plus(7,ChronoUnit.DAYS);
        while(!weekTypeFor(matching).equals("NUMERATOR")) matching=matching.plus(7,ChronoUnit.DAYS);
        jdbc.update("insert into class_meeting(room_id,starts_at,ends_at,week_type,title,source_key) values(?,?,?,?,?,?)",
            roomId,DbTime.utc(matching),DbTime.utc(matching.plusSeconds(1800)),"NUMERATOR","Matching lecture","matching-week");
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,matching,matching.plusSeconds(1800),"blocked matching week"))).andExpect(status().isConflict());
    }

    @Test void databaseRejectsPartialOverlapButAllowsAdjacentBookings() throws Exception {
        String token=register("student@example.test");
        Instant start=futureStart();
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start,start.plusSeconds(3600),"first"))).andExpect(status().isOk());
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start.plusSeconds(1800),start.plusSeconds(5400),"overlap"))).andExpect(status().isConflict());
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start.plusSeconds(3600),start.plusSeconds(7200),"adjacent"))).andExpect(status().isOk());
        assertEquals(2,jdbc.queryForObject("select count(*) from reservation where status='ACTIVE'",Integer.class));
    }

    @Test void reservationOwnershipUpdateAndCancelAreEnforced() throws Exception {
        String ownerToken=register("owner@example.test");
        Instant start=futureStart();
        MvcResult created=mvc.perform(post("/api/reservations").header("Authorization","Bearer "+ownerToken).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start,start.plusSeconds(3600),"original"))).andExpect(status().isOk()).andReturn();
        String id=json.readTree(created.getResponse().getContentAsString()).get("id").asText();
        String otherToken=register("other@example.test");
        mvc.perform(put("/api/reservations/{id}",id).header("Authorization","Bearer "+otherToken).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start.plusSeconds(7200),start.plusSeconds(10800),"unauthorized"))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/reservations/{id}",id).header("Authorization","Bearer "+otherToken)).andExpect(status().isNotFound());
        mvc.perform(put("/api/reservations/{id}",id).header("Authorization","Bearer "+ownerToken).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start.plusSeconds(7200),start.plusSeconds(10800),"updated")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.purpose").value("updated"));
        mvc.perform(delete("/api/reservations/{id}",id).header("Authorization","Bearer "+ownerToken))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(put("/api/reservations/{id}",id).header("Authorization","Bearer "+ownerToken).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start.plusSeconds(7200),start.plusSeconds(10800),"reactivate cancelled"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/reservations").header("Authorization","Bearer "+ownerToken).contentType(MediaType.APPLICATION_JSON)
                .content(reservationJson(roomId,start,start.plusSeconds(3600),"reuse cancelled slot"))).andExpect(status().isOk());
    }

    @Test void concurrentRequestsForTheSameSlotAllowExactlyOneSuccess() throws Exception {
        String email="racer@example.test";
        UUID userId=UUID.randomUUID();
        jdbc.update("insert into app_user(id,email,password_hash,display_name) values(?,?,?,?)",userId,email,"unused","Race Test");
        Jwt principal=jwt(email);
        Instant start=futureStart();
        var request=new ReservationController.ReservationRequest(roomId,start,start.plusSeconds(3600),"concurrent");
        int callers=12; var ready=new CountDownLatch(callers); var fire=new CountDownLatch(1); var successes=new AtomicInteger();
        try(var pool=Executors.newFixedThreadPool(callers)){
            for(int i=0;i<callers;i++) pool.submit(()->{ready.countDown();try{fire.await();reservations.create(principal,request);successes.incrementAndGet();}catch(Exception ignored){} });
            assertTrue(ready.await(10,TimeUnit.SECONDS)); fire.countDown(); pool.shutdown(); assertTrue(pool.awaitTermination(20,TimeUnit.SECONDS));
        }
        assertEquals(1,successes.get());
        assertEquals(1,jdbc.queryForObject("select count(*) from reservation where room_id=? and status='ACTIVE'",Integer.class,roomId));
    }

    @Test void parserWebhookRequiresSharedSecret() throws Exception {
        mvc.perform(post("/api/schedule/import").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rooms\":[],\"meetings\":[]}"))
            .andExpect(status().isUnauthorized());
    }

    @Test void parserWebhookImportsScheduleAndUpdatesPublicSourceStatus() throws Exception {
        String body = """
            {"rooms":[{"sourceKey":"room-main","name":"101","building":"Main","floor":1}],
             "meetings":[{"sourceKey":"class-webhook","roomSourceKey":"room-main","startsAt":"2026-12-01T08:00:00Z","endsAt":"2026-12-01T09:00:00Z","weekType":"BOTH","title":"Lecture"}]}
            """;
        mvc.perform(post("/api/schedule/import").header("X-Parser-Token", "integration-parser-secret-with-32-bytes")
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject("select count(*) from class_meeting where source_key='class-webhook'", Integer.class));
        mvc.perform(get("/api/source-status")).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("OK"))
            .andExpect(jsonPath("$.lastSuccessAt").isNotEmpty());
    }

    @Test void parserWebhookRejectsInvalidScheduleAndKeepsExistingData() throws Exception {
        String body = """
            {"rooms":[{"sourceKey":"room-main","name":"101","building":"Main","floor":1}],
             "meetings":[{"sourceKey":"invalid","roomSourceKey":"missing-room","startsAt":"2026-12-01T08:00:00Z","endsAt":"2026-12-01T09:00:00Z","weekType":"BOTH","title":"Lecture"}]}
            """;
        mvc.perform(post("/api/schedule/import").header("X-Parser-Token", "integration-parser-secret-with-32-bytes")
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isBadRequest());
        assertEquals(0, jdbc.queryForObject("select count(*) from class_meeting", Integer.class));
        mvc.perform(get("/api/source-status")).andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ERROR"));
    }

    @Test void scheduleImportIsRepeatableKeepsLocalRoomMetadataAndMarksConflicts() throws Exception {
        String email="sync@example.test";
        UUID userId=UUID.randomUUID(); jdbc.update("insert into app_user(id,email,password_hash,display_name) values(?,?,?,?)",userId,email,"unused","Sync Test");
        Instant start=futureStart();
        var booking=reservations.create(jwt(email),new ReservationController.ReservationRequest(roomId,start,start.plusSeconds(3600),"project"));
        var parsedRoom=new ScheduleSourceParser.ParsedRoom("room-main","101","Source Building",4);
        var meeting=new ScheduleSourceParser.ParsedMeeting("new-class","room-main",start.plusSeconds(900),start.plusSeconds(2700),"BOTH","Lecture");
        var schedule=new ScheduleSourceParser.ParsedSchedule(List.of(parsedRoom),List.of(meeting));
        importer.apply(schedule); importer.apply(schedule);
        assertEquals(1,jdbc.queryForObject("select count(*) from room where source_key='room-main'",Integer.class));
        assertEquals(1,jdbc.queryForObject("select count(*) from class_meeting where source_key='new-class'",Integer.class));
        var room=jdbc.queryForMap("select building,floor,capacity,projector,outlets,board,notes from room where id=?",roomId);
        assertEquals("Source Building",room.get("building"));
        assertEquals(30,room.get("capacity")); assertEquals(true,room.get("projector")); assertEquals(true,room.get("outlets"));
        assertEquals(true,room.get("board")); assertEquals("Room notes",room.get("notes"));
        assertEquals("CONFLICTED",jdbc.queryForObject("select status from reservation where id=?",String.class,booking.id()));
        assertEquals(1,jdbc.queryForObject("select count(*) from reservation where id=? and conflict_reason is not null",Integer.class,booking.id()));
        assertEquals("CANCELLED",reservations.cancel(jwt(email),booking.id()).status());
    }

    @Test void removingAClassFromTheNextSyncClearsConflictAndRestoresReservation() {
        String email="resync@example.test";
        UUID userId=UUID.randomUUID(); jdbc.update("insert into app_user(id,email,password_hash,display_name) values(?,?,?,?)",userId,email,"unused","Resync Test");
        Instant start=futureStart();
        var booking=reservations.create(jwt(email),new ReservationController.ReservationRequest(roomId,start,start.plusSeconds(3600),"project"));
        var room=new ScheduleSourceParser.ParsedRoom("room-main","101","Main",1);
        var meeting=new ScheduleSourceParser.ParsedMeeting("temporary-class","room-main",start.plusSeconds(60),start.plusSeconds(1200),"BOTH","Temporary class");
        importer.apply(new ScheduleSourceParser.ParsedSchedule(List.of(room),List.of(meeting)));
        assertEquals("CONFLICTED",jdbc.queryForObject("select status from reservation where id=?",String.class,booking.id()));
        jdbc.update("update reservation set conflict_notified_at=? where id=?",DbTime.utc(Instant.now()),booking.id());
        importer.apply(new ScheduleSourceParser.ParsedSchedule(List.of(room),List.of()));
        assertEquals("ACTIVE",jdbc.queryForObject("select status from reservation where id=?",String.class,booking.id()));
        assertNull(jdbc.queryForObject("select conflict_reason from reservation where id=?",String.class,booking.id()));
        assertNull(jdbc.queryForObject("select conflict_notified_at from reservation where id=?",java.time.OffsetDateTime.class,booking.id()));
        importer.apply(new ScheduleSourceParser.ParsedSchedule(List.of(room),List.of(meeting)));
        assertEquals("CONFLICTED",jdbc.queryForObject("select status from reservation where id=?",String.class,booking.id()));
        assertNull(jdbc.queryForObject("select conflict_notified_at from reservation where id=?",java.time.OffsetDateTime.class,booking.id()));
    }

    @Test void emptyParserOutputCannotEraseTheSavedTimetable() {
        assertThrows(IllegalArgumentException.class,()->importer.apply(new ScheduleSourceParser.ParsedSchedule(List.of(),List.of())));
        assertEquals(1,jdbc.queryForObject("select count(*) from room where id=? and active=true",Integer.class,roomId));
    }

    @Test void removedRoomsAreDeactivatedAndStaleLessonsAreDeleted() {
        UUID otherRoom=UUID.randomUUID();
        jdbc.update("insert into room(id,source_key,name,active) values(?,?,?,true)",otherRoom,"room-other","202");
        Instant start=futureStart();
        var rooms=List.of(new ScheduleSourceParser.ParsedRoom("room-main","101","Main",1),new ScheduleSourceParser.ParsedRoom("room-other","202","Annex",2));
        var meeting=new ScheduleSourceParser.ParsedMeeting("old-lesson","room-main",start,start.plusSeconds(3600),"BOTH","Old lesson");
        importer.apply(new ScheduleSourceParser.ParsedSchedule(rooms,List.of(meeting)));
        importer.apply(new ScheduleSourceParser.ParsedSchedule(List.of(rooms.get(1)),List.of()));
        assertEquals(false,jdbc.queryForObject("select active from room where id=?",Boolean.class,roomId));
        assertEquals(0,jdbc.queryForObject("select count(*) from class_meeting where source_key='old-lesson'",Integer.class));
    }

    private String register(String email) throws Exception {
        String body=json.writeValueAsString(new RegisterRequest(email,"LongTestPass123","Test Student"));
        MvcResult result=mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }
    private String reservationJson(UUID room,Instant start,Instant end,String purpose) throws Exception {
        return json.writeValueAsString(new ReservationController.ReservationRequest(room,start,end,purpose));
    }
    private Jwt jwt(String email) {
        return Jwt.withTokenValue("integration-test").header("alg","none").subject(email).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600)).build();
    }
    private Instant futureStart(){return Instant.now().plus(30,ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);}
    private Instant futureStartOfWeekType(String type){
        LocalDate day=LocalDate.now(KYIV).plusDays(1);
        for(int i=0;i<35;i++,day=day.plusDays(1)){
            Instant candidate=day.atTime(LocalTime.NOON).atZone(KYIV).toInstant();
            if(weekTypeFor(candidate).equals(type)) return candidate;
        }
        throw new IllegalStateException("Could not find a future week of type "+type);
    }
    private String weekTypeFor(Instant instant){return instant.atZone(KYIV).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)%2==0?"DENOMINATOR":"NUMERATOR";}
    private record RegisterRequest(String email,String password,String displayName){}
}
