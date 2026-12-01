package com.gym.workload.bdd;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.workload.dto.request.TrainerWorkloadRequest;
import com.gym.workload.dto.response.TrainerWorkloadSummaryResponse;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

public class WorkloadComponentSteps {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JmsTemplate jmsTemplate;

    private String trainerUsername;
    private Long trainingId;
    private TrainerWorkloadRequest request;
    private Message deadLetter;
    private int responseStatus;

    @Before
    public void resetScenario() {
        trainerUsername = "bdd." + UUID.randomUUID();
        trainingId = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        request = null;
        deadLetter = null;
        responseStatus = 0;
        jmsTemplate.setReceiveTimeout(5_000);
    }

    @Given("a new trainer workload record")
    public void newTrainerWorkloadRecord() {
        request = request(60, LocalDate.of(2026, 3, 10), TrainerWorkloadRequest.ActionType.ADD);
    }

    @Given("a trainer workload summary with 60 minutes for March 2026")
    public void workloadSummaryWithSixtyMinutes() throws Exception {
        request = request(60, LocalDate.of(2026, 3, 10), TrainerWorkloadRequest.ActionType.ADD);
        postWorkload(request);
    }

    @When("the service receives a {int}-minute ADD event for {string}")
    public void receiveAddEvent(int duration, String date) throws Exception {
        postWorkload(request(duration, LocalDate.parse(date), TrainerWorkloadRequest.ActionType.ADD));
    }

    @When("the service receives a {int}-minute DELETE event for {string}")
    public void receiveDeleteEvent(int duration, String date) throws Exception {
        postWorkload(request(duration, LocalDate.parse(date), TrainerWorkloadRequest.ActionType.DELETE));
    }

    @Given("an invalid workload event is published to the queue")
    public void publishInvalidEvent() {
        TrainerWorkloadRequest invalid = new TrainerWorkloadRequest(
                trainingId,
                trainerUsername,
                "BDD",
                "Trainer",
                true,
                LocalDate.of(2026, 3, 10),
                0,
                TrainerWorkloadRequest.ActionType.ADD
        );
        jmsTemplate.convertAndSend("trainer.workload.queue", invalid);
    }

    @When("the workload listener processes the event")
    public void listenerProcessesEvent() {
        deadLetter = jmsTemplate.receive("trainer.workload.dlq");
    }

    @Then("the trainer summary contains 60 minutes for March 2026")
    public void summaryContainsSixtyMinutes() {
        assertEquals(200, responseStatus);
        assertMonthDuration(60);
    }

    @Then("the service rejects the event")
    public void serviceRejectsEvent() {
        assertEquals(400, responseStatus);
    }

    @Then("the trainer summary still contains 60 minutes for March 2026")
    public void summaryStillContainsSixtyMinutes() {
        assertMonthDuration(60);
    }

    @Then("the event is available on the dead-letter queue with a validation reason")
    public void eventIsDeadLettered() throws Exception {
        assertNotNull(deadLetter, "Expected invalid event on the DLQ");
        assertInstanceOf(TextMessage.class, deadLetter);
        assertTrue(deadLetter.getStringProperty("dlqReason").contains("Validation failed"));
    }

    private void postWorkload(TrainerWorkloadRequest workloadRequest) throws Exception {
        responseStatus = mockMvc.perform(post("/api/v1/trainer-workload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(workloadRequest)))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private TrainerWorkloadRequest request(
            int duration,
            LocalDate date,
            TrainerWorkloadRequest.ActionType actionType
    ) {
        return new TrainerWorkloadRequest(
                trainingId++,
                trainerUsername,
                "BDD",
                "Trainer",
                true,
                date,
                duration,
                actionType
        );
    }

    private void assertMonthDuration(int expectedDuration) {
        try {
            MvcResult result = mockMvc.perform(get(
                            "/api/v1/trainer-workload/{username}",
                            trainerUsername
                    ))
                    .andReturn();
            assertEquals(200, result.getResponse().getStatus());
            Optional<TrainerWorkloadSummaryResponse> summary = Optional.of(objectMapper.readValue(
                    result.getResponse().getContentAsString(),
                    TrainerWorkloadSummaryResponse.class
            ));
            assertTrue(summary.isPresent());
            assertEquals(2026, summary.get().years().get(0).year());
            assertEquals(3, summary.get().years().get(0).months().get(0).month());
            assertEquals(
                    expectedDuration,
                    summary.get().years().get(0).months().get(0).trainingSummaryDuration()
            );
        } catch (Exception exception) {
            throw new IllegalStateException("Could not read workload summary", exception);
        }
    }
}
