# Backend Code Guidelines

Stack: Java 21, Quarkus 4 (REST + Jackson), Hibernate ORM with Panache, PostgreSQL. Base package: `dev.mcoder.base`.

The goal is code that is **lean, readable, and direct**. Write the simplest thing that works. Add an abstraction only when there is real duplication or a real need, not because one might appear later.

## 1. Structure: package by feature

```
dev.mcoder.base
├── order/
│   ├── Order.java            // entity + its queries
│   ├── OrderResource.java    // HTTP endpoints
│   └── OrderService.java     // only if needed (see §3)
├── customer/
│   └── ...
└── common/                   // only truly shared code (exception mapper, etc.)
```

- A feature owns its entity, resource, and records. No global `entity/`, `dto/`, `service/`, or `controller/` packages.
- Keep classes package-private unless another feature needs them.
- Put nothing in `common/` until at least two features need it.

## 2. Entities: active record with Panache

- Extend `PanacheEntity` and use **public fields**. No hand-written or Lombok getters/setters: Panache generates accessors in bytecode.
- Never make an entity a `record`, since JPA entities must be mutable and need a no-arg constructor.
- Put value groups inside an entity (amount + currency, address) in an `@Embeddable record`.
- Put queries on the entity as `static` methods. Add a `PanacheRepository` only if the entity's query code grows too large to read comfortably.
- Name queries by intent: `Order.findOpenByCustomer(id)`, not `Order.find("status = ?1 and ...")` scattered through resources.

```java
@Entity
@Table(name = "orders")
public class Order extends PanacheEntity {
    public String number;
    @Enumerated(EnumType.STRING)
    public Status status;
    public Instant createdAt;

    public enum Status { OPEN, PAID, CANCELLED }

    public static List<Order> findOpen() {
        return list("status", Status.OPEN);
    }
}
```

## 3. Layers: resource first, service only when earned

- **Default:** the resource handles the request, calls the entity, and returns. Put `@Transactional` on the resource method.
- **Add a service** when the logic:
  - is used by more than one resource or job,
  - touches several entities in one transaction with real business rules, or
  - is long enough that the resource method no longer reads at a glance.
- Services are concrete `@ApplicationScoped` classes. **No interface with a single implementation.**
- Inject through the constructor: `private final` fields + Lombok `@RequiredArgsConstructor`. Quarkus needs no `@Inject` on a single constructor.
  ```java
  @ApplicationScoped
  @RequiredArgsConstructor
  class OrderService {
      private final PaymentClient payments;
      private final Clock clock;
  }
  ```
- No `AbstractBaseService`, generic CRUD base classes, or pass-through layers that only delegate.

## 4. Records: anything that is just data

Every immutable data carrier is a `record`, never a class with Lombok `@Value`/`@AllArgsConstructor`.

| Use | Example |
|---|---|
| Request/response shapes | `record CreateOrder(String number) {}` |
| Read-only query projections (no entity loaded) | `Order.find("status", OPEN).project(OrderSummary.class).list()` |
| Embedded values inside an entity | `@Embeddable record Money(BigDecimal amount, String currency) {}` |
| Results with a few fixed variants | sealed interface + records (see §6) |

**Keep the number of API records small:**
- **Returning data:** return the entity directly when its shape is what the client needs. Use `@JsonIgnore` for the odd internal field.
- **Use a record** only when the shape really differs from the entity:
  - **Input** where the client must not set some fields (`id`, `status`, timestamps). This prevents over-posting.
  - **Output** that hides several fields, combines entities, or is a list/summary view.

**How to write them:**
- Declare records next to where they are used, nested in the resource if only it uses them.
- Validate in the compact constructor, not in a separate validator class:
  ```java
  @Embeddable
  public record Money(BigDecimal amount, String currency) {
      public Money {
          if (amount.signum() < 0) throw new IllegalArgumentException("negative amount");
      }
  }
  ```
- Map inline. Add a `static from(Entity)` factory only when the record is built from an entity in more than one place:
  ```java
  public record OrderSummary(Long id, String number, Status status) {
      static OrderSummary from(Order o) { return new OrderSummary(o.id, o.number, o.status); }
  }
  ```
- **No mapper classes, MapStruct or ModelMapper.**
- No `XxxDTO` suffix. Name records by meaning: `CreateOrder`, `OrderSummary`.

## 5. Resources (REST)

```java
@Path("/orders")
public class OrderResource {

    @GET
    public List<Order> list() {
        return Order.findOpen();
    }

    @GET @Path("/{id}")
    public Order get(Long id) {
        return Order.<Order>findByIdOptional(id).orElseThrow(NotFoundException::new);
    }

    @POST @Transactional
    public RestResponse<Order> create(CreateOrder req) {
        var order = new Order();
        order.number = req.number();
        order.status = Order.Status.OPEN;
        order.createdAt = Instant.now();
        order.persist();
        return RestResponse.status(Response.Status.CREATED, order);
    }
}
```

- Quarkus REST binds `@PathParam` and `@QueryParam` by name, so leave the annotations out when the names match.
- Return entities or records and let Jackson serialize them. Use `RestResponse<T>` only when you need a status other than 200 or need headers.
- Report errors with JAX-RS exceptions (`NotFoundException`, `BadRequestException`, `WebApplicationException`). Add one shared `@ServerExceptionMapper` in `common/` only if you need a custom error body.
- Resources hold no state, and there is no `try/catch` just to log and rethrow.

## 6. Readable Java

- Use modern Java: `var` when the type is obvious, records, switch expressions, text blocks, `Optional` only as a return value.
- Keep methods short and flat. Use early returns instead of nested `if`s, and stop at about 2 levels of nesting.
- Use names that explain themselves, which removes the need for most comments. Write comments to say **why**, never what.
- No dead code, commented-out code, unused parameters, or speculative TODO hooks.
- Avoid `Optional` fields, checked exceptions in business code, and static utility classes for one-off logic. Make that logic a private method instead.
- Avoid premature generics, builders for classes with fewer than about 5 fields, and design patterns used without a concrete problem.
- For an outcome with a fixed set of variants, use a sealed interface of records and a pattern-matching `switch` instead of flags, nullable fields or exceptions for control flow. Leave out `default`, so the compiler reports any variant you didn't handle:
  ```java
  sealed interface PaymentResult permits Paid, Declined {}
  record Paid(String txId) implements PaymentResult {}
  record Declined(String reason) implements PaymentResult {}

  return switch (result) {
      case Paid(var txId)       -> RestResponse.ok(txId);
      case Declined(var reason) -> RestResponse.status(Response.Status.PAYMENT_REQUIRED, reason);
  };
  ```
- Log with `io.quarkus.logging.Log.info(...)`. No logger fields.

## 7. Configuration

- Put all config in `application.properties`, using `%dev.` / `%test.` / `%prod.` profiles.
- Inject single values with `@ConfigProperty`. Use `@ConfigMapping` only for a group of 3+ related properties.
- Never commit secrets. Read them from environment variables, e.g. `${DB_PASSWORD}`.

## 8. Persistence

- Rely on Dev Services (a Docker PostgreSQL container) for dev and tests. Don't hardcode local DB URLs.
- Define transaction boundaries on the outermost method that changes data, and only there.
- Watch out for N+1 queries. Use `join fetch` in a named entity query rather than switching to eager fetching globally.
- When the schema has to be stable, add a migration tool (Flyway) instead of relying on `drop-and-create` or `update`.

## 9. Tests

- Test behavior through HTTP: `@QuarkusTest` with RestAssured against the real endpoints and the Dev Services database.
- Don't mock entities or the database. Mock only external systems (third-party HTTP, mail, etc.).
- Each test sets up its own data. Name tests by behavior: `createsOrderWithOpenStatus()`.
- Add a unit test for a pure function when its logic is non-trivial.

## 10. Dependencies

- Prefer Quarkus extensions (`./mvnw quarkus:add-extension -Dextensions=...`).
- Not allowed: MapStruct, ModelMapper, or general utility libraries (Guava, Commons Lang) for things the JDK already does.
- Every new dependency needs a clear reason.

### Lombok: whitelist only

Lombok fills only the gaps that records and Panache leave. `lombok.config` makes the build fail when a banned feature is used.

| Allowed | Where |
|---|---|
| `@RequiredArgsConstructor` | Services/resources with `private final` injected fields |
| `@Builder` | Non-record classes with ~5+ fields, mostly test data |
| `@ToString(onlyExplicitlyIncluded = true)` | Entities, with `@ToString.Include` on chosen fields, for debugging |
| `@NoArgsConstructor` | Only when a framework requires one |

| Banned | Use instead |
|---|---|
| `@Data`, `@EqualsAndHashCode` | Nothing on entities. They break lazy loading and identity, and `toString` can loop through relationships. |
| `@Value`, `@AllArgsConstructor`, `@With` | `record` |
| `@Getter`, `@Setter` | Public fields on entities, record accessors elsewhere |
| `@Slf4j`, `@Log` and friends | `io.quarkus.logging.Log` |
| `@SneakyThrows`, `val`, `var`, `@Cleanup`, `@Delegate`, `@UtilityClass`, experimental features | Plain Java |

## Before you commit

- [ ] Can a class, interface, layer, or record be removed without losing clarity? Then remove it.
- [ ] Is each record necessary, or could the entity be returned directly?
- [ ] Are Lombok annotations limited to the whitelist?
- [ ] Does every new file belong to a feature package?
- [ ] `./mvnw test` passes.
