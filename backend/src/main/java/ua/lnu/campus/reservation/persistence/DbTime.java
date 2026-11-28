package ua.lnu.campus.reservation.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** JDBC representation for PostgreSQL TIMESTAMPTZ values. */
public final class DbTime {
    private DbTime() {}
    public static OffsetDateTime utc(Instant value) { return value == null ? null : value.atOffset(ZoneOffset.UTC); }
}
