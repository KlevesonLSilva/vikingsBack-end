package com.vikings.bar.conta;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PerdaEstoqueRepository extends JpaRepository<PerdaEstoque, Long> {

    boolean existsByContaId(Long contaId);

    boolean existsByProdutoId(Long produtoId);

    @EntityGraph(attributePaths = { "produto", "usuario" })
    @Query("""
            select p from PerdaEstoque p
            where p.dataRegistro >= :inicio and p.dataRegistro < :fim
            order by p.dataRegistro desc
            """)
    List<PerdaEstoque> findPeriodo(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);
}
