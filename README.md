# Bookstore

RESTful backend for an online bookstore: Spring Boot 3.2, Java 21, MongoDB, JWT auth, Mongock migrations.

New here, or not technical? Start with the [plain-language overview](OVERVIEW.md).

## Modules

| Module | What it is |
|---|---|
| `bookstore-api` | The REST API (Spring Boot web app). Never creates indexes or seed data itself. |
| `bookstore-migration` | Standalone Mongock runner. Applies pending change units to the database, then exits. |

The migration module doesn't depend on the API, so each can be released on its own.

## Run locally

```bash
docker compose up -d                                          # MongoDB :27017, Redis :6379, Kafka :9092
./mvnw -q package -DskipTests
java -jar bookstore-migration/target/bookstore-migration.jar  # indexes + admin, then exits
java -jar bookstore-api/target/bookstore-api.jar              # API on http://localhost:8080
```

The first migration run creates an admin: `admin@bookstore.local` / `Admin@12345` (local default only).
Self-registration always creates `USER` accounts.

| Env var | Used by | Default | |
|---|---|---|---|
| `MONGODB_URI` | both | `mongodb://localhost:27017/bookstore` | |
| `JWT_SECRET` | api | dev-only value | Base64, ≥ 256 bits. **Set in any real deployment** (`openssl rand -base64 32`) |
| `JWT_EXPIRATION` | api | `PT24H` | ISO-8601 duration |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | api | `localhost` / `6379` / none | Cart cache. Optional at runtime: without Redis, carts are read from MongoDB |
| `CART_CACHE_TTL` | api | `PT30M` | How long an unused cart stays cached |
| `KAFKA_BOOTSTRAP_SERVERS` | api | `localhost:9092` | Kafka brokers for order status events |
| `ORDER_STATUS_TOPIC` | api | `order-status-changes` | Topic the order status consumer reads |
| `KAFKA_LISTENER_ENABLED` | api | `true` | `false` starts the API without the consumer |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | migration | see above | Read once, by `seed-admin-user`. Changing them later has no effect |

## Migrations

Change units live in `bookstore-migration/src/main/java/com/bookstore/migration/changes`. Mongock
records each one in `mongockChangeLog` and never runs it again on the same database (later runs log
`PASSED OVER`). A lock in `mongockLock` stops two runs from overlapping. The jar exits with 0 when the
database is up to date and non-zero when a change unit fails.

| Order | Id | What it does |
|---|---|---|
| 001 | `create-indexes` (`V001_CreateIndexesChangeUnit`) | All indexes: unique `users.email`, `categories.normalizedName`, `carts.userId`; `books` title/author/categoryId/price; `orders` userId+createdAt, status+createdAt, createdAt |
| 002 | `seed-admin-user` (`V002_SeedAdminUserChangeUnit`) | Creates the admin from `app.admin.*`. Skipped if that email already exists |
| 003 | `seed-categories` (`V003_SeedCategoriesChangeUnit`) | Pre-loads 10 common categories (Fiction, Science Fiction, Fantasy, …). A name that already exists, ignoring case, is skipped. Admins add or delete more through `/api/categories` |
| 004 | `unique-book-edition` (`V004_UniqueBookEditionChangeUnit`) | Fills `normalizedTitle`/`normalizedAuthor` on existing books and adds a unique `normalizedTitle` + `normalizedAuthor` + `releaseDate` index, so each edition of a book (ignoring case) is stored once. Fails, listing the book ids, if duplicates already exist |

Naming: `V<NNN>_<Description>ChangeUnit.java`, where `NNN` is the zero-padded sequence number and
must equal the `order` in `@ChangeUnit` (e.g. `V004_AddBookIsbnChangeUnit` → `order = "004"`).
The `V` is there because Java class names can't start with a digit.

To change the schema, **add a new change unit** with the next order number. Never edit one that has
already run: Mongock won't re-run it, so the edit won't reach existing databases.

## CI/CD (Jenkinsfile)

1. **Detect migration changes:** diffs `bookstore-migration/` between this commit and
   `GIT_PREVIOUS_SUCCESSFUL_COMMIT`. It also runs the migration when there is no previous successful
   build, when that commit isn't in the checkout, or when `FORCE_MIGRATION` is ticked.
2. **Build & test:** `./mvnw -B verify` on all modules.
3. **Migrate database:** only if step 1 found changes, and only on the deploy branch (`main`).
   Runs `bookstore-migration.jar` with the credentials `bookstore-mongodb-uri` and `bookstore-admin-password`.
4. **Deploy API:** placeholder; fill in your deployment.

A failed migration fails the build, so the API isn't deployed and the next build retries the
migration (it diffs against the last *successful* commit). Running the migration when nothing changed
is harmless; the change check just skips the step.

## Test

```bash
./mvnw test
```

Tests that need a real MongoDB use Testcontainers and are skipped when Docker isn't running.

## API

**Try it in Swagger UI:** start the app and open <http://localhost:8080/swagger-ui.html>
(OpenAPI spec: `/v3/api-docs`). To call protected endpoints, run `POST /api/auth/login`
(the example body is the local default admin), copy `accessToken`, click **Authorize** and paste it.

Send `Authorization: Bearer <accessToken>` (from register/login) on protected endpoints.
Errors are RFC 7807 `application/problem+json`; validation errors include an `errors` map by field.

### Auth & profile
| Method | Path | Access | Notes |
|---|---|---|---|
| POST | `/api/auth/register` | public | `{email, password, fullName, phone?, address?}` → token |
| POST | `/api/auth/login` | public | `{email, password}` → token |
| GET | `/api/users/me` | user | |
| PATCH | `/api/users/me` | user | `{fullName?, phone?, address?}`: only the fields sent change. `""` clears `phone` or `address`; `fullName` can't be blank |
| PATCH | `/api/users/me/password` | user | `{currentPassword, newPassword}` → new token; old tokens are revoked |

### Catalogue
| Method | Path | Access | Notes |
|---|---|---|---|
| GET | `/api/books` | public | Filters: `keyword` (title or author), `title`, `author`, `categoryIds` (one or more category ids from `GET /api/categories`, `?categoryIds=a&categoryIds=b` or `?categoryIds=a,b`; books in any of them), `minPrice`, `maxPrice`, `inStock` (`true`: in stock only, `false`: sold out only). Paging: `page`, `size` (≤100), `sort=price,desc` (a field books don't have is a 400) |
| GET | `/api/books/{id}` | public | |
| POST | `/api/books` | admin | `{title, author, description?, releaseDate?, price, stock, categoryId, coverImageUrl?}`. The same title + author + release date (ignoring case) can't be added twice; books without a release date count as one edition |
| PATCH | `/api/books/{id}` | admin | Same fields, all optional: only the fields sent change. `""` clears `description` or `coverImageUrl` |
| DELETE | `/api/books/{id}` | admin | |
| GET | `/api/categories[/{id}]` | public | |
| POST | `/api/categories` | admin | `{name, description?}`. Names are unique (case-insensitive) |
| PATCH | `/api/categories/{id}` | admin | `{name?, description?}`: only the fields sent change |
| DELETE | `/api/categories/{id}` | admin | A category with books can't be deleted |

### Cart
| Method | Path | Notes |
|---|---|---|
| GET | `/api/cart` | Live prices, subtotals, total |
| POST | `/api/cart/items` | `{bookId, quantity}`; adds to an existing line |
| PATCH | `/api/cart/items/{bookId}` | `{quantity}` |
| DELETE | `/api/cart/items/{bookId}` | |
| DELETE | `/api/cart` | Empty the cart |

Carts are stored in MongoDB and cached in Redis per user (`cart:<userId>`, expires after
`CART_CACHE_TTL` without use). Every change is written to MongoDB first, then to the cache, so all of a
user's devices see the same cart. A cached copy that went stale (for example after a book was deleted) is
reloaded from MongoDB automatically. If Redis is unavailable, carts are served from MongoDB alone.
The API keeps no HTTP sessions: every request is authenticated by its `Authorization: Bearer` token.

### Orders
| Method | Path | Access | Notes |
|---|---|---|---|
| POST | `/api/orders` | user | Checks out the cart. Optional `{shippingAddress}`, defaults to the profile address |
| GET | `/api/orders?status=` | user | Own order history, newest first |
| GET | `/api/orders/{id}` | user | Own orders only |
| POST | `/api/orders/{id}/cancel` | user | Only while `PENDING` |
| GET | `/api/admin/orders?status=&userId=` | admin | All orders |
| GET | `/api/admin/orders/{id}` | admin | |
| PATCH | `/api/admin/orders/{id}/status` | admin | `{status}` |

Status flow (defined in `OrderStatus`, the same for customers, admins and Kafka events):

| Status | Can change to | Meaning |
|---|---|---|
| `PENDING` | `SHIPPED`, `CANCELLED` | Order placed, waiting to be shipped |
| `SHIPPED` | `DELIVERED`, `CANCELLED` | Handed to the courier |
| `DELIVERED` | — (final) | Received by the customer |
| `CANCELLED` | — (final) | Cancelled; the stock is put back |

An order response includes `statusOccurredAt`, `trackingNumber`, `carrier` and `statusHistory`: one entry
per status change, ordered by when it happened, with `status`, `occurredAt`, `late`, `source` (`customer`, `admin`, `kafka` or the sender's name), and the
`trackingNumber`, `carrier` and `note` sent with it.

### Order status events (Kafka)

The API consumes JSON messages from `order-status-changes` (group `bookstore-api`) and applies them to
the order in MongoDB. Key each message by `orderId` so events for one order stay in order.

```json
{
  "eventId": "wh-2026-000123",
  "orderId": "6650f1c2a7b3e81d2c4f9a10",
  "status": "SHIPPED",
  "occurredAt": "2026-12-07T10:15:30Z",
  "trackingNumber": "1Z999AA10123456784",
  "carrier": "UPS",
  "note": "Left the warehouse",
  "source": "warehouse"
}
```

`eventId`, `orderId`, `status` and `occurredAt` are required. The other fields are optional and stored only
when sent: `source` defaults to `kafka`, and `trackingNumber`/`carrier` (usually sent with `SHIPPED`) are
kept on the order.

**Events that arrive out of order.** The order stores when its current status happened
(`statusOccurredAt`). An event is handled like this:

| Event | Result |
|---|---|
| `eventId` already in the history | Ignored (delivered twice) |
| `occurredAt` before the order's `statusOccurredAt` | **Late:** recorded in the history with `late: true`; status unchanged; its tracking number and carrier fill in only what the order is missing |
| Same status as the order | Recorded; tracking number and carrier updated |
| Status ahead in the table, even skipping a step (`PENDING` → `DELIVERED`) | Status and `statusOccurredAt` change |
| Anything else (e.g. `SHIPPED` for a `CANCELLED` order) | Rejected to `order-status-changes.DLT` |

So when the courier's `DELIVERED` arrives before the warehouse's `SHIPPED`, the order becomes `DELIVERED`.
The `SHIPPED` that follows is older, so it can't roll the order back; it only adds its tracking number.
The order is saved with its `@Version`, so a change made in between (an admin, another event) makes the
save fail and the event is retried against the stored order.

An `eventId` already in the history is ignored, so redelivered messages are harmless. Unreadable
messages, unknown orders and rejected status changes go straight to `order-status-changes.DLT`; other
failures (e.g. MongoDB unavailable) are retried 3 times, 1 s apart, before going there.

## Design notes

- **Stock never goes negative and is never oversold.** Checkout decrements each book with an atomic
  conditional update (`stock >= qty`). If any line fails, decrements already applied are reverted
  and the cart is restored. This avoids multi-document transactions, which would need a replica set.
- **No duplicate orders.** The cart is claimed (cleared under an optimistic lock) before stock is
  reserved, so two simultaneous checkouts of the same cart can't both succeed.
- **Orders keep a snapshot** of each book's title, author and price, so later catalogue edits or
  deletions don't change order history. Deleting a book removes it from every cart.
- **Money** is `BigDecimal`, stored as `Decimal128`, so sorting and price-range filters are numeric.
- **Tokens are checked against the database on every request.** A deleted user or a role change
  takes effect immediately, and changing the password revokes earlier tokens.
