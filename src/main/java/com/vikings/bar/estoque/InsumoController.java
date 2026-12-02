package com.vikings.bar.estoque;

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

import com.vikings.bar.estoque.EstoqueDtos.AjusteEstoqueRequest;
import com.vikings.bar.estoque.EstoqueDtos.InsumoRequest;
import com.vikings.bar.estoque.EstoqueDtos.InsumoResponse;
import com.vikings.bar.security.SecurityUtils;

import jakarta.validation.Valid;

/** Leitura: autenticado. Escrita e ajuste manual: ADMIN/GERENTE (SecurityConfig). */
@RestController
@RequestMapping("/api/insumos")
public class InsumoController {

    private final InsumoService service;

    public InsumoController(InsumoService service) {
        this.service = service;
    }

    /** Todos os perfis consultam o estoque; o custo so aparece para ADMIN/GERENTE. */
    @GetMapping
    public List<InsumoResponse> listar(Authentication auth) {
        return service.listar(SecurityUtils.isGestor(auth));
    }

    @GetMapping("/{id}")
    public InsumoResponse buscar(@PathVariable Long id, Authentication auth) {
        return service.buscar(id, SecurityUtils.isGestor(auth));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InsumoResponse criar(@Valid @RequestBody InsumoRequest req) {
        return service.criar(req);
    }

    @PutMapping("/{id}")
    public InsumoResponse atualizar(@PathVariable Long id, @Valid @RequestBody InsumoRequest req) {
        return service.atualizar(id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id) {
        service.excluir(id);
    }

    @PostMapping("/{id}/ajuste")
    public InsumoResponse ajustar(@PathVariable Long id, @Valid @RequestBody AjusteEstoqueRequest req,
            Authentication auth) {
        return service.ajustar(id, req, auth.getName());
    }
}
