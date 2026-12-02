package com.vikings.bar.cliente;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ClienteMembroRepository extends JpaRepository<ClienteMembro, Long> {

    List<ClienteMembro> findAllByOrderByNomeAsc();

    boolean existsByCpf(String cpf);

    boolean existsByCpfAndIdNot(String cpf, Long id);
}
