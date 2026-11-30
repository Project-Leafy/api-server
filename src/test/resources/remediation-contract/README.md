# Remediation 관리 API 계약 표본

관리 API 응답의 **모양(키·JSON 타입)** 표본이다. `RemediationAdminApiTest` 가 실제 응답이 이 모양과 같은지 검사한다.
같은 파일이 graduation-project `aiops/remediation/tests/fixtures/leafy_app_api/` 에 있고,
그쪽 계약 테스트가 이 모양으로 응답하는 서버를 상대로 실제 Controller 실행기(`executor/app_api.py`)를 돌린다.
한쪽을 바꾸면 다른 쪽도 같이 바꾼다.
