package com.gym.crm.bdd;

import com.gym.crm.client.TrainerWorkloadClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gym.crm.controller.AuthHeaders;
import com.gym.crm.dao.jpa.TrainingDao;
import com.gym.crm.dao.jpa.TrainingTypeDao;
import com.gym.crm.dto.request.AddTrainingRequest;
import com.gym.crm.dto.request.TrainerWorkloadRequest;
import com.gym.crm.entity.Trainee;
import com.gym.crm.entity.Trainer;
import com.gym.crm.entity.Training;
import com.gym.crm.entity.TrainingType;
import com.gym.crm.service.jpa.ProfileRegistrationService;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.ArgumentMatchers.eq;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

public class TrainingComponentSteps {

    private static final AtomicInteger SCENARIO_NUMBER = new AtomicInteger();

    @Autowired
    private ProfileRegistrationService registrationService;

    @Autowired
    private TrainingTypeDao trainingTypeDao;

    @Autowired
    private TrainingDao trainingDao;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TrainerWorkloadClient trainerWorkloadClient;

    private String traineeUsername;
    private String traineePassword;
    private String trainerUsername;
    private Long traineeId;
    private Long trainingTypeId;
    private int duration;
    private LocalDate trainingDate;
    private List<Training> storedTrainings;
    private int responseStatus;

    @Before
    public void resetScenario() {
        reset(trainerWorkloadClient);
        storedTrainings = List.of();
        responseStatus = 0;
    }

    @Given("a trainee and trainer are registered")
    public void registerTraineeAndTrainer() {
        int suffix = SCENARIO_NUMBER.incrementAndGet();
        Trainee trainee = registrationService.createTrainee(
                "BddTrainee" + suffix,
                "Scenario",
                LocalDate.of(1995, 1, 1),
                "BDD test"
        );
        TrainingType trainingType = trainingTypeDao.findByName("Strength").orElseThrow();
        Trainer trainer = registrationService.createTrainer(
                "BddTrainer" + suffix,
                "Scenario",
                trainingType.getId()
        );
        traineeUsername = trainee.getUser().getUsername();
        traineePassword = trainee.getUser().getPlainPassword();
        trainerUsername = trainer.getUser().getUsername();
        traineeId = trainee.getId();
        trainingTypeId = trainingType.getId();
    }

    @When("the trainee creates a {int}-minute training on {string}")
    public void createTraining(int requestedDuration, String requestedDate) throws Exception {
        duration = requestedDuration;
        trainingDate = LocalDate.parse(requestedDate);
        attemptCreateTraining(traineeUsername);
    }

    @When("another user attempts to create the training")
    public void anotherUserAttemptsTraining() throws Exception {
        duration = 45;
        trainingDate = LocalDate.of(2026, 3, 10);
        attemptCreateTraining("different.user");
    }

    @Then("the CRM stores one training")
    public void crmStoresOneTraining() {
        assertEquals(200, responseStatus);
        storedTrainings = trainingDao.findForTrainee(
                traineeId,
                null,
                null,
                null,
                null
        );
        assertEquals(1, storedTrainings.size());
    }

    @Then("the CRM queues one ADD workload event")
    public void crmQueuesAddWorkloadEvent() {
        ArgumentCaptor<Training> trainingCaptor = ArgumentCaptor.forClass(Training.class);
        verify(trainerWorkloadClient).notifyWorkload(
                trainingCaptor.capture(),
                eq(TrainerWorkloadRequest.ActionType.ADD)
        );
        assertEquals(storedTrainings.get(0).getId(), trainingCaptor.getValue().getId());
        assertEquals(45, trainingCaptor.getValue().getTrainingDuration());
    }

    @Then("the CRM rejects the training with an invalid argument")
    public void crmRejectsInvalidTraining() {
        assertEquals(400, responseStatus);
    }

    @Then("the CRM rejects the request as access denied")
    public void crmRejectsAsAccessDenied() {
        assertEquals(403, responseStatus);
    }

    @Then("no training is stored")
    public void noTrainingIsStored() {
        assertEquals(
                0,
                trainingDao.findForTrainee(traineeId, null, null, null, null).size()
        );
        verifyNoInteractions(trainerWorkloadClient);
    }

    private void attemptCreateTraining(String authenticatedUsername) throws Exception {
        AddTrainingRequest request = new AddTrainingRequest(
                traineeUsername,
                trainerUsername,
                "BDD training",
                trainingDate,
                duration,
                trainingTypeId
        );
        MvcResult result = mockMvc.perform(post("/api/v1/trainings")
                        .header(AuthHeaders.USERNAME, authenticatedUsername)
                        .header(AuthHeaders.PASSWORD, traineePassword)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andReturn();
        responseStatus = result.getResponse().getStatus();
        assertNotNull(traineeUsername);
    }
}
