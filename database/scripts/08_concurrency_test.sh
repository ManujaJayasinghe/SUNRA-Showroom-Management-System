#!/usr/bin/env bash
# =====================================================================
# SUNRA Showroom Management System - Part 8 concurrency test
# File: database/scripts/08_concurrency_test.sh
#
# Creates N test sales, then calls sp_generate_invoice for all of them AT
# THE SAME TIME from N separate MySQL connections. Passes when the N
# invoice numbers are all different and consecutive (no repeat, no skip).
#
#   bash database/scripts/08_concurrency_test.sh          # N = 20
#   bash database/scripts/08_concurrency_test.sh 50
#
# By default it talks to the Docker container. To use another server:
#   MYSQL_CMD="mysql -h127.0.0.1 -P3307 -uroot" bash database/scripts/08_concurrency_test.sh
#
# Development databases only: it adds N sales (SL-CONC-...) and N invoices,
# and does not change inventory. Reset with docker compose down -v.
# =====================================================================
set -euo pipefail

N="${1:-20}"
MYSQL_CMD="${MYSQL_CMD:-docker exec -i sunra-mysql mysql -uroot -proot}"
DB="${DB:-sunra_db}"
RUN_ID="$(date +%H%M%S)"

sql() { $MYSQL_CMD -N -B "$DB" 2>/dev/null; }

echo "Creating $N test sales (run $RUN_ID)..."
{
  echo "SET @u = (SELECT user_id FROM app_user WHERE username = 'sales1');"
  for i in $(seq 1 "$N"); do
    no=$(printf 'SL-CONC-%s-%03d' "$RUN_ID" "$i")
    echo "INSERT INTO sale (sale_no, customer_id, subtotal, discount_amount, total_amount, created_by)
          VALUES ('$no', 1 + ($i % 3), 165000, 0, 165000, @u);
          INSERT INTO sale_item (sale_id, product_id, quantity, unit_price) VALUES (LAST_INSERT_ID(), 4, 1, 165000);"
  done
} | sql

SALE_IDS=$(echo "SELECT sale_id FROM sale WHERE sale_no LIKE 'SL-CONC-$RUN_ID-%' ORDER BY sale_id;" | sql)
BEFORE=$(echo "SELECT COALESCE(MAX(last_number), 0) FROM invoice_sequence WHERE seq_year = YEAR(NOW());" | sql)

echo "Calling sp_generate_invoice for $N sales in parallel..."
pids=()
for id in $SALE_IDS; do
  echo "CALL sp_generate_invoice($id, @i, @n, @c); SELECT @n;" | sql > /dev/null &
  pids+=("$!")
done
fail=0
for p in "${pids[@]}"; do wait "$p" || fail=$((fail + 1)); done

AFTER=$(echo "SELECT last_number FROM invoice_sequence WHERE seq_year = YEAR(NOW());" | sql)

echo "SELECT i.invoice_no FROM invoice i JOIN sale s ON s.sale_id = i.sale_id
      WHERE s.sale_no LIKE 'SL-CONC-$RUN_ID-%' ORDER BY i.invoice_no;" | sql > /tmp/sunra_conc_$$.txt

COUNT=$(wc -l < /tmp/sunra_conc_$$.txt | tr -d ' ')
DISTINCT=$(sort -u /tmp/sunra_conc_$$.txt | wc -l | tr -d ' ')
FIRST=$(head -1 /tmp/sunra_conc_$$.txt)
LAST=$(tail -1 /tmp/sunra_conc_$$.txt)
FIRST_N=$((10#${FIRST##*-}))
LAST_N=$((10#${LAST##*-}))
rm -f /tmp/sunra_conc_$$.txt

echo
echo "Failed calls      : $fail"
echo "Invoices created  : $COUNT (expected $N)"
echo "Distinct numbers  : $DISTINCT (expected $N)"
echo "Range             : $FIRST .. $LAST"
echo "Counter           : $BEFORE -> $AFTER (expected $((BEFORE + N)))"

if [[ $fail -eq 0 && $COUNT -eq $N && $DISTINCT -eq $N \
      && $((LAST_N - FIRST_N + 1)) -eq $N && $AFTER -eq $((BEFORE + N)) && $FIRST_N -eq $((BEFORE + 1)) ]]; then
  echo "PASS: $N concurrent invoices got unique, consecutive numbers (no repeats, no gaps)"
else
  echo "FAIL"
  exit 1
fi
