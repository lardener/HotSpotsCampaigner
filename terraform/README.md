# HotSpots Campaigner — GCP Terraform Module

Provisions the Google Cloud foundation required to run HotSpots Campaigner on GKE Autopilot:

- Required GCP service APIs
- VPC Private Services Access (for Cloud SQL Private IP) and reserved Global Static IP (`hotspotscampaigner-ip`)
- Artifact Registry Docker repository (`hotspotscampaigner`) with 10-version retention cleanup
- Cloud SQL for MySQL 8.0 (`BT_Campaigner` database + application user)
- GKE Autopilot cluster (`hotspotscampaigner-gke`)
- Certificate Manager DNS authorization, Google-managed certificate, and certificate map (`hotspotscampaigner-certmap`)
- Optional Cloud DNS public zone (`enable_cloud_dns = true`)
- GitHub Actions Workload Identity Federation (keyless OIDC authentication)

## Quick Start (Google Cloud Shell — no local install required)

1. Open **Google Cloud Shell** in the GCP Console and clone the repository:
   ```bash
   git clone https://github.com/lardener/HotSpotsCampaigner.git
   cd HotSpotsCampaigner/terraform
   ```
2. Copy the example variables file and set your `project_id`:
   ```bash
   cp terraform.tfvars.example terraform.tfvars
   ```
3. Initialize and apply (takes ~10–15 minutes on first run):
   ```bash
   terraform init
   terraform apply
   ```
4. Read the generated outputs for GitHub Actions and DNS validation:
   ```bash
   terraform output github_variables
   terraform output github_secrets
   terraform output tls_dns_authorization_record
   terraform output gateway_static_ip
   ```
5. Create the Kubernetes namespace and secrets (`db-secret` and `auth0-secret`):
   ```bash
   terraform output -raw next_steps_commands
   ```
6. Add the `_acme-challenge` CNAME record from `tls_dns_authorization_record` to your DNS provider so Google issues the TLS certificate before cutover, then trigger **Deploy to GKE** (`.github/workflows/deploy-gcp.yml`) in GitHub Actions.

> **Security Note:** `terraform.tfstate` stores the generated `db_password`. For long-term use, enable the GCS remote `backend "gcs"` block in `versions.tf` on a private bucket with restricted IAM access, and never commit `terraform.tfvars` or `*.tfstate*`.
