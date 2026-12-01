package com.gym.workload.dto.request;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TrainerWorkloadRequestValidationTest {

    @Test
    void rejectsMissingRequiredFieldsAndNonPositiveDuration() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            TrainerWorkloadRequest request = new TrainerWorkloadRequest(
                    null,
                    " ",
                    "",
                    null,
                    null,
                    null,
                    0,
                    null
            );

            Set<String> invalidFields = validator.validate(request).stream()
                    .map(violation -> violation.getPropertyPath().toString())
                    .collect(Collectors.toSet());

            assertEquals(
                    Set.of(
                            "trainingId",
                            "trainerUsername",
                            "trainerFirstName",
                            "trainerLastName",
                            "isActive",
                            "trainingDate",
                            "trainingDuration",
                            "actionType"
                    ),
                    invalidFields
            );
        }
    }
}
