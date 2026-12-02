package com.vikings.bar.item;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.common.exception.ResourceNotFoundException;
import com.vikings.bar.conta.ItemPedidoRepository;
import com.vikings.bar.conta.PerdaEstoqueRepository;
import com.vikings.bar.estoque.CustoService;
import com.vikings.bar.estoque.EstoqueDtos.LoteCompraRequest;
import com.vikings.bar.estoque.EstoqueDtos.LoteCompraResponse;
import com.vikings.bar.estoque.InsumoEstoque;
import com.vikings.bar.estoque.InsumoEstoqueRepository;
import com.vikings.bar.estoque.LoteCompraRepository;
import com.vikings.bar.estoque.LoteCompraService;
import com.vikings.bar.estoque.UnidadeMedida;
import com.vikings.bar.item.ItemDtos.CompraRequest;
import com.vikings.bar.item.ItemDtos.CompraResponse;
import com.vikings.bar.item.ItemDtos.ItemRequest;
import com.vikings.bar.item.ItemDtos.ItemResponse;
import com.vikings.bar.produto.ConsumoFicha;
import com.vikings.bar.produto.FichaTecnica;
import com.vikings.bar.produto.FichaTecnicaRepository;
import com.vikings.bar.produto.Produto;
import com.vikings.bar.produto.ProdutoRepository;
import com.vikings.bar.produto.ProdutoService;

/**
 * Cadastro simplificado: um "item" e o que se vende. Por baixo, mantem o modelo do DER:
 * - UNIDADE: PRODUTO + INSUMO_ESTOQUE (mesmo nome, unidade UN) + FICHA_TECNICA 1:1 (1 un por venda);
 * - DOSE: PRODUTO sem ficha tecnica (nao baixa estoque, sempre vendavel; custo opcional = custoFixo).
 */
@Service
public class ItemService {

    private static final String CATEGORIA_PADRAO = "Geral";

    private final ProdutoRepository produtoRepository;
    private final InsumoEstoqueRepository insumoRepository;
    private final FichaTecnicaRepository fichaRepository;
    private final LoteCompraRepository loteRepository;
    private final LoteCompraService loteCompraService;
    private final ItemPedidoRepository itemPedidoRepository;
    private final PerdaEstoqueRepository perdaRepository;
    private final CustoService custoService;

    public ItemService(ProdutoRepository produtoRepository, InsumoEstoqueRepository insumoRepository,
            FichaTecnicaRepository fichaRepository, LoteCompraRepository loteRepository,
            LoteCompraService loteCompraService, ItemPedidoRepository itemPedidoRepository,
            PerdaEstoqueRepository perdaRepository, CustoService custoService) {
        this.produtoRepository = produtoRepository;
        this.insumoRepository = insumoRepository;
        this.fichaRepository = fichaRepository;
        this.loteRepository = loteRepository;
        this.loteCompraService = loteCompraService;
        this.itemPedidoRepository = itemPedidoRepository;
        this.perdaRepository = perdaRepository;
        this.custoService = custoService;
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<ItemResponse> listar(boolean gestor) {
        List<Produto> produtos = produtoRepository.findAllComFicha();
        Map<Long, BigDecimal> custos = gestor ? custos(produtos) : Map.of();
        return produtos.stream()
                .map(p -> toResponse(p, gestor, custos))
                .sorted(Comparator.comparing(ItemResponse::nome, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public ItemResponse buscar(Long id, boolean gestor) {
        Produto p = buscarEntidade(id);
        return toResponse(p, gestor, gestor ? custos(List.of(p)) : Map.of());
    }

    // ------------------------------------------------------------------ cadastro

    @Transactional
    public ItemResponse criar(ItemRequest req) {
        String nome = req.nome().trim();
        if (produtoRepository.existsByNomeIgnoreCase(nome)) {
            throw new BusinessException("Já existe um item chamado '" + nome + "'.");
        }
        Produto p = produtoRepository.save(new Produto(nome, categoria(req.categoria()), req.precoVenda()));
        if (req.tipo() == TipoItem.DOSE) {
            p.setCustoFixo(req.custoDose());
        } else {
            InsumoEstoque insumo = obterOuCriarInsumo(nome, req.estoqueMinimo());
            p.definirFichaTecnica(Map.of(insumo, BigDecimal.ONE));
        }
        produtoRepository.flush();
        return buscar(p.getId(), true);
    }

    @Transactional
    public ItemResponse atualizar(Long id, ItemRequest req) {
        Produto p = buscarEntidade(id);
        String nome = req.nome().trim();
        if (produtoRepository.existsByNomeIgnoreCaseAndIdNot(nome, id)) {
            throw new BusinessException("Já existe um item chamado '" + nome + "'.");
        }
        p.setNome(nome);
        p.setCategoria(categoria(req.categoria()));
        p.setPrecoVendaAtual(req.precoVenda());

        boolean eraUnidade = !p.getFichaTecnica().isEmpty();
        if (req.tipo() == TipoItem.DOSE) {
            p.setCustoFixo(req.custoDose());
            // Deixa de controlar estoque: o insumo fica guardado (historico de compras), so desvinculado
            if (eraUnidade) p.definirFichaTecnica(Map.of());
        } else {
            p.setCustoFixo(null);
            if (eraUnidade && p.getFichaTecnica().size() == 1) {
                InsumoEstoque insumo = p.getFichaTecnica().get(0).getInsumo();
                if (insumoRepository.existsByNomeIgnoreCaseAndIdNot(nome, insumo.getId())) {
                    throw new BusinessException("Já existe um item de estoque chamado '" + nome + "'.");
                }
                insumo.setNome(nome);
                insumo.setEstoqueMinimo(zeroSeNulo(req.estoqueMinimo()));
                // Modelo simplificado: item por unidade sempre baixa 1 unidade por venda
                p.definirFichaTecnica(Map.of(insumo, BigDecimal.ONE));
            } else if (!eraUnidade) {
                p.definirFichaTecnica(Map.of(obterOuCriarInsumo(nome, req.estoqueMinimo()), BigDecimal.ONE));
            }
        }
        produtoRepository.flush();
        return buscar(p.getId(), true);
    }

    /**
     * Exclui um item sem vendas. Para itens de UNIDADE remove tambem o controle de estoque
     * (insumo e historico de compras), se nenhum outro item o usar.
     */
    @Transactional
    public void excluir(Long id) {
        Produto p = buscarEntidade(id);
        if (itemPedidoRepository.existsByProdutoId(id) || perdaRepository.existsByProdutoId(id)) {
            throw new BusinessException("'" + p.getNome() + "' já tem vendas registradas e não pode ser excluído "
                    + "(o histórico dos relatórios depende dele).");
        }
        List<InsumoEstoque> insumos = p.getFichaTecnica().stream().map(FichaTecnica::getInsumo).toList();
        produtoRepository.delete(p);
        produtoRepository.flush();
        for (InsumoEstoque i : insumos) {
            if (fichaRepository.countByInsumoId(i.getId()) == 0) {
                loteRepository.deleteAll(loteRepository.findByInsumoIdOrderByDataCompraDescIdDesc(i.getId()));
                insumoRepository.delete(i);
            }
        }
    }

    // ------------------------------------------------------------------ compra

    /** Entrada de estoque; cadastra o item automaticamente se o nome nao existir. */
    @Transactional
    public CompraResponse comprar(CompraRequest req) {
        Produto p;
        boolean criado = false;
        if (req.itemId() != null) {
            p = produtoRepository.findById(req.itemId())
                    .orElseThrow(() -> new ResourceNotFoundException("Item não encontrado: id " + req.itemId()));
        } else {
            if (req.nome() == null || req.nome().isBlank()) {
                throw new BusinessException("Informe o item comprado.");
            }
            String nome = req.nome().trim();
            p = produtoRepository.findByNomeIgnoreCase(nome).orElse(null);
            if (p == null) {
                if (req.precoVenda() == null) {
                    throw new BusinessException("'" + nome + "' ainda não existe no estoque: informe o preço de venda "
                            + "para cadastrá-lo.");
                }
                Long novoId = criar(new ItemRequest(nome, req.categoria(), req.precoVenda(), TipoItem.UNIDADE,
                        req.estoqueMinimo(), null)).id();
                p = produtoRepository.findById(novoId).orElseThrow();
                criado = true;
            }
        }

        // Insumo obtido por projecao (sem carregar a entidade antes do bloqueio feito em registrar)
        List<ConsumoFicha> consumo = fichaRepository.findConsumoPorProduto(p.getId());
        if (consumo.isEmpty()) {
            throw new BusinessException("'" + p.getNome() + "' é vendido por dose (venda livre) e não controla "
                    + "estoque. Para controlar, mude o tipo para Unidade.");
        }
        if (consumo.size() > 1) {
            throw new BusinessException("'" + p.getNome() + "' é composto por vários insumos; registre a compra de cada um.");
        }
        LoteCompraResponse lote = loteCompraService.registrar(
                new LoteCompraRequest(consumo.get(0).insumoId(), req.quantidade(), req.custoUnitario(), req.dataCompra()));
        produtoRepository.flush();
        return new CompraResponse(buscar(p.getId(), true), lote, criado);
    }

    // ------------------------------------------------------------------ auxiliares

    private Produto buscarEntidade(Long id) {
        return produtoRepository.findByIdComFicha(id)
                .orElseThrow(() -> new ResourceNotFoundException("Item não encontrado: id " + id));
    }

    /** Reaproveita um insumo de mesmo nome sem vinculo (ex.: item que voltou a controlar estoque). */
    private InsumoEstoque obterOuCriarInsumo(String nome, BigDecimal estoqueMinimo) {
        InsumoEstoque insumo = insumoRepository.findByNomeIgnoreCase(nome).orElse(null);
        if (insumo != null) {
            if (fichaRepository.countByInsumoId(insumo.getId()) > 0) {
                throw new BusinessException("Já existe um item de estoque chamado '" + nome + "'.");
            }
            insumo.setNome(nome);
            insumo.setEstoqueMinimo(zeroSeNulo(estoqueMinimo));
            return insumo;
        }
        return insumoRepository.save(new InsumoEstoque(nome, UnidadeMedida.UN, zeroSeNulo(estoqueMinimo)));
    }

    private Map<Long, BigDecimal> custos(List<Produto> produtos) {
        Set<Long> ids = produtos.stream()
                .flatMap(p -> p.getFichaTecnica().stream())
                .map(f -> f.getInsumo().getId())
                .collect(Collectors.toSet());
        return custoService.custosUnitariosAtuais(ids);
    }

    private ItemResponse toResponse(Produto p, boolean gestor, Map<Long, BigDecimal> custos) {
        Long disponivel = ProdutoService.disponivel(p);
        if (p.getFichaTecnica().isEmpty()) {
            return new ItemResponse(p.getId(), p.getNome(), p.getCategoria(), p.getPrecoVendaAtual(), TipoItem.DOSE,
                    null, null, null, false, gestor ? p.getCustoFixo() : null, disponivel);
        }
        InsumoEstoque i = p.getFichaTecnica().get(0).getInsumo();
        boolean simples = p.getFichaTecnica().size() == 1;
        return new ItemResponse(p.getId(), p.getNome(), p.getCategoria(), p.getPrecoVendaAtual(), TipoItem.UNIDADE,
                simples ? i.getId() : null,
                simples ? i.getQuantidadeAtual() : BigDecimal.valueOf(disponivel),
                simples ? i.getEstoqueMinimo() : null,
                simples && i.abaixoDoMinimo(),
                gestor && simples ? custos.get(i.getId()) : null,
                disponivel);
    }

    private static String categoria(String c) {
        return c == null || c.isBlank() ? CATEGORIA_PADRAO : c.trim();
    }

    private static BigDecimal zeroSeNulo(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
