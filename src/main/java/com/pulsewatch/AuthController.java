package com.pulsewatch;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserRepo users;
    private final Jwt jwt;

    public AuthController(UserRepo users, Jwt jwt) {
        this.users = users;
        this.jwt = jwt;
    }

    public record Register(String name, String email, String password) { }
    public record Login(String email, String password) { }

    private Map<String, Object> session(User u) {
        return Map.of("token", jwt.sign(u.id), "name", u.name, "uid", u.id);
    }

    @PostMapping("/register")
    public Map<String, Object> register(@RequestBody Register b) {
        String email = b.email() == null ? "" : b.email().trim().toLowerCase();
        if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email address");
        if (b.password() == null || b.password().length() < 6)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least 6 characters");
        if (users.findByEmail(email).isPresent())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This email already has an account. Sign in instead.");
        User u = new User();
        u.email = email;
        u.name = (b.name() == null || b.name().isBlank()) ? email.substring(0, email.indexOf('@')) : b.name().trim();
        if (u.name.length() > 60) u.name = u.name.substring(0, 60);
        u.passwordHash = Passwords.hash(b.password());
        return session(users.save(u));
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Login b) {
        String email = b.email() == null ? "" : b.email().trim().toLowerCase();
        User u = users.findByEmail(email).orElse(null);
        if (u == null || b.password() == null || !Passwords.matches(b.password(), u.passwordHash))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong email or password");
        return session(u);
    }
}
