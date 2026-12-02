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
| GET/POST/PUT | `/api/clientes/**` | autenticado |
| DELETE | `/api/clientes/{id}` | ADMIN, GERENTE |
| GET | `/api/insumos/**` | autenticado |
| POST/PUT/DELETE | `/api/insumos/**` | ADMIN, GERENTE |
| POST | `/api/insumos/{id}/ajuste` — ajuste manual `{novaQuantidade, motivo}` | ADMIN, GERENTE |
| GET/POST/DELETE | `/api/lotes-compra` (`?insumoId=`) | ADMIN, GERENTE |
| GET | `/api/produtos`, `/api/produtos/{id}`, `/api/produtos/categorias` | autenticado (custos só para ADMIN/GERENTE) |
| POST/PUT/DELETE | `/api/produtos/**` — produto + ficha técnica no mesmo corpo | ADMIN, GERENTE |

Regras:
- Registrar lote **soma** ao estoque do insumo; excluir lote **subtrai** (recusado se já consumido). Linha do insumo bloqueada (`SELECT ... FOR UPDATE`).
- Custo unitário vigente de um insumo = `custoUnitario` do **lote mais recente** (`CustoService`).
- Custo estimado do produto = Σ (quantidade na ficha × custo vigente do insumo).
- `INSUMO_ESTOQUE.estoque_minimo` é um complemento ao DER para alertas de estoque baixo.

Erros sempre retornam o formato `ApiError` (`timestamp, status, erro, mensagem, caminho, campos`).

## Regras de acesso já reservadas para as próximas fases
| Prefixo | Perfis |
|---|---|
| `/api/relatorios/**` | ADMIN, GERENTE |
| `/api/caixa/**`, `/api/contas/*/pagamentos/**`, `/api/contas/*/fechar` | ADMIN, GERENTE, CAIXA |
| `/api/lotes-compra/**`, `/api/estoque/**`, escrita em `/api/insumos/**` | ADMIN, GERENTE |

`ROLE_GARCOM` não acessa fechamento de caixa, relatórios financeiros nem ajustes de estoque.
