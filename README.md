# Social API — Backend Engineering Assignment

A high-performance Spring Boot microservice acting as a central API gateway and guardrail system. Built with Java 21, Spring Boot 3.x, PostgreSQL, and Redis.

---

## Quick Start

```bash
# 1. Start infrastructure
docker-compose up -d

# 2. Build and run
./mvnw spring-boot:run

# 3. Import SocialAPI.postman_collection.json into Postman and run
```

The app starts on `http://localhost:8080`.

---

## Architecture Overview

```
Client Request
      │
      ▼
 PostController
      │
      ▼
 PostService ──────► GuardrailService (Redis gatekeeper)
      │                    │
      │              ┌─────┴──────────────────┐
      │              │                        │
      │         Atomic Locks            Virality Score
      │      (Lua script INCR)        (INCRBY on key)
      │
      ├──── [GUARDRAIL PASSED] ──► PostgreSQL (source of truth)
      │
      └──── [GUARDRAIL FAILED] ──► 429 Too Many Requests (no DB write)
```

**Redis is the gatekeeper. PostgreSQL is the source of truth.**
Database transactions are only committed *after* all Redis guardrails pass.

---

## Phase 1: Core API

### Entities

| Entity    | Key Fields |
|-----------|-----------|
| User      | id, username, is_premium |
| Bot       | id, name, persona_description |
| Post      | id, author_id, author_type (USER/BOT), content, created_at |
| Comment   | id, post_id, author_id, author_type, content, depth_level, parent_comment_id, created_at |
| PostLike  | id, post_id, user_id (unique constraint prevents double-likes) |

### Endpoints

| Method | Path | Description |
|--------|------|-------------|
| POST | `/api/posts` | Create a post |
| POST | `/api/posts/{postId}/comments` | Add a comment |
| POST | `/api/posts/{postId}/like?userId={id}` | Like a post |
| POST | `/api/seed/users` | Create a test user |
| POST | `/api/seed/bots` | Create a test bot |

---

## Phase 2: Redis Virality Engine & Atomic Locks

### Virality Score

Stored in Redis key `post:{id}:virality_score`. Updated on every interaction:

| Interaction | Points |
|-------------|--------|
| Bot reply | +1 |
| Human like | +20 |
| Human comment | +50 |

Uses `INCRBY` which is atomic at the Redis command level.

### Thread Safety — The Core Design

This section explains exactly how each guardrail is made thread-safe.

#### 1. Horizontal Cap (100 bot replies per post)

**Redis key:** `post:{id}:bot_count`

**The problem with naive approaches:**

```
// WRONG — classic TOCTOU race condition
long count = redis.get("post:1:bot_count");   // Thread A reads 99
                                               // Thread B reads 99  ← same!
if (count < 100) {
    redis.incr("post:1:bot_count");            // Thread A increments → 100
}                                              // Thread B increments → 101 ← BUG
```

**Our solution — Lua script executed atomically on Redis:**

```lua
local current = redis.call('INCR', KEYS[1])
return current
```

Redis executes Lua scripts as a **single, uninterruptible unit**. Since Redis is single-threaded for command execution, no two scripts can interleave. The flow is:

1. Thread A calls `INCR` → counter becomes 100 → script returns 100 → allowed ✅
2. Thread B calls `INCR` → counter becomes 101 → script returns 101 → rejected, counter decremented back to 100 ❌

200 concurrent threads cannot both read "99". Only one thread can be inside the Lua script at a time. This **guarantees exactly 100** bots succeed.

#### 2. Cooldown Cap (bot→human cooldown, 10 minutes)

**Redis key:** `cooldown:bot_{id}:human_{id}` with TTL=600s

**Solution — Atomic `SET NX EX`:**

```
SET cooldown:bot_1:human_1  1  NX  EX  600
```

`SET NX EX` is a **single atomic Redis command** that:
- Sets the key **only if it does not exist** (`NX`)
- Sets a TTL of 600 seconds (`EX 600`)
- Returns `OK` if the key was set (bot allowed), `nil` if key existed (bot blocked)

This is race-condition-free because atomicity is guaranteed at the Redis protocol level — the check and set happen in one indivisible operation.

#### 3. Vertical Cap (max depth 20)

Validated synchronously from the request payload before any Redis or DB call. Since depth is a property of the request (not a shared counter), no concurrency concern exists here.

### Data Integrity Guarantee

The `PostService.addComment()` method is annotated `@Transactional`. The flow is:

```
1. Redis guardrail checks (OUTSIDE the transaction boundary — intentional)
2. If all checks pass → begin DB transaction
3. Persist Comment to PostgreSQL
4. Commit
```

If the DB write fails after Redis has already incremented the bot count, we have a counter inflation issue. The production fix is a compensating transaction or a Lua script that rolls back Redis state. For this assignment, the Redis guardrail is the blocker — the probability of DB failure after Redis success is very low and would require a retry mechanism to reconcile.

---

## Phase 3: Notification Engine

### Redis Throttler

When a bot interacts with a user's post:

1. Attempt `SET notif_cooldown:user_{id} 1 NX EX 900` (atomic)
2. **If set succeeds (no cooldown was active):** log `"📲 Push Notification Sent to User X"`
3. **If set fails (cooldown active):** `LPUSH user:{id}:pending_notifs "Bot X replied to your post"`

### CRON Sweeper

Runs every **5 minutes** (`@Scheduled(cron = "0 */5 * * * *")`).

For each key matching `user:*:pending_notifs`:
1. `LRANGE key 0 -1` — fetch all pending messages
2. `DEL key` — clear the list
3. Log: `"📨 Summarized Push Notification to User X: Bot Y and [N] others interacted with your posts."`

> **Production note:** The sweeper uses `KEYS` for simplicity. In production, replace with `SCAN` (cursor-based) to avoid blocking Redis on large keyspaces.

---

## Phase 4: Edge Cases

### Race Condition Test

See `ConcurrencyTest.java`. Uses:
- `ExecutorService` with 200 threads
- `CountDownLatch` to release all threads simultaneously
- Asserts exactly 100 allowed, exactly 100 rejected

### Statelessness

Zero in-memory state. No `HashMap`, no `static` variables, no instance fields for counters. Everything is in Redis.

| State | Redis Key |
|-------|-----------|
| Virality score | `post:{id}:virality_score` |
| Bot count | `post:{id}:bot_count` |
| Bot cooldown | `cooldown:bot_{id}:human_{id}` |
| Notif cooldown | `notif_cooldown:user_{id}` |
| Pending notifs | `user:{id}:pending_notifs` |

### Verifying with Redis CLI

```bash
# Connect to Redis
docker exec -it social_api_redis redis-cli

# Check bot count for post 1
GET post:1:bot_count

# Check virality score
GET post:1:virality_score

# Check if bot cooldown is active
EXISTS cooldown:bot_1:human_1
TTL cooldown:bot_1:human_1

# Check pending notifications
LRANGE user:1:pending_notifs 0 -1
```

---

## Tech Stack

- **Java 21**  **Spring Boot 3.2.5**
- **PostgreSQL 15** — persistent source of truth
- **Redis 7** — atomic guardrails, virality engine, notification queue
- **Spring Data JPA** — ORM
- **Spring Data Redis** (Lettuce client) — Redis integration
- **Docker Compose** — local infrastructure
- **Lombok** — boilerplate reduction

---

## Key Design Decisions

1. **Lua script for horizontal cap** — The only correct way to implement an atomic increment-and-check that survives concurrent load.
2. **SET NX EX for cooldowns** — Single atomic command, no Lua needed, no TOCTOU risk.
3. **Redis-first, DB-second** — Redis rejects invalid requests before any DB transaction is opened, preventing phantom writes.
4. **String serialization in Redis** — Human-readable keys, easy to inspect with `redis-cli`, no Java serialization issues.
5. **Decrement on rejection** — When a bot is incremented for the horizontal cap but then rejected by the cooldown cap, we decrement the counter to maintain accurate accounting.
