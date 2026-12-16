#!/usr/bin/env bash
# VM(/opt/tadak)에서 deploy 사용자로 실행: K3s 에 백엔드를 배포하고 Caddy(HTTPS 프록시)를 맞춘다.
# 실패하면 Deployment 를 이전 리비전으로 되돌리고 종료 코드 1.
#   되돌리는 것은 파드 템플릿(이미지)뿐이다. Secret 은 롤아웃 전에 이미 바뀌어 있고 되돌리지 않는다:
#   비밀 값이 틀려서 앱이 못 뜬 경우에는 값을 고쳐 다시 배포해야 한다.
# 사용: deploy.sh <이미지> [--secrets-from-stdin]
#   --secrets-from-stdin: 표준 입력의 KEY=VALUE 줄(TOSS_*, CHZZK_TURN_*, CHZZK_ADMINS)로 Secret chzzk-secrets 의 해당 키를 통째로 바꾼다(없는 키는 지움).
#   키 목록은 두 곳에 있다: 아래 SECRET_KEYS_RE 와 deploy.yml 의 for 문. 한쪽만 고치면 값이 오류 없이 버려진다.
#   db-password 는 처음 한 번 무작위로 만들고 이후 그대로 둔다(바꾸면 Postgres 데이터에 접속할 수 없다).
# 전제: deploy/k3s/install.sh 로 K3s 가 설치돼 ~/.kube/config 가 있다. 매니페스트는 ./k3s/ 에 올려 둔다(deploy.yml).
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")"
ENV_FILE=.env
NS=tadak
SECRET=chzzk-secrets
SECRET_KEYS_RE='^(TOSS_CLIENT_KEY|TOSS_SECRET_KEY|CHZZK_TURN_URL|CHZZK_TURN_USERNAME|CHZZK_TURN_CREDENTIAL|CHZZK_ADMINS)='
HEALTH_TRIES="${TADAK_HEALTH_TRIES:-24}"   # 5초 간격, 기본 2분
umask 077

IMAGE="${1:-}"
[[ -n "$IMAGE" ]] || { echo "사용: $0 <이미지> [--secrets-from-stdin]" >&2; exit 2; }
[[ -f "$ENV_FILE" ]] || { echo "$PWD/$ENV_FILE 이 없습니다. 먼저 provision.sh 를 실행하세요." >&2; exit 1; }
# K3s 원본 kubeconfig 는 install.sh 가 deploy 그룹에 읽기를 열어 둔다(write-kubeconfig-group). 원본을 쓰면 K3s 가
# 클라이언트 인증서를 갱신(약 1년)해도 따라간다. 예전 설치처럼 읽을 수 없으면 install.sh 가 복사해 둔 사본을 쓴다
if [[ -r /etc/rancher/k3s/k3s.yaml ]]; then
  export KUBECONFIG=/etc/rancher/k3s/k3s.yaml
else
  export KUBECONFIG="$HOME/.kube/config"
fi
command -v kubectl >/dev/null || { echo "kubectl 이 없습니다. 먼저 deploy/k3s/install.sh 로 K3s 를 설치하세요." >&2; exit 1; }

get_env() { sed -n "s/^$1=//p" "$ENV_FILE" | tail -n 1; }
TADAK_HOST="$(get_env TADAK_HOST)"
[[ -n "$TADAK_HOST" ]] || { echo "$ENV_FILE 에 TADAK_HOST 가 없습니다." >&2; exit 1; }

echo "==> 네임스페이스"
kubectl apply -f k3s/namespace.yaml >/dev/null

echo "==> Secret $SECRET"
# 기존 Secret 의 키를 KEY=VALUE 파일로 꺼낸다(값은 화면에 내지 않는다)
current="$(mktemp)"; trap 'rm -f "$current"' EXIT
# 읽기 실패를 "없음"으로 착각하면 DB 비밀번호를 새로 만들어 기존 Postgres 에 접속하지 못하게 된다.
# 그래서 Secret 이 정말 없을 때(NotFound)만 새로 만들고, 다른 오류(API 서버 일시 장애 등)는 배포를 멈춘다
err="$(mktemp)"; trap 'rm -f "$current" "$err"' EXIT
# go-template 식은 셸이 아니라 kubectl 이 해석하므로 작은따옴표가 맞다
# shellcheck disable=SC2016
if ! kubectl -n "$NS" get secret "$SECRET" -o go-template='{{range $k,$v := .data}}{{$k}}={{$v | base64decode}}{{"\n"}}{{end}}' \
    >"$current" 2>"$err"; then
  if ! grep -q 'NotFound' "$err"; then
    echo "    Secret 을 읽지 못했습니다(비밀번호를 바꾸지 않고 멈춤):" >&2
    cat "$err" >&2
    exit 1
  fi
  : >"$current"
fi
if ! grep -q '^db-password=' "$current"; then
  printf 'db-password=%s\n' "$(head -c 24 /dev/urandom | base64 | tr -d '/+=')" >>"$current"
  echo "    DB 비밀번호를 새로 만들었습니다(처음 한 번)."
fi
if [[ "${2:-}" == "--secrets-from-stdin" ]]; then
  # 비밀 키는 표준 입력 내용으로 통째로 바꾼다. 다른 키(db-password)는 그대로 둔다
  grep -Ev "$SECRET_KEYS_RE" "$current" >"$current.new" || true
  grep -E "$SECRET_KEYS_RE" >>"$current.new" || true
  mv "$current.new" "$current"
elif ! grep -qE "$SECRET_KEYS_RE" "$current" && grep -qE "$SECRET_KEYS_RE" "$ENV_FILE"; then
  # Compose 시절 .env 에 있던 비밀 값을 처음 한 번 옮긴다(수동 첫 배포용)
  grep -E "$SECRET_KEYS_RE" "$ENV_FILE" >>"$current"
  echo "    .env 의 비밀 값을 Secret 으로 옮겼습니다."
fi
kubectl -n "$NS" create secret generic "$SECRET" --from-env-file="$current" --dry-run=client -o yaml \
  | kubectl apply -f - >/dev/null
echo "    키 $(grep -c . "$current")개(값은 출력하지 않음)"

echo "==> 상태 저장소(Postgres·Redis)"
kubectl apply -f k3s/data.yaml
kubectl -n "$NS" rollout status deploy/postgres --timeout=180s
kubectl -n "$NS" rollout status deploy/redis --timeout=120s

PREV="$(kubectl -n "$NS" get deploy chzzk -o jsonpath='{.spec.template.spec.containers[0].image}' 2>/dev/null || true)"
echo "==> 백엔드: $IMAGE (이전: ${PREV:-없음})"
sed "s|__TADAK_IMAGE__|$IMAGE|" k3s/app.yaml | kubectl apply -f -
# Secret 만 바뀐 경우에도 새 값을 읽도록 파드를 다시 만든다(이미지가 바뀌었으면 이미 롤아웃 중)
if [[ "$PREV" == "$IMAGE" ]]; then kubectl -n "$NS" rollout restart deploy/chzzk; fi

# Caddy 를 K3s 쪽으로 맞춘다. 롤아웃이 성공한 뒤에만 부른다: Compose 시절에서 처음 옮길 때 백엔드가 준비되기 전에
# 예전 앱을 지우면 그동안 사이트가 멈추고, 롤아웃이 실패하면 되돌릴 곳이 없다
switch_caddy() {
  echo "==> Caddy(HTTPS 프록시) 맞추기"
  # compose.yaml 에는 Caddy 만 있다. 예전 Compose 앱 컨테이너가 남아 있으면 --remove-orphans 가 지운다
  docker compose up -d --remove-orphans --quiet-pull
  docker compose exec -T caddy caddy reload --config /etc/caddy/Caddyfile >/dev/null 2>&1 || true
}

healthy() {
  local i
  for ((i = 1; i <= HEALTH_TRIES; i++)); do
    # 외부와 같은 경로(Caddy·인증서 → NodePort → Service)로 확인하되 VM 자신에게 보낸다
    if curl -fsS --max-time 5 --resolve "$TADAK_HOST:443:127.0.0.1" "https://$TADAK_HOST/actuator/health" 2>/dev/null \
        | grep -q '"status":"UP"'; then
      return 0
    fi
    sleep 5
  done
  return 1
}

# 파드를 하나씩 바꾸므로(maxSurge 1, maxUnavailable 0) 걸리는 시간은 파드 시작 시간 × 파드 수다.
# 부하 중 HPA 최대 4개 × 파드당 약 2분(A1 JVM 시작, 부하 중 측정 약 90초)에 여유를 둬 15분을 기다린다
ROLLOUT_TIMEOUT=900s
echo "==> 롤아웃 대기(최대 ${ROLLOUT_TIMEOUT})"
if kubectl -n "$NS" rollout status deploy/chzzk --timeout="$ROLLOUT_TIMEOUT" && switch_caddy && healthy; then
  echo "    UP. 배포 완료: $IMAGE"
  kubectl -n "$NS" get deploy,hpa,pods -o wide
  exit 0
fi

echo "    배포 실패. 파드 상태와 최근 이벤트:" >&2
kubectl -n "$NS" get pods -l app=chzzk -o wide >&2 || true
kubectl -n "$NS" get events --sort-by=.lastTimestamp 2>/dev/null | tail -n 15 >&2 || true
# deploy/chzzk 로 로그를 보면 정상인 옛 파드가 골라질 수 있어, 준비되지 않은 파드의 로그를 본다
for pod in $(kubectl -n "$NS" get pods -l app=chzzk \
    -o jsonpath='{range .items[?(@.status.containerStatuses[0].ready==false)]}{.metadata.name}{" "}{end}' 2>/dev/null); do
  echo "    --- $pod 로그" >&2
  kubectl -n "$NS" logs "$pod" --tail 30 >&2 || true
done
if [[ -z "$PREV" || "$PREV" == "$IMAGE" ]]; then
  echo "    되돌릴 이전 이미지가 없습니다." >&2
  exit 1
fi
echo "==> 이전 리비전으로 되돌림: $PREV" >&2
kubectl -n "$NS" rollout undo deploy/chzzk
kubectl -n "$NS" rollout status deploy/chzzk --timeout="$ROLLOUT_TIMEOUT" || true
if healthy; then
  echo "    되돌림 완료(UP). 배포는 실패로 끝냅니다." >&2
else
  echo "    되돌린 뒤에도 헬스가 UP이 아닙니다. 확인이 필요합니다." >&2
fi
exit 1
