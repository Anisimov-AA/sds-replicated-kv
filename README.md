# sds-replicated-kv

An in-memory key-value store replicated over 5 nodes, in two versions:

- **Leader-Follower**: 1 leader + 4 followers, configurable write quorum W and read quorum R
  (runs: W=5 R=1, W=1 R=5, W=3 R=3).
- **Leaderless**: 5 equal nodes behind a load balancer, the node that receives a write
  coordinates it to all others (W=5 R=1).

Every write sleeps 200 ms per node and every read 50 ms, so the window in which nodes disagree is
wide enough to measure. A load tester sends a read/write mix on keys that are close in time and
counts stale reads.

**Author:** Aleksei Anisimov

## Structure

| Folder | What it is |
|---|---|
| `kv-node/` | Spring Boot node. Same jar for leader, follower and leaderless node, the role comes from env vars. |
| `load-tester/` | Multithreaded load tester: read/write ratio, local-in-time keys, CSV per request, stale-read count. |
| `plot/` | `plot.py`: latency and read-write interval histograms + summary table from the CSVs. |
| `terraform/` | 5 EC2 nodes, 1 EC2 load tester, ALB, security groups, ECR, S3 bucket for results. |
| `scripts/` | Run all experiments locally or on AWS, push images. |
| `docker-compose.leader.yml`, `docker-compose.leaderless.yml`, `nginx/` | Both databases on one machine. |

## API

| Request | Answer |
|---|---|
| `PUT /kv` `{"key":"a","value":"x"}` | `201 {"key":"a","version":1}`; empty key → 400; a follower → 409 |
| `GET /kv?key=a` | `200 {"key":"a","value":"x","version":1}` or 404 |
| `GET /kv/local_read?key=a` | the value on this node only (for tests) |
| `PUT /kv/replica` `{"key","value","version"}` | internal: a write pushed by the leader / coordinator |

A node that has to be contacted and does not answer → the error is logged and the client gets 503.

## Node configuration (env vars)

| Variable | Meaning |
|---|---|
| `ROLE` | `leader`, `follower` or `leaderless` |
| `FOLLOWER_URLS` | leader only: `http://f1:8080,http://f2:8080,...` |
| `PEER_URLS` | leaderless only: all other nodes |
| `WRITE_QUORUM_SIZE` / `READ_QUORUM_SIZE` | W and R, counting the node itself (1..N) |
| `WRITE_DELAY_MS` / `READ_DELAY_MS` | 200 / 50 by default |

## Requirements

Java 17+, Docker. For AWS: AWS CLI with Learner Lab credentials, Terraform. For graphs: Python with `matplotlib`.
Maven is not needed, `kv-node` and `load-tester` have their own `mvnw`.

## Tests

```
cd kv-node
./mvnw test
```

The tests start real nodes on random ports inside the JVM (about 20 s):
strong consistency with W=5 (leader and followers), the inconsistency window with W=1,
the leaderless inconsistency window, and 503 when a node is down.

## Run locally

```
W=3 R=3 docker compose -f docker-compose.leader.yml up --build     # leader :8080, followers :8081-8084
docker compose -f docker-compose.leaderless.yml up --build          # load balancer :8080, nodes :8081-8085
```

All 16 load-test runs on one machine, then the graphs:

```
scripts/run-local.sh
py plot/plot.py results plots
```

## Run on AWS

```
cd terraform
terraform init
terraform apply                 # nodes boot and wait for the image
cd ..
scripts/push-images.sh          # build + push kv-node and load-tester to ECR
scripts/aws-experiments.sh      # 4 configs x 4 ratios, CSVs into results-aws/
py plot/plot.py results-aws plots
```

`aws-experiments.sh` switches the nodes between configs through SSM (no new instances) and runs the
load tester on its own EC2 in the same subnet. When done: `terraform destroy`.
