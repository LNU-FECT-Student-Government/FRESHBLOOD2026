package ua.lnu.campus.reservation.bookings;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ReservationTimePolicy {
    private static final ZoneId CAMPUS_ZONE = ZoneId.of("Europe/Kyiv");

    public void validate(Instant startsAt, Instant endsAt) {
        if (startsAt == null || endsAt == null || !endsAt.isAfter(startsAt)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "endsAt must be later than startsAt");
        }
        if (startsAt.isBefore(Instant.now().minusSeconds(30))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reservations cannot start in the past");
        }
    }

    public String weekTypeFor(Instant startsAt) {
        int isoWeek = LocalDate.ofInstant(startsAt, CAMPUS_ZONE).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        return isoWeek % 2 == 0 ? "DENOMINATOR" : "NUMERATOR";
    }
}
