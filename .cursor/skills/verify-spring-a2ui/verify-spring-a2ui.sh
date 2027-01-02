#!/usr/bin/env bash
# Launch, check, and stop one keyless showcase (and optional Vite demo) for verification.
# Evidence under /tmp/verify-spring-a2ui/evidence is never deleted.
set -euo pipefail

PORT=5001
FE_PORT=3000
BASE_URL="http://127.0.0.1:${PORT}"
FE_URL="http://127.0.0.1:${FE_PORT}"
ROOT_STATE=/tmp/verify-spring-a2ui
RUN_DIR="${ROOT_STATE}/run"
EVIDENCE_DIR="${ROOT_STATE}/evidence"
PID_FILE="${RUN_DIR}/pid"
LOG_FILE="${RUN_DIR}/log"
FE_PID_FILE="${RUN_DIR}/fe.pid"
FE_LOG_FILE="${RUN_DIR}/fe.log"
READY_TIMEOUT_SECONDS=300
FE_READY_TIMEOUT_SECONDS=60

SCRIPT_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO_ROOT=$(cd "${SCRIPT_DIR}/../../.." && pwd)
FE_DIR="${REPO_ROOT}/apps/fe-a2ui-demo"

usage() {
  echo "usage: verify-spring-a2ui.sh launch|launch-fe|doctor|cleanup|paths" >&2
  exit 2
}

require_repo() {
  if [[ ! -f "${REPO_ROOT}/pom.xml" || ! -d "${REPO_ROOT}/apps/be-transform-showcase" ]]; then
    echo "error: ${REPO_ROOT} is not the spring-a2ui checkout" >&2
    exit 1
  fi
  if ! command -v mvn >/dev/null 2>&1; then
    echo "error: mvn is not on PATH (JDK 21 and Maven are required)" >&2
    exit 1
  fi
}

revision() {
  awk -F'[<>]' '/<revision>/{print $3; exit}' "${REPO_ROOT}/pom.xml"
}

ensure_dirs() {
  mkdir -p "${RUN_DIR}" "${EVIDENCE_DIR}"
}

process_alive() {
  local pid=$1
  [[ -n "${pid}" ]] && kill -0 "${pid}" 2>/dev/null
}

# Prints the pid and every descendant, one per line.
tree_pids() {
  local pid=$1
  local child
  echo "${pid}"
  for child in $(pgrep -P "${pid}" 2>/dev/null || true); do
    tree_pids "${child}"
  done
}

pid_in_tree() {
  local needle=$1
  local root=$2
  local pid
  while read -r pid; do
    if [[ "${pid}" == "${needle}" ]]; then
      return 0
    fi
  done < <(tree_pids "${root}")
  return 1
}

# Listening pids for a TCP port, from /proc/net/tcp and socket inodes we can read.
port_listener_pids() {
  local port=$1
  local hex inode pid fd target
  hex=$(printf '%04X' "${port}")
  local -a inodes=()
  while read -r inode; do
    [[ -n "${inode}" ]] && inodes+=("${inode}")
  done < <(awk -v suf=":${hex}" '
    $1 == "sl" { next }
    $4 == "0A" && substr($2, length($2) - length(suf) + 1) == suf { print $10 }
  ' /proc/net/tcp /proc/net/tcp6)
  if [[ ${#inodes[@]} -eq 0 ]]; then
    return 0
  fi
  shopt -s nullglob
  for pid_dir in /proc/[0-9]*; do
    pid=$(basename "${pid_dir}")
    for fd in "${pid_dir}/fd/"*; do
      target=$(readlink "${fd}" 2>/dev/null || true)
      for inode in "${inodes[@]}"; do
        if [[ "${target}" == "socket:[${inode}]" ]]; then
          echo "${pid}"
        fi
      done
    done
  done | sort -u
  shopt -u nullglob
}

read_pid_file() {
  local file=$1
  if [[ -f "${file}" ]]; then
    tr -d '[:space:]' < "${file}"
  fi
}

read_pid() {
  read_pid_file "${PID_FILE}"
}

kill_tree() {
  local root=$1
  local signal=$2
  local pid
  while read -r pid; do
    kill "-${signal}" "${pid}" 2>/dev/null || true
  done < <(tree_pids "${root}" | sort -nr)
}

stop_recorded() {
  local pid=$1
  if [[ -n "${pid}" ]] && process_alive "${pid}"; then
    kill_tree "${pid}" TERM
    local i
    for i in $(seq 1 20); do
      if ! process_alive "${pid}"; then
        break
      fi
      sleep 0.5
    done
    if process_alive "${pid}"; then
      kill_tree "${pid}" KILL
      sleep 0.5
    fi
  fi
}

cmd_paths() {
  echo "repo=${REPO_ROOT}"
  echo "url=${BASE_URL}"
  echo "fe=${FE_URL}"
  echo "run=${RUN_DIR}"
  echo "evidence=${EVIDENCE_DIR}"
  echo "log=${LOG_FILE}"
  echo "pidfile=${PID_FILE}"
  echo "feLog=${FE_LOG_FILE}"
  echo "fePidfile=${FE_PID_FILE}"
}

cmd_cleanup() {
  stop_recorded "$(read_pid_file "${FE_PID_FILE}" || true)"
  stop_recorded "$(read_pid || true)"
  rm -rf "${RUN_DIR}"
  echo "cleanup: stopped the processes this skill started and removed ${RUN_DIR}"
  echo "cleanup: evidence kept at ${EVIDENCE_DIR}"
}

wait_ready() {
  local deadline=$((SECONDS + READY_TIMEOUT_SECONDS))
  while (( SECONDS < deadline )); do
    if [[ -f "${LOG_FILE}" ]] && grep -q 'Started A2UiShowcaseApplication' "${LOG_FILE}"; then
      if curl -fsS --max-time 2 "${BASE_URL}/health" 2>/dev/null | grep -q '"status":"healthy"'; then
        return 0
      fi
    fi
    local pid
    pid=$(read_pid || true)
    if [[ -z "${pid}" ]] || ! process_alive "${pid}"; then
      echo "error: showcase process exited before it was ready" >&2
      return 1
    fi
    sleep 2
  done
  echo "error: showcase was not ready within ${READY_TIMEOUT_SECONDS}s" >&2
  return 1
}

wait_fe_ready() {
  local deadline=$((SECONDS + FE_READY_TIMEOUT_SECONDS))
  while (( SECONDS < deadline )); do
    if curl -fsS --max-time 2 "${FE_URL}/" >/dev/null 2>&1; then
      return 0
    fi
    local pid
    pid=$(read_pid_file "${FE_PID_FILE}" || true)
    if [[ -z "${pid}" ]] || ! process_alive "${pid}"; then
      echo "error: Vite demo process exited before it was ready" >&2
      return 1
    fi
    sleep 1
  done
  echo "error: Vite demo was not ready within ${FE_READY_TIMEOUT_SECONDS}s" >&2
  return 1
}

showcase_jar() {
  local jar
  local -a jars=()
  shopt -s nullglob
  for jar in "${REPO_ROOT}/apps/be-transform-showcase/target/"a2ui-showcase-host-*.jar; do
    jars+=("${jar}")
  done
  shopt -u nullglob
  if [[ ${#jars[@]} -ne 1 ]]; then
    echo "error: expected one showcase jar, found ${#jars[@]}" >&2
    exit 1
  fi
  if ! python3 -c 'import sys, zipfile; z=zipfile.ZipFile(sys.argv[1]); sys.exit(0 if b"Spring-Boot-Version" in z.read("META-INF/MANIFEST.MF") else 1)' "${jars[0]}"; then
    echo "error: ${jars[0]} is not a Spring Boot jar" >&2
    exit 1
  fi
  echo "${jars[0]}"
}

refuse_if_port_busy() {
  local port=$1
  local listeners
  listeners=$(port_listener_pids "${port}" || true)
  if [[ -n "${listeners}" ]]; then
    echo "error: port ${port} is already in use by pid(s): $(echo ${listeners} | tr '\n' ' ')" >&2
    echo "error: this skill does not stop a process it did not start" >&2
    exit 1
  fi
}

cmd_launch() {
  require_repo
  ensure_dirs
  local existing
  existing=$(read_pid || true)
  if [[ -n "${existing}" ]] && process_alive "${existing}"; then
    echo "launch: already running pid ${existing}"
    cmd_doctor
    return 0
  fi
  refuse_if_port_busy "${PORT}"
  echo "launch: packaging the showcase from this checkout"
  # -am builds the library modules in this reactor. They are not installed
  # for a fresh tree, and spring-boot:run on that same reactor would try to
  # start the library modules. Package, then start the one Boot jar.
  (cd "${REPO_ROOT}" && mvn -pl apps/be-transform-showcase -am package -DskipTests -B -ntp)
  local jar
  jar=$(showcase_jar)
  : > "${LOG_FILE}"
  # Drop provider credentials so this process cannot call a provider.
  nohup env -u OPENAI_API_KEY -u GROQ_API_KEY -u OPENAI_BASE_URL \
    java -jar "${jar}" --spring.profiles.active=keyless \
    >> "${LOG_FILE}" 2>&1 &
  echo $! > "${PID_FILE}"
  if ! wait_ready; then
    echo "---- last log lines ----" >&2
    tail -n 60 "${LOG_FILE}" >&2 || true
    local failed_pid
    failed_pid=$(read_pid || true)
    if [[ -n "${failed_pid}" ]]; then
      kill_tree "${failed_pid}" TERM || true
      sleep 1
      kill_tree "${failed_pid}" KILL || true
    fi
    cp -f "${LOG_FILE}" "${EVIDENCE_DIR}/launch-failure.log" 2>/dev/null || true
    rm -rf "${RUN_DIR}"
    exit 1
  fi
  echo "launch: ready ${BASE_URL} pid $(read_pid)"
  echo "launch: log ${LOG_FILE}"
}

cmd_launch_fe() {
  require_repo
  ensure_dirs
  if [[ ! -d "${FE_DIR}" ]]; then
    echo "error: ${FE_DIR} is missing" >&2
    exit 1
  fi
  if ! command -v npm >/dev/null 2>&1; then
    echo "error: npm is not on PATH" >&2
    exit 1
  fi
  local existing
  existing=$(read_pid_file "${FE_PID_FILE}" || true)
  if [[ -n "${existing}" ]] && process_alive "${existing}"; then
    echo "launch-fe: already running pid ${existing}"
    return 0
  fi
  refuse_if_port_busy "${FE_PORT}"
  if [[ ! -d "${FE_DIR}/node_modules" ]]; then
    echo "launch-fe: installing ${FE_DIR} dependencies"
    (cd "${FE_DIR}" && npm ci)
  fi
  : > "${FE_LOG_FILE}"
  (
    cd "${FE_DIR}"
    nohup npm run dev -- --host 127.0.0.1 --port "${FE_PORT}" >> "${FE_LOG_FILE}" 2>&1 &
    echo $! > "${FE_PID_FILE}"
  )
  if ! wait_fe_ready; then
    echo "---- last Vite log lines ----" >&2
    tail -n 60 "${FE_LOG_FILE}" >&2 || true
    local failed_pid
    failed_pid=$(read_pid_file "${FE_PID_FILE}" || true)
    if [[ -n "${failed_pid}" ]]; then
      kill_tree "${failed_pid}" TERM || true
      sleep 1
      kill_tree "${failed_pid}" KILL || true
    fi
    cp -f "${FE_LOG_FILE}" "${EVIDENCE_DIR}/launch-fe-failure.log" 2>/dev/null || true
    rm -f "${FE_PID_FILE}"
    exit 1
  fi
  echo "launch-fe: ready ${FE_URL} pid $(read_pid_file "${FE_PID_FILE}")"
  echo "launch-fe: log ${FE_LOG_FILE}"
}

cmdline_has_keyless() {
  local root=$1
  local pid text
  while read -r pid; do
    if [[ -r "/proc/${pid}/cmdline" ]]; then
      text=$(tr '\0' ' ' < "/proc/${pid}/cmdline")
      if [[ "${text}" == *"spring.profiles.active=keyless"* ]]; then
        return 0
      fi
    fi
  done < <(tree_pids "${root}")
  return 1
}

assert_port_owned() {
  local port=$1
  local pid=$2
  local listeners owned="" other=""
  listeners=$(port_listener_pids "${port}" || true)
  if [[ -z "${listeners}" ]]; then
    echo "doctor: fail — nothing is listening on port ${port}" >&2
    exit 1
  fi
  local listener
  while read -r listener; do
    [[ -z "${listener}" ]] && continue
    if pid_in_tree "${listener}" "${pid}"; then
      owned="${owned} ${listener}"
    else
      other="${other} ${listener}"
    fi
  done <<< "${listeners}"
  if [[ -z "${owned}" ]]; then
    echo "doctor: fail — port ${port} is not owned by the process this skill started (pid ${pid}); listeners:${other}" >&2
    exit 1
  fi
  if [[ -n "${other}" ]]; then
    echo "doctor: fail — port ${port} is also held by pid(s):${other}" >&2
    exit 1
  fi
  echo "${owned}"
}

cmd_doctor() {
  require_repo
  local pid
  pid=$(read_pid || true)
  if [[ -z "${pid}" ]] || ! process_alive "${pid}"; then
    echo "doctor: fail — no live process recorded in ${PID_FILE}" >&2
    exit 1
  fi
  if [[ ! -f "${LOG_FILE}" ]] || ! grep -q 'The following 1 profile is active: "keyless"' "${LOG_FILE}"; then
    echo "doctor: fail — log does not show the keyless profile" >&2
    exit 1
  fi
  if ! cmdline_has_keyless "${pid}"; then
    echo "doctor: fail — process tree has no spring.profiles.active=keyless argument" >&2
    exit 1
  fi
  local owned
  owned=$(assert_port_owned "${PORT}" "${pid}")
  local expected_version health info
  expected_version=$(revision)
  health=$(curl -fsS --max-time 5 "${BASE_URL}/health")
  info=$(curl -fsS --max-time 5 "${BASE_URL}/api/demo/info")
  local health_status health_version product mode
  health_status=$(jq -r '.status' <<< "${health}")
  health_version=$(jq -r '.version' <<< "${health}")
  product=$(jq -r '.productName' <<< "${info}")
  mode=$(jq -r '.generationMode' <<< "${info}")
  if [[ "${health_status}" != "healthy" || "${health_version}" != "${expected_version}" ]]; then
    echo "doctor: fail — /health status=${health_status} version=${health_version} expected=${expected_version}" >&2
    exit 1
  fi
  if [[ "${product}" != "payments-api workspace" || "${mode}" != "dynamic" ]]; then
    echo "doctor: fail — /api/demo/info product=${product} generationMode=${mode}" >&2
    exit 1
  fi
  echo "doctor: ok"
  echo "url: ${BASE_URL}"
  echo "pid: ${pid}"
  echo "portOwner:${owned}"
  echo "profile: keyless"
  echo "health: ${health_status} ${health_version}"
  echo "product: ${product}"
  echo "generationMode: ${mode}"
  local fe_pid
  fe_pid=$(read_pid_file "${FE_PID_FILE}" || true)
  if [[ -n "${fe_pid}" ]]; then
    if ! process_alive "${fe_pid}"; then
      echo "doctor: fail — Vite pid ${fe_pid} is not alive" >&2
      exit 1
    fi
    local fe_owned
    fe_owned=$(assert_port_owned "${FE_PORT}" "${fe_pid}")
    if ! curl -fsS --max-time 5 "${FE_URL}/api/demo/info" | jq -e '.productName == "payments-api workspace"' >/dev/null; then
      echo "doctor: fail — ${FE_URL}/api/demo/info did not proxy the showcase workspace" >&2
      exit 1
    fi
    echo "fe: ${FE_URL}"
    echo "fePid: ${fe_pid}"
    echo "fePortOwner:${fe_owned}"
  fi
  echo "evidence: ${EVIDENCE_DIR}"
}

main() {
  local cmd=${1:-}
  case "${cmd}" in
    launch) cmd_launch ;;
    launch-fe) cmd_launch_fe ;;
    doctor) cmd_doctor ;;
    cleanup) cmd_cleanup ;;
    paths) cmd_paths ;;
    *) usage ;;
  esac
}

main "$@"
