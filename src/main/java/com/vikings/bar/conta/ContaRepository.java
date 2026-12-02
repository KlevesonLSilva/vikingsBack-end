package com.vikings.bar.conta;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface ContaRepository extends JpaRepository<Conta, Long> {

    @EntityGraph(attributePaths = { "itens", "itens.produto", "cliente", "usuario" })
    @Query("select c from Conta c where c.status = :status order by c.dataAbertura")
    List<Conta> findByStatusComItens(@Param("status") StatusConta status);

    @EntityGraph(attributePaths = { "itens", "itens.produto", "cliente", "usuario" })
    @Query("select c from Conta c where c.id = :id")
    Optional<Conta> findByIdComItens(@Param("id") Long id);

    /**
     * Bloqueia a conta (SELECT ... FOR UPDATE). Toda operacao que altera itens/estoque
     * bloqueia primeiro a conta e depois os insumos (ordem fixa -> sem deadlock).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Conta c where c.id = :id")
    Optional<Conta> findByIdForUpdate(@Param("id") Long id);

    boolean existsByStatusAndIdentificacaoMesaIgnoreCase(StatusConta status, String identificacaoMesa);

    boolean existsByStatusAndClienteId(StatusConta status, Long clienteId);

    boolean existsByClienteId(Long clienteId);
}
