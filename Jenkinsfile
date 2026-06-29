pipeline {
    agent any

    environment {
        IMAGE_NAME   = "ai-devsecops-demo"
        IMAGE_TAG    = "${env.BUILD_NUMBER}"
        SONAR_TOKEN  = credentials('sonar-token')        // Jenkins credential ID
        DOCKER_CREDS = credentials('docker-hub-creds')   // Jenkins credential ID
        DOCKER_REPO  = "your-dockerhub-username/${IMAGE_NAME}"
    }

    tools {
        maven 'Maven-3.9'
        jdk   'JDK-17'
    }

    stages {

        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Build') {
            steps {
                sh 'mvn clean compile -q'
            }
        }

        stage('Unit Tests') {
            steps {
                sh 'mvn test'
            }
            post {
                always {
                    junit 'target/surefire-reports/*.xml'
                }
            }
        }

        stage('Code Coverage') {
            steps {
                sh 'mvn jacoco:report'
            }
            post {
                always {
                    jacoco(
                        execPattern:    'target/jacoco.exec',
                        classPattern:   'target/classes',
                        sourcePattern:  'src/main/java'
                    )
                }
            }
        }

        stage('SonarQube Analysis') {
            steps {
                withSonarQubeEnv('SonarQube') {
                    sh """
                        mvn sonar:sonar \
                          -Dsonar.projectKey=${IMAGE_NAME} \
                          -Dsonar.token=${SONAR_TOKEN}
                    """
                }
            }
        }

        stage('Quality Gate') {
            steps {
                timeout(time: 5, unit: 'MINUTES') {
                    waitForQualityGate abortPipeline: true
                }
            }
        }

        stage('Package JAR') {
            steps {
                sh 'mvn package -DskipTests -q'
                archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
            }
        }

        stage('Docker Build') {
            steps {
                sh "docker build -t ${DOCKER_REPO}:${IMAGE_TAG} -t ${DOCKER_REPO}:latest ."
            }
        }

        stage('Docker Push') {
            steps {
                sh """
                    echo ${DOCKER_CREDS_PSW} | docker login -u ${DOCKER_CREDS_USR} --password-stdin
                    docker push ${DOCKER_REPO}:${IMAGE_TAG}
                    docker push ${DOCKER_REPO}:latest
                """
            }
        }

        stage('Deploy to Kubernetes') {
            steps {
                sh """
                    sed -i 's|IMAGE_PLACEHOLDER|${DOCKER_REPO}:${IMAGE_TAG}|g' k8s/deployment.yaml
                    kubectl apply -f k8s/deployment.yaml
                    kubectl apply -f k8s/service.yaml
                    kubectl rollout status deployment/${IMAGE_NAME}
                """
            }
        }
    }

    post {
        success {
            echo "✅ Pipeline succeeded — build #${IMAGE_TAG} deployed."
        }
        failure {
            echo "❌ Pipeline failed — check logs above."
        }
        always {
            sh "docker rmi ${DOCKER_REPO}:${IMAGE_TAG} || true"
            cleanWs()
        }
    }
}
