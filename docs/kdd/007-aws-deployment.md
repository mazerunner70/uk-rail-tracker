---
id: KDD-007
title: Least-cost AWS deployment for always-on server and Darwin Kafka client
type: Architecture decision
status: proposed
date: 2026-11-15
app: local-timetable
related:
  - docs/kdd/006-octilinear-network-layout.md
  - apps/local-timetable/docs/aws-deployment-plan.md
source_of_truth:
  - apps/local-timetable/compose.yaml
  - apps/local-timetable/server/README.md
  - apps/local-timetable/docs/kafka-updates.md
  - apps/local-timetable/docs/kafka-parsing.md
  - apps/local-timetable/docs/aws-deployment-plan.md
---

# KDD-007 — Least-cost AWS deployment for always-on server and Darwin Kafka client

Where and how the local-timetable Compose stack runs on AWS at minimum cost, with identity-based access control. Migrated from Confluence ADR-002 (originally 2026-11-15); this repo file is now the canonical copy. The step-by-step plan lives in [`apps/local-timetable/docs/aws-deployment-plan.md`](../../apps/local-timetable/docs/aws-deployment-plan.md).

## Glossary

| Term | Meaning |
|------|---------|
| **RDM** | Darwin Raildata Marketplace Kafka endpoint the server consumes |
| **Kafka worker** | Optional Darwin overlay worker inside the `server` process; resumes from SQLite `kafka_offsets` (no consumer-group commit) |
| **Compose services** | `db` (volume holder), `server` (Node API + Kafka + layout spawn), `screen` (nginx static FE) |
| **Front door** | Managed identity edge (Cognito + API Gateway HTTP API [+ CloudFront]) in front of the Node API |
| **Origin lock** | Making sure EC2 `:8080` can only be reached through the gateway, which checks the login |
| **VPC link** | A private connection from API Gateway into our AWS network |
| **JWKS** | Cognito's published signing keys, used to verify Bearer tokens |
| **Bill trap** | Fixed-cost AWS services (NAT Gateway, ALB/NLB, public IPv4) that dominate a hobby bill |

## Status

**Proposed** · 2026-11-15 · Scope: `apps/local-timetable` AWS host for the whole Compose stack (db + server + screen), including Darwin Kafka and access control.

## Context

Local timetable today is three Compose services under `apps/local-timetable/`:

| Compose service | Role today |
|-----------------|-----------|
| `db` | Alpine volume holder — no DB engine. Keeps `timetable.sqlite` (+ `network-schematic.json`) alive across restarts via bind mount `./db` → `/db`. |
| `server` | One Node process: HTTP query API on `:8080`, MCA load into SQLite, optional Darwin Kafka overlay worker, and octilinear layout spawn (PuLP + HiGHS; see [KDD-006](006-octilinear-network-layout.md)). **No application auth today** — any caller that reaches the port is served. |
| `screen` | Static frontend (esbuild) served by nginx on host `:8081`; polls the server HTTP API. |

The Kafka worker needs a long-lived TCP session to RDM, resume offsets in SQLite (not a consumer-group commit), and only one active consumer for the subscribed group id. This is a personal / low-traffic workload with no dev / staging / prod topology. We need **only the owner** to use the API/UI from changing networks (home, mobile, travel) without babysitting security-group IP allowlists. **Cost** remains a primary quality attribute; at single-user scale Cognito + HTTP API + CloudFront Free are effectively ~US$0 add-on — but **EC2 + EBS + public IPv4** are the real non-zero lines.

> **Bill trap.** NAT Gateway (~US$32+/month) and ALB/NLB (~US$16+/month) still fail the least-cost goal. Auth front-door services themselves do not. The sneaky peer of compute is **public IPv4 (~US$3.65/month)**. Initial compute is `t4g.micro` (~US$6.86/mo); optional later scale-down to `t4g.nano` (~US$3.43/mo).

## Decision

1. **Compute:** deploy the whole stack on a single **EC2 `t4g.micro`** On-Demand initially (1 GiB — safer for Docker + Node + Kafka + Python MILP). After a proving period (~1 week of real MCA load/layout), optionally stop → change type → start to `t4g.nano` if memory stays comfortable. SQLite on **EBS**. No NAT Gateway. No RDS/Aurora/DynamoDB. No ALB/NLB.
2. **Auth front door (preferred access control):** put a managed identity edge in front of the Node API so access is "who you are," not "what IP you have."
   - **Amazon Cognito** User Pool (Lite or Essentials) with a **single allowed user** (the owner). Hosted / managed login for the browser.
   - **API Gateway HTTP API** with a **JWT authorizer** bound to that Cognito pool; forward `Authorization` to EC2. Timetable routes require a valid access token.
   - **CloudFront Free** (optional but recommended) for HTTPS hostname and static `screen` delivery; the API can sit behind the same distribution or a separate HTTP API URL.
3. **Origin lock (mandatory):** EC2 `:8080` is closed to the internet. API Gateway reaches it through a **VPC link**, using Cloud Map to find the private address, so there is no load balancer. The gateway checks the login first. **No shared-secret header.** The public IPv4 address remains for Kafka and other outgoing traffic.
   - *Changed 2026-12-23.* This first required a Cognito JWT check in Node as well. That check was never built, and `:8080` was open to the internet, so direct calls skipped the login. Closing the port removes that route without new server code. A Node check can still be added as a second layer.
4. **Screen:** after Cognito login, the FE stores tokens and sends `Authorization: Bearer …` on API polls (refresh tokens for low inconvenience). Do not put long-lived secrets in the static bundle as the only control.
5. **Not primary controls:** home/office IP allowlists (unstable), open public ports + hope, or ALB "for security."
6. Treat process / container restart as normal: Kafka resumes from SQLite `kafka_offsets`.

> **Accepted inconvenience:** one Cognito sign-in in the browser (then refresh). **Rejected inconvenience:** editing security-group CIDRs whenever the ISP or phone network changes.

## Compose → AWS mapping

| Today (Compose) | Least-cost AWS + auth front door | Not used |
|-----------------|----------------------------------|----------|
| `db` (volume holder) | EBS directory mounted into containers (same SQLite files) | RDS, Aurora, DynamoDB, ElastiCache |
| `server` (Node API + Kafka + layout) | Container on EC2; **origin only** for API Gateway; outbound TLS to Darwin RDM Kafka | Lambda, Fargate, EKS, MSK |
| `screen` (nginx static FE) | Same host and/or CloudFront Free + S3/origin; Cognito login then Bearer calls to HTTP API | Amplify Hosting (unless later preferred) |
| HTTP entry (`:8080` / `:8081`) | **Cognito + API Gateway HTTP API** (+ optional CloudFront Free). Public clients never talk raw `:8080`. | ALB/NLB; IP allowlist as sole auth; open `0.0.0.0/0` on Node |

## Access control

Gateway login check + a server port only the gateway can reach.

| Control | Role |
|---------|------|
| Cognito User Pool (1 user) | Identity — sign-in, tokens, revoke by disabling the user |
| HTTP API JWT authorizer | Edge gate — reject missing/invalid Bearer before origin |
| Closed port + VPC link | Stop bypass of Gateway: the security group accepts `:8080` only from the gateway's private route |
| CloudFront Free (optional) | TLS hostname + static FE; not a substitute for Cognito on API routes |

Tailscale / WireGuard remains a valid alternate front door with even less app plumbing (VPN client required). Prefer Cognito + HTTP API when the product should stay a normal browser app without a mesh client. Prefer Tailscale when only the owner will ever use it and zero Gateway config is valued more than Hosted UI.

## Resource spec and monthly cost

Assumptions: region eu-west-2 (London), always-on, one owner, hobby traffic, 730 hours/month, single 8 GB gp3 root volume holding OS + `/db` (no second data volume), one public IPv4 on the instance, CloudFront Free plan for static/HTTPS, no Route 53 hosted zone, no Secrets Manager, no NAT/ALB. List prices as of late 2026 — verify in the AWS calculator before deploy. VAT not included.

| Resource | Spec | Rate (basis) | Est. US$/mo |
|----------|------|--------------|-------------|
| EC2 compute | `t4g.micro` On-Demand initially — 2 vCPU (burstable), 1 GiB RAM, arm64; optional later `t4g.nano` (0.5 GiB) | $0.0094/hr × 730 (micro); nano $0.0047/hr if scaled down | 6.86 (micro) / 3.43 (nano) |
| EBS storage | 1× 8 GB gp3 root (OS, Docker, `timetable.sqlite`, schematic); baseline 3k IOPS / 125 MB/s included | ~$0.0928/GB-mo × 8 | 0.74 |
| Public IPv4 | 1 address on the ENI (outgoing traffic, including Kafka) | $0.005/hr × 730 | 3.65 |
| Cognito User Pool | Lite or Essentials; 1 MAU; hosted login | First 10k MAU free | 0.00 |
| API Gateway HTTP API | JWT authorizer → EC2 HTTP origin; ~100k req/mo personal polling | ~$1.16/million (London) × 0.1 | 0.12 |
| CloudFront | Free flat-rate plan — up to 1M req + 100 GB; static screen + TLS | $0/mo plan | 0.00 |
| S3 (optional static origin) | <1 GB FE assets (if not served only from EC2) | ~$0.023/GB + tiny requests | ~0.00 |
| ACM certificate | TLS for CloudFront / custom domain | Free with ACM + CloudFront | 0.00 |
| Data transfer out | Browser + API responses; assumed <100 GB/mo | First 100 GB/mo free (account-wide) | 0.00 |
| VPC / SG / IAM / SSM Session Manager | Default VPC, restrictive SG, instance role | No charge | 0.00 |

| Roll-up | US$/mo |
|---------|--------|
| Always-on non-zero (compute + disk + IPv4) | 11.25 (micro) / 7.82 (nano) |
| Auth / edge at hobby volume (Cognito + HTTP API + CloudFront Free) | ~0.12 |
| **Estimated total** | **~$11.40** initial (micro); **~$7.90–8.00** if scaled to nano |

### Optional add-ons (not in the base total)

| Resource | Spec | Est. US$/mo |
|----------|------|-------------|
| Route 53 hosted zone | Custom DNS name | +0.50 |
| Second EBS volume | Extra 8 GB gp3 data disk | +0.74 |
| EBS snapshot | e.g. 2 GB stored | +~0.10 |
| Secrets Manager | 1 secret (prefer SSM Parameter Store / instance env instead) | +0.40 |
| `t4g.nano` instead of micro | Optional scale-down target after proving week if RSS stays low | saves ~$3.40 vs staying on micro |

### Explicitly excluded (keep at $0 by not creating them)

- NAT Gateway (~$32+)
- ALB / NLB (~$16+)
- RDS / Aurora / DynamoDB / EFS
- EKS control plane (~$72+)
- Fargate / always-on Lambda poller

> **Largest lines:** public IPv4 (~$3.65) and EC2 micro (~$6.86) initially. Auth front door is noise. Avoid NAT/ALB.

## Consequences

### Positive

- Lowest practical always-on compute (nano) kept; Kafka + SQLite model unchanged.
- Access follows **identity** across changing IPs; one login, then normal browser use.
- At single-user / hobby request volume, Cognito + HTTP API + CloudFront Free add ~US$0–pennies — not the bill cliff.
- Still avoids NAT Gateway and ALB fixed fees.

### Negative / trade-offs

- More moving parts than "SG + public nano": Cognito app client, HTTP API routes, JWT wiring in `screen`, origin lock.
- We still own OS patching, disk, and process supervision on the instance.
- Start on `t4g.micro`; scale down to `t4g.nano` only after proving MCA load + layout + Kafka fit in memory.
- The server trusts anything that reaches it. That is safe only while `:8080` stays closed to the internet; opening it again needs login checks in Node first.
- Single instance remains a single failure domain.
- Public IPv4 roughly doubles the "compute-looking" part of the bill versus nano alone.

## Alternatives considered

| Option | Why not chosen as primary |
|--------|---------------------------|
| Security-group IP allowlist only | Works until the ISP/phone IP changes; high ongoing inconvenience for a roaming owner. |
| SSH / SSM tunnel only | Strong security, poor browser UX for the screen app. |
| Tailscale / WireGuard mesh | Excellent least-ops alternate; requires a VPN client — keep as optional path, not the browser default. |
| ECS Fargate Spot | Usually costlier than nano; SQLite/EFS friction. |
| Lambda as the Kafka consumer | Wrong model for durable RDM consumer + local SQLite. |
| Replace Node with API Gateway + Lambda | Gateway is the *front door* only; compute stays on EC2 for Kafka + SQLite. |
| ALB / NLB in front of the instance | ~US$16+/month fixed cost exceeds nano; not required for JWT auth. |
| EKS / App Runner / Elastic Beanstalk | Control-plane / platform fees destroy least-cost. |

## How it fits the stack

```text
Browser
  → Cognito Hosted UI (login once)
  → CloudFront Free  →  screen static /api → API Gateway JWT → EC2
       → EC2 t4g.micro origin (SG locked; optional later scale-down to t4g.nano)
            ├── db / EBS     timetable.sqlite, network-schematic.json
            ├── server       Node API + Kafka worker + layout spawn
            └── egress TLS → Darwin RDM Kafka
```

## References

- Deployment plan: [`apps/local-timetable/docs/aws-deployment-plan.md`](../../apps/local-timetable/docs/aws-deployment-plan.md)
- Code / docs: `apps/local-timetable/compose.yaml`, `server/README.md`, `docs/kafka-updates.md`, `docs/kafka-parsing.md`
- Sibling decision: [KDD-006](006-octilinear-network-layout.md)
- Pricing: EC2 On-Demand, EBS gp3, VPC public IPv4, API Gateway, Cognito, CloudFront Free plan (verify at deploy; region eu-west-2 assumed in the cost table)
