# ai-devsecops-demo

A production-ready Spring Boot REST API demonstrating a full **DevSecOps pipeline** with Maven, SonarQube, Docker, Jenkins, and Kubernetes.

---

## Project Structure

```
ai-devsecops-demo/
├── src/
│   ├── main/java/com/demo/aidevsecops/
│   │   ├── AiDevsecopsApplication.java   # Entry point
│   │   ├── controller/
│   │   │   ├── ProductController.java    # CRUD REST endpoints
│   │   │   └── HealthController.java     # Root health endpoint
│   │   ├── service/
│   │   │   └── ProductService.java       # Business logic + in-memory store
│   │   └── model/
│   │       └── Product.java              # Domain model with validation
│   └── test/java/com/demo/aidevsecops/
│       └── AiDevsecopsApplicationTests.java
├── k8s/
│   ├── deployment.yaml                   # K8s Deployment (2 replicas)
│   └── service.yaml                      # K8s ClusterIP Service
├── Dockerfile                            # Multi-stage build (non-root user)
├── Jenkinsfile                           # Full CI/CD pipeline
├── pom.xml                               # Maven build + SonarQube + JaCoCo
└── README.md
```

---

## API Endpoints

| Method | URL                  | Description        |
|--------|----------------------|--------------------|
| GET    | `/`                  | App info / status  |
| GET    | `/api/products`      | List all products  |
| GET    | `/api/products/{id}` | Get product by ID  |
| POST   | `/api/products`      | Create product     |
| PUT    | `/api/products/{id}` | Update product     |
| DELETE | `/api/products/{id}` | Delete product     |
| GET    | `/actuator/health`   | Health check       |
| GET    | `/actuator/info`     | App info           |

---

## Quick Start (Local)

### Prerequisites
- Java 17+
- Maven 3.9+

```bash
# Run locally
mvn spring-boot:run

# Test
curl http://localhost:8080/api/products
```

---

## Maven Commands

```bash
# Compile
mvn clean compile

# Run tests + generate coverage report
mvn test

# Package JAR
mvn package -DskipTests

# SonarQube analysis (requires running SonarQube instance)
mvn sonar:sonar -Dsonar.token=<your_token>
```

---

## Docker

```bash
# Build image
docker build -t ai-devsecops-demo:latest .

# Run container
docker run -p 8080:8080 ai-devsecops-demo:latest

# Test
curl http://localhost:8080/api/products
```

---

## Kubernetes

```bash
# Update image in deployment (done automatically by Jenkins)
sed -i 's|IMAGE_PLACEHOLDER|your-repo/ai-devsecops-demo:latest|g' k8s/deployment.yaml

# Apply manifests
kubectl apply -f k8s/deployment.yaml
kubectl apply -f k8s/service.yaml

# Check status
kubectl get pods
kubectl get svc

# Port-forward for local testing
kubectl port-forward svc/ai-devsecops-demo 8080:80
```

---

## Jenkins Pipeline Stages

| Stage                | Description                                        |
|----------------------|----------------------------------------------------|
| Checkout             | Pull source from SCM                              |
| Build                | `mvn compile`                                     |
| Unit Tests           | `mvn test` + publish JUnit results                |
| Code Coverage        | JaCoCo report                                     |
| SonarQube Analysis   | Static analysis + security scan                   |
| Quality Gate         | Fail pipeline if Sonar gate fails                 |
| Package JAR          | `mvn package`, archive artifact                   |
| Docker Build         | Multi-stage Docker image                          |
| Docker Push          | Push to Docker Hub                                |
| Deploy to Kubernetes | `kubectl apply` + rollout status check            |

### Jenkins Setup Checklist
1. Add `sonar-token` credential (Secret Text) in Jenkins
2. Add `docker-hub-creds` credential (Username/Password) in Jenkins
3. Configure SonarQube server under **Manage Jenkins → System → SonarQube servers**
4. Update `DOCKER_REPO` in `Jenkinsfile` with your Docker Hub username

---

## DevSec Highlights

- **Non-root container** — Dockerfile creates and runs as `appuser`
- **Resource limits** — CPU/memory requests and limits on K8s pods
- **Liveness & Readiness probes** — `/actuator/health/liveness` and `/readiness`
- **SonarQube Quality Gate** — pipeline aborts on gate failure
- **JaCoCo coverage** — feeds into Sonar for coverage enforcement
- **Input validation** — `@Valid` annotations on all POST/PUT endpoints
- **Rolling deployment** — zero-downtime updates via `RollingUpdate` strategy
