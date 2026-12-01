# Cucumber BDD test suites

These BDD suites cover the Gym CRM component, the trainer-workload-service component, and the JMS integration between them. Each suite uses Testcontainers for its database and broker dependencies; Docker must be running, but no Compose stack or fixed host ports are required.

The applications are independent Maven projects. Install both application artifacts before running the cross-service suite:

```bash
mvn -DskipTests install
mvn -f trainer-workload-service/pom.xml -DskipTests install
mvn -f integration-tests/pom.xml test
```

Run an individual Cucumber suite with:

```bash
mvn -Dtest=RunCucumberTest test
mvn -f trainer-workload-service/pom.xml -Dtest=RunCucumberTest test
```

The first command runs CRM component scenarios. The second runs trainer-workload-service component scenarios. The integration suite runs from `integration-tests` after both application artifacts are installed.
