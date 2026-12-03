pipeline {
    agent any

    tools {
        maven 'Maven-3.9'
        jdk   'JDK-17'
    }

    environment {
        SONAR_PROJECT_KEY = 'luis-sanchez-romero_vg-ms-alertas'
        SONAR_ORG         = 'luis-sanchez-romero'
        SONAR_HOST        = 'https://sonarcloud.io'
    }

    options {
        buildDiscarder(logRotator(numToKeepStr: '10'))
        timestamps()
    }

    stages {

        stage('Checkout') {
            steps {
                checkout scm
                slackSend(
                    channel: '#prs-alertas-ci',
                    color: '#439FE0',
                    message: "🔄 *[${env.JOB_NAME}]* Build *#${env.BUILD_NUMBER}* iniciado.\n" +
                             "📌 Rama: `${env.GIT_BRANCH ?: 'N/A'}` — <${env.BUILD_URL}|Ver en Jenkins>"
                )
            }
        }

        stage('Build') {
            steps {
                bat 'mvn clean compile -B -Dmaven.repo.local=.m2/repository'
            }
        }

        stage('Unit Tests') {
            steps {
                bat 'mvn test -B -Dmaven.repo.local=.m2/repository'
            }
            post {
                always {
                    junit allowEmptyResults: true,
                          testResults: 'target/surefire-reports/*.xml'
                }
            }
        }

        stage('Coverage (JaCoCo)') {
            steps {
                bat 'mvn verify -B -Dmaven.repo.local=.m2/repository'
            }
        }

        stage('SonarQube Analysis') {
            tools {
                jdk 'JDK-21'
            }
            steps {
                withCredentials([string(credentialsId: 'sonarcloud-token', variable: 'SONAR_TOKEN')]) {
                    bat """
                        mvn sonar:sonar ^
                          -Dsonar.projectKey=%SONAR_PROJECT_KEY% ^
                          -Dsonar.organization=%SONAR_ORG% ^
                          -Dsonar.host.url=%SONAR_HOST% ^
                          -Dsonar.token=%SONAR_TOKEN% ^
                          -Dsonar.java.source=17 ^
                          -Dmaven.repo.local=.m2/repository
                    """
                }
            }
        }

    }

    post {
        success {
            slackSend(
                channel: '#prs-alertas-ci',
                color: 'good',
                message: "✅ *[${env.JOB_NAME}]* Build *#${env.BUILD_NUMBER}* EXITOSO.\n" +
                         "📊 <https://sonarcloud.io/project/overview?id=${SONAR_PROJECT_KEY}|Ver análisis en SonarCloud>\n" +
                         "🔗 <${env.BUILD_URL}|Ver build completo en Jenkins>"
            )
        }
        failure {
            slackSend(
                channel: '#prs-alertas-ci',
                color: 'danger',
                message: "❌ *[${env.JOB_NAME}]* Build *#${env.BUILD_NUMBER}* FALLIDO.\n" +
                         "📌 Rama: `${env.GIT_BRANCH ?: 'N/A'}`\n" +
                         "🔗 <${env.BUILD_URL}console|Ver logs del error>"
            )
        }
        unstable {
            slackSend(
                channel: '#prs-alertas-ci',
                color: 'warning',
                message: "⚠️ *[${env.JOB_NAME}]* Build *#${env.BUILD_NUMBER}* INESTABLE.\n" +
                         "🔗 <${env.BUILD_URL}testReport|Ver reporte de tests>"
            )
        }
        always {
            cleanWs()
        }
    }
}
