package com.gym.workload.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDate;

public record TrainerWorkloadRequest(

        @NotNull @Positive Long trainingId,
        @NotBlank String trainerUsername,
        @NotBlank String trainerFirstName,
        @NotBlank String trainerLastName,
        @NotNull  Boolean isActive,
        @NotNull  LocalDate trainingDate,
        @Positive int trainingDuration,          // duration in minutes
        @NotNull  ActionType actionType          // ADD or DELETE

) {
    public enum ActionType { ADD, DELETE }
}