package com.vikings.bar.cliente;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.cliente.ClienteDtos.ClienteResponse;
import com.vikings.bar.cliente.ClienteDtos.MovimentoSaldoResponse;
import com.vikings.bar.cliente.ClienteDtos.RecargaRequest;
import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.common.exception.ResourceNotFoundException;
import com.vikings.bar.conta.Conta;
import com.vikings.bar.usuario.UsuarioService;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

/**
 * Saldo (credito pre-pago) do cliente membro. Toda alteracao bloqueia o cliente (FOR UPDATE), muda o saldo
 * e grava um MovimentoSaldo. Em pagamentos, o chamador ja bloqueou a conta: ordem fixa conta -> cliente.
 */
@Service
public class SaldoService {

    private static final Logger log = LoggerFactory.getLogger(SaldoService.class);

    private final ClienteMembroRepository clienteRepository;
    private final MovimentoSaldoRepository movimentoRepository;
    private final UsuarioService usuarioService;
    private final EntityManager em;

    public SaldoService(ClienteMembroRepository clienteRepository, MovimentoSaldoRepository movimentoRepository,
            UsuarioService usuarioService, EntityManager em) {
        this.em = em;
        this.clienteRepository = clienteRepository;
        this.movimentoRepository = movimentoRepository;
        this.usuarioService = usuarioService;
    }

    @Transactional(readOnly = true)
    public List<MovimentoSaldoResponse> extrato(Long clienteId) {
        if (!clienteRepository.existsById(clienteId)) {
            throw naoEncontrado(clienteId);
        }
        return movimentoRepository.findByClienteIdOrderByDataMovimentoDescIdDesc(clienteId).stream()
                .map(MovimentoSaldoResponse::from).toList();
    }

    @Transactional
    public ClienteResponse recarregar(Long clienteId, RecargaRequest req, String login) {
        if (!req.metodo().entradaDeCaixa()) {
            throw new BusinessException("Recarga deve ser paga em Pix, cartão ou dinheiro.");
        }
        BigDecimal valor = dinheiro(req.valor());
        ClienteMembro c = bloquear(clienteId);
        c.creditar(valor);
        movimentoRepository.save(new MovimentoSaldo(c, TipoMovimentoSaldo.RECARGA, valor, req.metodo(), null,
                usuarioService.buscarPorLogin(login)));
        log.info("SALDO_RECARGA cliente={} valor={} metodo={} saldo={} por '{}'", clienteId, valor, req.metodo(),
                c.getSaldoConta(), login);
        return ClienteResponse.from(c);
    }

    /** Desfaz uma recarga lancada por engano; exige que o credito ainda nao tenha sido consumido. */
    @Transactional
    public ClienteResponse estornarRecarga(Long clienteId, Long movimentoId, String login) {
        ClienteMembro c = bloquear(clienteId);
        MovimentoSaldo recarga = movimentoRepository.findById(movimentoId)
                .filter(m -> m.getCliente().getId().equals(clienteId))
                .orElseThrow(() -> new ResourceNotFoundException("Movimento " + movimentoId + " não encontrado para o cliente."));
        recarga.marcarEstornado();
        c.debitar(recarga.getValor(), "Não é possível estornar: parte desse crédito já foi usada.");
        movimentoRepository.save(new MovimentoSaldo(c, TipoMovimentoSaldo.ESTORNO_RECARGA, recarga.getValor().negate(),
                recarga.getMetodo(), null, usuarioService.buscarPorLogin(login)));
        log.warn("SALDO_RECARGA_ESTORNADA cliente={} movimento={} valor={} saldo={} por '{}'", clienteId, movimentoId,
                recarga.getValor(), c.getSaldoConta(), login);
        return ClienteResponse.from(c);
    }

    /** Pagamento de conta com saldo (chamado por ContaService com a conta ja bloqueada). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void debitarPagamento(Conta conta, BigDecimal valor, String login) {
        ClienteMembro c = clienteDaConta(conta);
        c.debitar(dinheiro(valor), "Saldo insuficiente para pagar R$ " + dinheiro(valor).toPlainString() + ".");
        movimentoRepository.save(new MovimentoSaldo(c, TipoMovimentoSaldo.PAGAMENTO, dinheiro(valor).negate(), null,
                conta, usuarioService.buscarPorLogin(login)));
    }

    /** Pagamento com saldo estornado: o credito volta ao cliente. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void creditarEstornoPagamento(Conta conta, BigDecimal valor, String login) {
        ClienteMembro c = clienteDaConta(conta);
        c.creditar(dinheiro(valor));
        movimentoRepository.save(new MovimentoSaldo(c, TipoMovimentoSaldo.ESTORNO_PAGAMENTO, dinheiro(valor), null,
                conta, usuarioService.buscarPorLogin(login)));
    }

    private ClienteMembro clienteDaConta(Conta conta) {
        if (conta.getCliente() == null) {
            throw new BusinessException("Pagamento com saldo só é possível em conta de cliente membro.");
        }
        return bloquear(conta.getCliente().getId());
    }

    /**
     * Bloqueia (FOR UPDATE) e relê o cliente. O refresh garante saldo atual mesmo se o cliente ja estava
     * carregado nesta transacao (ex.: venda direta) — evita lost update entre pagamentos e recargas simultaneos.
     */
    private ClienteMembro bloquear(Long clienteId) {
        ClienteMembro c = em.find(ClienteMembro.class, clienteId);
        if (c == null) {
            throw naoEncontrado(clienteId);
        }
        em.refresh(c, LockModeType.PESSIMISTIC_WRITE);
        return c;
    }

    private static BigDecimal dinheiro(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_EVEN);
    }

    private static ResourceNotFoundException naoEncontrado(Long id) {
        return new ResourceNotFoundException("Cliente não encontrado: id " + id);
    }
}
