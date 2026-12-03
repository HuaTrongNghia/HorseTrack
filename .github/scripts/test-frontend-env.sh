#!/usr/bin/env bash
set -euo pipefail
script_directory="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

(
  export CORS_ALLOWED_ORIGINS='http://localhost:5173,https://horse-track-fe.vercel.app'
  export STAFF_CONFIRM_URL='https://horse-track-fe.vercel.app/confirm-account?source=staff'
  export STAFF_LOGIN_URL='https://horse-track-fe.vercel.app/login?confirmed=true'
  export VNPAY_RETURN_URL='http://103.245.237.252:8080/api/v1/payments/vnpay/return'
  source "$script_directory/configure-frontend-env.sh"
  [[ "$CORS_ALLOWED_ORIGINS" == 'http://localhost:5173,https://horse-track-fe.vercel.app,https://horsetrack-b3w.vercel.app,https://horsetrack-swp391.vercel.app' ]]
  [[ "$STAFF_CONFIRM_URL" == 'https://horsetrack-swp391.vercel.app/confirm-account?source=staff' ]]
  [[ "$STAFF_LOGIN_URL" == 'https://horsetrack-swp391.vercel.app/login?confirmed=true' ]]
  [[ "$VNPAY_FRONTEND_RESULT_URL" == 'https://horsetrack-swp391.vercel.app/owner/invoices' ]]
  [[ "$VNPAY_RETURN_URL" == 'http://103.245.237.252:8080/api/v1/payments/vnpay/return' ]]
  source "$script_directory/configure-frontend-env.sh"
  [[ "$CORS_ALLOWED_ORIGINS" == 'http://localhost:5173,https://horse-track-fe.vercel.app,https://horsetrack-b3w.vercel.app,https://horsetrack-swp391.vercel.app' ]]
)
(
  unset CORS_ALLOWED_ORIGINS STAFF_CONFIRM_URL STAFF_LOGIN_URL
  export VNPAY_RETURN_URL='https://horse-track-fe.vercel.app/api/v1/payments/vnpay/return?via=frontend'
  source "$script_directory/configure-frontend-env.sh"
  [[ "$CORS_ALLOWED_ORIGINS" == 'http://localhost:5173,https://horsetrack-b3w.vercel.app,https://horsetrack-swp391.vercel.app' ]]
  [[ "$STAFF_CONFIRM_URL" == 'https://horsetrack-swp391.vercel.app/confirm-account' ]]
  [[ "$STAFF_LOGIN_URL" == 'https://horsetrack-swp391.vercel.app/login' ]]
  [[ "$VNPAY_RETURN_URL" == 'https://horsetrack-swp391.vercel.app/api/v1/payments/vnpay/return?via=frontend' ]]
)
(
  export STAFF_CONFIRM_URL='not-a-url'
  if source "$script_directory/configure-frontend-env.sh" 2>/dev/null; then
    printf 'Expected invalid staff URL to stop deployment.\n' >&2
    exit 1
  fi
)
printf 'Frontend deployment configuration checks passed.\n'
