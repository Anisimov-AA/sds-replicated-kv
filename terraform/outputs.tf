output "leader_url" {
  description = "Leader-follower: writes go here"
  value       = local.node_urls[0]
}

output "node_urls" {
  description = "All 5 nodes (private IPs, reachable from the load tester)"
  value       = join(",", local.node_urls)
}

output "alb_url" {
  description = "Leaderless: every request goes here"
  value       = "http://${aws_lb.main.dns_name}"
}

output "node_ids" {
  value = join(" ", aws_instance.node[*].id)
}

output "tester_id" {
  value = aws_instance.tester.id
}

output "results_bucket" {
  value = aws_s3_bucket.results.bucket
}

output "registry" {
  value = local.registry
}
