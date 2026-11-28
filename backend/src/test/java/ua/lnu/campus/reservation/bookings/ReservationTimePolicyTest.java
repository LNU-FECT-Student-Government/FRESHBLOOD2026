package ua.lnu.campus.reservation.bookings;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ReservationTimePolicyTest {
    private final ReservationTimePolicy policy = new ReservationTimePolicy();

    @Test void acceptsAValidFutureInterval() {
        Instant start=Instant.now().plusSeconds(600);
        assertDoesNotThrow(()->policy.validate(start,start.plusSeconds(1800)));
    }

    @Test void rejectsAnEmptyOrReversedInterval() {
        Instant start=Instant.now().plusSeconds(600);
        assertBadRequest(()->policy.validate(start,start));
        assertBadRequest(()->policy.validate(start,start.minusSeconds(1)));
    }

    @Test void rejectsMissingBounds() {
        Instant start=Instant.now().plusSeconds(600);
        assertBadRequest(()->policy.validate(null,start));
        assertBadRequest(()->policy.validate(start,null));
    }

    @Test void rejectsIntervalsThatStartedInThePast() {
        Instant start=Instant.now().minusSeconds(60);
        assertBadRequest(()->policy.validate(start,start.plusSeconds(600)));
    }

    @Test void allowsStartWithinTheThirtySecondClockSkewWindow() {
        Instant start=Instant.now().minusSeconds(10);
        assertDoesNotThrow(()->policy.validate(start,start.plusSeconds(600)));
    }

    @Test void calculatesAlternatingIsoWeeksUsingKyivLocalTime() {
        assertEquals("NUMERATOR",policy.weekTypeFor(Instant.parse("2027-01-03T22:00:00Z"))); // Monday, ISO week 1 in Kyiv
        assertEquals("DENOMINATOR",policy.weekTypeFor(Instant.parse("2027-01-10T22:00:00Z"))); // Monday, ISO week 2 in Kyiv
        assertEquals("NUMERATOR",policy.weekTypeFor(Instant.parse("2026-12-28T12:00:00Z"))); // ISO week 53
    }

    private void assertBadRequest(org.junit.jupiter.api.function.Executable action) {
        var exception=assertThrows(ResponseStatusException.class,action);
        assertEquals(HttpStatus.BAD_REQUEST,exception.getStatusCode());
    }
}
