package com.gym.workload.service;

import com.gym.workload.dto.request.TrainerWorkloadRequest;
import com.gym.workload.dto.response.TrainerWorkloadSummaryResponse;
import com.gym.workload.model.TrainerWorkloadDocument;
import com.gym.workload.repository.TrainerWorkloadRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class WorkloadService {

    private static final Logger LOGGER = LoggerFactory.getLogger(WorkloadService.class);
    private static final int MAX_SAVE_ATTEMPTS = 3;

    private final TrainerWorkloadRepository workloadRepository;
    private final Validator validator;

    public WorkloadService(
            TrainerWorkloadRepository workloadRepository,
            Validator validator
    ) {
        this.workloadRepository = workloadRepository;
        this.validator = validator;
    }

    public void processWorkload(TrainerWorkloadRequest request) {
        validateRequest(request);
        String eventKey = eventKey(request);

        for (int attempt = 1; attempt <= MAX_SAVE_ATTEMPTS; attempt++) {
            try {
                processAndSave(request, eventKey);
                return;
            } catch (OptimisticLockingFailureException exception) {
                retryOrThrow(request, attempt, exception);
            } catch (DuplicateKeyException exception) {
                if (workloadRepository.findByTrainerUsername(request.trainerUsername()).isEmpty()) {
                    throw exception;
                }
                retryOrThrow(request, attempt, exception);
            }
        }
    }

    public Optional<TrainerWorkloadSummaryResponse> getTrainerSummary(String username) {
        return workloadRepository.findByTrainerUsername(username)
                .map(trainer -> {
                    List<TrainerWorkloadSummaryResponse.YearSummary> years =
                            trainer.getYears().stream()
                                    .sorted(Comparator.comparing(
                                            TrainerWorkloadDocument.YearSummary::getYear
                                    ))
                                    .map(yearSummary -> new TrainerWorkloadSummaryResponse.YearSummary(
                                            yearSummary.getYear(),
                                            yearSummary.getMonths().stream()
                                                    .sorted(Comparator.comparing(
                                                            TrainerWorkloadDocument.MonthSummary::getMonth
                                                    ))
                                                    .map(monthSummary ->
                                                            new TrainerWorkloadSummaryResponse.MonthSummary(
                                                                    monthSummary.getMonth(),
                                                                    monthSummary.getTrainingSummaryDuration()
                                                            ))
                                                    .toList()
                                    ))
                                    .toList();

                    LOGGER.info(
                            "Operation: getTrainerSummary | transactionId={} | trainer={} | yearsCount={}",
                            MDC.get("transactionId"),
                            username,
                            years.size()
                    );

                    return new TrainerWorkloadSummaryResponse(
                            trainer.getTrainerUsername(),
                            trainer.getTrainerFirstName(),
                            trainer.getTrainerLastName(),
                            Boolean.TRUE.equals(trainer.getTrainerStatus()),
                            years
                    );
                });
    }

    private void validateRequest(TrainerWorkloadRequest request) {
        if (request == null) {
            throw new InvalidWorkloadEventException("Workload request must not be null.");
        }

        Set<ConstraintViolation<TrainerWorkloadRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            String reason = violations.stream()
                    .map(violation -> violation.getPropertyPath() + " " + violation.getMessage())
                    .sorted()
                    .reduce((first, second) -> first + "; " + second)
                    .orElse("Request validation failed.");
            throw new InvalidWorkloadEventException("Invalid workload request: " + reason);
        }
    }

    private void processAndSave(TrainerWorkloadRequest request, String eventKey) {
        TrainerWorkloadDocument trainer = workloadRepository
                .findByTrainerUsername(request.trainerUsername())
                .orElse(null);

        if (trainer == null) {
            if (request.actionType() == TrainerWorkloadRequest.ActionType.DELETE) {
                LOGGER.warn(
                        "Ignoring DELETE for unknown trainer | transactionId={} | trainer={} | trainingId={}",
                        MDC.get("transactionId"),
                        request.trainerUsername(),
                        request.trainingId()
                );
                return;
            }
            trainer = new TrainerWorkloadDocument(
                    request.trainerUsername(),
                    request.trainerFirstName(),
                    request.trainerLastName(),
                    request.isActive()
            );
        } else {
            trainer.setTrainerFirstName(request.trainerFirstName());
            trainer.setTrainerLastName(request.trainerLastName());
            trainer.setTrainerStatus(request.isActive());
        }

        List<String> processedEvents = processedEvents(trainer);
        if (processedEvents.contains(eventKey)) {
            workloadRepository.save(trainer);
            LOGGER.warn(
                    "Ignoring duplicate workload event | transactionId={} | trainer={} | eventKey={}",
                    MDC.get("transactionId"),
                    request.trainerUsername(),
                    eventKey
            );
            return;
        }

        int year = request.trainingDate().getYear();
        int month = request.trainingDate().getMonthValue();
        int duration = request.trainingDuration();
        int totalDuration;

        if (request.actionType() == TrainerWorkloadRequest.ActionType.ADD) {
            addDuration(trainer, year, month, duration);
            totalDuration = findDuration(trainer, year, month);
        } else {
            totalDuration = subtractDuration(trainer, year, month, duration, request);
        }

        processedEvents.add(eventKey);
        workloadRepository.save(trainer);

        LOGGER.info(
                "Operation: processWorkload | transactionId={} | trainer={} | trainingId={} | action={} | year={} | month={} | duration={} | totalDuration={}",
                MDC.get("transactionId"),
                request.trainerUsername(),
                request.trainingId(),
                request.actionType(),
                year,
                month,
                duration,
                totalDuration
        );
    }

    private int subtractDuration(
            TrainerWorkloadDocument trainer,
            int year,
            int month,
            int duration,
            TrainerWorkloadRequest request
    ) {
        TrainerWorkloadDocument.YearSummary yearSummary = findYear(trainer, year);
        if (yearSummary == null) {
            LOGGER.warn(
                    "Ignoring DELETE for missing workload year | transactionId={} | trainer={} | trainingId={} | year={}",
                    MDC.get("transactionId"),
                    request.trainerUsername(),
                    request.trainingId(),
                    year
            );
            return 0;
        }

        TrainerWorkloadDocument.MonthSummary monthSummary = findMonth(yearSummary, month);
        if (monthSummary == null) {
            LOGGER.warn(
                    "Ignoring DELETE for missing workload month | transactionId={} | trainer={} | trainingId={} | year={} | month={}",
                    MDC.get("transactionId"),
                    request.trainerUsername(),
                    request.trainingId(),
                    year,
                    month
            );
            return 0;
        }

        int currentDuration = monthSummary.getTrainingSummaryDuration();
        if (duration > currentDuration) {
            String message = "Cannot delete " + duration + " minutes for trainer "
                    + request.trainerUsername() + " in " + year + "-" + month
                    + "; recorded duration is " + currentDuration + " minutes.";
            LOGGER.warn(
                    "Rejected over-delete | transactionId={} | trainer={} | trainingId={} | requestedDuration={} | recordedDuration={}",
                    MDC.get("transactionId"),
                    request.trainerUsername(),
                    request.trainingId(),
                    duration,
                    currentDuration
            );
            throw new InvalidWorkloadEventException(message);
        }

        int remainingDuration = currentDuration - duration;
        if (remainingDuration == 0) {
            yearSummary.getMonths().remove(monthSummary);
            if (yearSummary.getMonths().isEmpty()) {
                trainer.getYears().remove(yearSummary);
            }
        } else {
            monthSummary.setTrainingSummaryDuration(remainingDuration);
        }
        return remainingDuration;
    }

    private void addDuration(
            TrainerWorkloadDocument trainer,
            int year,
            int month,
            int duration
    ) {
        TrainerWorkloadDocument.YearSummary yearSummary = findYear(trainer, year);
        if (yearSummary == null) {
            yearSummary = new TrainerWorkloadDocument.YearSummary(year);
            trainer.getYears().add(yearSummary);
        }

        TrainerWorkloadDocument.MonthSummary monthSummary = findMonth(yearSummary, month);
        if (monthSummary == null) {
            yearSummary.getMonths().add(new TrainerWorkloadDocument.MonthSummary(month, duration));
        } else {
            monthSummary.setTrainingSummaryDuration(monthSummary.getTrainingSummaryDuration() + duration);
        }
    }

    private int findDuration(TrainerWorkloadDocument trainer, int year, int month) {
        TrainerWorkloadDocument.YearSummary yearSummary = findYear(trainer, year);
        if (yearSummary == null) {
            return 0;
        }
        TrainerWorkloadDocument.MonthSummary monthSummary = findMonth(yearSummary, month);
        return monthSummary == null ? 0 : monthSummary.getTrainingSummaryDuration();
    }

    private List<String> processedEvents(TrainerWorkloadDocument trainer) {
        if (trainer.getProcessedWorkloadEvents() == null) {
            trainer.setProcessedWorkloadEvents(new ArrayList<>());
        }
        return trainer.getProcessedWorkloadEvents();
    }

    private String eventKey(TrainerWorkloadRequest request) {
        return request.trainingId() + ":" + request.actionType();
    }

    private TrainerWorkloadDocument.YearSummary findYear(
            TrainerWorkloadDocument trainer,
            int year
    ) {
        return trainer.getYears().stream()
                .filter(yearSummary -> yearSummary.getYear() == year)
                .findFirst()
                .orElse(null);
    }

    private TrainerWorkloadDocument.MonthSummary findMonth(
            TrainerWorkloadDocument.YearSummary yearSummary,
            int month
    ) {
        return yearSummary.getMonths().stream()
                .filter(monthSummary -> monthSummary.getMonth() == month)
                .findFirst()
                .orElse(null);
    }

    private void retryOrThrow(
            TrainerWorkloadRequest request,
            int attempt,
            RuntimeException exception
    ) {
        if (attempt == MAX_SAVE_ATTEMPTS) {
            throw new OptimisticLockingFailureException(
                    "Could not update workload for trainer " + request.trainerUsername()
                            + " after " + MAX_SAVE_ATTEMPTS + " attempts.",
                    exception
            );
        }
        LOGGER.warn(
                "Retrying workload update after concurrent modification | transactionId={} | trainer={} | trainingId={} | attempt={}/{}",
                MDC.get("transactionId"),
                request.trainerUsername(),
                request.trainingId(),
                attempt,
                MAX_SAVE_ATTEMPTS,
                exception
        );
    }
}
