package com.gym.crm.bdd;

import com.gym.crm.GymCrmApplication;
import com.gym.crm.client.TrainerWorkloadClient;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import io.cucumber.spring.CucumberContextConfiguration;
import org.testcontainers.containers.PostgreSQLContainer;

@CucumberContextConfiguration
@AutoConfigureMockMvc(addFilters = false)
@SpringBootTest(classes = GymCrmApplication.class)
class CucumberSpringConfiguration {

    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("gym_crm_bdd")
                    .withUsername("bdd_user")
                    .withPassword("bdd_password");

    static {
        POSTGRES.start();
        Runtime.getRuntime().addShutdownHook(new Thread(POSTGRES::stop));
    }

    @MockBean
    private TrainerWorkloadClient trainerWorkloadClient;

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("db.url", POSTGRES::getJdbcUrl);
        registry.add("db.username", POSTGRES::getUsername);
        registry.add("db.password", POSTGRES::getPassword);
        registry.add("hibernate.hbm2ddl.auto", () -> "create-drop");
        registry.add("hibernate.show_sql", () -> "false");
        registry.add("hibernate.format_sql", () -> "false");
        registry.add("eureka.client.enabled", () -> "false");
        registry.add("spring.cloud.discovery.enabled", () -> "false");
        registry.add("spring.cloud.service-registry.auto-registration.enabled", () -> "false");
    }
}
