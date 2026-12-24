resource "google_certificate_manager_dns_authorization" "apex" {
  name        = "hotspotscampaigner-dns-auth"
  description = "DNS authorization for ${var.domain_name} and *.${var.domain_name}"
  domain      = var.domain_name

  depends_on = [google_project_service.required]
}

resource "google_certificate_manager_certificate" "app_cert" {
  name        = "hotspotscampaigner-cert"
  description = "Google-managed certificate for ${var.domain_name} and *.${var.domain_name}"
  scope       = "DEFAULT"

  managed {
    domains = [
      var.domain_name,
      "*.${var.domain_name}",
    ]
    dns_authorizations = [
      google_certificate_manager_dns_authorization.apex.id,
    ]
  }
}

# Referenced by gcp-gateway.yaml annotation: networking.gke.io/certmap: hotspotscampaigner-certmap
resource "google_certificate_manager_certificate_map" "app_certmap" {
  name        = "hotspotscampaigner-certmap"
  description = "Certificate map for HotSpots Campaigner Gateway"

  depends_on = [google_project_service.required]
}

resource "google_certificate_manager_certificate_map_entry" "apex" {
  name         = "hotspotscampaigner-apex"
  map          = google_certificate_manager_certificate_map.app_certmap.name
  hostname     = var.domain_name
  certificates = [google_certificate_manager_certificate.app_cert.id]
}

resource "google_certificate_manager_certificate_map_entry" "wildcard" {
  name         = "hotspotscampaigner-wildcard"
  map          = google_certificate_manager_certificate_map.app_certmap.name
  hostname     = "*.${var.domain_name}"
  certificates = [google_certificate_manager_certificate.app_cert.id]
}

# Optional Cloud DNS zone (enable when ready to host DNS in GCP)
resource "google_dns_managed_zone" "app_zone" {
  count = var.enable_cloud_dns ? 1 : 0

  name        = "hotspotscampaigner-zone"
  dns_name    = "${var.domain_name}."
  description = "Public DNS zone for ${var.domain_name}"

  depends_on = [google_project_service.required]
}

resource "google_dns_record_set" "acme_cname" {
  count = var.enable_cloud_dns ? 1 : 0

  managed_zone = google_dns_managed_zone.app_zone[0].name
  name         = google_certificate_manager_dns_authorization.apex.dns_resource_record[0].name
  type         = google_certificate_manager_dns_authorization.apex.dns_resource_record[0].type
  ttl          = 60
  rrdatas      = [google_certificate_manager_dns_authorization.apex.dns_resource_record[0].data]
}
