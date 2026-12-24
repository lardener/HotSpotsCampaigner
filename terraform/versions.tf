terraform {
  required_version = ">= 1.6.0"

  required_providers {
    google = {
      source  = "hashicorp/google"
      version = "~> 6.0"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
  }

  # Optional: store state in a GCS bucket (recommended if running from Cloud Shell).
  # Create the bucket first, uncomment below, and run `terraform init -migrate-state`.
  # backend "gcs" {
  #   bucket = "your-project-id-tfstate"
  #   prefix = "hotspotscampaigner/prod"
  # }
}

provider "google" {
  project = var.project_id
  region  = var.region
}
