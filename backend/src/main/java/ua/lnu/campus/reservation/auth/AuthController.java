package ua.lnu.campus.reservation.auth;

import java.time.Instant;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController @RequestMapping("/api/auth")
@Tag(name="Authentication", description="Register an account or log in to receive a JWT access token.")
public class AuthController {
    private final JdbcTemplate jdbc; private final PasswordEncoder passwords; private final JwtEncoder encoder; private final Duration expiration;
    public AuthController(JdbcTemplate jdbc, PasswordEncoder passwords, JwtEncoder encoder, @Value("${app.jwt.expiration}") Duration expiration) {
        this.jdbc=jdbc; this.passwords=passwords; this.encoder=encoder; this.expiration=expiration;
    }
    public record RegisterRequest(@Email @NotBlank @Size(max=320) String email, @NotBlank @Size(min=10,max=72) String password, @NotBlank @Size(max=120) String displayName) {}
    public record LoginRequest(@Email @NotBlank String email, @NotBlank String password) {}
    public record AuthResponse(String accessToken, String tokenType, Instant expiresAt, UserView user) {}
    public record UserView(UUID id, String email, String displayName, String role) {}

    @PostMapping("/register") @Operation(summary="Register a student account") public AuthResponse register(@Valid @RequestBody RegisterRequest req) {
        String email=req.email().trim().toLowerCase();
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from app_user where email=?)", Boolean.class, email)))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists.");
        UUID id=UUID.randomUUID();
        jdbc.update("insert into app_user(id,email,password_hash,display_name) values (?,?,?,?)", id,email,passwords.encode(req.password()),req.displayName().trim());
        return issue(new UserView(id,email,req.displayName().trim(),"STUDENT"));
    }
    @PostMapping("/login") @Operation(summary="Log in and get a JWT") public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        var rows=jdbc.query("select id,email,password_hash,display_name,role from app_user where email=?", (rs,n)->Map.of("id",rs.getObject("id",UUID.class),"email",rs.getString("email"),"hash",rs.getString("password_hash"),"name",rs.getString("display_name"),"role",rs.getString("role")), req.email().trim().toLowerCase());
        if (rows.isEmpty() || !passwords.matches(req.password(), (String)rows.getFirst().get("hash"))) throw new org.springframework.security.authentication.BadCredentialsException("Bad credentials");
        var u=rows.getFirst(); return issue(new UserView((UUID)u.get("id"),(String)u.get("email"),(String)u.get("name"),(String)u.get("role")));
    }
    private AuthResponse issue(UserView user) {
        Instant now=Instant.now(), expiry=now.plus(expiration);
        JwtClaimsSet claims=JwtClaimsSet.builder().subject(user.email()).issuedAt(now).expiresAt(expiry).claim("uid",user.id().toString()).claim("role",user.role()).build();
        var header=JwsHeader.with(MacAlgorithm.HS256).build();
        return new AuthResponse(encoder.encode(JwtEncoderParameters.from(header,claims)).getTokenValue(),"Bearer",expiry,user);
    }
}
