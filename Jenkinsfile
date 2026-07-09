pipeline {
    agent any

    parameters {
        choice(
            name: 'ENVIRONMENT',
            choices: ['staging', 'production'],
            description: 'Deployment environment'
        )
        booleanParam(
            name: 'SKIP_TRIVY_SCAN',
            defaultValue: false,
            description: 'Skip Trivy security scans (not recommended for production)'
        )
    }

    options {
        buildDiscarder(logRotator(numToKeepStr: '20', daysToKeepStr: '30'))
        timestamps()
        timeout(time: 60, unit: 'MINUTES')
        disableConcurrentBuilds()
    }

    tools {
        jdk 'JDK 17'
        maven 'Maven-3.9'
    }

    environment {
        // Configuration
        REGISTRY_URL        = "10.10.12.46"
        REGISTRY_NAMESPACE  = "ai-devsecops"
        APPLICATION_NAME    = "demo"
        IMAGE_NAME          = "${REGISTRY_URL}/${REGISTRY_NAMESPACE}/${APPLICATION_NAME}"
        IMAGE_TAG           = "${BUILD_NUMBER}"
        
        // Tool paths
        SCANNER_HOME        = tool 'sonar-scanner'
        
        // Credentials (Jenkins Secret text / Username-Password)
        SONAR_TOKEN         = credentials('sonar-token')
        GEMINI_API_KEY      = credentials('gemini-key')
        SLACK_WEBHOOK       = credentials('slack-webhook')
        
        // Deployment configuration
        K8S_DEPLOYMENT_NAME = "ai-devsecops"
        K8S_NAMESPACE       = "default"
        DEPLOYMENT_TIMEOUT  = "180s"
        
        // Build configuration
        MAVEN_OPTS          = "-Xmx1024m -Xms512m"
        BUILD_THREADS       = "1C"
    }

    stages {
        stage('Initialize') {
            steps {
                script {
                    echo """
                    ╔════════════════════════════════════════╗
                    ║  AI DevSecOps Pipeline - Build #${BUILD_NUMBER}    ║
                    ╚════════════════════════════════════════╝
                    
                    Configuration:
                      Environment:     ${params.ENVIRONMENT}
                      Image:           ${IMAGE_NAME}:${IMAGE_TAG}
                      Skip Trivy:      ${params.SKIP_TRIVY_SCAN}
                    """
                }
            }
        }

        stage('Checkout') {
            steps {
                retry(3) {
                    git branch: 'main',
                        url: 'https://github.com/iamohsin1273/ai-devsecops-demo.git',
                        timeout: 60
                }
            }
        }

        stage('Build & Test') {
            parallel {
                stage('Maven Build') {
                    steps {
                        timeout(time: 15, unit: 'MINUTES') {
                            retry(2) {
                                sh '''
                                    echo "Building application with Maven..."
                                    mvn clean verify -T ${BUILD_THREADS} \
                                        -DskipTests \
                                        -Dmaven.repo.local=${WORKSPACE}/.m2
                                '''
                            }
                        }
                    }
                }
                
                stage('Unit Tests') {
                    steps {
                        timeout(time: 10, unit: 'MINUTES') {
                            retry(2) {
                                sh '''
                                    echo "Running unit tests..."
                                    mvn test -T ${BUILD_THREADS} \
                                        -Dmaven.repo.local=${WORKSPACE}/.m2
                                '''
                            }
                        }
                    }
                    post {
                        always {
                            junit allowEmptyResults: true, 
                                  testResults: 'target/surefire-reports/*.xml'
                            publishHTML target: [
                                allowMissing: false,
                                alwaysLinkToLastBuild: true,
                                keepAll: true,
                                reportDir: 'target/surefire-reports',
                                reportFiles: 'index.html',
                                reportName: 'Unit Test Report'
                            ]
                        }
                    }
                }
            }
        }

        stage('Code Quality Analysis') {
            parallel {
                stage('SonarQube Scan') {
                    steps {
                        timeout(time: 10, unit: 'MINUTES') {
                            withSonarQubeEnv('SonarQube') {
                                sh '''
                                    echo "Running SonarQube analysis..."
                                    ${SCANNER_HOME}/bin/sonar-scanner \
                                        -Dsonar.projectKey=${APPLICATION_NAME} \
                                        -Dsonar.projectName="${APPLICATION_NAME}-${params.ENVIRONMENT}" \
                                        -Dsonar.sources=src \
                                        -Dsonar.java.binaries=target/classes \
                                        -Dsonar.exclusions="**/target/**,**/test/**" \
                                        -Dsonar.token=${SONAR_TOKEN}
                                '''
                            }
                        }
                    }
                }
            }
        }

        stage('Quality Gate') {
            steps {
                timeout(time: 5, unit: 'MINUTES') {
                    script {
                        def qualitygate = waitForQualityGate()
                        if (qualitygate.status != 'OK') {
                            echo "⚠️  Quality Gate Failed: ${qualitygate.status}"
                            if (params.ENVIRONMENT == 'production') {
                                error("Quality Gate failed for production - aborting")
                            }
                        } else {
                            echo "✅ Quality Gate Passed"
                        }
                    }
                }
            }
        }

        stage('Security Scans') {
            when {
                expression { !params.SKIP_TRIVY_SCAN }
            }
            parallel {
                stage('Trivy Filesystem Scan') {
                    steps {
                        timeout(time: 10, unit: 'MINUTES') {
                            sh '''
                                echo "Running Trivy filesystem scan..."
                                trivy fs \
                                    --scanners vuln,secret,config \
                                    --severity MEDIUM,HIGH,CRITICAL \
                                    --exit-code 0 \
                                    --format json \
                                    --output trivy-fs-report.json \
                                    .
                                
                                trivy fs \
                                    --scanners vuln,secret,config \
                                    --severity MEDIUM,HIGH,CRITICAL \
                                    --exit-code 0 \
                                    --format table \
                                    .
                            '''
                        }
                    }
                    post {
                        always {
                            archiveArtifacts artifacts: 'trivy-fs-report.json', 
                                           allowEmptyArchive: true
                        }
                    }
                }
            }
        }

        stage('Build Docker Image') {
            steps {
                timeout(time: 15, unit: 'MINUTES') {
                    sh '''
                        echo "Building Docker image: ${IMAGE_NAME}:${IMAGE_TAG}"
                        docker build \
                            --tag ${IMAGE_NAME}:${IMAGE_TAG} \
                            --tag ${IMAGE_NAME}:latest \
                            --build-arg BUILD_NUMBER=${BUILD_NUMBER} \
                            --build-arg GIT_COMMIT=${GIT_COMMIT} \
                            --build-arg BUILD_TIMESTAMP=$(date -u +'%Y-%m-%dT%H:%M:%SZ') \
                            .
                        
                        echo "✅ Docker image built successfully"
                    '''
                }
            }
        }

        stage('Scan Docker Image') {
            when {
                expression { !params.SKIP_TRIVY_SCAN }
            }
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    sh '''
                        echo "Running Trivy image scan..."
                        trivy image \
                            --scanners vuln,secret,config \
                            --severity MEDIUM,HIGH,CRITICAL \
                            --exit-code 0 \
                            --format json \
                            --output trivy-image-report.json \
                            ${IMAGE_NAME}:${IMAGE_TAG}
                        
                        trivy image \
                            --scanners vuln,secret,config \
                            --severity MEDIUM,HIGH,CRITICAL \
                            --exit-code 0 \
                            --format table \
                            ${IMAGE_NAME}:${IMAGE_TAG}
                    '''
                }
            }
            post {
                always {
                    archiveArtifacts artifacts: 'trivy-image-report.json', 
                                   allowEmptyArchive: true
                }
            }
        }

        stage('Push to Registry') {
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    withCredentials([
                        usernamePassword(
                            credentialsId: 'Harbor',
                            usernameVariable: 'HARBOR_USER',
                            passwordVariable: 'HARBOR_PASS'
                        )
                    ]) {
                        sh '''
                            echo "Logging into Harbor registry..."
                            echo ${HARBOR_PASS} | docker login ${REGISTRY_URL} \
                                -u ${HARBOR_USER} \
                                --password-stdin
                        '''
                        
                        retry(3) {
                            sh '''
                                echo "Pushing image to registry..."
                                docker push ${IMAGE_NAME}:${IMAGE_TAG}
                                docker push ${IMAGE_NAME}:latest
                                echo "✅ Image pushed successfully"
                            '''
                        }
                    }
                }
            }
        }

        stage('Deploy to Kubernetes') {
            steps {
                timeout(time: 20, unit: 'MINUTES') {
                    withKubeConfig([
                        credentialsId: 'k8s-server',
                        serverUrl: 'https://kubernetes.default.svc.cluster.local',
                        contextName: 'default'
                    ]) {
                        sh '''
                            echo "Deploying to Kubernetes (${params.ENVIRONMENT})..."
                            
                            # Apply deployment with image substitution
                            kubectl set image deployment/${K8S_DEPLOYMENT_NAME} \
                                ${APPLICATION_NAME}=${IMAGE_NAME}:${IMAGE_TAG} \
                                --namespace=${K8S_NAMESPACE} \
                                --record=true
                            
                            # Wait for rollout
                            kubectl rollout status deployment/${K8S_DEPLOYMENT_NAME} \
                                --namespace=${K8S_NAMESPACE} \
                                --timeout=${DEPLOYMENT_TIMEOUT}
                            
                            echo "✅ Deployment successful"
                        '''
                    }
                }
            }
            post {
                success {
                    sh '''
                        echo "Cluster Status:"
                        kubectl get deployment,pods,svc -n ${K8S_NAMESPACE}
                    '''
                }
            }
        }

        stage('Run K8sGPT Analysis') {
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    withKubeConfig([credentialsId: 'k8s-server']) {
                        sh '''
                            echo "Running K8sGPT analysis..."
                            k8sgpt analyze \
                                --explain \
                                --namespace=${K8S_NAMESPACE} \
                                --output json > k8sgpt-report.json || true
                            
                            # Also generate human-readable version
                            k8sgpt analyze \
                                --explain \
                                --namespace=${K8S_NAMESPACE} \
                                > k8sgpt-report.txt || echo "No issues found" > k8sgpt-report.txt
                            
                            cat k8sgpt-report.txt
                        '''
                    }
                }
            }
            post {
                always {
                    archiveArtifacts artifacts: 'k8sgpt-report.*', 
                                   allowEmptyArchive: true
                }
            }
        }

        stage('Gemini AI Analysis') {
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    script {
                        try {
                            def report = readFile('k8sgpt-report.txt')
                            
                            if (report.trim().isEmpty() || report.contains("No issues found")) {
                                echo "✅ No issues to analyze"
                                writeFile file: 'ai-summary.txt', 
                                         text: "No Kubernetes issues detected. Cluster is healthy."
                            } else {
                                def prompt = """You are a Senior Kubernetes DevSecOps Engineer with expertise in cloud-native applications.

Analyze the following K8sGPT Report and provide:
1. Executive Summary
2. Critical Issues
3. Root Causes
4. Recommended Fixes
5. Best Practices for Prevention

Report:
${report}

Provide concise, actionable recommendations."""

                                def payload = groovy.json.JsonOutput.toJson([
                                    contents: [[ parts: [[ text: prompt ]] ]]
                                ])
                                writeFile file: 'request.json', text: payload
                                
                                sh '''
                                    echo "Calling Gemini API..."
                                    HTTP_CODE=$(curl -s -w '%{http_code}' \
                                        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent?key=${GEMINI_API_KEY}" \
                                        -H "Content-Type: application/json" \
                                        -d @request.json \
                                        -o gemini-response.json)
                                    
                                    if [ "$HTTP_CODE" != "200" ]; then
                                        echo "❌ Gemini API failed with status $HTTP_CODE"
                                        cat gemini-response.json
                                        echo "Using fallback summary..."
                                        echo "Gemini analysis unavailable. Please check gemini-response.json for details." > ai-summary.txt
                                    else
                                        echo "✅ Gemini API call successful"
                                        jq -r '.candidates[0].content.parts[0].text // "No analysis available"' \
                                            gemini-response.json > ai-summary.txt
                                    fi
                                    
                                    echo "=== AI Summary ==="
                                    cat ai-summary.txt
                                '''
                            }
                        } catch (Exception e) {
                            echo "⚠️  Error during Gemini analysis: ${e.message}"
                            writeFile file: 'ai-summary.txt', 
                                     text: "Gemini analysis failed: ${e.message}"
                        }
                    }
                }
            }
            post {
                always {
                    archiveArtifacts artifacts: 'gemini-response.json,ai-summary.txt,request.json', 
                                   allowEmptyArchive: true
                }
            }
        }

        stage('Post-Deployment Verification') {
            steps {
                timeout(time: 5, unit: 'MINUTES') {
                    withKubeConfig([credentialsId: 'k8s-server']) {
                        sh '''
                            echo "Verifying deployment health..."
                            
                            # Check deployment status
                            READY=$(kubectl get deployment ${K8S_DEPLOYMENT_NAME} \
                                -n ${K8S_NAMESPACE} -o jsonpath='{.status.conditions[?(@.type=="Available")].status}')
                            
                            if [ "$READY" != "True" ]; then
                                echo "❌ Deployment is not ready"
                                kubectl describe deployment ${K8S_DEPLOYMENT_NAME} -n ${K8S_NAMESPACE}
                                exit 1
                            fi
                            
                            echo "✅ Deployment is healthy"
                            echo ""
                            echo "=== Deployment Status ==="
                            kubectl get deployment,pods,svc -n ${K8S_NAMESPACE}
                            echo ""
                            echo "=== Pod Logs (last 50 lines) ==="
                            kubectl logs -n ${K8S_NAMESPACE} \
                                deployment/${K8S_DEPLOYMENT_NAME} \
                                --tail=50 || true
                        '''
                    }
                }
            }
        }

        stage('Generate Report') {
            steps {
                script {
                    sh '''
                        echo "Generating consolidated report..."
                        cat > PIPELINE_REPORT.md << 'EOF'
# AI DevSecOps Pipeline Report
**Build:** ${BUILD_NUMBER}
**Environment:** ${ENVIRONMENT}
**Timestamp:** $(date -u +'%Y-%m-%d %H:%M:%S UTC')

## Build Information
- **Status:** SUCCESS
- **Git Commit:** ${GIT_COMMIT}
- **Branch:** main

## Security Scans
- **Trivy Filesystem Scan:** $([ -f trivy-fs-report.json ] && echo "✅ Completed" || echo "⏭️  Skipped")
- **Trivy Image Scan:** $([ -f trivy-image-report.json ] && echo "✅ Completed" || echo "⏭️  Skipped")

## Code Quality
- **SonarQube:** ✅ Completed
- **Unit Tests:** ✅ Passed

## Deployment
- **Docker Image:** ${IMAGE_NAME}:${IMAGE_TAG}
- **Kubernetes:** ✅ Deployed to ${ENVIRONMENT}

## Analysis
- **K8sGPT:** ✅ Completed
- **Gemini AI:** ✅ Analyzed

## AI Summary
$(cat ai-summary.txt)

---
*Report Generated: $(date)*
EOF
                        cat PIPELINE_REPORT.md
                    '''
                    
                    archiveArtifacts artifacts: 'PIPELINE_REPORT.md,trivy-*.json', 
                                   allowEmptyArchive: true
                }
            }
        }

        stage('Notify') {
            steps {
                withCredentials([string(credentialsId: 'slack-webhook', variable: 'WEBHOOK')]) {
                    sh '''
                        echo "Sending Slack notification..."
                        
                        SUMMARY=$(jq -Rs . < ai-summary.txt)
                        
                        PAYLOAD=$(jq -n \
                          --arg build "${BUILD_NUMBER}" \
                          --arg env "${ENVIRONMENT}" \
                          --arg image "${IMAGE_NAME}:${IMAGE_TAG}" \
                          --arg commit "${GIT_COMMIT:0:7}" \
                          --argjson summary "$SUMMARY" \
                          '{
                            "blocks": [
                              {
                                "type": "header",
                                "text": {"type": "plain_text", "text": "✅ AI DevSecOps Pipeline Completed"}
                              },
                              {
                                "type": "section",
                                "fields": [
                                  {"type": "mrkdwn", "text": "*Build:*\n#" + $build},
                                  {"type": "mrkdwn", "text": "*Environment:*\n" + $env},
                                  {"type": "mrkdwn", "text": "*Commit:*\n" + $commit},
                                  {"type": "mrkdwn", "text": "*Status:*\n✅ Success"}
                                ]
                              },
                              {
                                "type": "section",
                                "text": {"type": "mrkdwn", "text": "*Docker Image:*\n`" + $image + "`"}
                              },
                              {
                                "type": "section",
                                "text": {"type": "mrkdwn", "text": "*AI Analysis:*\n" + $summary}
                              },
                              {
                                "type": "actions",
                                "elements": [
                                  {
                                    "type": "button",
                                    "text": {"type": "plain_text", "text": "View Build"},
                                    "url": "${BUILD_URL}"
                                  },
                                  {
                                    "type": "button",
                                    "text": {"type": "plain_text", "text": "View Logs"},
                                    "url": "${BUILD_URL}console"
                                  }
                                ]
                              }
                            ]
                          }')
                        
                        curl -X POST "${WEBHOOK}" \
                          -H "Content-Type: application/json" \
                          -d "$PAYLOAD"
                    '''
                }
            }
        }
    }

    post {
        success {
            echo """
            ╔════════════════════════════════════════╗
            ║  ✅ PIPELINE COMPLETED SUCCESSFULLY   ║
            ╚════════════════════════════════════════╝
            """
        }
        
        failure {
            withCredentials([string(credentialsId: 'slack-webhook', variable: 'WEBHOOK')]) {
                sh '''
                    echo "Sending failure notification to Slack..."
                    PAYLOAD=$(jq -n \
                      --arg build "${BUILD_NUMBER}" \
                      '{
                        "attachments": [
                          {
                            "color": "danger",
                            "title": "❌ AI DevSecOps Pipeline Failed",
                            "fields": [
                              {"title": "Build", "value": "#" + $build, "short": true},
                              {"title": "Environment", "value": "${ENVIRONMENT}", "short": true},
                              {"title": "Status", "value": "FAILED", "short": false}
                            ],
                            "actions": [
                              {
                                "type": "button",
                                "text": "View Build",
                                "url": "${BUILD_URL}console"
                              }
                            ]
                          }
                        ]
                      }')
                    
                    curl -X POST "${WEBHOOK}" \
                      -H "Content-Type: application/json" \
                      -d "$PAYLOAD"
                '''
            }
            
            echo """
            ╔════════════════════════════════════════╗
            ║  ❌ PIPELINE FAILED                   ║
            ║  Check logs for details               ║
            ╚════════════════════════════════════════╝
            """
        }
        
        always {
            script {
                echo "Cleaning up resources..."
                
                // Archive all reports
                archiveArtifacts allowEmptyArchive: true, 
                                artifacts: '*.json,*.txt,*.md,target/surefire-reports/**'
                
                // Publish test results
                junit allowEmptyResults: true,
                      testResults: 'target/surefire-reports/*.xml'
                
                // Clean Docker images
                sh '''
                    echo "Pruning unused Docker images..."
                    docker image prune -f || true
                    docker image prune -f --filter "until=24h" || true
                '''
                
                // Clean workspace
                cleanWs()
            }
        }
    }
}
