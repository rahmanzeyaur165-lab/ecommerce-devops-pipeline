pipeline {
    agent any
    options {
        timestamps()
        disableConcurrentBuilds()
        skipDefaultCheckout(true)
    }
    parameters {
        string(name: 'GIT_SHA', defaultValue: '', description: 'Commit SHA that passed GitHub Actions CI')
        string(name: 'ARTIFACT_ID', defaultValue: '', description: 'GitHub Actions artifact ID containing the tested JAR')
        string(name: 'AWS_REGION', defaultValue: '', description: 'AWS region containing ECR and the EC2 instance')
        string(name: 'ECR_REGISTRY', defaultValue: '', description: 'Account registry hostname, for example 123456789012.dkr.ecr.us-east-1.amazonaws.com')
        string(name: 'ECR_REPOSITORY', defaultValue: '', description: 'Existing ECR repository name')
    }
    environment {
        GITHUB_REPOSITORY = 'SanjayShrish788/ecommerce-devops-pipeline'
        GITHUB_REPOSITORY_URL = 'https://github.com/SanjayShrish788/ecommerce-devops-pipeline.git'
        DEPLOYMENT_ATTEMPTED = 'false'
    }
    stages {
        stage('Checkout') {
            steps {
                script {
                    if (!(params.GIT_SHA ==~ /[0-9a-f]{40}/)) {
                        error('GIT_SHA must be the full commit SHA sent by the successful GitHub Actions run.')
                    }
                }
                checkout([
                    $class: 'GitSCM',
                    branches: [[name: params.GIT_SHA]],
                    userRemoteConfigs: [[url: env.GITHUB_REPOSITORY_URL]]
                ])
            }
        }
        stage('Code validation') {
            steps {
                sh '''#!/usr/bin/env bash
                    set -euo pipefail
                    test "$(git rev-parse HEAD)" = "$GIT_SHA"
                    [[ "$ARTIFACT_ID" =~ ^[0-9]+$ ]]
                    test -n "$AWS_REGION"
                    test -n "$ECR_REGISTRY"
                    test -n "$ECR_REPOSITORY"
                    command -v docker
                    command -v aws
                    command -v ansible-playbook
                    aws sts get-caller-identity --region "$AWS_REGION" --no-cli-pager
                '''
            }
        }
        stage('Maven build') {
            steps {
                withCredentials([string(credentialsId: 'github-actions-read-token', variable: 'GITHUB_TOKEN')]) {
                    sh '''#!/usr/bin/env bash
                        set -euo pipefail
                        curl --fail --location --silent --show-error \
                          -H "Accept: application/vnd.github+json" \
                          -H "Authorization: Bearer $GITHUB_TOKEN" \
                          -H "X-GitHub-Api-Version: 2022-11-28" \
                          "https://api.github.com/repos/$GITHUB_REPOSITORY/actions/artifacts/$ARTIFACT_ID/zip" \
                          --output ci-artifact.zip
                        mkdir -p ci-artifact target
                        unzip -q ci-artifact.zip -d ci-artifact
                        install -D ci-artifact/ecommerce-devops-0.0.1-SNAPSHOT.jar \
                          target/ecommerce-devops-0.0.1-SNAPSHOT.jar
                        cp -R ci-artifact/surefire-reports target/surefire-reports
                        test -s target/ecommerce-devops-0.0.1-SNAPSHOT.jar
                    '''
                }
            }
        }
        stage('JUnit testing') {
            steps {
                junit testResults: 'target/surefire-reports/TEST-*.xml', allowEmptyResults: false
            }
        }
        stage('Docker image build') {
            steps {
                sh '''#!/usr/bin/env bash
                    set -euo pipefail
                    docker build \
                      --build-arg "BUILD_REF=$GIT_SHA" \
                      --tag "$ECR_REGISTRY/$ECR_REPOSITORY:$GIT_SHA" \
                      --tag "$ECR_REGISTRY/$ECR_REPOSITORY:build-$BUILD_NUMBER" \
                      .
                '''
            }
        }
        stage('Docker image push') {
            steps {
                sh '''#!/usr/bin/env bash
                    set -euo pipefail
                    trap 'docker logout "$ECR_REGISTRY" >/dev/null 2>&1 || echo "Warning: Docker registry logout failed."' EXIT
                    aws ecr get-login-password --region "$AWS_REGION" \
                      | docker login --username AWS --password-stdin "$ECR_REGISTRY"
                    docker push "$ECR_REGISTRY/$ECR_REPOSITORY:$GIT_SHA"
                    docker push "$ECR_REGISTRY/$ECR_REPOSITORY:build-$BUILD_NUMBER"
                '''
            }
        }
        stage('AWS deployment') {
            steps {
                withCredentials([
                    file(credentialsId: 'ecommerce-ansible-inventory', variable: 'ANSIBLE_INVENTORY'),
                    sshUserPrivateKey(credentialsId: 'ecommerce-ec2-ssh-key', keyFileVariable: 'SSH_KEY', usernameVariable: 'SSH_USER'),
                    file(credentialsId: 'ecommerce-monitoring-env', variable: 'MONITORING_ENV_FILE')
                ]) {
                    sh '''#!/usr/bin/env bash
                        set -euo pipefail
                        ansible-playbook \
                          -i "$ANSIBLE_INVENTORY" \
                          --private-key "$SSH_KEY" \
                          -u "$SSH_USER" \
                          ansible/playbooks/server_setup.yml \
                          -e "aws_region=$AWS_REGION" \
                          -e "monitoring_env_source=$MONITORING_ENV_FILE"
                    '''
                }
            }
        }
        stage('Ansible automation') {
            steps {
                script {
                    env.DEPLOYMENT_ATTEMPTED = 'true'
                }
                withCredentials([
                    file(credentialsId: 'ecommerce-ansible-inventory', variable: 'ANSIBLE_INVENTORY'),
                    sshUserPrivateKey(credentialsId: 'ecommerce-ec2-ssh-key', keyFileVariable: 'SSH_KEY', usernameVariable: 'SSH_USER'),
                    file(credentialsId: 'ecommerce-app-env', variable: 'APP_ENV_FILE')
                ]) {
                    sh '''#!/usr/bin/env bash
                        set -euo pipefail
                        ansible-playbook \
                          -i "$ANSIBLE_INVENTORY" \
                          --private-key "$SSH_KEY" \
                          -u "$SSH_USER" \
                          ansible/playbooks/deploy_application.yml \
                          -e "aws_region=$AWS_REGION" \
                          -e "ecr_registry=$ECR_REGISTRY" \
                          -e "ecr_repository=$ECR_REPOSITORY" \
                          -e "image_tag=$GIT_SHA" \
                          -e "app_env_source=$APP_ENV_FILE"
                    '''
                }
            }
        }
        stage('Deployment verification') {
            steps {
                withCredentials([
                    file(credentialsId: 'ecommerce-ansible-inventory', variable: 'ANSIBLE_INVENTORY'),
                    sshUserPrivateKey(credentialsId: 'ecommerce-ec2-ssh-key', keyFileVariable: 'SSH_KEY', usernameVariable: 'SSH_USER')
                ]) {
                    sh '''#!/usr/bin/env bash
                        set -euo pipefail
                        ansible ecommerce \
                          -i "$ANSIBLE_INVENTORY" \
                          --private-key "$SSH_KEY" \
                          -u "$SSH_USER" \
                          --become \
                          -m ansible.builtin.uri \
                          -a "url=http://127.0.0.1:8081/actuator/health status_code=200"
                    '''
                }
            }
        }
    }
    post {
        success {
            echo 'Deployment and health verification succeeded.'
        }
        failure {
            script {
                if (env.DEPLOYMENT_ATTEMPTED == 'true') {
                    withCredentials([
                        file(credentialsId: 'ecommerce-ansible-inventory', variable: 'ANSIBLE_INVENTORY'),
                        sshUserPrivateKey(credentialsId: 'ecommerce-ec2-ssh-key', keyFileVariable: 'SSH_KEY', usernameVariable: 'SSH_USER')
                    ]) {
                        sh '''#!/usr/bin/env bash
                            set -euo pipefail
                            ansible-playbook \
                              -i "$ANSIBLE_INVENTORY" \
                              --private-key "$SSH_KEY" \
                              -u "$SSH_USER" \
                              ansible/playbooks/rollback_application.yml \
                              -e "aws_region=$AWS_REGION" \
                              -e "ecr_registry=$ECR_REGISTRY"
                        '''
                    }
                }
            }
        }
    }
}
