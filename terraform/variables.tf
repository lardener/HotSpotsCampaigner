variable "project_id" {
  description = "Google Cloud Project ID."
  type        = string
}

variable "region" {
  description = "Primary GCP region for GKE, Cloud SQL, and Artifact Registry."
  type        = string
  default     = "us-central1"
}

variable "network_name" {
  description = "Existing VPC network name used by GKE and Cloud SQL Private Services Access."
  type        = string
  default     = "default"
}

variable "github_repo" {
  description = "GitHub repository in owner/name format allowed to deploy via Workload Identity Federation."
  type        = string
  default     = "lardener/HotSpotsCampaigner"
}

variable "domain_name" {
  description = "Primary apex domain name for the application."
  type        = string
  default     = "hotspotscampaigner.app"
}

variable "cluster_name" {
  description = "Name of the GKE Autopilot cluster."
  type        = string
  default     = "hotspotscampaigner-gke"
}

variable "artifact_registry_repo" {
  description = "Artifact Registry Docker repository ID."
  type        = string
  default     = "hotspotscampaigner"
}

variable "db_instance_name" {
  description = "Cloud SQL for MySQL instance name."
  type        = string
  default     = "hotspotscampaigner-db"
}

variable "db_tier" {
  description = "Cloud SQL machine tier (e.g., db-f1-micro for hobby/dev, db-g1-small for balanced, db-custom-1-3840 for SLA)."
  type        = string
  default     = "db-f1-micro"
}

variable "db_disk_size_gb" {
  description = "Initial Cloud SQL SSD storage size in GB."
  type        = number
  default     = 10
}

variable "db_name" {
  description = "MySQL schema name expected by backend-config."
  type        = string
  default     = "BT_Campaigner"
}

variable "db_user" {
  description = "MySQL application username."
  type        = string
  default     = "campaigner_db_user"
}

variable "db_deletion_protection" {
  description = "Enable deletion protection on the Cloud SQL instance (recommended true once live data is imported)."
  type        = bool
  default     = false
}

variable "gke_deletion_protection" {
  description = "Enable deletion protection on the GKE cluster."
  type        = bool
  default     = false
}

variable "enable_cloud_dns" {
  description = "Create a Cloud DNS public managed zone (set true when moving DNS to Google Cloud DNS)."
  type        = bool
  default     = false
}
