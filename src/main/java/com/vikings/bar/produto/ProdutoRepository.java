package com.vikings.bar.produto;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProdutoRepository extends JpaRepository<Produto, Long> {

    @EntityGraph(attributePaths = { "fichaTecnica", "fichaTecnica.insumo" })
    @Query("select p from Produto p order by p.categoria, p.nome")
    List<Produto> findAllComFicha();

    @EntityGraph(attributePaths = { "fichaTecnica", "fichaTecnica.insumo" })
    @Query("select p from Produto p where p.id = :id")
    Optional<Produto> findByIdComFicha(@Param("id") Long id);

    @Query("select distinct p.categoria from Produto p order by p.categoria")
    List<String> findCategorias();

    boolean existsByNomeIgnoreCase(String nome);

    Optional<Produto> findByNomeIgnoreCase(String nome);

    boolean existsByNomeIgnoreCaseAndIdNot(String nome, Long id);
}
