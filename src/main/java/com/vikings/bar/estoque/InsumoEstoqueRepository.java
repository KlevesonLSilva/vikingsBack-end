package com.vikings.bar.estoque;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface InsumoEstoqueRepository extends JpaRepository<InsumoEstoque, Long> {

    List<InsumoEstoque> findAllByOrderByNomeAsc();

    boolean existsByNomeIgnoreCase(String nome);

    Optional<InsumoEstoque> findByNomeIgnoreCase(String nome);

    boolean existsByNomeIgnoreCaseAndIdNot(String nome, Long id);

    /** Bloqueia a linha (SELECT ... FOR UPDATE) para alteracoes concorrentes de estoque. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InsumoEstoque i where i.id = :id")
    Optional<InsumoEstoque> findByIdForUpdate(@Param("id") Long id);

    /** Bloqueia varias linhas em ordem de id (evita deadlock entre transacoes). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from InsumoEstoque i where i.id in :ids order by i.id")
    List<InsumoEstoque> findAllByIdForUpdate(@Param("ids") Collection<Long> ids);
}
