pipeline {
    agent any

    tools {
        jdk 'JDK 17'
        maven 'Maven-3.9'
    }

    environment {
        SCANNER_HOME = tool 'sonar-scanner'

        IMAGE_NAME = "10.10.12.46/ai-devsecops/demo"
        IMAGE_TAG  = "${BUILD_NUMBER}"

        SONAR_TOKEN     = credentials('sonar-token')
        // Replaces OPENAI_API_KEY. Add a Jenkins "Secret text" credential
        // with ID "gemini-key" containing your Gemini API key (the AQ.... auth key).
        GEMINI_API_KEY  = credentials('gemini-key')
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
                timeout(time: 5, unit: 'MINUTES') {
                    waitForQualityGate abortPipeline: true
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
                            credentialsId: 'Harbor',
                            usernameVariable: 'HARBOR_USER',
                            passwordVariable: 'HARBOR_PASS'
                        )
                    ]) {
                        sh """
                        ssh -o StrictHostKeyChecking=no revo@10.10.12.47 '
                        echo "\$HARBOR_PASS" | docker login 10.10.12.46 -u "\$HARBOR_USER" --password-stdin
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
                sshagent(credentials: ['k8s-server']) {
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
                sshagent(credentials: ['k8s-server']) {
                    // FIX: previously used backslash line-continuation inside a
                    // triple-quoted sh block. A single trailing space after any
                    // backslash silently breaks bash's continuation, which is
                    // exactly what caused every prior run to fail with
                    // "scp -o StrictHostKeyChecking=no" and nothing else.
                    // Single line removes that entire failure class.
                    sh 'scp -o StrictHostKeyChecking=no revo@10.10.12.47:/tmp/k8sgpt-report.txt k8sgpt-report.txt'
                }
                archiveArtifacts artifacts: 'k8sgpt-report.txt'
            }
        }

        stage('Gemini Analysis') {
            steps {
                script {
                    def report = readFile('k8sgpt-report.txt')
                    def prompt = """You are a Senior Kubernetes DevSecOps Engineer.

Analyse the following K8sGPT Report and return:
1. Summary
2. Root Cause
3. Severity
4. Recommended Fix
5. Best Practices

${report}
"""
                    // Build the request JSON safely via JsonOutput instead of
                    // manual string concatenation/escaping (the OpenAI stage's
                    // old REPORT.replace('"','\\"') approach is fragile against
                    // any report content containing backslashes, newlines inside
                    // strings, etc).
                    def payload = groovy.json.JsonOutput.toJson([
                        contents: [[ parts: [[ text: prompt ]] ]]
                    ])
                    writeFile file: 'request.json', text: payload
                }

                // Model matches the one already validated working on this
                // Gemini key/account (gemini-2.5-flash-lite: highest free-tier
                // RPM/RPD). Key is passed as a query param, matching the auth
                // key format (AQ....) already confirmed working via curl.
                sh '''
                curl -s "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent?key=${GEMINI_API_KEY}" \
                  -H "Content-Type: application/json" \
                  -d @request.json \
                  -o gemini-report.json

                jq -r '.candidates[0].content.parts[0].text // "Gemini returned no analysis text. See gemini-report.json for the raw response."' gemini-report.json > ai-summary.txt
                '''
            }
        }

        stage('Archive AI Report') {
            steps {
                archiveArtifacts artifacts: 'gemini-report.json,ai-summary.txt'
            }
        }

        stage('Slack Notification') {
            steps {
                withCredentials([
                    string(
                        credentialsId: 'slack-webhook',
                        variable: 'WEBHOOK'
                    )
                ]) {
                    // Built with jq instead of manual \" escaping, so special
                    // characters in the AI summary (quotes, newlines, backslashes)
                    // can't break the JSON payload the way the old manual
                    // string-building could.
                    sh '''
                    SUMMARY_JSON=$(jq -Rs . < ai-summary.txt)
                    PAYLOAD=$(jq -n \
                      --arg build "$BUILD_NUMBER" \
                      --argjson summary "$SUMMARY_JSON" \
                      '{text: ("✅ AI DevSecOps Pipeline Completed\\nBuild: " + $build + "\\nHarbor: Success\\nKubernetes: Success\\nK8sGPT: Completed\\nGemini Analysis: Completed\\n\\n" + $summary)}')

                    curl -X POST "$WEBHOOK" \
                      -H "Content-Type: application/json" \
                      -d "$PAYLOAD"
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
            archiveArtifacts allowEmptyArchive: true, artifacts: '*.json,*.txt'
            sh 'docker image prune -f || true'
            cleanWs()
        }
    }
}
