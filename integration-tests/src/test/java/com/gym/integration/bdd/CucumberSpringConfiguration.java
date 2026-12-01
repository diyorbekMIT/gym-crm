package com.gym.integration.bdd;

import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.test.context.ContextConfiguration;

@CucumberContextConfiguration
@ContextConfiguration(classes = IntegrationCucumberConfiguration.class)
class CucumberSpringConfiguration {
}
