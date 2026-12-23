# E-commerce DevOps Pipeline

This repository contains an existing Java 17 / Spring Boot e-commerce web application and its delivery configuration. It is not a React or npm application. The application uses Thymeleaf, Spring Security, Spring Data JPA, and MySQL.

The deployment files are templates: a successful AWS deployment requires a configured GitHub repository, Jenkins agent, ECR repository, EC2 instance, database, IAM roles, and secrets. No AWS deployment is performed by this repository alone.

## Application features

- Customer registration, login, product browsing, and shopping cart.
- Admin product/category/customer management.
- BCrypt password storage and role-based Spring Security.
- Docker Compose for local MySQL and application development.

## Architecture

```text
Pull request / push
        |
        v
GitHub Actions: Java 17 -> Maven clean verify -> JUnit reports
        |
        +-- Pull request / non-main push: CI only
        |
        +-- Successful push to main: upload tested JAR -> trigger Jenkins
                                                    |
                                                    v
                              retrieve same JAR and JUnit reports
                                                    |
                            Docker build -> push commit-SHA image to ECR
                                                    |
                          Ansible configures EC2 and deploys the image
                                                    |
                                    health check -> rollback on failure

Spring Actuator -> Prometheus -> Grafana
EC2 / Docker logs and host metrics -> CloudWatch Agent -> CloudWatch
```

GitHub Actions is the only Maven build/test pipeline. Jenkins does not rebuild the application: it downloads the exact JAR and test reports produced by the successful GitHub Actions run. Only the `main` branch triggers deployment. Configure branch protection and merge reviewed changes to `main` for production delivery. The repository currently uses `develop` as its GitHub default branch, so pushes there run CI but do not deploy.

## Technology stack

- Java 17, Spring Boot 3.1.5, Maven, JUnit 5
- Spring MVC, Thymeleaf, Spring Security, Spring Data JPA
- MySQL 8
- Docker / Docker Compose
- GitHub Actions, Jenkins, AWS ECR, Amazon Linux 2023 EC2, Ansible
- Spring Boot Actuator, Micrometer Prometheus, Prometheus, Grafana, CloudWatch Agent

## Repository structure

```text
.
|-- .github/workflows/ci.yml
|-- ansible.cfg
|-- ansible/
|   |-- inventory/hosts.ini.example
|   |-- playbooks/
|   |   |-- server_setup.yml
|   |   |-- deploy_application.yml
|   |   `-- rollback_application.yml
|   `-- roles/docker/tasks/main.yml
|-- monitoring/
|   |-- compose.yml
|   |-- prometheus/
|   |-- grafana/
|   `-- cloudwatch/
|-- src/main/java/com/ecomm/
|   |-- config/
|   |-- controller/
|   |-- model/
|   |-- repository/
|   `-- service/
|-- src/main/resources/
|   |-- application.properties
|   |-- static/
|   `-- templates/
|-- src/test/java/com/ecomm/
|-- .dockerignore
|-- .gitignore
|-- Dockerfile
|-- Jenkinsfile
|-- docker-compose.yml
|-- init.sql
`-- pom.xml
```

## Prerequisites

For local development:

- Git
- JDK 17 (the Maven build also works on a newer JDK configured to target Java 17)
- Maven 3.9 or newer
- Docker Desktop with its Linux container engine running, for Compose

For AWS deployment:

- An AWS account and an existing ECR repository.
- An Amazon Linux 2023 EC2 instance with a reachable MySQL database (for production, use a managed database such as RDS).
- An EC2 instance profile with ECR pull and CloudWatch Agent permissions.
- A Linux Jenkins agent with Docker, AWS CLI, Ansible, `curl`, and `unzip`.
- Jenkins network access to the EC2 SSH endpoint and GitHub Actions artifacts.
- A DNS/TLS ingress layer such as an Application Load Balancer before exposing the application publicly.

## Local setup (Windows PowerShell)

From the repository directory:

```powershell
Copy-Item .env.example .env
notepad .env
```

Set unique values for `DB_PASSWORD` and `MYSQL_ROOT_PASSWORD`. Optionally set `BOOTSTRAP_ADMIN_USERNAME`, `BOOTSTRAP_ADMIN_PASSWORD`, and `BOOTSTRAP_ADMIN_EMAIL` to create an initial admin account on a fresh database. Do not commit `.env`. There is no hardcoded admin username/password.

Build and test the Java application:

```powershell
mvn --batch-mode clean verify
```

Start the local MySQL and application containers (the Docker image uses the JAR built above):

```powershell
docker compose up --build -d
docker compose ps
```

Open `http://localhost:8080`. Stop the services while preserving the database:

```powershell
docker compose down
```

`docker compose down --volumes` also deletes the local database volume and its data.

To run Spring Boot directly, keep MySQL running and set the connection values for the current PowerShell session:

```powershell
$env:DB_HOST = 'localhost'
$env:DB_PORT = '3306'
$env:DB_NAME = 'ecommjava'
$env:DB_USER = 'ecomm_app'
$env:DB_PASSWORD = '<your-local-database-password>'
mvn spring-boot:run
```

The configured MySQL user must be allowed to create/use `ecommjava`. For a local MySQL instance, create a dedicated user instead of reusing production credentials:

```sql
CREATE DATABASE ecommjava;
CREATE USER 'ecomm_app'@'localhost' IDENTIFIED BY '<choose-a-local-password>';
GRANT ALL PRIVILEGES ON ecommjava.* TO 'ecomm_app'@'localhost';
```

## Maven build and tests

```powershell
mvn --batch-mode clean verify
```

The command compiles the application, runs JUnit tests, and packages `target/ecommerce-devops-0.0.1-SNAPSHOT.jar`. Surefire XML reports are written to `target/surefire-reports/`. The focused controller and service tests do not require a running MySQL database.

## GitHub Actions

`.github/workflows/ci.yml` runs Maven verification on every push and pull request. Test reports are uploaded even when tests fail. The tested JAR is uploaded only after a successful push to `main`; failed builds/tests cannot trigger deployment.

Configure these GitHub repository **Secrets** for automatic Jenkins triggering:

| Secret | Value |
| --- | --- |
| `JENKINS_URL` | HTTPS base URL reachable from GitHub-hosted runners |
| `JENKINS_USER` | Jenkins service account username |
| `JENKINS_API_TOKEN` | API token for that account, with permission to build only the deployment job |

Configure these GitHub repository **Variables** (not secrets):

| Variable | Value |
| --- | --- |
| `JENKINS_JOB_PATH` | Jenkins URL path, e.g. `job/ecommerce-deploy` (folder jobs use `job/folder/job/name`) |
| `AWS_REGION` | AWS region containing the ECR repository and EC2 host |
| `ECR_REGISTRY` | ECR registry hostname, e.g. `<account-id>.dkr.ecr.<region>.amazonaws.com` |
| `ECR_REPOSITORY` | Existing ECR repository name |

Protect `main` with required pull-request reviews and the `Build and test (Java 17)` check. Do not add AWS credentials to GitHub Actions: AWS operations happen on the Jenkins agent and EC2 instance roles.

## Git workflow

- `main` is the protected release branch; a successful push there is eligible for deployment.
- Use `develop` for integration and `feature/<short-name>` for individual work.
- Open pull requests instead of pushing directly to `main`; require the GitHub Actions check to pass.
- Use short, descriptive commit messages (for example, `fix: validate customer registration`).

Example from Windows PowerShell:

```powershell
git switch develop
git pull
git switch -c feature/describe-change
git add .
git commit -m "feat: describe change"
git push --set-upstream origin feature/describe-change
```

## Jenkins configuration

Create a Jenkins Pipeline job named to match `JENKINS_JOB_PATH`, configure it to load `Jenkinsfile` from this repository's `main` branch, and allow parameterized builds. Do not enable a direct GitHub push trigger on this job: the successful GitHub Actions workflow calls Jenkins after CI and passes the commit SHA and artifact ID. This ordering prevents competing deployments and avoids rebuilding the JAR.

Install/configure Jenkins plugins for Pipeline, Git, JUnit, Credentials Binding, and SSH credentials. The Linux Jenkins agent must have Docker, AWS CLI, Ansible, `curl`, and `unzip`; its Docker daemon must be available to the job.

Create these Jenkins credentials with the exact IDs used by `Jenkinsfile`:

| Credential ID | Jenkins type | Contents |
| --- | --- | --- |
| `github-actions-read-token` | Secret text | Fine-grained GitHub token with Actions read access to this repository, used to download the short-lived CI artifact |
| `ecommerce-ansible-inventory` | Secret file | Ansible inventory with the EC2 private address and `ecommerce` group; start from `ansible/inventory/hosts.ini.example` |
| `ecommerce-ec2-ssh-key` | SSH username with private key | Restricted SSH key for the EC2 `ec2-user` account |
| `ecommerce-app-env` | Secret file | Production `.env` values for database connection and optional bootstrap admin |
| `ecommerce-monitoring-env` | Secret file | `GF_SECURITY_ADMIN_USER` and a unique `GF_SECURITY_ADMIN_PASSWORD` for Grafana |

Attach an IAM role to the Jenkins agent instead of storing AWS access keys. Grant it only ECR login and push permissions for the configured repository. The GitHub API token should be read-only; the Jenkins API token should only build the configured job.

## Docker image and ECR

The Dockerfile packages the already-tested JAR into a Java 17 runtime image, runs as a non-root user, and checks the private Actuator health endpoint. Build locally after `mvn clean verify`:

```powershell
docker build --build-arg BUILD_REF=local -t ecommerce-devops:local .
```

Jenkins tags images with the full commit SHA and Jenkins build number. It authenticates using `aws ecr get-login-password` and the Jenkins agent's IAM role. Create the ECR repository before triggering a deployment; repository creation and AWS IAM setup are infrastructure prerequisites, not performed by the pipeline.

For a one-time ECR repository setup from PowerShell, after configuring the AWS CLI profile:

```powershell
$region = '<your-aws-region>'
$ecrRepository = '<your-ecr-repository>'
aws ecr create-repository --repository-name $ecrRepository --image-scanning-configuration scanOnPush=true --region $region
```

The Jenkins agent role needs `ecr:GetAuthorizationToken` and repository-scoped ECR upload actions (`BatchCheckLayerAvailability`, `CompleteLayerUpload`, `InitiateLayerUpload`, `PutImage`, and `UploadLayerPart`). The EC2 instance role needs `ecr:GetAuthorizationToken`, `BatchCheckLayerAvailability`, `BatchGetImage`, and `GetDownloadUrlForLayer` for the configured repository, plus CloudWatch Agent permissions. Keep `ecr:GetAuthorizationToken` scoped as AWS requires and restrict repository actions to this repository.

## EC2 and Ansible deployment

The playbooks target **Amazon Linux 2023** and use the EC2 instance profile for ECR pulls and CloudWatch. The instance role needs ECR read permissions and CloudWatch Agent permissions (for example, `CloudWatchAgentServerPolicy`, scoped further for production). Do not place access keys in inventory or playbooks.

Prepare the inventory as a Jenkins secret file based on `ansible/inventory/hosts.ini.example`. The instance security group should allow:

- TCP 22 only from the Jenkins agent/network.
- TCP 8080 only from the intended application ingress (prefer an ALB).
- No public access to 3306 or the management/metrics port 8081.
- No public access to Grafana (3000) or Prometheus (9090); use a private network or SSH tunnel.

The app environment secret file must contain at least:

```text
DB_HOST=<reachable MySQL hostname>
DB_PORT=3306
DB_NAME=ecommjava
DB_USER=<application database user>
DB_PASSWORD=<database password>
JPA_DDL_AUTO=validate
```

On its first startup, an admin account is created only if both `BOOTSTRAP_ADMIN_USERNAME` and `BOOTSTRAP_ADMIN_PASSWORD` are explicitly provided. The secret file is installed on EC2 as root-readable only. After initial provisioning, rotate/remove bootstrap credentials as appropriate.

To run the playbooks from a configured Linux Ansible controller (the Jenkins agent is the normal controller):

```sh
ansible-playbook -i ansible/inventory/hosts.ini --private-key /secure/path/ec2.pem -u ec2-user ansible/playbooks/server_setup.yml -e aws_region=<region>
ansible-playbook -i ansible/inventory/hosts.ini --private-key /secure/path/ec2.pem -u ec2-user ansible/playbooks/deploy_application.yml -e aws_region=<region> -e ecr_registry=<registry> -e ecr_repository=<repository> -e image_tag=<40-character-commit-sha> -e app_env_source=/secure/path/app.env
```

`server_setup.yml` installs Docker/AWS CLI/CloudWatch Agent and configures host log/metric collection. `deploy_application.yml` saves the prior image and environment, pulls the requested ECR tag, replaces the container, and waits for Actuator health. If a deployment/verification stage fails, Jenkins runs `rollback_application.yml` to restore the saved image and environment. A first deployment has no previous image to restore; in that case rollback is impossible and the Jenkins job reports it explicitly. The application requires an independently provisioned, reachable MySQL database; these playbooks do not create an RDS instance.

## Monitoring and logging

Actuator runs on container port 8081 with only health and Prometheus metrics enabled. Compose and the EC2 deployment do not publish 8081 to the host; Prometheus reaches it over the private Docker network. Health details are hidden.

For local monitoring, first start the application Compose stack, set `GF_SECURITY_ADMIN_PASSWORD` in `.env`, then run:

```powershell
docker compose --env-file .env -f monitoring/compose.yml up -d
```

Grafana is at `http://localhost:3000`; Prometheus is at `http://localhost:9090`. Both host bindings are loopback-only. The supplied dashboard covers request rate, JVM heap, host CPU, and host memory. Prometheus rules flag application scrape downtime and high JVM/host resource use. Node Exporter requires a Linux Docker host; Docker Desktop may not provide accurate Windows host metrics.

During Jenkins deployment, Ansible starts Prometheus, Grafana, and Node Exporter on EC2 as well. Grafana and Prometheus bind to loopback only; use an SSH tunnel or private ingress to view them. The CloudWatch Agent config collects EC2 CPU, memory, disk, and Docker JSON logs. `monitoring/cloudwatch/alarms.yml` is a CloudFormation template for EC2 CPU, memory, and instance status alarms. Create an SNS topic and subscribe an operator before deploying the template. Prometheus rules show firing alerts in Prometheus; configure an alert notification receiver for your chosen operations endpoint before relying on notifications.

After creating the SNS topic, deploy the CloudWatch alarm stack from PowerShell:

```powershell
$region = '<your-aws-region>'
$instanceId = '<your-ec2-instance-id>'
$alarmTopicArn = '<your-sns-topic-arn>'
aws cloudformation deploy --template-file monitoring/cloudwatch/alarms.yml --stack-name ecommerce-cloudwatch-alarms --parameter-overrides "InstanceId=$instanceId" "AlarmTopicArn=$alarmTopicArn" --region $region
```

## Required secrets and access summary

- GitHub: `JENKINS_URL`, `JENKINS_USER`, `JENKINS_API_TOKEN`.
- GitHub variables: `JENKINS_JOB_PATH`, `AWS_REGION`, `ECR_REGISTRY`, `ECR_REPOSITORY`.
- Jenkins: `github-actions-read-token`, `ecommerce-ansible-inventory`, `ecommerce-ec2-ssh-key`, `ecommerce-app-env`, `ecommerce-monitoring-env`.
- Local Compose: `.env` with database/root passwords and optional initial-admin credentials.
- AWS: IAM role on Jenkins for ECR push; EC2 instance profile for ECR pull and CloudWatch; no static AWS access keys.

Never commit `.env`, private keys, inventory containing host details, passwords, or generated secret files. `.gitignore` excludes these local files. Rotate any credentials that may have been committed historically.

## Troubleshooting

- **Maven tests fail connecting to MySQL:** current tests are designed to run without MySQL. If you add integration tests, use a test database/service explicitly in CI.
- **Compose complains about a missing password:** copy `.env.example` to `.env` and set non-empty `DB_PASSWORD` and `MYSQL_ROOT_PASSWORD`.
- **Docker cannot connect to the engine:** start Docker Desktop and select its Linux container engine.
- **No admin login exists:** set both bootstrap admin username/password before starting against a fresh database; no default admin account is created.
- **GitHub CI succeeds but Jenkins is not triggered:** verify the three Jenkins GitHub secrets, four GitHub variables, Jenkins job path, HTTPS reachability, API-token build permission, and that the push targeted `main`.
- **Jenkins cannot download the artifact:** verify `github-actions-read-token` has Actions read access and that the artifact has not expired.
- **ECR push/pull fails:** verify the configured region, registry/repository, IAM role permissions, and EC2/Jenkins network connectivity.
- **Ansible cannot connect:** verify the secret inventory group name is `ecommerce`, private IP/routing, SSH user/key, host-key configuration, and security group.
- **Application health stays down:** inspect `docker logs ecommerce-app` and confirm the production database is reachable and its credentials/schema settings are valid.
- **Prometheus has no app target:** ensure the app and monitoring stack use the external `ecommerce-net` Docker network and the app management port is 8081.
- **CloudWatch has no memory metric/logs:** verify the EC2 instance profile and CloudWatch Agent status/configuration.

## Screenshots

Add screenshots here after a real GitHub Actions run, Jenkins deployment, and health check have succeeded. No successful AWS deployment screenshots are included because no AWS deployment has been executed from this repository.
