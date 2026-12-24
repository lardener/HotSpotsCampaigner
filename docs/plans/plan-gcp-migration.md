# Plan: OVHcloud to Google Cloud (GKE) Migration

## Goal

Migrate HotSpots Campaigner (`hotspotscampaigner.app`) from OVHcloud Managed Kubernetes + OVHcloud Managed MySQL + OVH Container Registry to Google Cloud (**GKE Autopilot + GKE Gateway API + Cloud SQL for MySQL + Artifact Registry + Cloud DNS**), with minimal downtime and zero changes to application code.

---

## Target Architecture & Key Manifests

| Concern | OVHcloud (Previous) | Google Cloud (New) | Files |
| :--- | :--- | :--- | :--- |
| **Namespace** | `battletech-campaigner` | `battletech-campaigner` | `gcp-namespace.yaml` |
| **Compute** | OVH MKS | GKE Autopilot (1 cluster free control plane via $74.40/mo credit) | `gcp-backend-deployment.yaml`, `gcp-frontend-deployment.yaml` |
| **ConfigMaps** | OVH MySQL host (`ovh.us:28323`) | Cloud SQL Private IP (`:3306`) | `gcp-backend-configmap.yaml`, `gcp-frontend-configmap.yaml` |
| **Ingress & Routing** | `ingress-nginx` + regex `rewrite-target` | GKE Gateway (`gke-l7-global-external-managed`) + `HTTPRoute` (`URLRewrite`) | `gcp-gateway.yaml`, `gcp-httproute.yaml` |
| **Sticky Sessions** | `nginx.ingress.kubernetes.io/affinity: cookie` | `GCPBackendPolicy` (`GENERATED_COOKIE`, TTL `172800s`) | `gcp-backend-policy.yaml` |
| **LB Health Checks** | NGINX default | `HealthCheckPolicy` (`TCP` for backend until `/actuator/health` exists; `HTTP /` for frontend) | `gcp-backend-policy.yaml` |
| **TLS Certificates** | Manual Sectigo PEM secret (`hotspotscampaigner-tls`) | GCP Certificate Manager (Google-managed, `$0/mo`, auto-renewing) | `gcp-gateway.yaml` |
| **Container Registry** | OVH Harbor (`...container-registry.ovh.us`) | Artifact Registry (`<region>-docker.pkg.dev`) | `.github/workflows/deploy-gcp.yml` |
| **MySQL Database** | OVH Managed MySQL (`BT_Campaigner`) | Cloud SQL for MySQL 8.x (Private IP) | — |
| **DNS / Domain** | External DNS / Registrar | Cloud DNS (or Cloudflare) + optional Cloud Domains transfer (`$14/yr` `.app`) | — |

---

## Estimated Monthly Cost (US Region: `us-east1` / `us-central1`)

- **Budget / Hobby (`db-f1-micro` Enterprise, no SLA)**: **~$63–$68/mo**
  - GKE Autopilot (`0.80 vCPU`, `1.375 GiB` pod requests): ~$32/mo (control plane `$0` via free credit)
  - Gateway / External ALB forwarding rule + traffic: ~$18.50/mo
  - Cloud SQL `db-f1-micro` (Private IP, 10 GB SSD + backups): ~$11–$14/mo
  - Artifact Registry + Cloud DNS + domain renewal amortized: ~$1.70/mo
- **Balanced Production (`db-g1-small` Enterprise, no SLA)**: **~$82–$86/mo**
- **HA Production (`db-custom-1-3840` Regional HA + SLA)**: **~$178–$218/mo**

*(Note: Keep GKE nodes on default public VPC egress so Auth0 outbound calls do not require Cloud NAT; if strict private nodes are enabled later, add ~$7–$10/mo for Cloud NAT.)*

---

## Phased Migration Checklist

> **Automated Provisioning Option (`terraform/`)**: You can provision Phases 1, 2 (instance/DB/user), 3 (GKE + Certificate Manager), and 4 (Workload Identity Federation) in one pass using the module in `terraform/` (see `terraform/README.md`). Check off the equivalent steps below once `terraform apply` completes, or run the manual `gcloud` commands.

### Phase 0 — Terraform Bootstrap (Recommended Fast Path)
- [x] Open Google Cloud Shell (or local terminal with `gcloud` + `terraform`), copy `terraform/terraform.tfvars.example` to `terraform/terraform.tfvars`, and set `project_id` (`hotspotscampaigner-gcp`, `us-central1`, `db-f1-micro`).
- [ ] *(Optional)* Create a private GCS bucket and configure `backend "gcs"` in `terraform/versions.tf`.
- [x] Run `terraform init` and `terraform apply` inside `terraform/` (29 resources created).
- [x] Run `terraform output` to retrieve `github_variables`, `github_secrets`, `tls_dns_authorization_record`, `gateway_static_ip`, and `next_steps_commands`.

### Phase 1 — GCP Project, APIs, Networking & Registry
- [x] Create/select GCP project (`hotspotscampaigner-gcp`) and link billing account.
- [x] Choose primary region (`us-central1`).
- [x] Enable required APIs (via Terraform):
  ```bash
  gcloud services enable \
    container.googleapis.com \
    sqladmin.googleapis.com \
    artifactregistry.googleapis.com \
    certificatemanager.googleapis.com \
    dns.googleapis.com \
    servicenetworking.googleapis.com \
    compute.googleapis.com \
    iamcredentials.googleapis.com
  ```
- [x] Reserve a global static IP for the Gateway (`34.117.173.8`):
  ```bash
  gcloud compute addresses create hotspotscampaigner-ip --global
  gcloud compute addresses describe hotspotscampaigner-ip --global --format="value(address)"
  ```
- [x] Configure Private Services Access on the `default` VPC (for Cloud SQL Private IP):
  ```bash
  gcloud compute addresses create google-managed-services-default \
    --global --purpose=VPC_PEERING --prefix-length=16 --network=default
  gcloud services vpc-peerings connect \
    --service=servicenetworking.googleapis.com \
    --ranges=google-managed-services-default --network=default
  ```
- [x] Create Artifact Registry Docker repository + cleanup policy (`hotspotscampaigner` in `us-central1`):
  ```bash
  gcloud artifacts repositories create hotspotscampaigner \
    --repository-format=docker --location=us-east1
  ```

### Phase 2 — Cloud SQL for MySQL & Data Migration
- [x] Provision Cloud SQL for MySQL 8.0 with **Private IP only** (`hotspotscampaigner-db`, `db-f1-micro` in `us-central1`):
  ```bash
  gcloud sql instances create hotspotscampaigner-db \
    --database-version=MYSQL_8_0 \
    --tier=db-g1-small \
    --region=us-east1 \
    --network=default \
    --no-assign-ip \
    --storage-type=SSD \
    --storage-size=20GB \
    --storage-auto-increase \
    --backup-start-time=03:00
  ```
- [x] Record the Cloud SQL **Private IP** (`10.40.0.3`).
- [x] Create database `BT_Campaigner` (utf8mb4) and application user matching `db-secret` (`campaigner_db_user`):
  ```bash
  gcloud sql databases create BT_Campaigner --instance=hotspotscampaigner-db --charset=utf8mb4 --collation=utf8mb4_unicode_ci
  gcloud sql users create <MYSQL_USER> --instance=hotspotscampaigner-db --host=% --password=<MYSQL_PASSWORD>
  ```
- [ ] Dry-run database export from OVHcloud Managed MySQL (`mysql-2a5dc0cc-oc875d50b.database.cloud.ovh.us:28323`):
  ```bash
  mysqldump -h mysql-2a5dc0cc-oc875d50b.database.cloud.ovh.us -P 28323 \
    -u <OVH_USER> -p --ssl-mode=REQUIRED \
    --single-transaction --routines --triggers --set-gtid-purged=OFF \
    BT_Campaigner > bt_campaigner_dump.sql
  ```
- [ ] Test-import `bt_campaigner_dump.sql` into Cloud SQL via a temporary GCS bucket (`gcloud sql import sql`) and verify `flyway_schema_history` shows all migrations through `V22`.

### Phase 3 — GKE Autopilot, TLS (Pre-Provisioned) & K8s Secrets
- [x] Create GKE Autopilot cluster (`hotspotscampaigner-gke` in `us-central1`):
  ```bash
  gcloud container clusters create-auto hotspotscampaigner-gke \
    --region=us-east1
  ```
- [ ] Pre-provision Google-managed TLS via **Certificate Manager DNS Authorization** (allows certificate issuance *before* DNS cutover):
  1. Create DNS authorization for `hotspotscampaigner.app` and add the returned `_acme-challenge` CNAME record in your current DNS provider.
  2. Create Google-managed certificate covering `hotspotscampaigner.app` and `www.hotspotscampaigner.app` referencing the DNS authorization.
  3. Create certificate map `hotspotscampaigner-certmap` and entries for both hostnames.
  4. Verify certificate status reaches `ACTIVE` before cutover (`gcloud certificate-manager certificates describe ...`).
- [x] Apply namespace and recreate Kubernetes secrets (`auth0-secret`, `db-secret`) in `battletech-campaigner` (`ssl_cert/gcp-auth0-secret.yaml`, `ssl_cert/gcp-db-secret.yaml`):
  ```bash
  kubectl apply -f gcp-namespace.yaml
  kubectl apply -n battletech-campaigner -f ssl_cert/ovhcloud-auth0-secret.yaml
  kubectl create secret generic db-secret -n battletech-campaigner \
    --from-literal=MYSQL_USER=<MYSQL_USER> \
    --from-literal=MYSQL_PASSWORD=<MYSQL_PASSWORD>
  ```
- [x] Update `gcp-backend-configmap.yaml` (`MYSQL_HOST: "10.40.0.3"`) or set GitHub repository variable `GCP_MYSQL_HOST`.

### Phase 4 — GitHub Actions CI/CD (Workload Identity Federation)
- [x] Create a GCP Service Account for deployments (`github-deployer@hotspotscampaigner-gcp.iam.gserviceaccount.com`) with roles:
  - `roles/artifactregistry.writer`
  - `roles/container.developer`
- [x] Create a Workload Identity Pool & OIDC Provider scoped to `lardener/HotSpotsCampaigner`.
- [ ] Configure GitHub repository **Variables**:
  - `GCP_PROJECT_ID`
  - `GCP_REGION` (e.g., `us-east1`)
  - `GKE_CLUSTER_NAME` (e.g., `hotspotscampaigner-gke`)
  - `AR_REPO` (e.g., `hotspotscampaigner`)
  - `GCP_MYSQL_HOST` (Cloud SQL Private IP)
- [ ] Configure GitHub repository **Secrets**:
  - `GCP_WORKLOAD_IDENTITY_PROVIDER`
  - `GCP_DEPLOY_SERVICE_ACCOUNT`
- [ ] Run `.github/workflows/deploy-gcp.yml` with `dry_run: true`, then `dry_run: false` to deploy workloads, Gateway, `HTTPRoute`, and policies.
- [ ] Verify Gateway is `Programmed=True`, backend/frontend NEGs are `HEALTHY`, and pods are `Running`.

### Phase 5 — Final Data Sync, DNS Cutover & Domain
- [ ] Decide domain registrar/DNS approach:
  - **Option A (Recommended)**: Keep `hotspotscampaigner.app` at current registrar; optionally migrate DNS hosting to **Cloud DNS** (`$0.20/mo` zone).
  - **Option B**: Transfer domain registration to **Google Cloud Domains** (backed by Squarespace; `$14/yr` `.app` renewal) after unlocking domain and obtaining EPP code. *(Note: do not transfer registrar during the same window as IP cutover—do registrar transfer either before or after.)*
- [ ] Lower DNS `A` record TTL for `hotspotscampaigner.app` and `www.hotspotscampaigner.app` to `60s`–`300s` 24 hours prior to cutover.
- [ ] Perform final cutover:
  1. Scale OVHcloud `backend-deployment` to `0` (brief maintenance window to freeze DB writes).
  2. Run fresh `mysqldump` from OVHcloud MySQL and import into Cloud SQL (`BT_Campaigner`).
  3. Restart/rollout `backend-deployment` in GKE so Flyway validates schema and R2DBC connects to the fresh data.
  4. Test end-to-end against the GCP Gateway IP using a local `/etc/hosts` override for `hotspotscampaigner.app` (GraphQL queries, Auth0 login `/login/oauth2/code/auth0`, `/logout`, WebSocket subscriptions).
  5. Switch public DNS `A` records for `hotspotscampaigner.app` and `www.hotspotscampaigner.app` to the `hotspotscampaigner-ip` address.

### Phase 6 — Post-Cutover Verification & OVHcloud Cleanup
- [ ] Monitor GCP Cloud Logging and Cloud Load Balancing metrics for 48–72 hours (watch for 5xx responses, OAuth2 state mismatches, or DB connection pool errors).
- [ ] Verify sticky sessions across the 2 backend replicas (`GSSA` cookie issued by `GCPBackendPolicy`).
- [ ] Once `docs/plans/plan-observability.md` adds `/actuator/health`, update `backend-healthcheck-policy` in `gcp-backend-policy.yaml` from `TCP` to `HTTP` (`requestPath: /actuator/health`).
- [ ] After 72 hours of clean operation, archive/delete OVHcloud MKS cluster, OVHcloud Managed MySQL (after taking a final backup), and OVH Container Registry, and retire `.github/workflows/deploy.yml` / `ovhcloud-*.yaml`.
