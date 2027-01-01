# 재고 데이터마트

물류관리 웹의 DB에서 매일 재고와 입출고 이력을 모아 분석용 테이블을 만들고, 재고가 맞지 않는 상품을 찾아냅니다.
상품과 수량은 모두 **가상 데이터**입니다.

```
물류관리 웹 DB (Supabase)
  → 스테이징  stg_inventory, stg_movement      그날의 원본 보관
  → DW        dim_product, fact_inventory_daily 상품 × 날짜 1행
  → Data Mart mart_stock_status                 남은 일수, 부족·주의 판단
  → 검증      dq_stock_mismatch                 이력으로 계산한 재고 ≠ 실제 재고
  → 결과 페이지 (GitHub Pages)
```

매일 05:17(한국 시간)에 GitHub Actions가 실행합니다. 실행이 조금 늦어질 수 있습니다.

## 이렇게 만든 이유

- **원본을 스테이징에 남깁니다.** 운영 DB에는 지금 재고만 있어서, 지난 재고는 그날 저장해 두지 않으면 다시 알 수 없습니다.
- **여러 번 실행해도 결과가 같습니다.** 그날 결과를 지우고 다시 넣고, 이력은 `log_id`로 중복을 막습니다.
- **하루를 한 트랜잭션으로 처리합니다.** 중간에 실패하면 그날 작업이 모두 취소되고, 다음 실행 때 빠진 날짜부터 이어서 처리합니다.
- **DW는 `dw` 스키마에 따로 둡니다.** 웹이 쓰는 테이블의 구조는 바꾸지 않습니다.
- **고객 이름은 가져오지 않습니다.** 분석에 필요 없는 개인정보이기 때문입니다.

## 가상 데이터

`simulate.py`가 가상 화주(`dw_demo`)의 입출고를 웹과 같은 규칙으로 만듭니다.
처음 실행할 때 지난 30일치를 소급해서 만들고, 이후에는 하루씩 추가합니다.
약 12% 확률로 이력 없이 재고만 바뀌는 상황을 일부러 넣어 검증이 작동하는지 확인합니다.

## 매일 실행되게 설정하기

1. Supabase 대시보드에서 멈춘 프로젝트를 다시 시작합니다.
2. GitHub 저장소 Settings → Secrets and variables → Actions에 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`를 등록합니다. Render에 넣은 값과 같습니다. 주소는 풀러(pooler) 주소여야 합니다.
3. Settings → Pages에서 Source를 **GitHub Actions**로 바꿉니다.
4. 이 코드를 기본 브랜치에 합칩니다. 예약 실행은 기본 브랜치에서만 동작합니다.
5. Actions → "재고 데이터마트 일 배치" → Run workflow로 첫 실행을 확인합니다.

공개 저장소는 60일 동안 활동이 없으면 예약 실행이 꺼집니다. Actions 화면에서 다시 켤 수 있습니다.

## 직접 실행

```bash
pip install -r dw/requirements.txt
python dw/etl.py                      # 어제까지 빠진 날짜 처리
python dw/etl.py --rebuild            # 저장된 원본으로 전체 다시 계산
python dw/report.py site/index.html   # 결과 페이지
pytest dw/tests                       # 로컬 시험용 DB에서만 실행
```
