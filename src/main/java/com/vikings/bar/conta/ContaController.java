package com.vikings.bar.conta;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.vikings.bar.conta.ContaDtos.AbrirContaRequest;
import com.vikings.bar.conta.ContaDtos.AdicionarItemRequest;
import com.vikings.bar.conta.ContaDtos.ContaResponse;
import com.vikings.bar.conta.ContaDtos.OperacaoContaResponse;
import com.vikings.bar.conta.ContaDtos.PagamentoRequest;
import com.vikings.bar.conta.ContaDtos.VendaDiretaRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import com.vikings.bar.security.SecurityUtils;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** Qualquer usuario autenticado opera contas; custos so aparecem para ADMIN/GERENTE. */
@RestController
@RequestMapping("/api/contas")
public class ContaController {

    private final ContaService service;

    public ContaController(ContaService service) {
        this.service = service;
    }

    @GetMapping
    public List<ContaResponse> listar(@RequestParam(defaultValue = "ABERTA") StatusConta status, Authentication auth) {
        return service.listar(status, SecurityUtils.isGestor(auth));
    }

    @GetMapping("/{id}")
    public ContaResponse buscar(@PathVariable Long id, Authentication auth) {
        return service.buscar(id, SecurityUtils.isGestor(auth));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ContaResponse abrir(@Valid @RequestBody AbrirContaRequest req, Authentication auth) {
        return service.abrir(req, auth.getName(), SecurityUtils.isGestor(auth));
    }

    /** Venda direta no balcao: lanca, fecha e recebe numa unica transacao (ADMIN, GERENTE, CAIXA). */
    @PostMapping("/venda-direta")
    @ResponseStatus(HttpStatus.CREATED)
    public OperacaoContaResponse vendaDireta(@Valid @RequestBody VendaDiretaRequest req, Authentication auth) {
        return service.vendaDireta(req, auth.getName(), SecurityUtils.isGestor(auth));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelar(@PathVariable Long id, Authentication auth) {
        service.cancelar(id, auth.getName());
    }

    @PostMapping("/{id}/itens")
    public OperacaoContaResponse adicionarItem(@PathVariable Long id, @Valid @RequestBody AdicionarItemRequest req,
            Authentication auth) {
        return service.adicionarItem(id, req, SecurityUtils.isGestor(auth));
    }

    // ---- Fechamento e pagamentos: ADMIN, GERENTE, CAIXA (SecurityConfig) ----

    @PostMapping("/{id}/fechar")
    public ContaResponse fechar(@PathVariable Long id, Authentication auth) {
        return service.fechar(id, auth.getName(), SecurityUtils.isGestor(auth));
    }

    @PostMapping("/{id}/reabrir")
    public ContaResponse reabrir(@PathVariable Long id, Authentication auth) {
        return service.reabrir(id, auth.getName(), SecurityUtils.isGestor(auth));
    }

    @PostMapping("/{id}/pagamentos")
    @ResponseStatus(HttpStatus.CREATED)
    public ContaResponse pagar(@PathVariable Long id, @Valid @RequestBody PagamentoRequest req, Authentication auth) {
        return service.registrarPagamento(id, req, auth.getName(), SecurityUtils.isGestor(auth));
    }

    /** Estorno de pagamento: somente ADMIN/GERENTE. */
    @DeleteMapping("/{id}/pagamentos/{pagamentoId}")
    @PreAuthorize("hasAnyRole('ADMIN','GERENTE')")
    public ContaResponse estornarPagamento(@PathVariable Long id, @PathVariable Long pagamentoId, Authentication auth) {
        return service.estornarPagamento(id, pagamentoId, auth.getName(), true);
    }

    /**
     * DELETE /api/contas/{id}/itens/{itemId}?devolverAoEstoque=true|false[&quantidade=N][&motivo=...]
     * devolverAoEstoque e obrigatorio. quantidade omitida = remove a linha inteira.
     * devolverAoEstoque=false registra uma PerdaEstoque (motivo opcional).
     */
    @DeleteMapping("/{id}/itens/{itemId}")
    public OperacaoContaResponse removerItem(@PathVariable Long id, @PathVariable Long itemId,
            @RequestParam boolean devolverAoEstoque,
            @RequestParam(required = false) @Min(1) Integer quantidade,
            @RequestParam(required = false) @Size(max = 200) String motivo,
            Authentication auth) {
        return service.removerItem(id, itemId, devolverAoEstoque, quantidade, motivo, auth.getName(),
                SecurityUtils.isGestor(auth));
    }
}
