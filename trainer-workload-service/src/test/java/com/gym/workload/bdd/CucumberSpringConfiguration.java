package com.gym.workload.bdd;

import com.gym.workload.TrainerWorkloadApplication;
import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.wait.strategy.Wait;

@CucumberContextConfiguration
@AutoConfigureMockMvc(addFilters = false)
@SpringBootTest(classes = TrainerWorkloadApplication.class)
class CucumberSpringConfiguration {

    private static final MongoDBContainer MONGO =
            new MongoDBContainer(DockerImageName.parse("mongo:7.0"));
    private static final GenericContainer<?> ACTIVEMQ =
            new GenericContainer<>(DockerImageName.parse("apache/activemq-classic:6.1.6"))
                    .withExposedPorts(61616)
                    .waitingFor(Wait.forListeningPort());

    static {
        MONGO.start();
        ACTIVEMQ.start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            ACTIVEMQ.stop();
            MONGO.stop();
        }));
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
        registry.add(
                "spring.activemq.broker-url",
                () -> "tcp://" + ACTIVEMQ.getHost() + ":" + ACTIVEMQ.getMappedPort(61616)
        );
        registry.add("spring.activemq.user", () -> "admin");
        registry.add("spring.activemq.password", () -> "admin");
        registry.add("server.port", () -> "0");
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("spring.cloud.discovery.enabled", () -> "false");
        registry.add("spring.cloud.service-registry.auto-registration.enabled", () -> "false");
    }
}
