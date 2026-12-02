package com.vikings.bar.cliente;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MovimentoSaldoRepository extends JpaRepository<MovimentoSaldo, Long> {

    @EntityGraph(attributePaths = { "usuario", "conta" })
    List<MovimentoSaldo> findByClienteIdOrderByDataMovimentoDescIdDesc(Long clienteId);

    boolean existsByClienteId(Long clienteId);

    /** Recargas liquidas (recargas - estornos de recarga) por forma de pagamento: [metodo, valor, recargas]. */
    @Query("""
            select m.metodo, sum(m.valor),
                   sum(case when m.tipo = com.vikings.bar.cliente.TipoMovimentoSaldo.RECARGA then 1 else -1 end)
            from MovimentoSaldo m
            where m.tipo in (com.vikings.bar.cliente.TipoMovimentoSaldo.RECARGA,
                             com.vikings.bar.cliente.TipoMovimentoSaldo.ESTORNO_RECARGA)
              and m.dataMovimento >= :inicio and m.dataMovimento < :fim
            group by m.metodo
            """)
    List<Object[]> recargasPorMetodo(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);
}
