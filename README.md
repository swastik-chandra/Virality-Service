# Grid Service — Spring Boot Microservice

A Spring Boot microservice that manages posts, comments, and bot interactions with **Redis-backed atomic guardrails** for thread-safe rate limiting, a **virality scoring engine**, and a **batched notification system**.

---

## Prerequisites

| Tool       | Version  | Notes                        |
|------------|----------|------------------------------|
| Java       | 17+      | OpenJDK or Corretto          |
| Maven      | 3.9+     | For building and running     |
| Docker     | 24+      | Docker Desktop recommended   |

---

## How to Run

### 1. Start Infrastructure (Postgres + Redis)

```bash
docker compose up -d
```

This starts:
- **PostgreSQL 16** on port `5434` (db: `griddb`, user: `grid`, pass: `grid123`)
- **Redis 7** on port `6379`

Wait for both containers to be healthy:
```bash
docker inspect --format='{{.State.Health.Status}}' grid-postgres
docker inspect --format='{{.State.Health.Status}}' grid-redis
```

### 2. Start the Application

```bash
mvn clean spring-boot:run
```

The app starts on **http://localhost:8080**. On first startup, the `DataSeeder` inserts:
- 2 Users (alice — premium, bob — non-premium)
- 2 Bots (BotAlpha, BotBeta)
- 1 sample Post by alice

### 3. Run the Race Condition Test

```bash
chmod +x scripts/race_test.sh
./scripts/race_test.sh
```

---

## API Endpoints

| Method | Endpoint                          | Description                        | Guardrails       |
|--------|-----------------------------------|------------------------------------|------------------|
| POST   | `/api/posts`                      | Create a new post                  | None             |
| POST   | `/api/posts/{postId}/comments`    | Add a comment (human or bot)       | 3 caps (bot only)|
| POST   | `/api/posts/{postId}/like`        | Like a post                        | None             |

### Request/Response Format

All responses use the `ApiResponse<T>` wrapper:

```json
{
  "success": true,
  "message": "Post created successfully",
  "data": { ... }
}
```

### Example: Create Post

```bash
curl -X POST http://localhost:8080/api/posts \
  -H "Content-Type: application/json" \
  -d '{"authorId": 1, "authorIsBot": false, "content": "Hello world!"}'
```

### Example: Add Bot Comment

```bash
curl -X POST http://localhost:8080/api/posts/1/comments \
  -H "Content-Type: application/json" \
  -d '{"authorId": 1, "authorIsBot": true, "content": "Great post!", "depthLevel": 1}'
```

### Example: Like Post

```bash
curl -X POST http://localhost:8080/api/posts/1/like
```

---

## Redis Guardrails (Bot Comments Only)

Three atomic guardrails protect against bot spam. All checks run **before** the comment is persisted to Postgres.

### 1. Horizontal Cap — Max 100 Bot Comments Per Post

**Redis Key:** `post:{postId}:bot_count`

**How it works:**
- On each bot comment attempt, the service calls `INCR post:{id}:bot_count`.
- `INCR` is an **atomic** Redis command — it increments and returns the new value in a single operation.
- If the returned value exceeds 100, the service immediately calls `DECR` to roll back the count and returns HTTP 429.
- If the value is ≤ 100, the comment proceeds to Postgres.

**Why GET-then-SET would fail:**
A naive approach would be:
```
count = GET post:1:bot_count     // Thread A reads 99
if count < 100:                  // Thread A checks: 99 < 100 ✅
    SET post:1:bot_count count+1 // Thread A sets to 100
```
In a concurrent scenario, **Thread B** could also read 99 between Thread A's GET and SET, causing both threads to pass the check and write comments 100 and 101 — **violating the cap**.

**Why INCR + rollback is correct:**
```
newCount = INCR post:1:bot_count  // Atomic: read + increment + return
if newCount > 100:                // Only ONE thread can get 101
    DECR post:1:bot_count         // Roll back immediately
    return 429
// else: proceed with comment
```
Because `INCR` is **atomic in Redis** (single-threaded execution model), no two threads can ever read the same value. Each thread gets a unique incremented value, making the cap **exactly** 100 — verified under 200 concurrent requests.

### 2. Vertical Cap — Max Depth Level 20

**Validation only** — no Redis call. If `depthLevel > 20` in the request body, the comment is rejected immediately with HTTP 429.

### 3. Cooldown Cap — 10-Minute Bot-Human Cooldown

**Redis Key:** `cooldown:bot_{botId}:human_{humanId}`

Uses `SET NX EX` (Redis `setIfAbsent` with TTL):
- If the key does **not** exist → set it with TTL=600s → allow the comment
- If the key **does** exist → reject with HTTP 429

This is atomic because `SET NX EX` is a single Redis command.

---

## Virality Scoring Engine

**Redis Key:** `post:{postId}:virality_score`

Each interaction type contributes a different weight:

| Interaction    | Weight | Redis Operation      |
|----------------|--------|----------------------|
| BOT_REPLY      | +1     | `INCRBY key 1`       |
| HUMAN_LIKE     | +20    | `INCRBY key 20`      |
| HUMAN_COMMENT  | +50    | `INCRBY key 50`      |

Check a post's virality: `redis-cli GET post:1:virality_score`

---

## Notification System

### Throttled Push Notifications

- **First** bot interaction on a user's post within 15 minutes → **immediate** push notification (logged to console).
- **Subsequent** interactions within the cooldown → **batched** into a Redis list (`user:{id}:pending_notifs`).

### CRON Sweeper (Every 5 Minutes)

A scheduled task scans for all `user:*:pending_notifs` keys, summarizes them, and drains the lists:
- 1 pending: `"Bot BotAlpha replied to your post"`
- 3 pending: `"BotAlpha and 2 others interacted with your posts."`

---

## Project Structure

```
src/main/java/com/grid/
├── GridServiceApplication.java        # Main entry point (@EnableScheduling)
├── config/
│   ├── RedisConfig.java               # StringRedisTemplate bean
│   └── RedisKeyConstants.java         # All Redis key patterns
├── controller/
│   └── PostController.java            # REST endpoints
├── dto/
│   ├── ApiResponse.java               # Generic response wrapper
│   ├── CreatePostRequest.java         # Post creation DTO
│   └── CreateCommentRequest.java      # Comment creation DTO
├── entity/
│   ├── User.java                      # User entity → users table
│   ├── Bot.java                       # Bot entity → bots table
│   ├── Post.java                      # Post entity → posts table
│   └── Comment.java                   # Comment entity → comments table
├── exception/
│   ├── GlobalExceptionHandler.java    # 400, 404, 429, 500 handlers
│   ├── ResourceNotFoundException.java # 404 exception
│   └── TooManyRequestsException.java  # 429 exception
├── repository/
│   ├── UserRepository.java
│   ├── BotRepository.java
│   ├── PostRepository.java
│   └── CommentRepository.java
├── scheduler/
│   └── NotificationScheduler.java     # CRON sweeper (5-min interval)
├── seeder/
│   └── DataSeeder.java                # Startup data seeder
└── service/
    ├── GuardrailService.java          # 3 atomic Redis guardrails
    ├── NotificationService.java       # Throttled notifications
    ├── PostService.java               # Core business logic
    └── ViralityService.java           # Virality score engine
```

---

## Known Limitations

1. **`redis.keys()` scan**: The CRON sweeper uses `KEYS user:*:pending_notifs` which is O(N) on all Redis keys. In production with large datasets, replace with `SCAN` for non-blocking iteration.
2. **No authentication**: Endpoints are open. In production, add Spring Security with JWT.
3. **No pagination**: Post/comment listing endpoints are not implemented in this phase.
4. **Horizontal cap rollback window**: Between `INCR` returning >100 and `DECR` executing, other threads may see a temporarily inflated count. This is harmless — those threads will also `DECR` and reject. The final count is always correct.
5. **Single Redis instance**: No Redis Sentinel/Cluster. For HA, configure Redis replication.
