package com.vikings.bar.relatorio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.cliente.ClienteMembroRepository;
import com.vikings.bar.cliente.MovimentoSaldoRepository;
import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.conta.Conta;
import com.vikings.bar.conta.ContaRepository;
import com.vikings.bar.conta.MetodoPagamento;
import com.vikings.bar.conta.PerdaEstoque;
import com.vikings.bar.conta.PerdaEstoqueRepository;
import com.vikings.bar.conta.StatusConta;
import com.vikings.bar.relatorio.RelatorioDtos.DreResponse;
import com.vikings.bar.relatorio.RelatorioDtos.Operacao;
import com.vikings.bar.relatorio.RelatorioDtos.PontoDiario;
import com.vikings.bar.relatorio.RelatorioDtos.ProdutoVendido;
import com.vikings.bar.relatorio.RelatorioDtos.RecebimentoMetodo;

import jakarta.persistence.EntityManager;

/**
 * Consultas de agregacao para DRE e dashboards.
 * Vendas: contas FECHADA/PAGA pela data de fechamento. Perdas: pela data de registro.
 * Recebimentos: pela data do pagamento (visao de caixa) + recargas de saldo pela data da recarga;
 * pagamentos com SALDO ficam fora (o dinheiro ja entrou na recarga) e aparecem em pagoComSaldo.
 */
@Service
public class RelatorioService {

    private static final List<StatusConta> CONCLUIDAS = List.of(StatusConta.FECHADA, StatusConta.PAGA);
    private static final int MAX_DIAS = 366;
    private static final BigDecimal CEM = BigDecimal.valueOf(100);

    private final EntityManager em;
    private final PerdaEstoqueRepository perdaRepository;
    private final ContaRepository contaRepository;
    private final MovimentoSaldoRepository movimentoSaldoRepository;
    private final ClienteMembroRepository clienteRepository;

    public RelatorioService(EntityManager em, PerdaEstoqueRepository perdaRepository, ContaRepository contaRepository,
            MovimentoSaldoRepository movimentoSaldoRepository, ClienteMembroRepository clienteRepository) {
        this.em = em;
        this.movimentoSaldoRepository = movimentoSaldoRepository;
        this.clienteRepository = clienteRepository;
        this.perdaRepository = perdaRepository;
        this.contaRepository = contaRepository;
    }

    // ------------------------------------------------------------------ DRE

    @Transactional(readOnly = true)
    public DreResponse dre(LocalDate de, LocalDate ate) {
        Periodo p = periodo(de, ate);

        List<VendaConta> vendas = vendasPorConta(p);
        BigDecimal receita = soma(vendas.stream().map(VendaConta::receita).toList());
        BigDecimal cmv = soma(vendas.stream().map(VendaConta::custo).toList());
        long itens = vendas.stream().mapToLong(VendaConta::itens).sum();

        List<PerdaEstoque> perdasLista = perdaRepository.findPeriodo(p.inicio(), p.fim());
        BigDecimal perdas = soma(perdasLista.stream().map(PerdaEstoque::custoTotal).toList());
        BigDecimal receitaPerdida = soma(perdasLista.stream()
                .map(x -> x.getValorVendaRegistrado().multiply(BigDecimal.valueOf(x.getQuantidade()))).toList());
        long itensPerdidos = perdasLista.stream().mapToLong(PerdaEstoque::getQuantidade).sum();

        BigDecimal lucro = receita.subtract(cmv).subtract(perdas);
        List<Object[]> recargas = movimentoSaldoRepository.recargasPorMetodo(p.inicio(), p.fim());
        List<RecebimentoMetodo> recebimentos = recebimentos(p, recargas);

        return new DreResponse(
                p.de(), p.ate(),
                dinheiro(receita), dinheiro(cmv), dinheiro(perdas), dinheiro(lucro),
                percentual(lucro, receita),
                vendas.size(), itens,
                vendas.isEmpty() ? BigDecimal.ZERO.setScale(2) : receita.divide(BigDecimal.valueOf(vendas.size()), 2, RoundingMode.HALF_EVEN),
                itensPerdidos, dinheiro(receitaPerdida),
                recebimentos,
                dinheiro(soma(recebimentos.stream().map(RecebimentoMetodo::valor).toList())),
                dinheiro(soma(recargas.stream().map(r -> big(r[1])).toList())),
                dinheiro(pagoComSaldo(p)),
                operacao());
    }

    // ------------------------------------------------------------------ serie diaria (Receita x Custo)

    @Transactional(readOnly = true)
    public List<PontoDiario> serieDiaria(LocalDate de, LocalDate ate) {
        Periodo p = periodo(de, ate);
        Map<LocalDate, BigDecimal[]> dias = new TreeMap<>(); // [receita, custo, perdas, contas]
        for (LocalDate d = p.de(); !d.isAfter(p.ate()); d = d.plusDays(1)) {
            dias.put(d, new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO });
        }
        for (VendaConta v : vendasPorConta(p)) {
            BigDecimal[] a = dias.get(v.dataFechamento().toLocalDate());
            a[0] = a[0].add(v.receita());
            a[1] = a[1].add(v.custo());
            a[3] = a[3].add(BigDecimal.ONE);
        }
        for (PerdaEstoque x : perdaRepository.findPeriodo(p.inicio(), p.fim())) {
            BigDecimal[] a = dias.get(x.getDataRegistro().toLocalDate());
            a[2] = a[2].add(x.custoTotal());
        }
        List<PontoDiario> serie = new ArrayList<>();
        dias.forEach((d, a) -> serie.add(new PontoDiario(d, dinheiro(a[0]), dinheiro(a[1]), dinheiro(a[2]),
                dinheiro(a[0].subtract(a[1]).subtract(a[2])), a[3].longValue())));
        return serie;
    }

    // ------------------------------------------------------------------ ranking de produtos

    @Transactional(readOnly = true)
    public List<ProdutoVendido> produtos(LocalDate de, LocalDate ate) {
        Periodo p = periodo(de, ate);
        List<Object[]> rows = em.createQuery("""
                select pr.id, pr.nome, pr.categoria, sum(i.quantidade),
                       sum(i.quantidade * i.valorVendaRegistrado), sum(i.quantidade * i.valorCustoRegistrado)
                from ItemPedido i join i.conta c join i.produto pr
                where c.status in :status and c.dataFechamento >= :inicio and c.dataFechamento < :fim
                group by pr.id, pr.nome, pr.categoria
                """, Object[].class)
                .setParameter("status", CONCLUIDAS)
                .setParameter("inicio", p.inicio())
                .setParameter("fim", p.fim())
                .getResultList();
        return rows.stream()
                .map(r -> {
                    BigDecimal receita = big(r[4]);
                    BigDecimal custo = big(r[5]);
                    BigDecimal lucro = receita.subtract(custo);
                    return new ProdutoVendido((Long) r[0], (String) r[1], (String) r[2], ((Number) r[3]).longValue(),
                            dinheiro(receita), dinheiro(custo), dinheiro(lucro), percentual(lucro, receita));
                })
                .sorted(Comparator.comparing(ProdutoVendido::receita).reversed())
                .toList();
    }

    // ------------------------------------------------------------------ auxiliares

    private record Periodo(LocalDate de, LocalDate ate, LocalDateTime inicio, LocalDateTime fim) {
    }

    private record VendaConta(Long contaId, LocalDateTime dataFechamento, BigDecimal receita, BigDecimal custo, long itens) {
    }

    /** Padrao: mes corrente ate hoje. Datas inclusivas. */
    private static Periodo periodo(LocalDate de, LocalDate ate) {
        LocalDate fim = ate != null ? ate : LocalDate.now();
        LocalDate inicio = de != null ? de : fim.withDayOfMonth(1);
        if (inicio.isAfter(fim)) {
            throw new BusinessException("A data inicial deve ser anterior ou igual à final.");
        }
        if (ChronoUnit.DAYS.between(inicio, fim) >= MAX_DIAS) {
            throw new BusinessException("Período máximo de " + MAX_DIAS + " dias.");
        }
        return new Periodo(inicio, fim, inicio.atStartOfDay(), fim.plusDays(1).atStartOfDay());
    }

    /** Uma linha por conta concluida no periodo (agregada no banco). */
    private List<VendaConta> vendasPorConta(Periodo p) {
        List<Object[]> rows = em.createQuery("""
                select c.id, c.dataFechamento,
                       sum(i.quantidade * i.valorVendaRegistrado), sum(i.quantidade * i.valorCustoRegistrado),
                       sum(i.quantidade)
                from Conta c join c.itens i
                where c.status in :status and c.dataFechamento >= :inicio and c.dataFechamento < :fim
                group by c.id, c.dataFechamento
                """, Object[].class)
                .setParameter("status", CONCLUIDAS)
                .setParameter("inicio", p.inicio())
                .setParameter("fim", p.fim())
                .getResultList();
        return rows.stream()
                .map(r -> new VendaConta((Long) r[0], (LocalDateTime) r[1], big(r[2]), big(r[3]), ((Number) r[4]).longValue()))
                .toList();
    }

    /**
     * Entradas de caixa por forma: pagamentos de contas (exceto SALDO, que nao traz dinheiro novo)
     * + recargas de saldo liquidas [metodo, valor, quantidade].
     */
    private List<RecebimentoMetodo> recebimentos(Periodo p, List<Object[]> recargas) {
        List<Object[]> rows = em.createQuery("""
                select pg.metodo, sum(pg.valorPago), count(pg)
                from Pagamento pg
                where pg.dataPagamento >= :inicio and pg.dataPagamento < :fim
                  and pg.metodo <> com.vikings.bar.conta.MetodoPagamento.SALDO
                group by pg.metodo
                """, Object[].class)
                .setParameter("inicio", p.inicio())
                .setParameter("fim", p.fim())
                .getResultList();
        Map<MetodoPagamento, BigDecimal> valores = new EnumMap<>(MetodoPagamento.class);
        Map<MetodoPagamento, Long> quantidades = new EnumMap<>(MetodoPagamento.class);
        for (List<Object[]> fonte : List.of(rows, recargas)) {
            for (Object[] r : fonte) {
                MetodoPagamento m = (MetodoPagamento) r[0];
                valores.merge(m, big(r[1]), BigDecimal::add);
                quantidades.merge(m, ((Number) r[2]).longValue(), Long::sum);
            }
        }
        BigDecimal total = soma(List.copyOf(valores.values()));
        List<RecebimentoMetodo> lista = new ArrayList<>();
        for (MetodoPagamento m : MetodoPagamento.values()) {
            if (!m.entradaDeCaixa()) {
                continue;
            }
            BigDecimal valor = valores.getOrDefault(m, BigDecimal.ZERO);
            lista.add(new RecebimentoMetodo(m, dinheiro(valor), quantidades.getOrDefault(m, 0L), percentual(valor, total)));
        }
        return lista;
    }

    private BigDecimal pagoComSaldo(Periodo p) {
        return big(em.createQuery("""
                select coalesce(sum(pg.valorPago), 0) from Pagamento pg
                where pg.metodo = com.vikings.bar.conta.MetodoPagamento.SALDO
                  and pg.dataPagamento >= :inicio and pg.dataPagamento < :fim
                """).setParameter("inicio", p.inicio()).setParameter("fim", p.fim()).getSingleResult());
    }

    private Operacao operacao() {
        List<Conta> abertas = contaRepository.findByStatusComItens(StatusConta.ABERTA);
        List<Conta> fechadas = contaRepository.findByStatusComItens(StatusConta.FECHADA);
        return new Operacao(
                abertas.size(), dinheiro(soma(abertas.stream().map(Conta::totalVenda).toList())),
                fechadas.size(), dinheiro(soma(fechadas.stream().map(Conta::saldoRestante).toList())),
                dinheiro(big(clienteRepository.somaSaldos())));
    }

    private static BigDecimal big(Object o) {
        if (o == null) return BigDecimal.ZERO;
        return o instanceof BigDecimal b ? b : new BigDecimal(o.toString());
    }

    private static BigDecimal soma(List<BigDecimal> valores) {
        return valores.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal dinheiro(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_EVEN);
    }

    private static BigDecimal percentual(BigDecimal parte, BigDecimal total) {
        return total.signum() == 0 ? null : parte.multiply(CEM).divide(total, 2, RoundingMode.HALF_EVEN);
    }
}
