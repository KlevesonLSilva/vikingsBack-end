package com.vikings.bar.estoque;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vikings.bar.common.exception.BusinessException;
import com.vikings.bar.common.exception.ResourceNotFoundException;
import com.vikings.bar.estoque.EstoqueDtos.LoteCompraRequest;
import com.vikings.bar.estoque.EstoqueDtos.LoteCompraResponse;

@Service
public class LoteCompraService {

    private final LoteCompraRepository repository;
    private final InsumoEstoqueRepository insumoRepository;

    public LoteCompraService(LoteCompraRepository repository, InsumoEstoqueRepository insumoRepository) {
        this.repository = repository;
        this.insumoRepository = insumoRepository;
    }

    /**
     * Historico de compras, opcionalmente por insumo e por periodo (datas inclusivas).
     * Sem datas: todo o historico.
     */
    @Transactional(readOnly = true)
    public List<LoteCompraResponse> listar(Long insumoId, LocalDate de, LocalDate ate) {
        List<LoteCompra> lotes;
        if (de == null && ate == null) {
            lotes = insumoId == null
                    ? repository.findAllByOrderByDataCompraDescIdDesc()
                    : repository.findByInsumoIdOrderByDataCompraDescIdDesc(insumoId);
        } else {
            LocalDate inicio = de != null ? de : LocalDate.of(2000, 1, 1);
            LocalDate fim = ate != null ? ate : LocalDate.now();
            if (inicio.isAfter(fim)) {
                throw new BusinessException("A data inicial deve ser anterior ou igual à final.");
            }
            LocalDateTime i = inicio.atStartOfDay();
            LocalDateTime f = fim.plusDays(1).atStartOfDay();
            lotes = insumoId == null ? repository.findPeriodo(i, f) : repository.findPeriodoPorInsumo(insumoId, i, f);
        }
        return lotes.stream().map(LoteCompraResponse::from).toList();
    }

    /** Registra a compra e soma a quantidade ao estoque do insumo, na mesma transacao. */
    @Transactional
    public LoteCompraResponse registrar(LoteCompraRequest req) {
        InsumoEstoque insumo = insumoRepository.findByIdForUpdate(req.insumoId())
                .orElseThrow(() -> new ResourceNotFoundException("Insumo não encontrado: id " + req.insumoId()));

        LocalDateTime data = req.dataCompra() != null ? req.dataCompra() : LocalDateTime.now();
        if (data.isAfter(LocalDateTime.now().plusMinutes(5))) {
            throw new BusinessException("A data da compra não pode estar no futuro.");
        }

        LoteCompra lote = repository.save(new LoteCompra(insumo, data, req.quantidadeComprada(), req.custoUnitario()));
        insumo.adicionar(req.quantidadeComprada());
        return LoteCompraResponse.from(lote);
    }

    /**
     * Exclui um lote lancado por engano, retirando a quantidade do estoque.
     * Recusa se o estoque atual for menor que a quantidade do lote (ja consumido).
     */
    @Transactional
    public void excluir(Long id) {
        LoteCompra lote = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Lote de compra não encontrado: id " + id));
        InsumoEstoque insumo = insumoRepository.findByIdForUpdate(lote.getInsumo().getId()).orElseThrow();
        try {
            insumo.remover(lote.getQuantidadeComprada());
        } catch (BusinessException e) {
            throw new BusinessException("Não é possível excluir o lote: parte da quantidade já foi consumida. "
                    + "Use o ajuste manual de estoque, se necessário.");
        }
        repository.delete(lote);
    }
}
