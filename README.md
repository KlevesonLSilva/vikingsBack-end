# Vikings Bar — Backend

Java 21 · Spring Boot 3.5 · Spring Security (JWT) · JPA/Hibernate · PostgreSQL

## Pré-requisitos
- JDK 21 (`JAVA_HOME` configurado)
- PostgreSQL com um banco `vikings_bar`:
  ```sql
  CREATE DATABASE vikings_bar;
  ```

## Executar
```bash
./mvnw spring-boot:run        # Linux/macOS
mvnw.cmd spring-boot:run      # Windows
```
A API sobe em `http://localhost:8080`. O Maven é baixado automaticamente pelo wrapper.

## Variáveis de ambiente (com valores padrão de desenvolvimento)
| Variável | Padrão |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/vikings_bar` |
| `DB_USERNAME` / `DB_PASSWORD` | `postgres` / `postgres` |
| `JWT_SECRET` | chave de dev (Base64, ≥ 256 bits) — **troque em produção** |
| `JWT_EXPIRATION_MINUTES` | `720` |
| `CORS_ORIGINS` | `http://localhost:4200` |
| `ADMIN_LOGIN` / `ADMIN_SENHA` | `admin` / `admin123` |

Na primeira inicialização, se não existir nenhum `ROLE_ADMIN`, um administrador é criado com `ADMIN_LOGIN`/`ADMIN_SENHA`.

## Testes
```bash
mvnw.cmd test
```
Usam H2 em memória (perfil `test`); não precisam de PostgreSQL.

## Endpoints (Fase 1)
| Método | Rota | Acesso |
|---|---|---|
| POST | `/api/auth/login` | público |
| GET | `/api/auth/me` | autenticado |
| GET/POST/PUT/DELETE | `/api/usuarios/**` | ADMIN |

## Endpoints (Fase 2)
| Método | Rota | Acesso |
|---|---|---|
| GET/POST/PUT | `/api/clientes/**` (CPF e telefone aceitam máscara; gravados só com dígitos) | autenticado |
| DELETE | `/api/clientes/{id}` | ADMIN, GERENTE |
| GET | `/api/clientes/{id}/saldo/movimentos` — extrato do saldo | autenticado |
| POST | `/api/clientes/{id}/saldo/recargas` `{valor, metodo: PIX|CARTAO|DINHEIRO}` | ADMIN, GERENTE, CAIXA |
| POST | `/api/clientes/{id}/saldo/recargas/{movimentoId}/estorno` | ADMIN, GERENTE |
| GET | `/api/insumos/**` | autenticado |
| POST/PUT/DELETE | `/api/insumos/**` | ADMIN, GERENTE |
| POST | `/api/insumos/{id}/ajuste` — ajuste manual `{novaQuantidade, motivo}` | ADMIN, GERENTE |
| GET/POST/DELETE | `/api/lotes-compra` (`?insumoId=&de=AAAA-MM-DD&ate=AAAA-MM-DD`; sem datas = tudo) | ADMIN, GERENTE |
| GET | `/api/produtos`, `/api/produtos/{id}`, `/api/produtos/categorias` | autenticado (custos só para ADMIN/GERENTE) |
| POST/PUT/DELETE | `/api/produtos/**` — produto + ficha técnica no mesmo corpo | ADMIN, GERENTE |

Regras:
- Telefone é opcional; quando informado, DDD + número (10 dígitos fixo, 11 celular).
- **Saldo do cliente (`CLIENTE_MEMBRO.saldo_conta`) = crédito pré-pago.** Recarga soma (cliente deixa dinheiro em
  Pix/cartão/dinheiro); pagar uma conta com `metodo=SALDO` debita; estornos devolvem. Nunca fica negativo. Toda
  alteração grava uma linha em `movimento_saldo` (complemento ao DER: tipo, valor com sinal, saldo após, forma,
  conta, usuário). Estorno de recarga só se o crédito ainda não foi usado. Cliente com saldo ou extrato não é excluído.
- Registrar lote **soma** ao estoque do insumo; excluir lote **subtrai** (recusado se já consumido). Linha do insumo bloqueada (`SELECT ... FOR UPDATE`).
- Custo unitário vigente de um insumo = `custoUnitario` do **lote mais recente** (`CustoService`).
- Custo estimado do produto = Σ (quantidade na ficha × custo vigente do insumo).
- `INSUMO_ESTOQUE.estoque_minimo` é um complemento ao DER para alertas de estoque baixo.
- `ProdutoResponse.disponivel`: unidades que o estoque atual permite vender (menor `quantidadeAtual / quantidadeUsada`
  entre os insumos da ficha); `null` = produto **sem ficha técnica**, que não baixa estoque nem é bloqueado.
- `InsumoResponse.produtosQueUsam` lista os produtos que consomem o insumo; o custo do insumo só é exibido para ADMIN/GERENTE.

## Endpoints (Fase 3 — Contas)
Todos exigem autenticação; custos (`custoUnitario`, `totalCusto`) só aparecem para ADMIN/GERENTE.

| Método | Rota | Descrição |
|---|---|---|
| GET | `/api/contas?status=ABERTA` | Lista contas (padrão: abertas) com itens e totais |
| GET | `/api/contas/{id}` | Detalhe da conta |
| POST | `/api/contas` | Abre conta `{tipo: TEMPORARIA\|MEMBRO, identificacaoMesa?, clienteId?}` |
| DELETE | `/api/contas/{id}` | Cancela conta aberta **sem itens** |
| POST | `/api/contas/{id}/itens` | Adiciona `{produtoId, quantidade}` — baixa de estoque + fotografia de preço |
| DELETE | `/api/contas/{id}/itens/{itemId}?devolverAoEstoque=true\|false[&quantidade=N]` | Remove item (estorno ou desperdício) |

Adicionar/remover item retorna `{conta, alertasEstoque[]}` (insumos que ficaram no/abaixo do mínimo).

Regras:
- TEMPORARIA exige `identificacaoMesa`; MEMBRO exige `clienteId`. Não pode haver duas contas abertas na mesma mesa nem para o mesmo cliente.
- **Venda** (`@Transactional`): bloqueia a conta → bloqueia os insumos da ficha em ordem de id → subtrai `quantidadeUsada × quantidade` de cada um. Se faltar qualquer insumo, **nada** é alterado (422).
- **Fotografia de preço**: `valorVendaRegistrado` = `precoVendaAtual`; `valorCustoRegistrado` = Σ(ficha × custo do lote mais recente). Valores **unitários**; itens com a mesma fotografia são agrupados.
- **Remoção** (qualquer perfil): `devolverAoEstoque=true` devolve os insumos (pela ficha técnica vigente); `false` não devolve e grava um registro em **`PERDA_ESTOQUE`** (produto, quantidade, custo e preço unitários da fotografia, conta, usuário, data, `motivo` opcional). Complemento ao DER para o DRE contabilizar perdas.
- `GET /api/perdas?de=AAAA-MM-DD&ate=AAAA-MM-DD` lista as perdas (ADMIN/GERENTE; padrão: últimos 30 dias).
- Conta com perda registrada não pode ser cancelada (só fechada), preservando o histórico.
- Produto com vendas e cliente com contas não podem ser excluídos.

## Endpoints (Fase 4 — Fechamento e pagamentos)
| Método | Rota | Acesso |
|---|---|---|
| POST | `/api/contas/{id}/fechar` | ADMIN, GERENTE, CAIXA |
| POST | `/api/contas/{id}/reabrir` (só sem pagamentos) | ADMIN, GERENTE, CAIXA |
| POST | `/api/contas/{id}/pagamentos` `{valorPago, metodo: PIX\|CARTAO\|DINHEIRO}` | ADMIN, GERENTE, CAIXA |
| DELETE | `/api/contas/{id}/pagamentos/{pagamentoId}` (estorno) | ADMIN, GERENTE |
| POST | `/api/contas/venda-direta` `{itens:[{produtoId, quantidade}], pagamentos:[{valorPago, metodo}], clienteId?}` | ADMIN, GERENTE, CAIXA |

**Venda direta (balcão):** numa única transação cria a conta ("Venda direta"), baixa o estoque, fecha e registra
os pagamentos, que devem somar exatamente o total. Falta de estoque ou pagamento diferente do total desfaz tudo — a
venda nunca fica pendurada nas abas do PDV e entra nos relatórios como qualquer conta paga.

Regras:
- ABERTA → (fechar) → FECHADA → (pagamentos até zerar o saldo) → PAGA. Conta sem saldo a receber fecha direto como PAGA.
- **Conta de membro** pode ser reaberta com pagamento parcial: o valor pago fica registrado e o restante segue como
  saldo; o novo consumo soma a esse saldo. Não é permitido remover itens deixando o total abaixo do já pago.
  Conta avulsa (mesa) só reabre sem pagamentos.
- Pagamentos só com a conta FECHADA; aceita parciais (divisão); a soma nunca ultrapassa o total. Troco de dinheiro é calculado na tela (registra-se o valor da conta).
- `metodo=SALDO` (crédito pré-pago) só em conta de **membro** e até o saldo disponível; na venda direta exige
  `clienteId` (a conta é criada como MEMBRO). Estornar um pagamento com saldo devolve o crédito. `ContaResponse.clienteSaldo`
  traz o saldo atual do cliente.
- `CONTA.data_fechamento` é complemento ao DER (período do DRE). `ContaResponse` traz `pagamentos`, `totalPago` e `saldoRestante`.
- Insumo: a **unidade de medida pode ser corrigida** mesmo com compras; os números registrados passam a valer na nova unidade (a tela confirma e lista os produtos afetados em `produtosQueUsam`).

## Endpoints (Fase 5 — Relatórios, ADMIN/GERENTE)
Todos aceitam `?de=AAAA-MM-DD&ate=AAAA-MM-DD` (inclusivo; padrão: mês corrente; máximo 366 dias).

| Rota | Retorno |
|---|---|
| `GET /api/relatorios/dre` | Receita bruta, CMV, perdas, lucro bruto, margem, nº de contas, itens, ticket médio, receita perdida, recebimentos por método, recargas de saldo, pago com saldo, situação atual (contas abertas / a receber / crédito dos membros) |
| `GET /api/relatorios/serie-diaria` | Um ponto por dia (receita, custo, perdas, lucro, contas), dias sem venda com zero |
| `GET /api/relatorios/produtos` | Ranking por receita: quantidade, receita, CMV, lucro, margem |

Critérios:
- **Vendas (competência):** contas FECHADA/PAGA pela `data_fechamento`; valores da fotografia (`valorVendaRegistrado` × quantidade, `valorCustoRegistrado` × quantidade). Contas abertas não entram.
- **Perdas:** `perda_estoque` pela `data_registro` (custo da fotografia).
- **Lucro bruto** = receita − CMV − perdas.
- **Recebimentos (caixa):** pagamentos pela `data_pagamento` **exceto SALDO** + recargas de saldo (líquidas de estornos)
  pela data da recarga. O dinheiro do crédito entra uma vez só, na recarga; o consumo pago com saldo aparece em `pagoComSaldo`
  e a receita continua pela competência (data de fechamento).

## Cadastro simplificado de itens (`/api/itens`)
Fachada usada pelo frontend: o usuário cadastra apenas **itens** (o que se vende); o backend mantém o DER por baixo.

| Tipo | Comportamento | Estrutura gerada |
|---|---|---|
| `UNIDADE` | Controla estoque: compra soma, venda baixa 1 un, trava ao zerar, alerta no mínimo | PRODUTO + INSUMO_ESTOQUE (mesmo nome, UN) + FICHA_TECNICA 1:1 |
| `DOSE` | Venda livre: sem quantidade, sempre vendável; `custoDose` opcional para o DRE | PRODUTO sem ficha (`produto.custo_fixo`) |

| Método | Rota | Acesso |
|---|---|---|
| GET | `/api/itens`, `/api/itens/{id}`, `/api/itens/categorias` | autenticado (custo só para gestores) |
| POST/PUT/DELETE | `/api/itens/**` `{nome, categoria?, precoVenda, tipo, estoqueMinimo?, custoDose?}` | ADMIN, GERENTE |
| POST | `/api/itens/compras` `{itemId? \| nome, quantidade, custoUnitario, precoVenda?, categoria?, estoqueMinimo?}` | ADMIN, GERENTE |

- Compra com `nome` inexistente **cadastra o item** (UNIDADE) automaticamente — `precoVenda` obrigatório nesse caso; nome existente (sem diferenciar maiúsculas) soma no item.
- Compra de item `DOSE` é recusada (não controla estoque).
- Salvar um item `UNIDADE` normaliza a ficha para 1 un por venda.
- Excluir item sem vendas remove também seu estoque e histórico de compras; com vendas, é recusado.
- `PRODUTO.custo_fixo` é complemento ao DER (custo de itens sem ficha).

Erros sempre retornam o formato `ApiError` (`timestamp, status, erro, mensagem, caminho, campos`).

## Regras de acesso já reservadas para as próximas fases
| Prefixo | Perfis |
|---|---|
| `/api/relatorios/**` | ADMIN, GERENTE |
| `/api/caixa/**`, `/api/contas/*/pagamentos/**`, `/api/contas/*/fechar` | ADMIN, GERENTE, CAIXA |
| `/api/lotes-compra/**`, `/api/estoque/**`, escrita em `/api/insumos/**` | ADMIN, GERENTE |

`ROLE_GARCOM` não acessa fechamento de caixa, relatórios financeiros nem ajustes de estoque.
