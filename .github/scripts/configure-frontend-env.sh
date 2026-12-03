#!/usr/bin/env bash
# Source from the deployment step so the normalized values reach docker's env file.
configure_horsetrack_frontend_env() {
  local frontend_origin='https://horsetrack-swp391.vercel.app'
  local existing_origins="${CORS_ALLOWED_ORIGINS:-http://localhost:5173}"

  local origin
  for origin in 'https://horsetrack-b3w.vercel.app' "$frontend_origin"; do
    if [[ ",${existing_origins//[[:space:]]/}," != *",${origin},"* ]]; then
      existing_origins="${existing_origins},${origin}"
    fi
  done
  CORS_ALLOWED_ORIGINS="$existing_origins"
  VNPAY_FRONTEND_RESULT_URL="${frontend_origin}/owner/invoices"

  local variable value suffix
  for variable in STAFF_CONFIRM_URL STAFF_LOGIN_URL; do
    value="${!variable:-}"
    if [[ -z "$value" ]]; then
      if [[ "$variable" == STAFF_CONFIRM_URL ]]; then
        value="${frontend_origin}/confirm-account"
      else
        value="${frontend_origin}/login"
      fi
    fi
    if [[ "$value" =~ ^https?://[^/?#]+(.*)$ ]]; then
      suffix="${BASH_REMATCH[1]}"
      printf -v "$variable" '%s%s' "$frontend_origin" "$suffix"
    else
      printf 'Invalid URL in %s; deployment stopped.\n' "$variable" >&2
      return 1
    fi
  done

  if [[ "${VNPAY_RETURN_URL:-}" =~ ^https?://[^/?#]+\.vercel\.app([/?#].*)?$ ]]; then
    VNPAY_RETURN_URL="${frontend_origin}${BASH_REMATCH[1]}"
  fi
  export CORS_ALLOWED_ORIGINS VNPAY_FRONTEND_RESULT_URL STAFF_CONFIRM_URL STAFF_LOGIN_URL
  if [[ -n "${VNPAY_RETURN_URL:-}" ]]; then export VNPAY_RETURN_URL; fi
}

configure_horsetrack_frontend_env
