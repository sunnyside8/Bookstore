// Bookstore CI/CD
//
// 1. Build and test every module.
// 2. If anything under bookstore-migration/ changed since the last successful build, run the
//    migration jar against the target database (once, before the API is deployed).
// 3. Deploy the API.
//
// Required Jenkins credentials (kind: "Secret text"):
//   bookstore-mongodb-uri     e.g. mongodb://user:pass@host:27017/bookstore
//   bookstore-admin-password  password for the admin account seeded by the first migration
//
// The checkout must include history (no shallow clone), otherwise the change detection can't diff
// against the previous successful commit and will fall back to running the migration.

pipeline {
    agent any

    options {
        // Never run two migrations / deployments at the same time
        disableConcurrentBuilds()
        buildDiscarder(logRotator(numToKeepStr: '30'))
    }

    parameters {
        booleanParam(name: 'FORCE_MIGRATION', defaultValue: false,
                description: 'Run the migration module even if bookstore-migration/ has not changed')
    }

    environment {
        MIGRATION_DIR = 'bookstore-migration'
        // Only this branch migrates the database and deploys. Single-branch jobs (no BRANCH_NAME) always do.
        DEPLOY_BRANCH = 'main'
    }

    stages {
        stage('Detect migration changes') {
            steps {
                script {
                    env.RUN_MIGRATION = migrationChanged() ? 'true' : 'false'
                    echo "Run migration: ${env.RUN_MIGRATION}"
                }
            }
        }

        stage('Build & test') {
            steps {
                sh './mvnw -B verify'
            }
            post {
                always {
                    junit allowEmptyResults: true, testResults: '**/target/surefire-reports/*.xml'
                }
                success {
                    archiveArtifacts artifacts: 'bookstore-api/target/bookstore-api.jar, bookstore-migration/target/bookstore-migration.jar',
                            fingerprint: true
                }
            }
        }

        stage('Migrate database') {
            when {
                allOf {
                    expression { env.RUN_MIGRATION == 'true' }
                    expression { isDeployBranch() }
                }
            }
            steps {
                withCredentials([
                        string(credentialsId: 'bookstore-mongodb-uri', variable: 'MONGODB_URI'),
                        string(credentialsId: 'bookstore-admin-password', variable: 'ADMIN_PASSWORD')]) {
                    // Applies only change units not yet recorded in mongockChangeLog, then exits.
                    // A non-zero exit fails the build, so the API below is never deployed against
                    // a half-migrated database.
                    sh 'java -jar bookstore-migration/target/bookstore-migration.jar'
                }
            }
        }

        stage('Deploy API') {
            when {
                expression { isDeployBranch() }
            }
            steps {
                // TODO: replace with your deployment (docker push, kubectl apply, scp + systemctl, ...).
                // The artifact is bookstore-api/target/bookstore-api.jar; it needs MONGODB_URI and JWT_SECRET,
                // and REDIS_HOST/REDIS_PORT (plus REDIS_PASSWORD if set) for the cart cache,
                // and KAFKA_BOOTSTRAP_SERVERS for the order status consumer.
                echo 'Deploying bookstore-api.jar'
            }
        }
    }
}

/** True if bookstore-migration/ changed since the last successful build, or if that can't be determined. */
boolean migrationChanged() {
    if (params.FORCE_MIGRATION) {
        echo 'FORCE_MIGRATION is set'
        return true
    }
    String base = env.GIT_PREVIOUS_SUCCESSFUL_COMMIT
    if (!base) {
        echo 'No previous successful build: running migration (already-applied change units are skipped)'
        return true
    }
    if (sh(returnStatus: true, script: "git cat-file -e ${base}^{commit}") != 0) {
        echo "Previous successful commit ${base} is not in this checkout (shallow clone or rewritten history): running migration"
        return true
    }
    // git diff --quiet exits 1 when there are differences
    boolean changed = sh(returnStatus: true,
            script: "git diff --quiet ${base} ${env.GIT_COMMIT} -- ${env.MIGRATION_DIR}/") != 0
    if (changed) {
        sh "git diff --stat ${base} ${env.GIT_COMMIT} -- ${env.MIGRATION_DIR}/"
    } else {
        echo "No changes in ${env.MIGRATION_DIR}/ since ${base}"
    }
    return changed
}

boolean isDeployBranch() {
    return !env.BRANCH_NAME || env.BRANCH_NAME == env.DEPLOY_BRANCH
}
