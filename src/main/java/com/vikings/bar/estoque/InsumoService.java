package com.vikings.bar.estoque;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.common.exception.ResourceNotFoundException;
import com.vikings.bar.estoque.EstoqueDtos.AjusteEstoqueRequest;
import com.vikings.bar.estoque.EstoqueDtos.InsumoRequest;
import com.vikings.bar.estoque.EstoqueDtos.InsumoResponse;
import com.vikings.bar.produto.FichaTecnicaRepository;

@Service
public class InsumoService {

    private static final Logger log = LoggerFactory.getLogger(InsumoService.class);

    private final InsumoEstoqueRepository repository;
    private final LoteCompraRepository loteRepository;
    private final FichaTecnicaRepository fichaRepository;
    private final CustoService custoService;

    public InsumoService(InsumoEstoqueRepository repository, LoteCompraRepository loteRepository,
            FichaTecnicaRepository fichaRepository, CustoService custoService) {
        this.repository = repository;
        this.loteRepository = loteRepository;
        this.fichaRepository = fichaRepository;
        this.custoService = custoService;
    }

    /** incluirCusto=false (perfis nao gestores): o custo unitario vem nulo, como nos produtos. */
    @Transactional(readOnly = true)
    public List<InsumoResponse> listar(boolean incluirCusto) {
        List<InsumoEstoque> insumos = repository.findAllByOrderByNomeAsc();
        List<Long> ids = insumos.stream().map(InsumoEstoque::getId).toList();
        Map<Long, BigDecimal> custos = incluirCusto ? custoService.custosUnitariosAtuais(ids) : Map.of();
        Map<Long, List<String>> produtos = produtosPorInsumo(ids);
        return insumos.stream()
                .map(i -> InsumoResponse.from(i, custos.get(i.getId()), produtos.getOrDefault(i.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public InsumoResponse buscar(Long id, boolean incluirCusto) {
        InsumoEstoque i = buscarEntidade(id);
        if (!incluirCusto) {
            return InsumoResponse.from(i, null, produtosPorInsumo(List.of(id)).getOrDefault(id, List.of()));
        }
        return toResponse(i);
    }

    @Transactional
    public InsumoResponse criar(InsumoRequest req) {
        String nome = req.nome().trim();
        if (repository.existsByNomeIgnoreCase(nome)) {
            throw new BusinessException("Já existe um insumo chamado '" + nome + "'.");
        }
        InsumoEstoque i = new InsumoEstoque(nome, req.unidadeMedida(), zeroSeNulo(req.estoqueMinimo()));
        return toResponse(repository.save(i));
    }

    @Transactional
    public InsumoResponse atualizar(Long id, InsumoRequest req) {
        InsumoEstoque i = buscarEntidade(id);
        String nome = req.nome().trim();
        if (repository.existsByNomeIgnoreCaseAndIdNot(nome, id)) {
            throw new BusinessException("Já existe um insumo chamado '" + nome + "'.");
        }
        if (i.getUnidadeMedida() != req.unidadeMedida()) {
            // Correcao de cadastro: os numeros ja registrados (estoque, lotes, fichas) passam a ser
            // lidos na nova unidade. A tela confirma isso com o usuario antes de enviar.
            log.warn("UNIDADE_ALTERADA insumo={} '{}' de {} para {} (estoque={}, produtos={})", i.getId(), i.getNome(),
                    i.getUnidadeMedida(), req.unidadeMedida(), i.getQuantidadeAtual(),
                    produtosPorInsumo(List.of(id)).getOrDefault(id, List.of()));
        }
        i.setNome(nome);
        i.setUnidadeMedida(req.unidadeMedida());
        i.setEstoqueMinimo(zeroSeNulo(req.estoqueMinimo()));
        return toResponse(i);
    }

    @Transactional
    public void excluir(Long id) {
        InsumoEstoque i = buscarEntidade(id);
        if (fichaRepository.existsByInsumoId(id)) {
            throw new BusinessException("Insumo em uso na ficha técnica de algum produto.");
        }
        if (loteRepository.existsByInsumoId(id)) {
            throw new BusinessException("Insumo possui lotes de compra registrados e não pode ser excluído.");
        }
        repository.delete(i);
        repository.flush();
    }

    /** Ajuste manual de estoque (restrito a ADMIN/GERENTE). */
    @Transactional
    public InsumoResponse ajustar(Long id, AjusteEstoqueRequest req, String usuario) {
        InsumoEstoque i = repository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Insumo não encontrado: id " + id));
        BigDecimal anterior = i.getQuantidadeAtual();
        i.setQuantidadeAtual(req.novaQuantidade());
        log.info("AJUSTE_ESTOQUE insumo={} '{}' de {} para {} por '{}' motivo='{}'",
                i.getId(), i.getNome(), anterior, req.novaQuantidade(), usuario, req.motivo());
        return toResponse(i);
    }

    private InsumoResponse toResponse(InsumoEstoque i) {
        return InsumoResponse.from(i, custoService.custosUnitariosAtuais(List.of(i.getId())).get(i.getId()),
                produtosPorInsumo(List.of(i.getId())).getOrDefault(i.getId(), List.of()));
    }

    private Map<Long, List<String>> produtosPorInsumo(List<Long> insumoIds) {
        if (insumoIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<String>> mapa = new java.util.HashMap<>();
        for (Object[] row : fichaRepository.findProdutosPorInsumo(insumoIds)) {
            mapa.computeIfAbsent((Long) row[0], k -> new java.util.ArrayList<>()).add((String) row[1]);
        }
        return mapa;
    }

    private InsumoEstoque buscarEntidade(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Insumo não encontrado: id " + id));
    }

    private static BigDecimal zeroSeNulo(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
