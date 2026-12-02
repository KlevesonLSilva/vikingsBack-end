package com.vikings.bar.usuario;

import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.common.exception.ResourceNotFoundException;
import com.vikings.bar.usuario.dto.UsuarioDtos.UsuarioCreateRequest;
import com.vikings.bar.usuario.dto.UsuarioDtos.UsuarioResponse;
import com.vikings.bar.usuario.dto.UsuarioDtos.UsuarioUpdateRequest;

@Service
public class UsuarioService {

    private final UsuarioRepository repository;
    private final PasswordEncoder passwordEncoder;

    public UsuarioService(UsuarioRepository repository, PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<UsuarioResponse> listar() {
        return repository.findAll().stream().map(UsuarioResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public UsuarioResponse buscar(Long id) {
        return UsuarioResponse.from(buscarEntidade(id));
    }

    @Transactional(readOnly = true)
    public Usuario buscarPorLogin(String login) {
        return repository.findByLogin(login)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado: " + login));
    }

    @Transactional
    public UsuarioResponse criar(UsuarioCreateRequest req) {
        String login = req.login().trim().toLowerCase();
        if (repository.existsByLogin(login)) {
            throw new BusinessException("Já existe um usuário com o login '" + login + "'.");
        }
        Usuario usuario = new Usuario(req.nome().trim(), login, passwordEncoder.encode(req.senha()), req.perfil());
        return UsuarioResponse.from(repository.save(usuario));
    }

    @Transactional
    public UsuarioResponse atualizar(Long id, UsuarioUpdateRequest req) {
        Usuario usuario = buscarEntidade(id);
        usuario.setNome(req.nome().trim());
        usuario.setPerfil(req.perfil());
        if (req.senha() != null && !req.senha().isBlank()) {
            usuario.setSenhaHash(passwordEncoder.encode(req.senha()));
        }
        if (req.ativo() != null) {
            usuario.setAtivo(req.ativo());
        }
        return UsuarioResponse.from(usuario);
    }

    @Transactional
    public void desativar(Long id) {
        buscarEntidade(id).setAtivo(false);
    }

    private Usuario buscarEntidade(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado: id " + id));
    }
}
