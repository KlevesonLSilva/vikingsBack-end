package com.vikings.bar.produto;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FichaTecnicaRepository extends JpaRepository<FichaTecnica, FichaTecnicaId> {

    boolean existsByInsumoId(Long insumoId);

    long countByInsumoId(Long insumoId);

    /**
     * Consumo por unidade do produto, sem carregar as entidades de insumo
     * (elas serao carregadas ja bloqueadas, com valores frescos, pelo ContaService).
     */
    @Query("""
            select new com.vikings.bar.produto.ConsumoFicha(f.id.insumoId, f.quantidadeUsada)
            from FichaTecnica f where f.id.produtoId = :produtoId
            """)
    List<ConsumoFicha> findConsumoPorProduto(@Param("produtoId") Long produtoId);

    /** Pares [insumoId, nomeDoProduto] dos produtos que usam os insumos informados. */
    @Query("""
            select f.id.insumoId, p.nome from FichaTecnica f join f.produto p
            where f.id.insumoId in :insumoIds order by p.nome
            """)
    List<Object[]> findProdutosPorInsumo(@Param("insumoIds") java.util.Collection<Long> insumoIds);
}
