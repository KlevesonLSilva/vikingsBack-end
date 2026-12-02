package com.vikings.bar.produto;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.vikings.bar.produto.ProdutoDtos.ProdutoRequest;
import com.vikings.bar.produto.ProdutoDtos.ProdutoResponse;
import com.vikings.bar.security.SecurityUtils;

import jakarta.validation.Valid;

/**
 * Leitura: qualquer autenticado (custos so para ADMIN/GERENTE).
 * Escrita: ADMIN/GERENTE (SecurityConfig).
 */
@RestController
@RequestMapping("/api/produtos")
public class ProdutoController {

    private final ProdutoService service;

    public ProdutoController(ProdutoService service) {
        this.service = service;
    }

    @GetMapping
    public List<ProdutoResponse> listar(Authentication auth) {
        return service.listar(SecurityUtils.isGestor(auth));
    }

    @GetMapping("/categorias")
    public List<String> categorias() {
        return service.categorias();
    }

    @GetMapping("/{id}")
    public ProdutoResponse buscar(@PathVariable Long id, Authentication auth) {
        return service.buscar(id, SecurityUtils.isGestor(auth));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProdutoResponse criar(@Valid @RequestBody ProdutoRequest req) {
        return service.criar(req);
    }

    @PutMapping("/{id}")
    public ProdutoResponse atualizar(@PathVariable Long id, @Valid @RequestBody ProdutoRequest req) {
        return service.atualizar(id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id) {
        service.excluir(id);
    }
}
