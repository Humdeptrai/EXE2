# ADMIN credits in wallet reporting

ADMIN credits are represented as successful `PAID` top-up orders and `TOPUP` ledger entries. User history, admin orders, lifetime money-in and daily/monthly charts consequently use the same ledger amounts and effective timestamps. Wallet money-in remains separate from net connection-fee revenue.

On backend startup, `AdminCreditTopUpBackfill` converts existing `admin_wallet_credits` records. Each credit is processed in one transaction. New ADMIN credits use the same conversion before their transaction commits. No schema migration or manual SQL is required; deploy both backend and frontend.

For this personal project's requested reporting data, each ADMIN credit receives a pseudorandom effective date between November 1, 2026 at 00:00 in Vietnam and the conversion time. The same date is assigned to the order's creation/credit timestamps and the ledger occurrence timestamp. Assigned dates stay fixed across retries and restarts.

The original source, ADMIN actor, reason and actual credit time remain in `admin_wallet_credits`; original order/ledger times remain in the existing `original_*` columns. These reporting dates are not bank-transfer timestamps. Existing wallet balances, ledger balance snapshots and deduplication keys are retained. Linked payOS corrections reuse their existing order, so later settlement cannot credit money again. Ordinary payOS transactions are unchanged.

The ledger's Người thuê / Người nhận options filter connection fees and refunds by the account's role in the referenced matching. Top-ups have no matching, so those records use the account's currently selected mode. Filtering occurs before pagination and combines with search.

## Validation

- 4 wallet integration tests cover three 10,000đ credits totaling 30,000đ, authenticated user/admin lists, daily/monthly analytics, historical conversion, stable dates, request retries, linked payOS settlement, rollback on request collisions and matching-role filtering/pagination.
- 13 existing operator list tests pass; 5 frontend DOM/chart tests, frontend build and lint of changed pages pass.
- Two existing identity-approval methods in `OperatorListsHttpTest` fail with `IDENTITY_REGISTRY_NOT_READY` in the H2 test environment. Both failures were reproduced against unchanged commit `67312843b579610e32d6b3563e42760491f2666e`; the wallet changes do not modify identity approval.
