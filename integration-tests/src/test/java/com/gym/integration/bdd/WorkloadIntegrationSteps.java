package com.gym.integration.bdd;

import com.gym.workload.dto.response.TrainerWorkloadSummaryResponse;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import jakarta.jms.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.awaitility.Awaitility;

import java.time.Duration;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class WorkloadIntegrationSteps {

    @Autowired
    private IntegrationEnvironment environment;

    private IntegrationEnvironment.Fixture fixture;
    private RuntimeException failure;
    private Message deadLetter;

    @Given("a new CRM trainee and trainer")
    public void newCrmUsers() {
        fixture = environment.createFixture();
        failure = null;
        deadLetter = null;
    }

    @When("the CRM creates a {int}-minute training on {string}")
    public void crmCreatesTraining(int duration, String date) {
        try {
            environment.createTraining(fixture, LocalDate.parse(date), duration);
        } catch (RuntimeException exception) {
            failure = exception;
        }
    }

    @When("the CRM attempts to create a {int}-minute training on {string}")
    public void crmAttemptsInvalidTraining(int duration, String date) {
        crmCreatesTraining(duration, date);
    }

    @When("the CRM producer sends a workload event with an invalid duration")
    public void crmSendsInvalidWorkloadEvent() {
        environment.sendInvalidWorkloadEvent(fixture);
        deadLetter = environment.receiveDeadLetter();
    }

    @Then("the workload service eventually reports {int} minutes for March 2026")
    public void workloadEventuallyReports(int duration) {
        assertNull(failure);
        Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertSummary(duration));
    }

    @Then("the CRM rejects the training")
    public void crmRejectsTraining() {
        assertInstanceOf(IllegalArgumentException.class, failure);
    }

    @Then("the workload service has no summary for that trainer")
    public void workloadHasNoSummary() {
        assertNull(environment.summary(fixture.trainerUsername()));
    }

    @Then("the workload dead-letter queue contains the rejected event")
    public void deadLetterContainsRejectedEvent() throws Exception {
        assertNotNull(deadLetter);
        assertTrue(deadLetter.getStringProperty("dlqReason").contains("Validation failed"));
    }

    private void assertSummary(int expectedDuration) {
        TrainerWorkloadSummaryResponse summary = environment.summary(fixture.trainerUsername());
        assertNotNull(summary);
        assertEquals(2026, summary.years().get(0).year());
        assertEquals(3, summary.years().get(0).months().get(0).month());
        assertEquals(
                expectedDuration,
                summary.years().get(0).months().get(0).trainingSummaryDuration()
        );
    }
}
