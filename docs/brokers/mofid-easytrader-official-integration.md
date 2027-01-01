# Mofid EasyTrader official integration plan

## Goal

Connect TradeMaster-AI directly to the user's own Mofid EasyTrader account so the app can read the live portfolio and account state, analyze Iranian equities, and — only after the broker confirms an official supported interface and the user explicitly enables live trading — submit and manage real orders within a strict risk policy.

## Current verified state

- The app has a broker profile screen and a generic `BrokerAdapter` registry.
- The Mofid entry currently supports only a local profile and portfolio-file import. It does not read a live account.
- `BrokerCapabilities.placeOrders` defaults to `false`; no Mofid live order submission is implemented.
- Iranian-stock automation is currently paper-trading only. It must not be relabeled as live trading.
- Public Mofid materials describe EasyTrader portfolio and order-entry features, but this repository has not received official third-party API documentation, credentials, or written confirmation of API access.

## Mandatory broker-side prerequisite

Before implementing a live adapter, obtain written confirmation from Mofid support or an official developer/partner channel covering:

1. Whether individual customers can obtain an official API for EasyTrader.
2. Supported read operations: account identity, buying power/cash, positions, average cost, transactions, open orders, fills, and order status.
3. Supported write operations: place, amend, and cancel orders; supported order types, validity options, price/quantity limits, and idempotency semantics.
4. Authentication method, token lifetime/refresh/revocation, 2FA requirements, and whether API access is separately enabled for the account.
5. Network requirements such as IP allowlisting, fixed egress IP, VPN, certificates, or device registration.
6. Rate limits, market-hours behavior, error codes, maintenance windows, and service-level expectations.
7. Whether automated strategies are permitted for a retail account and whether registration, approval, or a specific agreement is required.
8. Availability of a sandbox or paper endpoint and a test account.

Do not infer production endpoints or authentication rules from browser traffic, reverse-engineered clients, unofficial SDKs, or copied session tokens.

## Iranian market regulatory gate

Broker API availability alone is not permission to run an automated strategy. Before any live automation is enabled, obtain current written confirmation from Mofid and, where applicable, the relevant market authority that the proposed customer-side algorithmic activity and each order workflow are permitted for this account and instrument. The official EasyTrader channel has previously reproduced a market-supervision notice restricting algorithmic trading and splitting large orders on the sell side; because that notice is historical, its present scope and any later amendments must be verified rather than assumed. If the current rules prohibit the intended workflow, keep live automation disabled and limit the product to permitted analysis, alerts, and user-directed manual orders.

## Planned implementation phases

### Phase 0 — official access discovery

- Keep Mofid capability flags read-only/disabled until official documentation and access are verified.
- Record the broker's written API specification and permitted usage.
- Decide whether the integration can run securely from the Android app or requires a controlled backend with stable egress networking. Do not assume the existing Cloudflare Worker has a fixed egress IP.

### Phase 1 — secure account linking (read-only)

- Use only the broker's documented authorization flow.
- Never ask the user to paste a password, OTP, session cookie, or bearer token into ChatGPT, logs, analytics, or the AI prompt.
- If tokens are issued, store them only in an approved secure credential store (Android Keystore-backed encryption or a broker-approved backend secret store); support revoke/disconnect and expiry.
- Fetch account identity, buying power, positions, average cost, transactions, and open orders.
- Display source timestamp and freshness; reject stale, malformed, or inconsistent account snapshots.
- Reconcile broker positions/cash against the local portfolio without silently overwriting the user's ledger.

### Phase 2 — shadow mode

- Run analysis on the live account snapshot but generate recommendations only.
- Compare proposed actions with paper-trading outcomes and broker-reported holdings.
- Require explicit enablement before any live order capability can be exposed.
- No live order submission in this phase.

### Phase 3 — guarded live execution

Enable only if Mofid explicitly authorizes the API and all execution tests pass.

- Use a separate live-trading switch, off by default, with clear account and environment labels.
- Enforce pre-trade checks: fresh quote, valid symbol/instrument, market session, allowed price band, lot size, available settled buying power, per-order notional cap, per-symbol exposure cap, total capital cap, per-trade risk, daily loss limit, maximum daily trades, and maximum concurrent positions.
- Use broker-supported idempotency/client-order identifiers. Never blindly retry an order when its acceptance status is unknown.
- Track accepted, rejected, partially filled, filled, canceled, and expired orders; reconcile fills and fees back into the portfolio ledger.
- Fail closed on authentication expiry, stale market data, broker outage, rate-limit response, unknown order state, or accounting mismatch.
- Provide an emergency stop that blocks new orders and follows a separately tested policy for canceling open orders. It must not liquidate holdings automatically.
- Maintain an auditable local record of every strategy decision, risk check, request, broker response, fill, and operator setting change, excluding secrets.

## Required risk controls

The initial live policy must be configurable but conservative, with hard caps enforced independently of the AI model:

- Daily maximum loss.
- Maximum risk per trade.
- Maximum total capital utilization.
- Maximum allocation to one symbol.
- Maximum concurrent positions.
- Maximum orders per day.
- Allowed-symbol list.
- Maximum order value and quantity.
- Quote freshness threshold.
- Emergency stop and explicit re-arm.

The AI may propose an order intent, but it must never bypass the deterministic risk engine or call the broker directly.

## Acceptance gates

No production live trading until all gates pass:

1. Official broker API access and permitted-use terms verified.
2. Read-only integration tested against the user's real account without changing it.
3. Portfolio, cash, order, fill, fee, and settlement reconciliation tests pass.
4. Duplicate-order, timeout/unknown-status, partial-fill, cancellation, stale-price, market-closed, and reconnect scenarios pass.
5. Emergency stop and restart/re-arm behavior pass.
6. Security review confirms no secrets in logs, prompts, source control, or ordinary preferences.
7. Signed APK build and stable certificate verification pass.
8. User explicitly enables live trading in the app after reviewing risk limits.

## Current status

**Blocked at Phase 0.** The app-side foundation exists, but official Mofid API documentation and authorization have not yet been provided or verified. Until then, Mofid live account access and live order submission must remain disabled.
