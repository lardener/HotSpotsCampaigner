resource "google_container_cluster" "gke" {
  name                = var.cluster_name
  location            = var.region
  enable_autopilot    = true
  network             = data.google_compute_network.vpc.id
  deletion_protection = var.gke_deletion_protection

  # VPC-native cluster required for Autopilot and GKE Gateway NEGs
  ip_allocation_policy {}

  release_channel {
    channel = "REGULAR"
  }

  depends_on = [google_project_service.required]
}
