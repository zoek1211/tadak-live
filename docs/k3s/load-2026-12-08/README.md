# 부하 검증 원본 기록(2026-12-08 UTC)

공개 서버 K3s에서 HPA 확장·축소를 확인한 원본 로그입니다. 요약과 해석은 저장소 README의 "K3s 오토스케일 → 검증 기록"에 있습니다.
시각은 모두 UTC입니다(VM 시계).

| 파일 | 내용 |
| --- | --- |
| [before.log](before.log) | 부하 전: `kubectl get nodes`, `get hpa`, `top pods`, `get pods` |
| [hpa.log](hpa.log) | `kubectl -n tadak get hpa -w` 에 시각을 붙인 것(부하 전 → 확장 → 유지 → 축소) |
| [pods.log](pods.log) | `kubectl -n tadak get pods -l app=chzzk -w`(파드 생성·준비·종료) |
| [top.log](top.log) | 30초마다 `kubectl -n tadak top pods -l app=chzzk` |
| [after.log](after.log) | 축소 뒤: 노드·HPA·지표·파드 |
| [k6-summary.txt](k6-summary.txt) | k6 결과 요약(150 VU, 1분 증가·5분 유지·30초 감소) |
| [pod-replacement.txt](pod-replacement.txt) | 로그인한 채로 백엔드 파드를 모두 교체(`rollout restart`)하기 전·후의 로그인·영상·댓글·목록 확인 |

**주의:** [pods.log](pods.log) 마지막의 `chzzk-86cdfbd9f-…` 줄(16:01:46~)은 HPA가 아니라, 축소가 끝난 뒤 따로 실행한 `deploy.sh` 의 `rollout restart`(롤링 업데이트)입니다. 축소(16:01:25, 4→2)와는 관계없고, 그 뒤에도 HPA는 2개를 유지했습니다.
