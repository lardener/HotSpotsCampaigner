data "google_compute_network" "vpc" {
  name       = var.network_name
  depends_on = [google_project_service.required]
}

# Global static external IP referenced by gcp-gateway.yaml (NamedAddress: hotspotscampaigner-ip)
resource "google_compute_global_address" "gateway_ip" {
  name       = "hotspotscampaigner-ip"
  ip_version = "IPV4"

  depends_on = [google_project_service.required]
}

# Private IP allocation & VPC peering for Cloud SQL Private IP
resource "google_compute_global_address" "private_service_range" {
  name          = "google-managed-services-${var.network_name}"
  purpose       = "VPC_PEERING"
  address_type  = "INTERNAL"
  prefix_length = 16
  network       = data.google_compute_network.vpc.id

  depends_on = [google_project_service.required]
}

resource "google_service_networking_connection" "private_vpc_connection" {
  network                 = data.google_compute_network.vpc.id
  service                 = "servicenetworking.googleapis.com"
  reserved_peering_ranges = [google_compute_global_address.private_service_range.name]

  depends_on = [google_project_service.required]
}
