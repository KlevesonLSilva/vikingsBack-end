package com.vikings.bar.estoque;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoteCompraRepository extends JpaRepository<LoteCompra, Long> {

    @EntityGraph(attributePaths = "insumo")
    List<LoteCompra> findAllByOrderByDataCompraDescIdDesc();

    @EntityGraph(attributePaths = "insumo")
    List<LoteCompra> findByInsumoIdOrderByDataCompraDescIdDesc(Long insumoId);

    boolean existsByInsumoId(Long insumoId);

    /**
     * Lote(s) mais recente(s) de cada insumo informado (pode haver empate de data;
     * o desempate por id e feito no CustoService).
     */
    @Query("""
            select l from LoteCompra l
            where l.insumo.id in :ids
              and l.dataCompra = (select max(l2.dataCompra) from LoteCompra l2 where l2.insumo = l.insumo)
            """)
    List<LoteCompra> findMaisRecentesPorInsumo(@Param("ids") Collection<Long> insumoIds);
}
