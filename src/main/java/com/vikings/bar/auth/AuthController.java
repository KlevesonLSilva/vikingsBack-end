package com.vikings.bar.auth;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.vikings.bar.auth.AuthDtos.LoginRequest;
import com.vikings.bar.auth.AuthDtos.LoginResponse;
import com.vikings.bar.security.JwtService;
import com.vikings.bar.usuario.Usuario;
import com.vikings.bar.usuario.UsuarioService;
import com.vikings.bar.usuario.dto.UsuarioDtos.UsuarioResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UsuarioService usuarioService;

    public AuthController(AuthenticationManager authenticationManager, JwtService jwtService,
            UsuarioService usuarioService) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.usuarioService = usuarioService;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        String login = req.login().trim().toLowerCase();
        // Lanca BadCredentialsException/DisabledException -> 401 via GlobalExceptionHandler
        authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(login, req.senha()));

        Usuario usuario = usuarioService.buscarPorLogin(login);
        String token = jwtService.gerarToken(usuario);
        return new LoginResponse(token, "Bearer", jwtService.expiracaoDe(token), UsuarioResponse.from(usuario));
    }

    @GetMapping("/me")
    public UsuarioResponse me(Authentication authentication) {
        return UsuarioResponse.from(usuarioService.buscarPorLogin(authentication.getName()));
    }
}
