# urt-lt AWS (Terraform)

IaC for [ADR-002](https://mazer92.atlassian.net/wiki/spaces/URT/pages/98371) / `docs/aws-deployment-plan.md`.

**Creates:** budget, default-VPC EC2 (`t4g.micro` AL2023 arm64 + Docker user-data), IAM (SSM + S3 read), SG, S3 (`fe` / `mca` / `deploy`), and optionally Cognito + HTTP API JWT + CloudFront (S3 + `/api*`).

**Does not create:** Node JWT middleware, FE Cognito wiring, on-box container (use `../run-server.sh`), Kafka SSM secrets (add later).

## Remote state (once per account)

```bash
# Creates tfstate-<account> + tfstate-lock-<account> if missing (idempotent)
../bootstrap-tf-backend.sh
```

State key for this stack: `urt/local-timetable/aws/terraform.tfstate` (other stacks: other keys in the same bucket).

## Apply

The usual way is GitHub: run the `cd-terraform-apply` workflow from `main`, read the summary, then approve it. The commands below are for the first setup, and for seeing a full plan.

```bash
cd apps/local-timetable/deploy/aws/terraform
terraform init
terraform plan
terraform apply
```

Every setting has a default in `variables.tf`, so no `terraform.tfvars` is needed. The one private value is the address for budget alerts. Store it once per account, before the first plan:

```bash
aws ssm put-parameter --region eu-west-2 --name /urt-lt/budget-email --type String --value "<address>"
```

To change it, run the same command with `--overwrite`, then apply.

Compute-only first (no Cognito/CF spend beyond EC2/S3/budget):

```bash
terraform apply -var='enable_front_door=false'
```

## Notes

- `github.tf` lets GitHub Actions assume short-lived roles. The GitHub Environments it names must exist, limited to `main`, before it is applied. See [KDD-009](../../../../../docs/kdd/009-ci-cd.md), section 5.
- API Gateway reaches the server through a private route (`private_link.tf`). Port 8080 is closed to the internet, so the gateway login check cannot be skipped. If nobody uses the site for 60 days, AWS pauses the route and the first requests fail for a few minutes while it restarts.
- The addresses login may return to are built in `cognito.tf` from the CloudFront address. Do not edit them in the console; the next apply would undo it.
- Create the single user with `aws cognito-idp admin-create-user` after apply.
- Host ops scripts stay beside this folder: `setup-host.sh`, `run-server.sh`.
