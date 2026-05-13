#!/bin/bash
# ============================================================
# Race Condition Stress Test for Horizontal Cap (100 bot limit)
# ============================================================
# Fires 200 concurrent bot comment requests to POST /api/posts/{POST_ID}/comments.
# Each request uses a unique botId (to avoid cooldown cap).
# Expected: exactly 100 × 200 OK, exactly 100 × 429 Too Many Requests.
# ============================================================

set -euo pipefail

BASE_URL="http://localhost:8080"
POST_ID=1
TOTAL_REQUESTS=200
RESULTS_FILE="/tmp/race_test_results.txt"

echo "============================================"
echo "  RACE CONDITION STRESS TEST"
echo "  Target: POST /api/posts/${POST_ID}/comments"
echo "  Total requests: ${TOTAL_REQUESTS}"
echo "  Expected: 100 × 200 OK, 100 × 429 Rejected"
echo "============================================"
echo ""

# Clear previous results
> "$RESULTS_FILE"

echo "[1/4] Flushing Redis and clearing test comments..."
export PATH="/usr/local/bin:/Applications/Docker.app/Contents/Resources/bin:$PATH"
docker exec grid-redis redis-cli FLUSHALL > /dev/null 2>&1
docker exec grid-postgres psql -U grid -d griddb -c "DELETE FROM comments WHERE post_id = ${POST_ID};" > /dev/null 2>&1
echo "       Done."
echo ""

echo "[2/4] Firing ${TOTAL_REQUESTS} concurrent requests..."
for i in $(seq 1 $TOTAL_REQUESTS); do
  curl -s -o /dev/null -w "%{http_code}\n" \
    -X POST "${BASE_URL}/api/posts/${POST_ID}/comments" \
    -H "Content-Type: application/json" \
    -d "{\"authorId\": $((i + 1000)), \"authorIsBot\": true, \"content\": \"Race test bot #$i\", \"depthLevel\": 1}" \
    >> "$RESULTS_FILE" &
done

# Wait for all background curl processes to finish
wait
echo "       All ${TOTAL_REQUESTS} requests completed."
echo ""

echo "[3/4] Analyzing HTTP responses..."
TOTAL_200=$(grep -c "200" "$RESULTS_FILE" || echo "0")
TOTAL_429=$(grep -c "429" "$RESULTS_FILE" || echo "0")
TOTAL_OTHER=$(grep -cvE "200|429" "$RESULTS_FILE" || echo "0")

echo "       ┌──────────────────────────────────┐"
echo "       │  HTTP 200 (OK):          ${TOTAL_200}"
echo "       │  HTTP 429 (Rejected):    ${TOTAL_429}"
echo "       │  Other:                  ${TOTAL_OTHER}"
echo "       └──────────────────────────────────┘"
echo ""

echo "[4/4] Verifying Postgres comment count..."
PG_COUNT=$(docker exec grid-postgres psql -U grid -d griddb -t -c "SELECT COUNT(*) FROM comments WHERE post_id = ${POST_ID} AND author_is_bot = true;" | tr -d ' ')
REDIS_BOT_COUNT=$(docker exec grid-redis redis-cli GET "post:${POST_ID}:bot_count" | tr -d ' ')

echo "       ┌──────────────────────────────────┐"
echo "       │  Postgres bot comments:  ${PG_COUNT}"
echo "       │  Redis bot_count:        ${REDIS_BOT_COUNT}"
echo "       └──────────────────────────────────┘"
echo ""

echo "============================================"
if [ "$TOTAL_200" = "100" ] && [ "$TOTAL_429" = "100" ] && [ "$PG_COUNT" = "100" ]; then
  echo "  ✅ TEST PASSED — Race condition protection verified!"
  echo "  Exactly 100 comments persisted, 100 rejected."
else
  echo "  ⚠️  TEST RESULT — Review required"
  echo "  Expected: 200=100, 429=100, PG=100"
  echo "  Got:      200=${TOTAL_200}, 429=${TOTAL_429}, PG=${PG_COUNT}"
fi
echo "============================================"

# Cleanup
rm -f "$RESULTS_FILE"
