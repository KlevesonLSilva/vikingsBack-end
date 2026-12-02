package com.vikings.bar.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.usuario.Perfil;
import com.vikings.bar.usuario.Usuario;
import com.vikings.bar.usuario.UsuarioRepository;

/** Cria um ROLE_ADMIN na primeira inicializacao, quando ainda nao existe nenhum. */
@Component
public class AdminInicialRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminInicialRunner.class);

    private final UsuarioRepository repository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin-inicial.login}")
    private String login;
    @Value("${app.admin-inicial.senha}")
    private String senha;
    @Value("${app.admin-inicial.nome}")
    private String nome;

    public AdminInicialRunner(UsuarioRepository repository, PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (repository.existsByPerfil(Perfil.ROLE_ADMIN)) {
            return;
        }
        repository.save(new Usuario(nome, login.toLowerCase(), passwordEncoder.encode(senha), Perfil.ROLE_ADMIN));
        log.warn("Usuário administrador inicial '{}' criado. Altere a senha padrão!", login);
    }
}
