package com.gym.integration.bdd;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class IntegrationCucumberConfiguration {

    @Bean(destroyMethod = "close")
    IntegrationEnvironment integrationEnvironment() {
        return new IntegrationEnvironment();
    }
}
