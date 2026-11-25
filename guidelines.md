# Architectural Conventions — Abstract Rules for Any Domain/Microservice

## 1. Dependency Injection

* Use **constructor injection exclusively** via Lombok `@RequiredArgsConstructor` with `private final` fields.
* **Never** use field injection (`@Autowired` on fields) or setter injection.
* Annotate only concrete implementations: `@Service` for application services, `@Component` for infrastructure adapters,
  `@Repository` for Spring Data interfaces. Never annotate interfaces.
* Controllers depend on **domain use-case/query interfaces**, never on service implementations or repositories directly.
* When multiple implementations of a port exist, select them via **`@Profile`** on the implementation class — never via
  `@Primary` or conditional logic in consumers.

## 2. Layered Boundaries & DTO/Entity Separation

* Enforce **hexagonal (ports & adapters) layering**: `domain` → `application` → `infrastructure`. Dependencies point
  inward only; inner layers never import infrastructure or framework types.
* Treat **conceptual domain aggregates** (e.g., `Calendar`) strictly as domain abstractions inside `domain/` — never
  create artificial database tables or `@Entity` classes for concepts that are only logical groupings.
* Maintain **strictly separate model types per boundary** — never reuse one class across layers:
  * **Domain model:** plain POJO (`@Data @Builder`), zero framework annotations.
  * **API DTOs (`*Request`/`*Response`):** Java `record`s with Jakarta Validation + Swagger `@Schema` annotations.
  * **Persistence entity:** JPA annotations only. **Never** use Lombok `@Data` or Java `record` on `@Entity` classes;
    use `@Getter`, `@Setter`, `@NoArgsConstructor`, `@AllArgsConstructor`, and implement `equals`/`hashCode` based
    solely on `id`.

* Perform **all conversions via MapStruct mapper interfaces**, one per boundary (`*ApiMapper`, `*EntityMapper`). Custom
  type conversions (enums, value objects, cursor pages) go in `default` methods inside the mapper — never in controllers
  or services.
* Place **input validation on request DTOs** using Jakarta constraints and custom `@Constraint`/`ConstraintValidator`
  pairs; enforce with `@Valid @RequestBody`.
* Document every REST endpoint with **OpenAPI annotations** (`@Tag`, `@Operation`, `@ApiResponses`, `@Parameter`) —
  treat them as mandatory, not optional. Error responses use `ProblemDetail` as the schema.
* **Avoid unnecessary `ResponseEntity` wrappers** in controllers: return plain DTOs directly (paired with
  `@ResponseStatus` for codes such as `201 Created` or `204 No Content`) to keep method signatures clean and simplify
  testability, unless dynamic headers or conditional status codes are explicitly required.

## 3. Application Layer — Use Cases & Queries (CQRS-lite)

* The domain layer exposes **one interface per operation**, split by intent:
  * Commands (writes): named `*UseCase`.
  * Queries (reads): named `*Query`.
* Implementations live in `application/service` as `@Service` classes; a single service may implement multiple related
  query interfaces.
* Apply **`@Transactional`** on write services and **`@Transactional(readOnly = true)`** on query services.
* When a single `@Transactional` operation locks or updates multiple rows of the same table (e.g., multiple
  participants' slots), **always sort the target IDs in ascending order** before querying/updating to prevent database
  deadlocks.
* Use-case and query interfaces return domain models, `Optional`, collections, or a pure domain `CursorPage<T>` — never
  DTOs, JPA entities, or Spring Data types (`Page`, `Slice`, `Window`).

## 4. Data Access, Concurrency & Query Safeguards

* The domain layer defines a **plain repository interface** returning domain models — no Spring Data, JPA, or vendor
  types may appear in its signature.
* Each persistence technology is hidden behind an **adapter** (`*RepositoryAdapter`) implementing that interface,
  delegating to a tech-specific repository and mapping results to domain objects.
* For JPA:
  * Use **Spring Data `JpaRepository` interfaces with derived query methods**; avoid `@Query`/JPQL/`EntityManager`
    unless unavoidable.
  * Configure `@SequenceGenerator` with `allocationSize = 50` (matching the database sequence increment in
    Liquibase/Flyway) on high-write entities to optimize batch/bulk inserts.

* **Concurrency & Database-Level Invariants:**
  * Never rely solely on Java "read-then-insert" checks to prevent race conditions (e.g., overlapping time ranges or
    double-booking). Enforce invariants atomically in PostgreSQL (e.g., `GiST` exclusion constraints, unique indexes)
    managed through Liquibase or Flyway migrations.
  * Add JPA `@Version` (Optimistic Locking) on any contended entity to prevent lost updates and double-booking without
    pessimistic lock contention.

* **No Unbounded Queries (API & Memory Guardrails):**
  * **Never** expose a raw `findAll()` returning an unbounded `List<T>` in any REST endpoint or service.
  * For time-based or calendar views, require mandatory time-frame query parameters (`startTime`, `endTime`) instead of
    classic offset pagination.
  * For flat collection endpoints, either enforce at least one mandatory filter parameter (returning `400 Bad Request`
    if omitted) or implement pagination — preferring **keyset/cursor pagination** via Spring Data `Window<T>` and
    `KeysetScrollPosition` encapsulated strictly inside the persistence adapter and mapped to a pure domain
    `CursorPage<T>` with an opaque Base64 cursor.
  * When multiple optional filters are provided (e.g., `organizer` and `participant`), combine them with a logical
    `AND` instead of rejecting them with mutual-exclusion errors, unless explicitly required by business rules.
* Alternative persistence mechanisms (CSV, in-memory, etc.) must implement the same domain repository interface behind a
  `@Profile`, proving the interface is the only swap point.

## 5. Exception Handling

* Use a **single `@RestControllerAdvice`** extending `ResponseEntityExceptionHandler`.
* All error responses must be **`ProblemDetail`** (RFC 7807) with `application/problem+json` media type; always set
  `title`, `detail`, and a `timestamp` property (plus domain-specific properties such as `errorCode` when helpful for
  API consumers).
* Map domain and infrastructure exceptions to HTTP statuses via `@ExceptionHandler` methods — never catch-and-rethrow in
  controllers:
  * Invalid arguments / missing required filters → `400 Bad Request`.
  * Missing resources → `404 Not Found`.
  * `OptimisticLockingFailureException` and database constraint violations (e.g., overlap or uniqueness conflicts) →
    `409 Conflict`.
* **Bean-validation failures** (`@Valid` on request bodies) are handled by overriding `handleMethodArgumentNotValid`.
* Services, use cases, and repositories must not know about HTTP status codes.

## 6. Scale-Proportional Architecture & Observability

* Default to standard blocking **Spring Web MVC + PostgreSQL** with proper composite B-Tree and GiST indexes unless the
  specification explicitly demands reactive streams or massive distributed throughput.
* Do **not** introduce WebFlux, R2DBC, Redis, Caffeine, or Kafka speculatively. If future horizontal scalability is
  relevant, document the strategy in `README.md` without adding unused infrastructure.
* Expose operational and business metrics using **Spring Boot Actuator + Micrometer (Prometheus registry)**:
  * Technical metrics: JVM, HTTP latency, and HikariCP connection pool saturation.
  * Custom business metrics: `Counter`s for key domain actions and `Timer`s around critical read/aggregation queries.

## 7. Testing & Load Testing Hygiene

* Use **JUnit 5 + AssertJ** for assertions and **Mockito** for mocking; Spring Boot test slices where appropriate.
* Mirror the `src/main` package structure under `src/test`.
* **Controllers:** test with `@WebMvcTest(<Controller>.class)` + `MockMvc`; mock all use-case/query interfaces and
  mappers with `@MockitoBean`; verify status codes and `jsonPath` — including `ProblemDetail` fields (`title`, `status`,
  `detail`, `timestamp`) for error cases.
* **Application services:** test through the domain interface (`@Autowired` the `*UseCase`/`*Query` port) with
  `@SpringBootTest` + `@ActiveProfiles` to exercise the real persistence adapter.
* **Integration tests (`*IntegrationTest`):** use `@SpringBootTest` + `@AutoConfigureMockMvc` + **Testcontainers**
  (ephemeral PostgreSQL) to validate real database invariants (GiST exclusion constraints, unique indexes, optimistic
  locking, and Liquibase migrations).
* Name test classes `*Test` (unit/slice) or `*IntegrationTest` (full context); methods follow
  `methodName_shouldExpectedBehavior_whenCondition`.
* Annotate every test method with `@DisplayName` describing the scenario in plain language.
* Cover validation failures (`400`), not-found cases (`404`), and concurrency/constraint conflicts (`409`) for every
  applicable endpoint.
* **Immediate Testability:** ensure the service is usable right after `docker-compose up` by providing official
  creation endpoints and/or Liquibase/Flyway seed data for prerequisite entities.
* **Load Tests (Gatling / k6):** never hardcode static timestamps or a single user identifier for concurrent write
  scenarios unless intentionally testing conflict/rejection paths. Always use dynamic feeders or unique time windows per
  virtual user to measure actual `201 Created` write throughput.

## 8. Documentation & Iterative Delivery

* Implement features in vertical, compilable slices (e.g., Domain + Persistence + Migration first; Application + REST
  API second; Observability + Load Tests last) rather than generating the entire project in a single pass.
* When expanding `README.md` or API documentation, **never delete, summarize, or overwrite existing sections** unless
  explicitly instructed. Keep the Table of Contents in sync and use relative repository links (never local `file://`
  paths).
* Do not add or upgrade Gradle/Maven plugins unless explicitly requested; verify plugin compatibility with the project's
  Java and Spring Boot versions before editing build files.

## Package Layout (mandatory for every feature)

```
<feature>/
├── domain/
│   ├── model/                              # Pure POJOs, domain aggregates (e.g., Calendar), CursorPage
│   ├── exception/                          # Domain business exceptions
│   ├── repository/                         # Outbound port interfaces
│   └── usecase/                            # *UseCase (commands) + *Query (queries)
├── application/service/                    # @Service implementations (@Transactional)
└── infrastructure/
    ├── api/{model,mapper,validation}       # REST controllers, record DTOs, MapStruct mappers, validators
    │   └── GlobalExceptionHandler          # @RestControllerAdvice returning ProblemDetail
    ├── config/                             # OpenAPI, Actuator/Micrometer, Jackson configs
    └── persistence/<tech>/{entity,repository,mapper,adapter}

```