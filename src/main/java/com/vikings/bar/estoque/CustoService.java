package com.vikings.bar.estoque;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Custo unitario vigente de cada insumo = custoUnitario do LOTE_COMPRA mais recente
 * (maior dataCompra; empate resolvido pelo maior id).
 * Base para o custo estimado de produtos e para a "fotografia de preco" do ItemPedido (Fase 3).
 */
@Service
public class CustoService {

    private final LoteCompraRepository loteRepository;

    public CustoService(LoteCompraRepository loteRepository) {
        this.loteRepository = loteRepository;
    }

    /** Mapa insumoId -> custo unitario vigente. Insumos sem nenhum lote ficam fora do mapa. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> custosUnitariosAtuais(Collection<Long> insumoIds) {
        if (insumoIds == null || insumoIds.isEmpty()) {
            return Map.of();
        }
        return loteRepository.findMaisRecentesPorInsumo(insumoIds).stream()
                .collect(Collectors.groupingBy(l -> l.getInsumo().getId(),
                        Collectors.collectingAndThen(
                                Collectors.maxBy(Comparator.comparing(LoteCompra::getId)),
                                l -> l.orElseThrow().getCustoUnitario())));
    }
}
