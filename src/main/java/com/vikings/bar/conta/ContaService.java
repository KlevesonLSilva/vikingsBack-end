package com.vikings.bar.conta;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.cliente.ClienteMembro;
import com.vikings.bar.cliente.ClienteMembroRepository;
import com.vikings.bar.cliente.SaldoService;
import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.common.exception.ResourceNotFoundException;
import com.vikings.bar.conta.ContaDtos.AbrirContaRequest;
import com.vikings.bar.conta.ContaDtos.AdicionarItemRequest;
import com.vikings.bar.conta.ContaDtos.AlertaEstoque;
import com.vikings.bar.conta.ContaDtos.ContaResponse;
import com.vikings.bar.conta.ContaDtos.ItemResponse;
import com.vikings.bar.conta.ContaDtos.OperacaoContaResponse;
import com.vikings.bar.conta.ContaDtos.PagamentoRequest;
import com.vikings.bar.conta.ContaDtos.PagamentoResponse;
import com.vikings.bar.conta.ContaDtos.VendaDiretaRequest;
import com.vikings.bar.estoque.CustoService;
import com.vikings.bar.estoque.InsumoEstoque;
import com.vikings.bar.estoque.InsumoEstoqueRepository;
import com.vikings.bar.produto.ConsumoFicha;
import com.vikings.bar.produto.FichaTecnicaRepository;
import com.vikings.bar.produto.Produto;
import com.vikings.bar.produto.ProdutoRepository;
import com.vikings.bar.usuario.Usuario;
import com.vikings.bar.usuario.UsuarioService;

/**
 * Contas e itens. Toda operacao que mexe em estoque:
 * 1) bloqueia a conta; 2) le a ficha tecnica como projecao; 3) bloqueia os insumos em ordem de id;
 * 4) altera estoque e itens — tudo na mesma transacao (falha em qualquer insumo = rollback total).
 */
@Service
public class ContaService {

    private static final Logger log = LoggerFactory.getLogger(ContaService.class);

    /** Identificacao das contas criadas pela venda direta (balcao). */
    public static final String IDENTIFICACAO_VENDA_DIRETA = "Venda direta";

    private final ContaRepository contaRepository;
    private final ProdutoRepository produtoRepository;
    private final FichaTecnicaRepository fichaRepository;
    private final InsumoEstoqueRepository insumoRepository;
    private final ClienteMembroRepository clienteRepository;
    private final CustoService custoService;
    private final UsuarioService usuarioService;
    private final PerdaEstoqueRepository perdaRepository;
    private final SaldoService saldoService;

    public ContaService(ContaRepository contaRepository, ProdutoRepository produtoRepository,
            FichaTecnicaRepository fichaRepository, InsumoEstoqueRepository insumoRepository,
            ClienteMembroRepository clienteRepository, CustoService custoService, UsuarioService usuarioService,
            PerdaEstoqueRepository perdaRepository, SaldoService saldoService) {
        this.perdaRepository = perdaRepository;
        this.saldoService = saldoService;
        this.contaRepository = contaRepository;
        this.produtoRepository = produtoRepository;
        this.fichaRepository = fichaRepository;
        this.insumoRepository = insumoRepository;
        this.clienteRepository = clienteRepository;
        this.custoService = custoService;
        this.usuarioService = usuarioService;
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<ContaResponse> listar(StatusConta status, boolean gestor) {
        return contaRepository.findByStatusComItens(status).stream().map(c -> toResponse(c, gestor)).toList();
    }

    @Transactional(readOnly = true)
    public ContaResponse buscar(Long id, boolean gestor) {
        return toResponse(contaRepository.findByIdComItens(id)
                .orElseThrow(() -> naoEncontrada(id)), gestor);
    }

    // ------------------------------------------------------------------ abertura / cancelamento

    @Transactional
    public ContaResponse abrir(AbrirContaRequest req, String login, boolean gestor) {
        String mesa = req.identificacaoMesa() == null || req.identificacaoMesa().isBlank()
                ? null : req.identificacaoMesa().trim();
        ClienteMembro cliente = null;

        if (req.tipo() == TipoConta.TEMPORARIA) {
            if (mesa == null) {
                throw new BusinessException("Informe a identificação da mesa para uma conta temporária.");
            }
            if (req.clienteId() != null) {
                throw new BusinessException("Conta temporária não pode ser vinculada a um cliente. Use o tipo MEMBRO.");
            }
        } else {
            if (req.clienteId() == null) {
                throw new BusinessException("Informe o cliente para uma conta de membro.");
            }
            cliente = clienteRepository.findById(req.clienteId())
                    .orElseThrow(() -> new ResourceNotFoundException("Cliente não encontrado: id " + req.clienteId()));
            if (contaRepository.existsByStatusAndClienteId(StatusConta.ABERTA, cliente.getId())) {
                throw new BusinessException("O cliente " + cliente.getNome() + " já possui uma conta aberta.");
            }
        }

        if (mesa != null && contaRepository.existsByStatusAndIdentificacaoMesaIgnoreCase(StatusConta.ABERTA, mesa)) {
            throw new BusinessException("Já existe uma conta aberta para '" + mesa + "'.");
        }

        Usuario usuario = usuarioService.buscarPorLogin(login);
        Conta conta = contaRepository.save(new Conta(req.tipo(), mesa, cliente, usuario));
        log.info("CONTA_ABERTA id={} tipo={} mesa='{}' cliente={} por '{}'",
                conta.getId(), conta.getTipo(), mesa, cliente == null ? null : cliente.getId(), login);
        return toResponse(conta, gestor);
    }

    /** Cancela uma conta aberta por engano (somente sem itens). */
    @Transactional
    public void cancelar(Long contaId, String login) {
        Conta conta = contaRepository.findByIdForUpdate(contaId).orElseThrow(() -> naoEncontrada(contaId));
        conta.exigirAberta();
        if (!conta.getItens().isEmpty()) {
            throw new BusinessException("A conta possui itens. Remova-os antes de cancelar.");
        }
        if (perdaRepository.existsByContaId(contaId)) {
            throw new BusinessException("A conta possui perdas registradas e não pode ser cancelada; feche-a normalmente.");
        }
        contaRepository.delete(conta);
        log.info("CONTA_CANCELADA id={} por '{}'", contaId, login);
    }

    // ------------------------------------------------------------------ itens

    /**
     * Venda: baixa atomica dos insumos da ficha tecnica + fotografia de preco/custo.
     * Itens com a mesma fotografia (produto, preco e custo) sao agrupados na mesma linha.
     */
    @Transactional
    public OperacaoContaResponse adicionarItem(Long contaId, AdicionarItemRequest req, boolean gestor) {
        Conta conta = contaRepository.findByIdForUpdate(contaId).orElseThrow(() -> naoEncontrada(contaId));
        conta.exigirAberta();
        Collection<InsumoEstoque> afetados = lancarItem(conta, req.produtoId(), req.quantidade());
        contaRepository.flush();
        return new OperacaoContaResponse(toResponse(conta, gestor), alertas(afetados));
    }

    /**
     * Venda direta (balcao): o cliente pega o item e paga na hora, sem comanda.
     * Numa unica transacao: cria a conta, baixa o estoque, fecha e registra o(s) pagamento(s),
     * que devem somar exatamente o total. Qualquer falha (estoque, pagamento) desfaz tudo.
     */
    @Transactional
    public OperacaoContaResponse vendaDireta(VendaDiretaRequest req, String login, boolean gestor) {
        // Itens repetidos na requisicao viram uma linha so
        Map<Long, Integer> itens = new LinkedHashMap<>();
        req.itens().forEach(i -> itens.merge(i.produtoId(), i.quantidade(), Integer::sum));

        // Bloqueia de uma vez, em ordem de id, todos os insumos envolvidos (evita deadlock entre vendas simultaneas)
        Set<Long> insumoIds = new TreeSet<>();
        itens.keySet().forEach(pid -> fichaRepository.findConsumoPorProduto(pid).forEach(c -> insumoIds.add(c.insumoId())));
        if (!insumoIds.isEmpty()) {
            insumoRepository.findAllByIdForUpdate(insumoIds);
        }

        List<PagamentoRequest> pagamentos = req.pagamentos() == null ? List.of() : req.pagamentos();
        ClienteMembro cliente = null;
        if (req.clienteId() != null) {
            cliente = clienteRepository.findById(req.clienteId())
                    .orElseThrow(() -> new ResourceNotFoundException("Cliente não encontrado: id " + req.clienteId()));
        } else if (pagamentos.stream().anyMatch(p -> p.metodo() == MetodoPagamento.SALDO)) {
            throw new BusinessException("Informe o cliente membro para pagar com saldo.");
        }

        Usuario usuario = usuarioService.buscarPorLogin(login);
        Conta conta = contaRepository.save(cliente == null
                ? new Conta(TipoConta.TEMPORARIA, IDENTIFICACAO_VENDA_DIRETA, null, usuario)
                : new Conta(TipoConta.MEMBRO, IDENTIFICACAO_VENDA_DIRETA, cliente, usuario));
        Map<Long, InsumoEstoque> afetados = new LinkedHashMap<>();
        itens.forEach((produtoId, qtd) -> lancarItem(conta, produtoId, qtd).forEach(i -> afetados.put(i.getId(), i)));

        conta.fechar();
        BigDecimal pago = pagamentos.stream().map(p -> p.valorPago().setScale(2, RoundingMode.HALF_EVEN))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = conta.totalVenda().setScale(2, RoundingMode.HALF_EVEN);
        if (pago.compareTo(total) != 0) {
            throw new BusinessException("O pagamento (R$ " + pago.toPlainString() + ") deve ser igual ao total da venda (R$ "
                    + total.toPlainString() + "). Para dinheiro, informe o valor da venda e calcule o troco.");
        }
        for (PagamentoRequest p : pagamentos) {
            receber(conta, p.valorPago().setScale(2, RoundingMode.HALF_EVEN), p.metodo(), login);
        }
        contaRepository.flush();

        log.info("VENDA_DIRETA conta={} itens={} total={} por '{}'", conta.getId(), itens, total, login);
        return new OperacaoContaResponse(toResponse(conta, gestor), alertas(afetados.values()));
    }

    /**
     * Lanca um produto na conta (ja bloqueada pelo chamador): baixa atomica do estoque pela ficha,
     * fotografia de preco/custo e agrupamento com a mesma fotografia. Retorna os insumos afetados.
     */
    private Collection<InsumoEstoque> lancarItem(Conta conta, Long produtoId, int quantidade) {
        Produto produto = produtoRepository.findById(produtoId)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado: id " + produtoId));

        List<ConsumoFicha> consumo = fichaRepository.findConsumoPorProduto(produto.getId());
        Map<Long, InsumoEstoque> insumos = bloquearInsumos(consumo);
        BigDecimal qtd = BigDecimal.valueOf(quantidade);

        // 1) Baixa de estoque (qualquer falta -> BusinessException -> rollback de tudo)
        for (ConsumoFicha c : consumo) {
            insumos.get(c.insumoId()).remover(c.quantidadeUsada().multiply(qtd));
        }

        // 2) Fotografia de preco e custo unitarios
        BigDecimal valorVenda = produto.getPrecoVendaAtual();
        BigDecimal valorCusto = custoUnitario(produto, consumo);

        // 3) Lanca (ou agrupa) o item
        Optional<ItemPedido> mesmo = conta.getItens().stream()
                .filter(i -> i.mesmaFotografia(produto.getId(), valorVenda, valorCusto))
                .findFirst();
        if (mesmo.isPresent()) {
            mesmo.get().somarQuantidade(quantidade);
        } else {
            conta.getItens().add(new ItemPedido(conta, produto, quantidade, valorVenda, valorCusto));
        }

        log.info("ITEM_ADICIONADO conta={} produto={} '{}' qtd={} venda={} custo={}",
                conta.getId(), produto.getId(), produto.getNome(), quantidade, valorVenda, valorCusto);
        return insumos.values();
    }

    /**
     * Remove um item (ou parte da quantidade) da conta.
     * devolverAoEstoque=true  -> erro de lancamento: insumos voltam ao estoque.
     * devolverAoEstoque=false -> desperdicio/quebra: insumos NAO voltam (ja foram consumidos).
     */
    @Transactional
    public OperacaoContaResponse removerItem(Long contaId, Long itemId, boolean devolverAoEstoque,
            Integer quantidade, String motivo, String login, boolean gestor) {
        Conta conta = contaRepository.findByIdForUpdate(contaId).orElseThrow(() -> naoEncontrada(contaId));
        conta.exigirAberta();

        ItemPedido item = conta.getItens().stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Item " + itemId + " não encontrado na conta #" + contaId + "."));

        int qtdRemover = quantidade == null ? item.getQuantidade() : quantidade;
        if (qtdRemover < 1 || qtdRemover > item.getQuantidade()) {
            throw new BusinessException("Quantidade a remover deve estar entre 1 e " + item.getQuantidade() + ".");
        }

        Collection<InsumoEstoque> afetados = List.of();
        if (devolverAoEstoque) {
            // Usa a ficha tecnica vigente do produto
            List<ConsumoFicha> consumo = fichaRepository.findConsumoPorProduto(item.getProduto().getId());
            Map<Long, InsumoEstoque> insumos = bloquearInsumos(consumo);
            BigDecimal qtd = BigDecimal.valueOf(qtdRemover);
            for (ConsumoFicha c : consumo) {
                insumos.get(c.insumoId()).adicionar(c.quantidadeUsada().multiply(qtd));
            }
            afetados = insumos.values();
        } else {
            // Desperdicio: insumos ja consumidos -> registra a perda para o DRE
            String m = motivo == null || motivo.isBlank() ? null : motivo.trim();
            perdaRepository.save(new PerdaEstoque(item, qtdRemover, m, usuarioService.buscarPorLogin(login)));
        }

        Long produtoId = item.getProduto().getId();
        if (qtdRemover == item.getQuantidade()) {
            conta.getItens().remove(item);
        } else {
            item.subtrairQuantidade(qtdRemover);
        }
        // Conta de membro reaberta com pagamento parcial: o total nao pode ficar abaixo do ja pago
        conta.exigirTotalCobrePagamentos();
        contaRepository.flush();

        log.info("{} conta={} item={} produto={} qtd={} custoUnit={} por '{}'",
                devolverAoEstoque ? "ITEM_ESTORNADO" : "ITEM_DESPERDICIO",
                contaId, itemId, produtoId, qtdRemover, item.getValorCustoRegistrado(), login);
        return new OperacaoContaResponse(toResponse(conta, gestor), alertas(afetados));
    }

    // ------------------------------------------------------------------ fechamento e pagamentos

    /** Encerra o consumo (nao aceita mais itens). Conta de valor zero ja fica PAGA. */
    @Transactional
    public ContaResponse fechar(Long contaId, String login, boolean gestor) {
        Conta conta = contaRepository.findByIdForUpdate(contaId).orElseThrow(() -> naoEncontrada(contaId));
        conta.fechar();
        log.info("CONTA_FECHADA id={} total={} por '{}'", contaId, conta.totalVenda(), login);
        return toResponse(conta, gestor);
    }

    @Transactional
    public ContaResponse reabrir(Long contaId, String login, boolean gestor) {
        Conta conta = contaRepository.findByIdForUpdate(contaId).orElseThrow(() -> naoEncontrada(contaId));
        conta.reabrir();
        log.info("CONTA_REABERTA id={} por '{}'", contaId, login);
        return toResponse(conta, gestor);
    }

    /** Pagamento total ou parcial; quitado o saldo, a conta vira PAGA. Conta bloqueada contra pagamento duplo. */
    @Transactional
    public ContaResponse registrarPagamento(Long contaId, PagamentoRequest req, String login, boolean gestor) {
        Conta conta = contaRepository.findByIdForUpdate(contaId).orElseThrow(() -> naoEncontrada(contaId));
        receber(conta, req.valorPago().setScale(2, RoundingMode.HALF_EVEN), req.metodo(), login);
        contaRepository.flush();
        log.info("PAGAMENTO conta={} valor={} metodo={} restante={} por '{}'",
                contaId, req.valorPago(), req.metodo(), conta.saldoRestante(), login);
        return toResponse(conta, gestor);
    }

    @Transactional
    public ContaResponse estornarPagamento(Long contaId, Long pagamentoId, String login, boolean gestor) {
        Conta conta = contaRepository.findByIdForUpdate(contaId).orElseThrow(() -> naoEncontrada(contaId));
        Pagamento p = conta.getPagamentos().stream().filter(x -> x.getId().equals(pagamentoId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Pagamento " + pagamentoId + " não encontrado na conta #" + contaId + "."));
        conta.estornarPagamento(p);
        if (p.getMetodo() == MetodoPagamento.SALDO) {
            saldoService.creditarEstornoPagamento(conta, p.getValorPago(), login);
        }
        log.warn("PAGAMENTO_ESTORNADO conta={} pagamento={} valor={} metodo={} por '{}'",
                contaId, pagamentoId, p.getValorPago(), p.getMetodo(), login);
        return toResponse(conta, gestor);
    }

    /** Registra o pagamento na conta (ja bloqueada); com SALDO, debita o credito do cliente (bloqueado depois da conta). */
    private void receber(Conta conta, BigDecimal valor, MetodoPagamento metodo, String login) {
        conta.registrarPagamento(valor, metodo);
        if (metodo == MetodoPagamento.SALDO) {
            saldoService.debitarPagamento(conta, valor, login);
        }
    }

    // ------------------------------------------------------------------ auxiliares

    /** Bloqueia (FOR UPDATE, em ordem de id) os insumos da ficha e valida que todos existem. */
    private Map<Long, InsumoEstoque> bloquearInsumos(List<ConsumoFicha> consumo) {
        if (consumo.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = consumo.stream().map(ConsumoFicha::insumoId).toList();
        Map<Long, InsumoEstoque> mapa = new LinkedHashMap<>();
        insumoRepository.findAllByIdForUpdate(ids).forEach(i -> mapa.put(i.getId(), i));
        if (mapa.size() != ids.size()) {
            throw new BusinessException("Ficha técnica referencia insumo inexistente.");
        }
        return mapa;
    }

    /**
     * Custo unitario = Σ (quantidade na ficha x custo do lote mais recente do insumo).
     * Produto sem ficha (dose / venda livre): custo informado no cadastro (custoFixo) ou zero.
     */
    private BigDecimal custoUnitario(Produto produto, List<ConsumoFicha> consumo) {
        if (consumo.isEmpty()) {
            BigDecimal fixo = produto.getCustoFixo();
            return (fixo == null ? BigDecimal.ZERO : fixo).setScale(4, RoundingMode.HALF_EVEN);
        }
        Map<Long, BigDecimal> custos = custoService.custosUnitariosAtuais(
                consumo.stream().map(ConsumoFicha::insumoId).toList());
        BigDecimal total = BigDecimal.ZERO;
        for (ConsumoFicha c : consumo) {
            BigDecimal custo = custos.get(c.insumoId());
            if (custo == null) {
                log.warn("Insumo {} sem lote de compra: custo considerado zero na venda.", c.insumoId());
                continue;
            }
            total = total.add(custo.multiply(c.quantidadeUsada()));
        }
        return total.setScale(4, RoundingMode.HALF_EVEN);
    }

    private static List<AlertaEstoque> alertas(Collection<InsumoEstoque> insumos) {
        return insumos.stream()
                .filter(InsumoEstoque::abaixoDoMinimo)
                .map(i -> new AlertaEstoque(i.getId(), i.getNome(), i.getQuantidadeAtual(), i.getEstoqueMinimo(),
                        i.getUnidadeMedida().name()))
                .toList();
    }

    private ContaResponse toResponse(Conta c, boolean gestor) {
        List<ItemResponse> itens = c.getItens().stream()
                .map(i -> new ItemResponse(
                        i.getId(),
                        i.getProduto().getId(),
                        i.getProduto().getNome(),
                        i.getProduto().getCategoria(),
                        i.getQuantidade(),
                        i.getValorVendaRegistrado(),
                        i.subtotalVenda().setScale(2, RoundingMode.HALF_EVEN),
                        gestor ? i.getValorCustoRegistrado() : null,
                        gestor ? i.subtotalCusto().setScale(2, RoundingMode.HALF_EVEN) : null))
                .toList();
        ClienteMembro cli = c.getCliente();
        List<PagamentoResponse> pagamentos = c.getPagamentos().stream()
                .map(p -> new PagamentoResponse(p.getId(), p.getValorPago(), p.getMetodo(), p.getDataPagamento()))
                .toList();
        return new ContaResponse(
                c.getId(), c.getTipo(), c.getStatus(), c.getIdentificacaoMesa(), c.getDataAbertura(),
                cli == null ? null : cli.getId(), cli == null ? null : cli.getNome(),
                c.getUsuario().getId(), c.getUsuario().getNome(),
                itens,
                c.getItens().stream().mapToInt(ItemPedido::getQuantidade).sum(),
                c.totalVenda().setScale(2, RoundingMode.HALF_EVEN),
                gestor ? c.totalCusto().setScale(2, RoundingMode.HALF_EVEN) : null,
                c.getDataFechamento(),
                pagamentos,
                c.totalPago().setScale(2, RoundingMode.HALF_EVEN),
                c.saldoRestante(),
                cli == null ? null : cli.getSaldoConta());
    }

    private static ResourceNotFoundException naoEncontrada(Long id) {
        return new ResourceNotFoundException("Conta não encontrada: id " + id);
    }
}
