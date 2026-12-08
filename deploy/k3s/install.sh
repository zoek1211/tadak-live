#!/usr/bin/env bash
# OCI VM 한 대에 단일 노드 K3s를 설치한다. 관리 계정(ubuntu, sudo 가능)으로 VM에서 한 번 실행한다.
# 하는 일:
#   1. OCI Ubuntu 이미지의 iptables REJECT 규칙 앞에 파드·서비스 대역(10.42/16, 10.43/16) 허용 규칙을 넣는 systemd 서비스
#   2. K3s 설정(/etc/rancher/k3s/config.yaml): Traefik·ServiceLB 끔(80/443은 기존 Caddy가 쓴다), kubelet 예약 자원
#   3. K3s 설치(stable 채널, 설치된 버전을 출력)
#   4. CI 배포 사용자 deploy 가 kubectl 을 쓰도록 kubeconfig 복사
# 다시 실행해도 안전하다(이미 있는 설정은 덮어쓰고, 설치 스크립트는 같은 버전이면 건너뛴다).
# 사용: sudo bash install.sh
set -euo pipefail

[[ $EUID -eq 0 ]] || { echo "root 로 실행하세요: sudo bash $0" >&2; exit 1; }

POD_CIDR=10.42.0.0/16      # K3s 기본 파드 대역
SERVICE_CIDR=10.43.0.0/16  # K3s 기본 서비스 대역
DEPLOY_USER=deploy

echo "==> 1. 방화벽: 파드·서비스 대역 허용 서비스"
# OCI Ubuntu 이미지는 INPUT·FORWARD 끝에 REJECT 가 있어, 그대로 두면 파드가 API 서버(노드 IP:6443)와
# CoreDNS 에 닿지 못한다. netfilter-persistent save 로 저장하면 Docker·K3s 가 만든 규칙까지 섞여 저장되므로,
# 저장하지 않고 부팅 때마다 K3s 보다 먼저 넣는 oneshot 서비스로 둔다.
cat >/usr/local/sbin/tadak-k3s-firewall <<EOF
#!/bin/sh
# 파드·서비스 대역 트래픽을 REJECT 보다 앞에서 허용한다. 규칙이 이미 있으면 다시 넣지 않는다(-C 로 확인).
set -eu
allow() { iptables -C "\$@" -j ACCEPT 2>/dev/null || iptables -I "\$@" -j ACCEPT; }
allow INPUT -s $POD_CIDR
allow INPUT -s $SERVICE_CIDR
allow FORWARD -s $POD_CIDR
allow FORWARD -d $POD_CIDR
EOF
chmod 755 /usr/local/sbin/tadak-k3s-firewall
cat >/etc/systemd/system/tadak-k3s-firewall.service <<'EOF'
# K3s 가 뜨기 전에 파드·서비스 대역 허용 규칙을 넣는다(install.sh 가 만든다).
[Unit]
Description=Allow K3s pod/service CIDRs before OCI default REJECT rules
After=netfilter-persistent.service
Before=k3s.service

[Service]
Type=oneshot
ExecStart=/usr/local/sbin/tadak-k3s-firewall
RemainAfterExit=yes

[Install]
WantedBy=multi-user.target
EOF
systemctl daemon-reload
systemctl enable --now tadak-k3s-firewall.service

echo "==> 2. K3s 설정"
mkdir -p /etc/rancher/k3s
cat >/etc/rancher/k3s/config.yaml <<'EOF'
# install.sh 가 쓴다. 단일 노드 K3s(서버 겸 워커).
# 80/443 은 Docker 로 도는 기존 Caddy(HTTPS 프록시)가 쓰므로 K3s 의 Traefik·ServiceLB 는 끈다.
# Caddy 는 백엔드 Service 의 NodePort(127.0.0.1:30080)로 보낸다.
disable:
  - traefik
  - servicelb
# kubeconfig 는 root 와 deploy 그룹만 읽는다. deploy.sh 가 원본을 읽어 K3s 의 인증서 갱신을 따라가게 한다
write-kubeconfig-mode: "0640"
write-kubeconfig-group: deploy
# 파드에 내줄 수 있는 자원(allocatable)에서 K3s 자체와 OS·Docker(Caddy) 몫을 뺀다.
# 최대 파드 수 산정은 README "K3s 오토스케일" 절에 있다.
kubelet-arg:
  - "kube-reserved=cpu=250m,memory=1Gi"
  - "system-reserved=cpu=250m,memory=1Gi"
EOF

echo "==> 3. K3s 설치(stable 채널)"
curl -sfL https://get.k3s.io | INSTALL_K3S_CHANNEL=stable sh -
# head 를 쓰면 k3s 가 SIGPIPE 로 끝나 pipefail 에 걸린다. sed 는 입력을 끝까지 읽는다
k3s --version | sed -n 1p

echo "==> 4. $DEPLOY_USER 사용자 kubeconfig"
# CI 배포(deploy.yml → deploy.sh)가 deploy 사용자로 kubectl 을 쓴다. 이 사용자는 이미 docker 그룹이라 root 와 같은 권한이다.
# deploy.sh 는 원본(/etc/rancher/k3s/k3s.yaml, deploy 그룹 읽기)을 먼저 쓴다. 아래 사본은 원본을 못 읽을 때의 대비다
install -d -o "$DEPLOY_USER" -g "$DEPLOY_USER" -m 700 "/home/$DEPLOY_USER/.kube"
install -o "$DEPLOY_USER" -g "$DEPLOY_USER" -m 600 /etc/rancher/k3s/k3s.yaml "/home/$DEPLOY_USER/.kube/config"

echo "==> 노드 준비 대기"
for _ in $(seq 1 60); do
  if k3s kubectl get nodes 2>/dev/null | grep -q ' Ready '; then break; fi
  sleep 2
done
k3s kubectl get nodes -o wide
k3s kubectl -n kube-system get deploy metrics-server coredns local-path-provisioner
echo "완료. 다음: deploy 사용자로 deploy/vm/deploy.sh 실행(README 'K3s 오토스케일' 절)."
