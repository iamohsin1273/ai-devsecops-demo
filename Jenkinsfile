pipeline {
    agent any

    tools {
        jdk 'JDK 17'
        maven 'Maven-3.9'
    }

    environment {

        SCANNER_HOME = tool 'sonar-scanner'

        IMAGE_NAME = "10.10.12.46/ai-devsecops/demo"
        IMAGE_TAG = "${BUILD_NUMBER}"

        SONAR_TOKEN = credentials('sonar-token')
        OPENAI_API_KEY = credentials('revo-key')
    }

    stages {

        stage('Checkout') {
            steps {
                git branch: 'main',
                url: 'https://github.com/iamohsin1273/ai-devsecops-demo.git'
            }
        }

        stage('Build') {
            steps {
                sh 'mvn clean verify'
            }
        }

        stage('Unit Test') {
            steps {
                sh 'mvn test'
            }
            post {
                always {
                    junit 'target/surefire-reports/*.xml'
                }
            }
        }

        stage('SonarQube Analysis') {
            steps {
                withSonarQubeEnv('SonarQube') {

                    sh """
                    ${SCANNER_HOME}/bin/sonar-scanner \
                    -Dsonar.projectKey=demo \
                    -Dsonar.projectName=demo \
                    -Dsonar.sources=. \
                    -Dsonar.java.binaries=target/classes \
                    -Dsonar.token=${SONAR_TOKEN}
                    """
                }
            }
        }

        stage('Quality Gate') {
            steps {
                timeout(time:5, unit:'MINUTES') {
                    waitForQualityGate abortPipeline:true
                }
            }
        }

        stage('Trivy Filesystem Scan') {
            steps {
                sh '''
                trivy fs \
                --scanners vuln \
                --skip-version-check \
                --severity LOW,MEDIUM,HIGH,CRITICAL \
                --exit-code 0 .
                '''
            }
        }

        stage('Docker Build') {

            steps {

                sh """

                docker build -t ${IMAGE_NAME}:${IMAGE_TAG} .

                docker tag ${IMAGE_NAME}:${IMAGE_TAG} ${IMAGE_NAME}:latest

                """

            }

        }

        stage('Trivy Image Scan') {
            steps {
                sh '''
                trivy image \
                  --scanners vuln \
                  --skip-version-check \
                  --severity LOW,MEDIUM,HIGH,CRITICAL \
                  --exit-code 0 \
                  ${IMAGE_NAME}:${IMAGE_TAG}
                '''
            }
        }

        stage('Harbor Login') {
            steps {
                withCredentials([usernamePassword(credentialsId: 'Harbor', usernameVariable: 'HARBOR_USER', passwordVariable: 'HARBOR_PASS')]) {
                    sh 'echo $HARBOR_PASS | docker login 10.10.12.46 -u $HARBOR_USER --password-stdin'
                }
            }
        }

        stage('Push Image to Harbor') {

            steps {

                sh """

                docker push ${IMAGE_NAME}:${IMAGE_TAG}

                docker push ${IMAGE_NAME}:latest

                """

            }

        }

        stage('Deploy to Kubernetes') {

            steps {

                sshagent(credentials: ['k8s-server']) {

                    withCredentials([

                        usernamePassword(

                            credentialsId:'Harbor',

                            usernameVariable:'HARBOR_USER',

                            passwordVariable:'HARBOR_PASS'

                        )

                    ]) {

                        sh """

ssh -o StrictHostKeyChecking=no revo@10.10.12.47 '

echo "$HARBOR_PASS" | docker login 10.10.12.46 -u "$HARBOR_USER" --password-stdin

sed "s#IMAGE_PLACEHOLDER#${IMAGE_NAME}:${IMAGE_TAG}#g" /home/revo/ai-devsecops/deployment.yaml | kubectl apply -f -

kubectl apply -f /home/revo/ai-devsecops/service.yaml

kubectl rollout status deployment/ai-devsecops --timeout=180s

kubectl get pods

kubectl get svc

'

"""

                    }

                }

            }

        }

        stage('K8sGPT Analysis') {

            steps {

                sshagent(credentials:['k8s-server']) {

                    sh """

ssh -o StrictHostKeyChecking=no revo@10.10.12.47 '

k8sgpt analyze --explain > /tmp/k8sgpt-report.txt || true

cat /tmp/k8sgpt-report.txt

'

"""

                }

            }

        }

        stage('Collect Report') {

            steps {

                sshagent(credentials:['k8s-server']) {

                    sh '''

scp -o StrictHostKeyChecking=no \

revo@10.10.12.47:/tmp/k8sgpt-report.txt \

k8sgpt-report.txt

'''

                }

                archiveArtifacts artifacts:'k8sgpt-report.txt'

            }

        }

        stage('OpenAI Analysis') {

            steps {

                script {

                    def REPORT = readFile('k8sgpt-report.txt')

                    writeFile file:'request.json', text:"""

{
"model":"gpt-5.5",
"input":"You are a Senior Kubernetes DevSecOps Engineer.

Analyse the following K8sGPT Report.

Return:

1. Summary

2. Root Cause

3. Severity

4. Recommended Fix

5. Best Practices

${REPORT.replace('"','\\"')}"
}

"""

                }

                sh '''

curl https://api.openai.com/v1/responses \

-H "Authorization: Bearer ${OPENAI_API_KEY}" \

-H "Content-Type: application/json" \

-d @request.json \

-o ai-report.json

'''

            }

        }

        stage('Archive AI Report') {

            steps {

                archiveArtifacts artifacts:'ai-report.json'

            }

        }

        stage('Slack Notification') {

            steps {

                withCredentials([

                    string(

                        credentialsId:'slack-webhook',

                        variable:'WEBHOOK'

                    )

                ]) {

                    sh '''

curl -X POST $WEBHOOK \

-H "Content-Type: application/json" \

-d "{

\\"text\\":\\"✅ AI DevSecOps Pipeline Completed

Build : '${BUILD_NUMBER}'

Harbor : Success

Kubernetes : Success

K8sGPT : Completed

OpenAI : Completed

Check Jenkins Artifacts for reports.\\"}"

'''

                }

            }

        }

    }

    post {

        success {

            echo "Pipeline Completed Successfully."

        }

        failure {

            echo "Pipeline Failed."

        }

        always {

            archiveArtifacts allowEmptyArchive:true,

            artifacts:'*.json,*.txt'

            sh "docker image prune -f || true"

            cleanWs()

        }

    }

}
