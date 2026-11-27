package dev.almox.security;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthenticationManager authentication;
    private final JwtService jwt;
    private final UserRepository users;

    public AuthController(AuthenticationManager authentication, JwtService jwt, UserRepository users) {
        this.authentication = authentication;
        this.jwt = jwt;
        this.users = users;
    }

    public record TokenRequest(@NotBlank String username, @NotBlank String password) {}

    public record TokenResponse(String accessToken, String tokenType, long expiresIn, String role, String name) {}

    @PostMapping("/token")
    @Operation(summary = "Obter um token de acesso (JWT)", description = "Use no cabeçalho Authorization: Bearer <token>.")
    public TokenResponse token(@Valid @RequestBody TokenRequest r) {
        try {
            authentication.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(r.username(), r.password()));
        } catch (AuthenticationException e) {
            // Mesma resposta para usuário inexistente e senha errada.
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuário ou senha incorretos");
        }
        AppUser u = users.findByUsernameIgnoreCase(r.username()).orElseThrow(() -> new BadCredentialsException("?"));
        JwtService.Issued issued = jwt.issue(u.getUsername(), u.getRole().name());
        return new TokenResponse(issued.token(), "Bearer", issued.expiresInSeconds(), u.getRole().name(), u.getFullName());
    }
}
