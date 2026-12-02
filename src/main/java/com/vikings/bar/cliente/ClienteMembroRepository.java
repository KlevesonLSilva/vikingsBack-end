package com.vikings.bar.cliente;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClienteMembroRepository extends JpaRepository<ClienteMembro, Long> {

    List<ClienteMembro> findAllByOrderByNomeAsc();

    boolean existsByCpf(String cpf);

    boolean existsByCpfAndIdNot(String cpf, Long id);

    /** Credito total que o bar deve aos membros (saldo pre-pago ainda nao consumido). */
    @Query("select coalesce(sum(c.saldoConta), 0) from ClienteMembro c")
    BigDecimal somaSaldos();
}
