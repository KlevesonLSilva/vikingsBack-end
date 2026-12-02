package com.vikings.bar.item;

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

import com.vikings.bar.item.ItemDtos.CompraRequest;
import com.vikings.bar.item.ItemDtos.CompraResponse;
import com.vikings.bar.item.ItemDtos.ItemRequest;
import com.vikings.bar.item.ItemDtos.ItemResponse;
import com.vikings.bar.produto.ProdutoRepository;
import com.vikings.bar.security.SecurityUtils;

import jakarta.validation.Valid;

/**
 * Cadastro simplificado de itens (o que se vende + estoque).
 * Leitura: todos os perfis (custo so para gestores). Escrita e compras: ADMIN/GERENTE (SecurityConfig).
 */
@RestController
@RequestMapping("/api/itens")
public class ItemController {

    private final ItemService service;
    private final ProdutoRepository produtoRepository;

    public ItemController(ItemService service, ProdutoRepository produtoRepository) {
        this.service = service;
        this.produtoRepository = produtoRepository;
    }

    @GetMapping
    public List<ItemResponse> listar(Authentication auth) {
        return service.listar(SecurityUtils.isGestor(auth));
    }

    @GetMapping("/categorias")
    public List<String> categorias() {
        return produtoRepository.findCategorias();
    }

    @GetMapping("/{id}")
    public ItemResponse buscar(@PathVariable Long id, Authentication auth) {
        return service.buscar(id, SecurityUtils.isGestor(auth));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ItemResponse criar(@Valid @RequestBody ItemRequest req) {
        return service.criar(req);
    }

    @PutMapping("/{id}")
    public ItemResponse atualizar(@PathVariable Long id, @Valid @RequestBody ItemRequest req) {
        return service.atualizar(id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id) {
        service.excluir(id);
    }

    /** Entrada de estoque; cadastra o item automaticamente se o nome ainda nao existir. */
    @PostMapping("/compras")
    @ResponseStatus(HttpStatus.CREATED)
    public CompraResponse comprar(@Valid @RequestBody CompraRequest req) {
        return service.comprar(req);
    }
}
