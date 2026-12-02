package com.vikings.bar.cliente;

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

import com.vikings.bar.cliente.ClienteDtos.ClienteRequest;
import com.vikings.bar.cliente.ClienteDtos.ClienteResponse;
import com.vikings.bar.cliente.ClienteDtos.MovimentoSaldoResponse;
import com.vikings.bar.cliente.ClienteDtos.RecargaRequest;

import jakarta.validation.Valid;

/**
 * Leitura/cadastro e extrato de saldo: qualquer usuario autenticado. Recarga: ADMIN/GERENTE/CAIXA.
 * Estorno de recarga e exclusao: ADMIN/GERENTE (SecurityConfig).
 */
@RestController
@RequestMapping("/api/clientes")
public class ClienteController {

    private final ClienteService service;
    private final SaldoService saldoService;

    public ClienteController(ClienteService service, SaldoService saldoService) {
        this.service = service;
        this.saldoService = saldoService;
    }

    @GetMapping
    public List<ClienteResponse> listar() {
        return service.listar();
    }

    @GetMapping("/{id}")
    public ClienteResponse buscar(@PathVariable Long id) {
        return service.buscar(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClienteResponse criar(@Valid @RequestBody ClienteRequest req) {
        return service.criar(req);
    }

    @PutMapping("/{id}")
    public ClienteResponse atualizar(@PathVariable Long id, @Valid @RequestBody ClienteRequest req) {
        return service.atualizar(id, req);
    }

    // ---- saldo (credito pre-pago)

    @GetMapping("/{id}/saldo/movimentos")
    public List<MovimentoSaldoResponse> extrato(@PathVariable Long id) {
        return saldoService.extrato(id);
    }

    /** ADMIN, GERENTE, CAIXA (SecurityConfig). */
    @PostMapping("/{id}/saldo/recargas")
    @ResponseStatus(HttpStatus.CREATED)
    public ClienteResponse recarregar(@PathVariable Long id, @Valid @RequestBody RecargaRequest req, Authentication auth) {
        return saldoService.recarregar(id, req, auth.getName());
    }

    /** ADMIN, GERENTE (SecurityConfig). */
    @PostMapping("/{id}/saldo/recargas/{movimentoId}/estorno")
    public ClienteResponse estornarRecarga(@PathVariable Long id, @PathVariable Long movimentoId, Authentication auth) {
        return saldoService.estornarRecarga(id, movimentoId, auth.getName());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id) {
        service.excluir(id);
    }
}
