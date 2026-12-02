package com.vikings.bar.produto;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FichaTecnicaRepository extends JpaRepository<FichaTecnica, FichaTecnicaId> {

    boolean existsByInsumoId(Long insumoId);

}
