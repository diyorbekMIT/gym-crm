package com.gym.integration.bdd;

import com.gym.crm.GymCrmApplication;
import com.gym.crm.dao.jpa.TrainingTypeDao;
import com.gym.crm.dto.request.TrainerWorkloadRequest;
import com.gym.crm.entity.Trainee;
import com.gym.crm.entity.Trainer;
import com.gym.crm.entity.Training;
import com.gym.crm.entity.TrainingType;
import com.gym.crm.service.jpa.ProfileRegistrationService;
import com.gym.crm.service.jpa.TrainingManagementService;
import com.gym.workload.TrainerWorkloadApplication;
import com.gym.workload.dto.response.TrainerWorkloadSummaryResponse;
import com.gym.workload.service.WorkloadService;
import jakarta.jms.Message;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jms.core.JmsTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public class IntegrationEnvironment implements AutoCloseable {

    private static final AtomicLong TRAINING_IDS = new AtomicLong(100_000);

    private final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("gym_crm_integration")
                    .withUsername("integration_user")
                    .withPassword("integration_password");
    private final MongoDBContainer mongo =
            new MongoDBContainer(DockerImageName.parse("mongo:7.0"));
    private final GenericContainer<?> activeMq =
            new GenericContainer<>(DockerImageName.parse("apache/activemq-classic:6.1.6"))
                    .withExposedPorts(61616)
                    .waitingFor(Wait.forListeningPort());

    private ConfigurableApplicationContext crmContext;
    private ConfigurableApplicationContext workloadContext;

    public IntegrationEnvironment() {
        postgres.start();
        mongo.start();
        activeMq.start();
        try {
            crmContext = new SpringApplicationBuilder(GymCrmApplication.class)
                    .run(toArguments(crmProperties()));
            workloadContext = new SpringApplicationBuilder(TrainerWorkloadApplication.class)
                    .run(toArguments(workloadProperties()));
        } catch (RuntimeException exception) {
            close();
            throw exception;
        }
    }

    public Fixture createFixture() {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        ProfileRegistrationService registrations =
                crmContext.getBean(ProfileRegistrationService.class);
        TrainingTypeDao trainingTypes = crmContext.getBean(TrainingTypeDao.class);
        TrainingType type = trainingTypes.findByName("Strength").orElseThrow();
        Trainee trainee = registrations.createTrainee(
                "IntegrationTrainee" + suffix,
                "BDD",
                LocalDate.of(1993, 5, 10),
                "Integration test"
        );
        Trainer trainer = registrations.createTrainer(
                "IntegrationTrainer" + suffix,
                "BDD",
                type.getId()
        );
        return new Fixture(
                trainee.getUser().getUsername(),
                trainee.getUser().getPlainPassword(),
                trainer.getId(),
                trainer.getUser().getUsername(),
                trainer.getUser().getFirstName(),
                trainer.getUser().getLastName(),
                type.getId()
        );
    }

    public Training createTraining(Fixture fixture, LocalDate date, int duration) {
        return crmContext.getBean(TrainingManagementService.class).addTraining(
                fixture.traineeUsername(),
                fixture.traineePassword(),
                fixture.trainerId(),
                "BDD integration training",
                fixture.trainingTypeId(),
                date,
                duration
        );
    }

    public void sendInvalidWorkloadEvent(Fixture fixture) {
        TrainerWorkloadRequest event = new TrainerWorkloadRequest(
                TRAINING_IDS.incrementAndGet(),
                fixture.trainerUsername(),
                fixture.trainerFirstName(),
                fixture.trainerLastName(),
                true,
                LocalDate.of(2026, 3, 10),
                0,
                TrainerWorkloadRequest.ActionType.ADD
        );
        crmContext.getBean(JmsTemplate.class)
                .convertAndSend("trainer.workload.queue", event);
    }

    public TrainerWorkloadSummaryResponse summary(String trainerUsername) {
        return workloadContext.getBean(WorkloadService.class)
                .getTrainerSummary(trainerUsername)
                .orElse(null);
    }

    public Message receiveDeadLetter() {
        JmsTemplate template = workloadContext.getBean(JmsTemplate.class);
        template.setReceiveTimeout(10_000);
        return template.receive("trainer.workload.dlq");
    }

    @Override
    public void close() {
        if (crmContext != null) {
            crmContext.close();
            crmContext = null;
        }
        if (workloadContext != null) {
            workloadContext.close();
            workloadContext = null;
        }
        if (activeMq.isRunning()) {
            activeMq.stop();
        }
        if (mongo.isRunning()) {
            mongo.stop();
        }
        if (postgres.isRunning()) {
            postgres.stop();
        }
    }

    private Map<String, Object> crmProperties() {
        return Map.ofEntries(
                Map.entry("spring.config.location", "classpath:/bdd-crm.yml"),
                Map.entry("server.port", "0"),
                Map.entry("spring.datasource.url", postgres.getJdbcUrl()),
                Map.entry("spring.datasource.username", postgres.getUsername()),
                Map.entry("spring.datasource.password", postgres.getPassword()),
                Map.entry("db.url", postgres.getJdbcUrl()),
                Map.entry("db.username", postgres.getUsername()),
                Map.entry("db.password", postgres.getPassword()),
                Map.entry("hibernate.hbm2ddl.auto", "create-drop"),
                Map.entry("hibernate.show_sql", "false"),
                Map.entry("hibernate.format_sql", "false"),
                Map.entry("spring.activemq.broker-url", brokerUrl()),
                Map.entry("spring.activemq.user", "admin"),
                Map.entry("spring.activemq.password", "admin"),
                Map.entry("eureka.client.enabled", "false"),
                Map.entry("spring.cloud.discovery.enabled", "false"),
                Map.entry("spring.cloud.service-registry.auto-registration.enabled", "false")
        );
    }

    private Map<String, Object> workloadProperties() {
        return Map.ofEntries(
                Map.entry("spring.config.location", "classpath:/bdd-workload.yml"),
                Map.entry("server.port", "0"),
                Map.entry("spring.data.mongodb.uri", mongo.getReplicaSetUrl()),
                Map.entry("spring.activemq.broker-url", brokerUrl()),
                Map.entry("spring.activemq.user", "admin"),
                Map.entry("spring.activemq.password", "admin"),
                Map.entry(
                        "spring.autoconfigure.exclude",
                        "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                                + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration"
                ),
                Map.entry("eureka.client.enabled", "false"),
                Map.entry("spring.cloud.discovery.enabled", "false"),
                Map.entry("spring.cloud.service-registry.auto-registration.enabled", "false")
        );
    }

    private String brokerUrl() {
        return "tcp://" + activeMq.getHost() + ":" + activeMq.getMappedPort(61616);
    }

    private String[] toArguments(Map<String, Object> properties) {
        return properties.entrySet().stream()
                .map(entry -> "--" + entry.getKey() + "=" + entry.getValue())
                .toArray(String[]::new);
    }

    public record Fixture(
            String traineeUsername,
            String traineePassword,
            Long trainerId,
            String trainerUsername,
            String trainerFirstName,
            String trainerLastName,
            Long trainingTypeId
    ) {
    }
}
