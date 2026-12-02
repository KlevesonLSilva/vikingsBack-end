package com.vikings.bar.security;

import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Regras de acesso por perfil.
 *
 * ROLE_GARCOM fica explicitamente fora de: fechamento de caixa/pagamentos,
 * relatorios financeiros e ajustes manuais de estoque (lotes de compra / ajustes de insumo).
 * As rotas abaixo ja reservam os prefixos usados nas fases seguintes.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final String ADMIN = "ADMIN";
    private static final String GERENTE = "GERENTE";
    private static final String CAIXA = "CAIXA";

    private final JwtAuthenticationFilter jwtFilter;
    private final SecurityErrorHandlers errorHandlers;

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigins;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter, SecurityErrorHandlers errorHandlers) {
        this.jwtFilter = jwtFilter;
        this.errorHandlers = errorHandlers;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(c -> c.configurationSource(corsConfigurationSource()))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e
                    .authenticationEntryPoint(errorHandlers.entryPoint())
                    .accessDeniedHandler(errorHandlers.accessDeniedHandler()))
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                    .requestMatchers("/api/auth/login", "/error").permitAll()

                    // Gestao de usuarios
                    .requestMatchers("/api/usuarios/**").hasRole(ADMIN)

                    // Relatorios financeiros / DRE (Fase 5)
                    .requestMatchers("/api/relatorios/**", "/api/perdas/**").hasAnyRole(ADMIN, GERENTE)

                    // Fechamento de caixa e pagamentos (Fase 4)
                    .requestMatchers("/api/caixa/**").hasAnyRole(ADMIN, GERENTE, CAIXA)
                    .requestMatchers("/api/contas/*/pagamentos/**").hasAnyRole(ADMIN, GERENTE, CAIXA)
                    .requestMatchers("/api/contas/venda-direta").hasAnyRole(ADMIN, GERENTE, CAIXA)
                    .requestMatchers("/api/contas/*/fechar", "/api/contas/*/reabrir").hasAnyRole(ADMIN, GERENTE, CAIXA)

                    // Estoque: leitura de insumos liberada; cadastro, compras e ajustes manuais restritos
                    .requestMatchers(HttpMethod.GET, "/api/insumos/**").authenticated()
                    .requestMatchers("/api/insumos/**", "/api/lotes-compra/**", "/api/estoque/**")
                        .hasAnyRole(ADMIN, GERENTE)

                    // Itens (cadastro simplificado + compras): leitura liberada, escrita restrita
                    .requestMatchers(HttpMethod.GET, "/api/itens/**").authenticated()
                    .requestMatchers("/api/itens/**").hasAnyRole(ADMIN, GERENTE)

                    // Produtos/ficha tecnica: leitura liberada (custos ocultos p/ nao gestores), escrita restrita
                    .requestMatchers(HttpMethod.GET, "/api/produtos/**").authenticated()
                    .requestMatchers("/api/produtos/**").hasAnyRole(ADMIN, GERENTE)

                    // Saldo de clientes: recarga recebe dinheiro (caixa); estorno de recarga so gestores
                    .requestMatchers("/api/clientes/*/saldo/recargas/*/estorno").hasAnyRole(ADMIN, GERENTE)
                    .requestMatchers(HttpMethod.POST, "/api/clientes/*/saldo/recargas").hasAnyRole(ADMIN, GERENTE, CAIXA)

                    // Clientes: qualquer autenticado cadastra/edita; exclusao restrita
                    .requestMatchers(HttpMethod.DELETE, "/api/clientes/**").hasAnyRole(ADMIN, GERENTE)

                    .anyRequest().authenticated())
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOrigins(Arrays.stream(allowedOrigins.split(",")).map(String::trim).toList());
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        cfg.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cfg);
        return source;
    }
}
