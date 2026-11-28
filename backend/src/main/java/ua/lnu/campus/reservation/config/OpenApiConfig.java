package ua.lnu.campus.reservation.config;

import org.springframework.context.annotation.Configuration;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;

@Configuration
@OpenAPIDefinition(info=@Info(
    title="Campus Reservation API",
    version="1.0.0",
    description="API for accounts, campus rooms, reservations, room calendars, and timetable source status. Register or log in to get a JWT, then use Authorize for protected reservation endpoints."
))
@SecurityScheme(
    name="bearerAuth",
    type=SecuritySchemeType.HTTP,
    scheme="bearer",
    bearerFormat="JWT",
    description="Paste the accessToken returned by /api/auth/register or /api/auth/login."
)
public class OpenApiConfig {}
