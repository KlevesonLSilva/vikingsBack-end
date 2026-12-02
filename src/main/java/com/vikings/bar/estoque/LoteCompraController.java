package com.vikings.bar.estoque;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.vikings.bar.estoque.EstoqueDtos.LoteCompraRequest;
import com.vikings.bar.estoque.EstoqueDtos.LoteCompraResponse;

import jakarta.validation.Valid;

/** Restrito a ADMIN/GERENTE (SecurityConfig). */
@RestController
@RequestMapping("/api/lotes-compra")
public class LoteCompraController {

    private final LoteCompraService service;

    public LoteCompraController(LoteCompraService service) {
        this.service = service;
    }

    @GetMapping
    public List<LoteCompraResponse> listar(@RequestParam(required = false) Long insumoId) {
        return service.listar(insumoId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LoteCompraResponse registrar(@Valid @RequestBody LoteCompraRequest req) {
        return service.registrar(req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id) {
        service.excluir(id);
    }
}
