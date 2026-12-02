package com.vikings.bar.produto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.common.exception.ResourceNotFoundException;
import com.vikings.bar.conta.ItemPedidoRepository;
import com.vikings.bar.conta.PerdaEstoqueRepository;
import com.vikings.bar.estoque.CustoService;
import com.vikings.bar.estoque.InsumoEstoque;
import com.vikings.bar.estoque.InsumoEstoqueRepository;
import com.vikings.bar.produto.ProdutoDtos.FichaItemRequest;
import com.vikings.bar.produto.ProdutoDtos.FichaItemResponse;
import com.vikings.bar.produto.ProdutoDtos.ProdutoRequest;
import com.vikings.bar.produto.ProdutoDtos.ProdutoResponse;

@Service
public class ProdutoService {

    private final ProdutoRepository repository;
    private final InsumoEstoqueRepository insumoRepository;
    private final CustoService custoService;
    private final ItemPedidoRepository itemPedidoRepository;
    private final PerdaEstoqueRepository perdaRepository;

    public ProdutoService(ProdutoRepository repository, InsumoEstoqueRepository insumoRepository,
            CustoService custoService, ItemPedidoRepository itemPedidoRepository,
            PerdaEstoqueRepository perdaRepository) {
        this.perdaRepository = perdaRepository;
        this.repository = repository;
        this.insumoRepository = insumoRepository;
        this.custoService = custoService;
        this.itemPedidoRepository = itemPedidoRepository;
    }

    @Transactional(readOnly = true)
    public List<ProdutoResponse> listar(boolean incluirCusto) {
        List<Produto> produtos = repository.findAllComFicha();
        Map<Long, BigDecimal> custos = incluirCusto ? custosDe(produtos) : Map.of();
        return produtos.stream().map(p -> toResponse(p, incluirCusto, custos)).toList();
    }

    @Transactional(readOnly = true)
    public ProdutoResponse buscar(Long id, boolean incluirCusto) {
        Produto p = buscarEntidade(id);
        return toResponse(p, incluirCusto, incluirCusto ? custosDe(List.of(p)) : Map.of());
    }

    @Transactional(readOnly = true)
    public List<String> categorias() {
        return repository.findCategorias();
    }

    @Transactional
    public ProdutoResponse criar(ProdutoRequest req) {
        String nome = req.nome().trim();
        if (repository.existsByNomeIgnoreCase(nome)) {
            throw new BusinessException("Já existe um produto chamado '" + nome + "'.");
        }
        Map<InsumoEstoque, BigDecimal> ficha = resolverFicha(req.fichaTecnica());
        Produto p = repository.save(new Produto(nome, req.categoria().trim(), req.precoVendaAtual()));
        p.setCustoFixo(req.custoFixo());
        p.definirFichaTecnica(ficha);
        repository.flush();
        return toResponse(p, true, custosDe(List.of(p)));
    }

    @Transactional
    public ProdutoResponse atualizar(Long id, ProdutoRequest req) {
        Produto p = buscarEntidade(id);
        String nome = req.nome().trim();
        if (repository.existsByNomeIgnoreCaseAndIdNot(nome, id)) {
            throw new BusinessException("Já existe um produto chamado '" + nome + "'.");
        }
        p.setNome(nome);
        p.setCategoria(req.categoria().trim());
        p.setPrecoVendaAtual(req.precoVendaAtual());
        p.setCustoFixo(req.custoFixo());
        p.definirFichaTecnica(resolverFicha(req.fichaTecnica()));
        repository.flush();
        return toResponse(p, true, custosDe(List.of(p)));
    }

    @Transactional
    public void excluir(Long id) {
        Produto p = buscarEntidade(id);
        if (itemPedidoRepository.existsByProdutoId(id) || perdaRepository.existsByProdutoId(id)) {
            throw new BusinessException("Produto já possui vendas registradas e não pode ser excluído "
                    + "(o histórico do DRE depende dele).");
        }
        repository.delete(p);
        repository.flush();
    }

    public Produto buscarEntidade(Long id) {
        return repository.findByIdComFicha(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado: id " + id));
    }

    // ------------------------------------------------------------------

    private Map<InsumoEstoque, BigDecimal> resolverFicha(List<FichaItemRequest> itens) {
        if (itens == null || itens.isEmpty()) {
            return Map.of();
        }
        Set<Long> vistos = new HashSet<>();
        for (FichaItemRequest i : itens) {
            if (!vistos.add(i.insumoId())) {
                throw new BusinessException("Insumo repetido na ficha técnica (id " + i.insumoId() + ").");
            }
        }
        Map<Long, InsumoEstoque> insumos = insumoRepository.findAllById(vistos).stream()
                .collect(Collectors.toMap(InsumoEstoque::getId, Function.identity()));
        Map<InsumoEstoque, BigDecimal> ficha = new LinkedHashMap<>();
        for (FichaItemRequest i : itens) {
            InsumoEstoque insumo = insumos.get(i.insumoId());
            if (insumo == null) {
                throw new ResourceNotFoundException("Insumo não encontrado: id " + i.insumoId());
            }
            ficha.put(insumo, i.quantidadeUsada());
        }
        return ficha;
    }

    private Map<Long, BigDecimal> custosDe(List<Produto> produtos) {
        Set<Long> insumoIds = produtos.stream()
                .flatMap(p -> p.getFichaTecnica().stream())
                .map(f -> f.getInsumo().getId())
                .collect(Collectors.toSet());
        return custoService.custosUnitariosAtuais(insumoIds);
    }

    private ProdutoResponse toResponse(Produto p, boolean incluirCusto, Map<Long, BigDecimal> custos) {
        BigDecimal custoTotal = BigDecimal.ZERO;
        boolean incompleto = false;

        List<FichaItemResponse> itens = p.getFichaTecnica().stream()
                .sorted((a, b) -> a.getInsumo().getNome().compareToIgnoreCase(b.getInsumo().getNome()))
                .map(f -> new FichaItemResponse(f.getInsumo().getId(), f.getInsumo().getNome(),
                        f.getInsumo().getUnidadeMedida(), f.getQuantidadeUsada(),
                        incluirCusto ? custos.get(f.getInsumo().getId()) : null))
                .toList();

        Long disponivel = disponivel(p);

        if (!incluirCusto) {
            return new ProdutoResponse(p.getId(), p.getNome(), p.getCategoria(), p.getPrecoVendaAtual(), itens,
                    null, null, null, disponivel);
        }

        if (p.getFichaTecnica().isEmpty()) {
            // Sem ficha (dose / venda livre): custo informado manualmente, se houver
            incompleto = p.getCustoFixo() == null;
            custoTotal = p.getCustoFixo() == null ? BigDecimal.ZERO : p.getCustoFixo();
        }
        for (FichaTecnica f : p.getFichaTecnica()) {
            BigDecimal custoUnit = custos.get(f.getInsumo().getId());
            if (custoUnit == null) {
                incompleto = true;
            } else {
                custoTotal = custoTotal.add(custoUnit.multiply(f.getQuantidadeUsada()));
            }
        }
        custoTotal = custoTotal.setScale(2, RoundingMode.HALF_EVEN);

        BigDecimal margem = p.getPrecoVendaAtual().signum() > 0
                ? p.getPrecoVendaAtual().subtract(custoTotal)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(p.getPrecoVendaAtual(), 2, RoundingMode.HALF_EVEN)
                : null;

        return new ProdutoResponse(p.getId(), p.getNome(), p.getCategoria(), p.getPrecoVendaAtual(), itens,
                custoTotal, margem, incompleto, disponivel);
    }

    /**
     * Quantas unidades o estoque atual permite vender: menor valor de
     * floor(quantidadeAtual / quantidadeUsada) entre os insumos da ficha. null = sem ficha.
     */
    public static Long disponivel(Produto p) {
        if (p.getFichaTecnica().isEmpty()) {
            return null;
        }
        return p.getFichaTecnica().stream()
                .map(f -> f.getInsumo().getQuantidadeAtual().max(BigDecimal.ZERO)
                        .divide(f.getQuantidadeUsada(), 0, RoundingMode.FLOOR).longValue())
                .min(Long::compare)
                .orElse(0L);
    }
}
