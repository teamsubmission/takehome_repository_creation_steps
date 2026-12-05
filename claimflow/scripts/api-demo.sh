#!/usr/bin/env bash
# =====================================================================================
#  ClaimFlow API demo: walks one claim through its whole life, printing every
#  request (INPUT) and response (OUTPUT) so you can see exactly what the API does.
#
#  Prerequisites: the stack is running (`docker compose up -d`), plus curl and jq.
#  Run it:        ./scripts/api-demo.sh            (or: make demo)
#
#  The story (same as the README demo script):
#    1. Claimant Tan Wei Ming reports a motor accident        -> claim is SUBMITTED
#    2. Handler Daniel Ong picks it up                        -> UNDER_REVIEW
#    3. Handler Farah Ismail tries to pick it up too          -> 409 Conflict (already taken)
#    4. Daniel asks the claimant a question                   -> AWAITING_INFORMATION
#    5. Tan answers                                           -> back to UNDER_REVIEW
#    6. Daniel raises the reserve (money set aside)           -> reserve 5,200
#    7. Daniel tries to approve more than the policy covers   -> 422 business rule
#    8. Daniel approves 5,000                                 -> APPROVED
#    9. Daniel settles (pays)                                 -> SETTLED
#   10. Tan tries to claim on a LAPSED policy                 -> 422 POLICY_NOT_ACTIVE
#   11. Tan's notification feed and the manager's exposure dashboard
# =====================================================================================
set -euo pipefail

API="${API:-http://localhost:8080/api/v1}"

# --- tiny helpers -------------------------------------------------------------------

# Pretty section header.
step() { printf '\n\033[1;36m━━━ %s ━━━\033[0m\n' "$*"; }

# call METHOD PATH TOKEN [JSON_BODY] [EXTRA_CURL_ARGS...]
# Prints the request and the response (status + JSON body) and leaves the body in $BODY.
call() {
  local method=$1 path=$2 token=$3 body=${4:-}
  shift 4 || shift $#
  printf '\033[1;33m▶ INPUT \033[0m %s %s\n' "$method" "$path"
  [[ -n $body ]] && echo "$body" | jq .
  local args=(-s -w '\n%{http_code}' -X "$method" "$API$path" -H "Authorization: Bearer $token")
  [[ -n $body ]] && args+=(-H 'Content-Type: application/json' -d "$body")
  local out; out=$(curl "${args[@]}" "$@")
  STATUS=$(tail -n1 <<<"$out")
  BODY=$(sed '$d' <<<"$out")
  printf '\033[1;32m◀ OUTPUT\033[0m HTTP %s\n' "$STATUS"
  # Long responses (lists) are trimmed so the demo stays readable.
  [[ -n $BODY ]] && echo "$BODY" | jq "${JQ_VIEW:-.}"
  JQ_VIEW=.
}

# Log in as a seeded demo user by name; prints the JWT access token.
# (Dev-only endpoint. In production a real identity provider issues tokens.)
token_for() {
  local id
  id=$(curl -s "$API/dev/users" | jq -r --arg n "$1" '.[] | select(.name==$n) | .id')
  curl -s -X POST "$API/dev/token" -H 'Content-Type: application/json' -d "{\"userId\":\"$id\"}" | jq -r .accessToken
}

# --- 0. log in ----------------------------------------------------------------------
step "0. Sign in as three demo users (claimant, two handlers, manager)"
TAN=$(token_for "Tan Wei Ming");   echo "Tan Wei Ming   (CLAIMANT, SG) ✔"
DANIEL=$(token_for "Daniel Ong");  echo "Daniel Ong     (HANDLER,  SG) ✔"
FARAH=$(token_for "Farah Ismail"); echo "Farah Ismail   (HANDLER,  SG) ✔"
GRACE=$(token_for "Grace Teo");    echo "Grace Teo      (MANAGER,  SG) ✔"

step "Tan's policies (a claimant only ever sees their own)"
JQ_VIEW='[.[] | {policyNumber, product, status, sumInsured, excess}]' call GET /policies/mine "$TAN"
POLICY=$(echo "$BODY" | jq -r '[.[] | select(.status=="ACTIVE" and .product=="MOTOR")][0].policyNumber')

# --- 1. submit ----------------------------------------------------------------------
step "1. Tan reports a motor accident"
call POST /claims "$TAN" "{
  \"policyNumber\": \"$POLICY\",
  \"type\": \"MOTOR\",
  \"incidentDate\": \"$(date -v-2d +%F 2>/dev/null || date -d '2 days ago' +%F)\",
  \"description\": \"Rear-ended at a traffic light on Orchard Road; rear bumper and boot damaged.\",
  \"location\": \"Orchard Road, Singapore\",
  \"estimatedLoss\": 4500
}" -H "Idempotency-Key: demo-$(date +%s)"
CLAIM=$(echo "$BODY" | jq -r .id)

# --- 2/3. pick up + concurrent pick up -----------------------------------------------
step "2. Daniel picks the claim up"
JQ_VIEW='{claimNumber, status, assignedHandlerId, allowedActions}' call POST "/claims/$CLAIM/assignment" "$DANIEL"

step "3. Farah tries to pick up the same claim (expected: 409 Conflict)"
call POST "/claims/$CLAIM/assignment" "$FARAH"

# --- 4/5. information request round-trip ----------------------------------------------
step "4. Daniel asks Tan for more information"
call POST "/claims/$CLAIM/information-requests" "$DANIEL" \
  '{"question": "Please send the police report number and photos of the damage."}'
REQUEST=$(echo "$BODY" | jq -r .id)

step "5. Tan answers the question"
JQ_VIEW='{claimNumber, status, informationRequests}' call POST \
  "/claims/$CLAIM/information-requests/$REQUEST/response" "$TAN" \
  '{"response": "Police report SPF-2026-118833. Photos emailed to the claims inbox."}'

# --- 6. reserve -----------------------------------------------------------------------
step "6. Daniel raises the reserve after the workshop quote"
JQ_VIEW='{status, reserve}' call PUT "/claims/$CLAIM/reserve" "$DANIEL" \
  '{"amount": 5200, "reason": "Workshop quote received"}'

# --- 7/8. decision --------------------------------------------------------------------
step "7. Daniel tries to approve 100,000 (more than sum insured minus excess: expected 422)"
call POST "/claims/$CLAIM/decision" "$DANIEL" '{"outcome": "APPROVED", "amount": 100000}'

step "8. Daniel approves 5,000"
JQ_VIEW='{status, decision, reserve, allowedActions}' call POST "/claims/$CLAIM/decision" "$DANIEL" \
  '{"outcome": "APPROVED", "amount": 5000, "notes": "Liability clear, quote reasonable."}'

# --- 9. settle ------------------------------------------------------------------------
step "9. Daniel settles (pays) the claim"
JQ_VIEW='{status, reserve, allowedActions}' call POST "/claims/$CLAIM/settlement" "$DANIEL" \
  '{"paymentReference": "PAY-DEMO-0001"}'

step "Full audit trail as Tan sees it"
JQ_VIEW='{claimNumber, status, timeline: [.timeline[] | {at: .occurredAt, from: .fromStatus, to: .toStatus, reason}]}' \
  call GET "/claims/$CLAIM" "$TAN"

# --- 10. lapsed policy ----------------------------------------------------------------
step "10. Tan claims on a LAPSED policy (expected: 422 POLICY_NOT_ACTIVE)"
call POST /claims "$TAN" '{
  "policyNumber": "SG-MTR-0901", "type": "MOTOR", "incidentDate": "2026-11-01",
  "description": "Side mirror broken in a car park.", "location": "Tampines, Singapore",
  "estimatedLoss": 300 }' -H "Idempotency-Key: demo-lapsed-$(date +%s)"

# --- 11. async read side ----------------------------------------------------------------
step "11. Async side: notifications and the manager dashboard (updated via Kafka)"
sleep 2   # events travel outbox -> Kafka -> consumers; give them a moment
JQ_VIEW='(if type=="array" then . else .items end) | .[:4]' call GET /notifications/mine "$TAN"
JQ_VIEW='.' call GET /exposure "$GRACE"

step "Done. Claim $CLAIM went SUBMITTED -> UNDER_REVIEW -> AWAITING_INFORMATION -> UNDER_REVIEW -> APPROVED -> SETTLED"
