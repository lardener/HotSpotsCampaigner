output "github_variables" {
  description = "Values to set under GitHub Repository Settings -> Secrets and variables -> Actions -> Variables."
  value = {
    GCP_PROJECT_ID   = var.project_id
    GCP_REGION       = var.region
    GKE_CLUSTER_NAME = google_container_cluster.gke.name
    AR_REPO          = google_artifact_registry_repository.containers.repository_id
    GCP_MYSQL_HOST   = google_sql_database_instance.mysql.private_ip_address
  }
}

output "github_secrets" {
  description = "Values to set under GitHub Repository Settings -> Secrets and variables -> Actions -> Secrets."
  value = {
    GCP_WORKLOAD_IDENTITY_PROVIDER = google_iam_workload_identity_pool_provider.github.name
    GCP_DEPLOY_SERVICE_ACCOUNT     = google_service_account.github_deployer.email
  }
}

output "gateway_static_ip" {
  description = "Reserved global static IPv4 address for the GKE Gateway (point DNS A records here at cutover)."
  value       = google_compute_global_address.gateway_ip.address
}

output "tls_dns_authorization_record" {
  description = "Add this CNAME record to your DNS provider so Certificate Manager issues the TLS cert before DNS cutover."
  value       = google_certificate_manager_dns_authorization.apex.dns_resource_record[0]
}

output "cloud_dns_name_servers" {
  description = "Cloud DNS name servers (populated only when enable_cloud_dns = true)."
  value       = var.enable_cloud_dns ? google_dns_managed_zone.app_zone[0].name_servers : []
}

output "db_user" {
  description = "MySQL username created in Cloud SQL."
  value       = google_sql_user.app_user.name
}

output "db_password" {
  description = "Generated MySQL password (run `terraform output -raw db_password` to read it for kubectl create secret)."
  value       = random_password.db_password.result
  sensitive   = true
}

output "next_steps_commands" {
  description = "Commands to fetch GKE credentials and create the Kubernetes secrets."
  value       = <<-EOT
    gcloud container clusters get-credentials ${google_container_cluster.gke.name} --region ${var.region} --project ${var.project_id}
    kubectl apply -f ../gcp-namespace.yaml
    kubectl create secret generic db-secret -n battletech-campaigner \
      --from-literal=MYSQL_USER=${google_sql_user.app_user.name} \
      --from-literal=MYSQL_PASSWORD="$(terraform output -raw db_password)"
    # Also create auth0-secret in namespace battletech-campaigner (e.g., kubectl apply -n battletech-campaigner -f ../ssl_cert/ovhcloud-auth0-secret.yaml)
  EOT
}
