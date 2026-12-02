# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Backend do **Vikings Bar** (gestão de bar): Java 21, Spring Boot 3.5, Spring Security (JWT), JPA/Hibernate, PostgreSQL.
A especificação original (DER, regras de negócio e fases) está em `../especifica_o_para_ia.md`. O frontend
Angular fica em `../vikingsFront-end`. Código, mensagens de erro e commits são em **português**.

## Comandos

Requer JDK 21 em `JAVA_HOME` (Temurin, configurado como variável de usuário no Windows). O Maven vem do wrapper.

```bash
mvnw.cmd spring-boot:run                              # API em http://localhost:8080 (PostgreSQL local)
mvnw.cmd test                                         # todos os testes (H2 em memória, perfil "test")
mvnw.cmd test -Dtest=ItemIntegrationTest              # uma classe
mvnw.cmd test -Dtest=ItemIntegrationTest#trocaDeTipoEExclusao   # um método
mvnw.cmd -q compile
```

No PowerShell, defina antes `$env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME','User')` se o terminal
foi aberto antes da instalação do JDK. Pare o `spring-boot:run` antes de `mvnw test` (os dois disputam `target/`).

- Banco local: PostgreSQL 17 (serviço `postgresql-x64-17`), banco `vikings_bar`, `postgres`/`postgres`. Variáveis de
  ambiente (`DB_URL`, `JWT_SECRET`, `ADMIN_SENHA`…) estão listadas no README. Na primeira subida é criado o admin
  `admin`/`admin123` (`config/AdminInicialRunner`).
- Esquema via `ddl-auto: update` — **não há migrações**; colunas novas aparecem ao reiniciar a aplicação. O `update`
  não recria o `CHECK` de colunas enum: ao incluir um valor num enum já persistido, registre a coluna em
  `config/EsquemaEnumRunner` (refaz a constraint no PostgreSQL na subida).
- Testes são `@SpringBootTest` + MockMvc contra a API real. Todas as classes compartilham o **mesmo contexto/H2**:
  use nomes únicos (sufixo UUID) e, em relatórios, compare **diferenças** antes/depois, nunca valores absolutos.

## Arquitetura

Pacotes por funcionalidade em `com.vikings.bar`: `auth`, `usuario`, `security`, `cliente`, `estoque`, `produto`,
`conta`, `item`, `relatorio`, `common`. Controllers finos → services `@Transactional` → repositórios Spring Data.
DTOs são `record`s agrupados em classes `*Dtos`; injeção por construtor; sem Lombok.

### Modelo: DER da especificação + fachada simplificada
As tabelas seguem o DER (PRODUTO, INSUMO_ESTOQUE, FICHA_TECNICA, LOTE_COMPRA, CONTA, ITEM_PEDIDO, PAGAMENTO…), com
complementos documentados: `insumo_estoque.estoque_minimo`, `perda_estoque`, `conta.data_fechamento`, `produto.custo_fixo`.

O frontend **só usa a fachada `/api/itens`** (`item/ItemService`), que esconde produto/insumo/ficha:
- `UNIDADE`: produto + insumo de mesmo nome (UN) + ficha 1:1 (baixa 1 un por venda). Salvar normaliza a ficha para 1.
- `DOSE`: produto **sem ficha** → não baixa estoque, sempre vendável; custo opcional em `produto.custo_fixo`.
- `POST /api/itens/compras` cadastra o item automaticamente quando o nome não existe.

`/api/produtos`, `/api/insumos` e `/api/lotes-compra` continuam existindo (fases originais e testes). Ao mudar regras
de estoque/custo, mantenha as duas camadas coerentes.

### Venda e estoque (pontos críticos de concorrência)
`conta/ContaService` executa cada operação de item numa transação, nesta ordem fixa:
1. bloqueia a conta (`findByIdForUpdate`);
2. lê a ficha como projeção (`FichaTecnicaRepository.findConsumoPorProduto` → `ConsumoFicha`), **sem carregar `InsumoEstoque`**;
3. bloqueia os insumos ordenados por id (`findAllByIdForUpdate`) e altera o estoque.

Carregar a entidade do insumo antes do `FOR UPDATE` deixa estado desatualizado no contexto de persistência (lost update)
— `ItemService.comprar` segue a mesma regra. Falta de estoque lança `BusinessException` e desfaz tudo.

- **Fotografia de preço**: `ItemPedido` grava preço e custo **unitários** no momento da venda. Custo = Σ(ficha × custo
  do lote mais recente, `estoque/CustoService`) ou `custoFixo` para doses. Itens com a mesma fotografia são agrupados.
- **Remoção de item**: `devolverAoEstoque=true` estorna; `false` registra `PerdaEstoque` (entra no DRE).
- **Conta**: ABERTA → `fechar` → FECHADA → pagamentos (parciais, nunca acima do saldo) → PAGA. As regras de transição
  ficam na entidade `Conta`: avulsa reabre só sem pagamentos; **MEMBRO reabre com pagamento parcial** (fica ABERTA com
  pagamentos, saldo = total − pago); `exigirTotalCobrePagamentos` impede remoção que deixe o total abaixo do pago;
  `fechar` com saldo zero vira PAGA.
- **Venda direta** (`ContaService.vendaDireta`, `POST /api/contas/venda-direta`): cria, lança, fecha e recebe numa
  transação. Como envolve vários produtos, bloqueia **antes** todos os insumos envolvidos em ordem de id e só depois
  chama `lancarItem` (o mesmo método usado por `adicionarItem`).
- **Saldo do membro** (`cliente/SaldoService`): `cliente_membro.saldo_conta` é crédito pré-pago. Recarga, pagamento
  com `MetodoPagamento.SALDO` e estornos bloqueiam o cliente com `em.refresh(c, PESSIMISTIC_WRITE)` (relê mesmo se já
  estava carregado) e gravam `MovimentoSaldo`. Ordem de locks: conta → cliente (pagamento) ou insumos → cliente
  (venda direta); recarga só trava o cliente.
- **Relatórios** (`relatorio/RelatorioService`): vendas por `conta.data_fechamento` (FECHADA/PAGA), perdas por
  `data_registro`, recebimentos por `data_pagamento` (sem SALDO) + recargas de saldo; agrega no banco por conta e
  consolida em Java.

### Segurança e erros
- JWT stateless (`security/JwtAuthenticationFilter`); perfis `ROLE_ADMIN|GERENTE|CAIXA|GARCOM`. As regras por rota ficam
  em `security/SecurityConfig` (garçom fora de caixa/pagamentos, relatórios, ajustes de estoque e cadastros).
- Convenção: campos de **custo** vêm `null` para não gestores — controllers passam `SecurityUtils.isGestor(auth)` ao service.
- Exceções → `common/exception/GlobalExceptionHandler` no formato `ApiError`: `BusinessException` = 422,
  `ResourceNotFoundException` = 404, validação = 400, conflito de lock = 409.
