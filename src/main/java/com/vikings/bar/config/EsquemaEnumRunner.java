package com.vikings.bar.config;

import java.sql.Connection;
import java.util.Arrays;
import java.util.stream.Collectors;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.vikings.bar.conta.MetodoPagamento;

/**
 * O Hibernate cria CHECK (coluna IN (...)) para enums, mas o ddl-auto=update nao recria a constraint quando
 * um valor novo entra no enum. Aqui ela e refeita na subida (PostgreSQL) para os enums que ja ganharam valores
 * depois da criacao da tabela — ex.: MetodoPagamento.SALDO. Idempotente.
 */
@Component
@Order(0)
public class EsquemaEnumRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EsquemaEnumRunner.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;

    public EsquemaEnumRunner(DataSource dataSource, JdbcTemplate jdbc) {
        this.dataSource = dataSource;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (Connection c = dataSource.getConnection()) {
            if (!"PostgreSQL".equalsIgnoreCase(c.getMetaData().getDatabaseProductName())) {
                return;
            }
        }
        sincronizar("pagamento", "metodo", MetodoPagamento.class);
    }

    private void sincronizar(String tabela, String coluna, Class<? extends Enum<?>> tipo) {
        String nome = tabela + "_" + coluna + "_check";
        String valores = Arrays.stream(tipo.getEnumConstants()).map(e -> "'" + e.name() + "'")
                .collect(Collectors.joining(", "));
        jdbc.execute("ALTER TABLE " + tabela + " DROP CONSTRAINT IF EXISTS " + nome);
        jdbc.execute("ALTER TABLE " + tabela + " ADD CONSTRAINT " + nome + " CHECK (" + coluna + " IN (" + valores + "))");
        log.debug("Constraint {} sincronizada com {}", nome, tipo.getSimpleName());
    }
}
