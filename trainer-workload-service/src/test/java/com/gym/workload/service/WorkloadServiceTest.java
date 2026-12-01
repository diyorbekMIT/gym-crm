package com.gym.workload.service;

import com.gym.workload.dto.request.TrainerWorkloadRequest;
import com.gym.workload.dto.response.TrainerWorkloadSummaryResponse;
import com.gym.workload.model.TrainerWorkloadDocument;
import com.gym.workload.repository.TrainerWorkloadRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkloadServiceTest {

    private TrainerWorkloadRepository repository;
    private WorkloadService workloadService;
    private ValidatorFactory validatorFactory;
    private long nextTrainingId;

    @BeforeEach
    void setUp() {
        repository = mock(TrainerWorkloadRepository.class);
        validatorFactory = Validation.buildDefaultValidatorFactory();
        Validator validator = validatorFactory.getValidator();
        workloadService = new WorkloadService(repository, validator);
        nextTrainingId = 100;
        when(repository.save(any(TrainerWorkloadDocument.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    void clearTransactionContext() {
        MDC.clear();
        validatorFactory.close();
    }

    @Test
    void createsTrainerAndInitialYearMonthSummaryWhenTrainerDoesNotExist() {
        when(repository.findByTrainerUsername("trainer.one")).thenReturn(Optional.empty());

        workloadService.processWorkload(request(
                LocalDate.of(2026, 3, 10),
                75,
                TrainerWorkloadRequest.ActionType.ADD
        ));

        TrainerWorkloadDocument saved = savedDocument();
        assertEquals("trainer.one", saved.getTrainerUsername());
        assertEquals("Taylor", saved.getTrainerFirstName());
        assertEquals("Trainer", saved.getTrainerLastName());
        assertEquals(Boolean.TRUE, saved.getTrainerStatus());
        assertEquals(1, saved.getYears().size());
        assertEquals(2026, saved.getYears().get(0).getYear());
        assertEquals(1, saved.getYears().get(0).getMonths().size());
        assertEquals(3, saved.getYears().get(0).getMonths().get(0).getMonth());
        assertEquals(
                75,
                saved.getYears().get(0).getMonths().get(0).getTrainingSummaryDuration()
        );
    }

    @Test
    void accumulatesDurationsAndCreatesSummariesForAdditionalMonthsAndYears() {
        TrainerWorkloadDocument existing = new TrainerWorkloadDocument(
                "trainer.one",
                "Taylor",
                "Trainer",
                false
        );
        existing.setYears(new ArrayList<>(List.of(
                new TrainerWorkloadDocument.YearSummary(
                        2026,
                        new ArrayList<>(List.of(new TrainerWorkloadDocument.MonthSummary(3, 75)))
                )
        )));
        when(repository.findByTrainerUsername("trainer.one")).thenReturn(Optional.of(existing));

        workloadService.processWorkload(request(
                LocalDate.of(2026, 3, 20),
                45,
                TrainerWorkloadRequest.ActionType.ADD
        ));
        workloadService.processWorkload(request(
                LocalDate.of(2026, 11, 5),
                30,
                TrainerWorkloadRequest.ActionType.ADD
        ));
        workloadService.processWorkload(request(
                LocalDate.of(2027, 1, 5),
                90,
                TrainerWorkloadRequest.ActionType.ADD
        ));

        TrainerWorkloadSummaryResponse summary =
                workloadService.getTrainerSummary("trainer.one").orElseThrow();
        assertEquals(2, summary.years().size());
        assertEquals(2026, summary.years().get(0).year());
        assertEquals(List.of(3, 11), summary.years().get(0).months().stream()
                .map(TrainerWorkloadSummaryResponse.MonthSummary::month)
                .toList());
        assertEquals(120, summary.years().get(0).months().get(0).trainingSummaryDuration());
        assertEquals(30, summary.years().get(0).months().get(1).trainingSummaryDuration());
        assertEquals(2027, summary.years().get(1).year());
        assertEquals(90, summary.years().get(1).months().get(0).trainingSummaryDuration());
        assertTrue(summary.trainerStatus());
        assertEquals("Taylor", summary.trainerFirstName());
        assertEquals("Trainer", summary.trainerLastName());
        verify(repository, org.mockito.Mockito.times(3)).save(existing);
    }

    @Test
    void subtractsDurationAndRemovesEmptyMonthAndYearSummaries() {
        TrainerWorkloadDocument existing = new TrainerWorkloadDocument(
                "trainer.one",
                "Taylor",
                "Trainer",
                true
        );
        existing.setYears(new ArrayList<>(List.of(
                new TrainerWorkloadDocument.YearSummary(
                        2026,
                        new ArrayList<>(List.of(
                                new TrainerWorkloadDocument.MonthSummary(3, 100),
                                new TrainerWorkloadDocument.MonthSummary(4, 25)
                        ))
                )
        )));
        when(repository.findByTrainerUsername("trainer.one")).thenReturn(Optional.of(existing));

        workloadService.processWorkload(request(
                LocalDate.of(2026, 3, 10),
                35,
                TrainerWorkloadRequest.ActionType.DELETE
        ));
        TrainerWorkloadSummaryResponse afterPartialDelete =
                workloadService.getTrainerSummary("trainer.one").orElseThrow();
        assertEquals(65, afterPartialDelete.years().get(0).months().get(0).trainingSummaryDuration());

        workloadService.processWorkload(request(
                LocalDate.of(2026, 3, 10),
                65,
                TrainerWorkloadRequest.ActionType.DELETE
        ));

        TrainerWorkloadSummaryResponse afterFullDelete =
                workloadService.getTrainerSummary("trainer.one").orElseThrow();
        assertEquals(1, afterFullDelete.years().size());
        assertEquals(1, afterFullDelete.years().get(0).months().size());
        assertEquals(4, afterFullDelete.years().get(0).months().get(0).month());

        workloadService.processWorkload(request(
                LocalDate.of(2026, 4, 10),
                25,
                TrainerWorkloadRequest.ActionType.DELETE
        ));

        assertTrue(workloadService.getTrainerSummary("trainer.one").orElseThrow().years().isEmpty());
    }

    @Test
    void returnsEmptyWhenTrainerDoesNotExist() {
        when(repository.findByTrainerUsername("unknown")).thenReturn(Optional.empty());

        assertTrue(workloadService.getTrainerSummary("unknown").isEmpty());
        verify(repository, never()).save(any(TrainerWorkloadDocument.class));
    }

    @Test
    void ignoresDeleteForUnknownTrainerWithoutCreatingDocument() {
        when(repository.findByTrainerUsername("trainer.one")).thenReturn(Optional.empty());

        workloadService.processWorkload(request(
                LocalDate.of(2026, 3, 10),
                75,
                TrainerWorkloadRequest.ActionType.DELETE
        ));

        verify(repository, never()).save(any(TrainerWorkloadDocument.class));
    }

    @Test
    void ignoresDuplicateDeliveryOfSameTrainingAction() {
        when(repository.findByTrainerUsername("trainer.one")).thenReturn(Optional.empty());
        TrainerWorkloadRequest request = request(
                501L,
                LocalDate.of(2026, 3, 10),
                75,
                TrainerWorkloadRequest.ActionType.ADD
        );

        workloadService.processWorkload(request);
        workloadService.processWorkload(request);

        org.mockito.ArgumentCaptor<TrainerWorkloadDocument> captor =
                org.mockito.ArgumentCaptor.forClass(TrainerWorkloadDocument.class);
        verify(repository, org.mockito.Mockito.times(2)).save(captor.capture());
        TrainerWorkloadDocument saved = captor.getAllValues().get(1);
        assertEquals(75, saved.getYears().get(0).getMonths().get(0).getTrainingSummaryDuration());
        assertEquals(List.of("501:ADD"), saved.getProcessedWorkloadEvents());
    }

    @Test
    void refreshesTrainerNameAndStatusFromIncomingEvent() {
        TrainerWorkloadDocument existing = documentWithMonthTotal(40);
        when(repository.findByTrainerUsername("trainer.one")).thenReturn(Optional.of(existing));

        workloadService.processWorkload(request(
                LocalDate.of(2026, 3, 10),
                5,
                TrainerWorkloadRequest.ActionType.ADD
        ));

        assertEquals("Taylor", existing.getTrainerFirstName());
        assertEquals("Trainer", existing.getTrainerLastName());
        assertEquals(Boolean.TRUE, existing.getTrainerStatus());
        assertEquals(45, existing.getYears().get(0).getMonths().get(0).getTrainingSummaryDuration());
    }

    @Test
    void rejectsOverDeleteWithoutSavingChangedData() {
        TrainerWorkloadDocument existing = documentWithMonthTotal(40);
        when(repository.findByTrainerUsername("trainer.one")).thenReturn(Optional.of(existing));

        assertThrows(InvalidWorkloadEventException.class, () ->
                workloadService.processWorkload(request(
                        601L,
                        LocalDate.of(2026, 3, 10),
                        41,
                        TrainerWorkloadRequest.ActionType.DELETE
                ))
        );

        assertEquals(40, existing.getYears().get(0).getMonths().get(0).getTrainingSummaryDuration());
        assertTrue(existing.getProcessedWorkloadEvents().isEmpty());
        verify(repository, never()).save(any(TrainerWorkloadDocument.class));
    }

    @Test
    void logsAndRecordsDeleteForMissingMonthWithoutChangingTotals() {
        TrainerWorkloadDocument existing = documentWithMonthTotal(40);
        when(repository.findByTrainerUsername("trainer.one")).thenReturn(Optional.of(existing));

        workloadService.processWorkload(request(
                602L,
                LocalDate.of(2026, 4, 10),
                10,
                TrainerWorkloadRequest.ActionType.DELETE
        ));

        assertEquals(40, existing.getYears().get(0).getMonths().get(0).getTrainingSummaryDuration());
        assertEquals(List.of("602:DELETE"), existing.getProcessedWorkloadEvents());
        verify(repository).save(existing);
    }

    @Test
    void reloadsAndRetriesAfterOptimisticLockConflict() {
        TrainerWorkloadDocument stale = documentWithMonthTotal(100);
        TrainerWorkloadDocument latest = documentWithMonthTotal(80);
        when(repository.findByTrainerUsername("trainer.one"))
                .thenReturn(Optional.of(stale), Optional.of(latest));
        when(repository.save(any(TrainerWorkloadDocument.class)))
                .thenThrow(new OptimisticLockingFailureException("version conflict"))
                .thenAnswer(invocation -> invocation.getArgument(0));

        workloadService.processWorkload(request(
                701L,
                LocalDate.of(2026, 3, 10),
                20,
                TrainerWorkloadRequest.ActionType.ADD
        ));

        assertEquals(100, latest.getYears().get(0).getMonths().get(0).getTrainingSummaryDuration());
        assertEquals(List.of("701:ADD"), latest.getProcessedWorkloadEvents());
        verify(repository, org.mockito.Mockito.times(2)).findByTrainerUsername("trainer.one");
        verify(repository, org.mockito.Mockito.times(2)).save(any(TrainerWorkloadDocument.class));
    }

    @Test
    void stopsAfterThreeOptimisticLockConflicts() {
        TrainerWorkloadDocument initial = documentWithMonthTotal(10);
        TrainerWorkloadDocument refreshedOnce = documentWithMonthTotal(10);
        TrainerWorkloadDocument refreshedTwice = documentWithMonthTotal(10);
        when(repository.findByTrainerUsername("trainer.one"))
                .thenReturn(
                        Optional.of(initial),
                        Optional.of(refreshedOnce),
                        Optional.of(refreshedTwice)
                );
        when(repository.save(any(TrainerWorkloadDocument.class)))
                .thenThrow(new OptimisticLockingFailureException("version conflict"));

        assertThrows(OptimisticLockingFailureException.class, () ->
                workloadService.processWorkload(request(
                        702L,
                        LocalDate.of(2026, 3, 10),
                        5,
                        TrainerWorkloadRequest.ActionType.ADD
                ))
        );

        verify(repository, org.mockito.Mockito.times(3)).findByTrainerUsername("trainer.one");
        verify(repository, org.mockito.Mockito.times(3)).save(any(TrainerWorkloadDocument.class));
    }

    @Test
    void rejectsInvalidRequestAtServiceBoundary() {
        assertThrows(InvalidWorkloadEventException.class, () -> workloadService.processWorkload(null));
        assertThrows(
                InvalidWorkloadEventException.class,
                () -> workloadService.processWorkload(new TrainerWorkloadRequest(
                        1L,
                        "trainer.one",
                        "Taylor",
                        "Trainer",
                        true,
                        LocalDate.of(2026, 3, 10),
                        0,
                        TrainerWorkloadRequest.ActionType.ADD
                ))
        );
        verify(repository, never()).save(any(TrainerWorkloadDocument.class));
    }

    private TrainerWorkloadRequest request(
            LocalDate trainingDate,
            int duration,
            TrainerWorkloadRequest.ActionType actionType
    ) {
        return request(nextTrainingId++, trainingDate, duration, actionType);
    }

    private TrainerWorkloadRequest request(
            Long trainingId,
            LocalDate trainingDate,
            int duration,
            TrainerWorkloadRequest.ActionType actionType
    ) {
        return new TrainerWorkloadRequest(
                trainingId,
                "trainer.one",
                "Taylor",
                "Trainer",
                true,
                trainingDate,
                duration,
                actionType
        );
    }

    private TrainerWorkloadDocument documentWithMonthTotal(int duration) {
        TrainerWorkloadDocument existing = new TrainerWorkloadDocument(
                "trainer.one",
                "Old",
                "Name",
                false
        );
        existing.setYears(new ArrayList<>(List.of(
                new TrainerWorkloadDocument.YearSummary(
                        2026,
                        new ArrayList<>(List.of(
                                new TrainerWorkloadDocument.MonthSummary(3, duration)
                        ))
                )
        )));
        return existing;
    }

    private TrainerWorkloadDocument savedDocument() {
        org.mockito.ArgumentCaptor<TrainerWorkloadDocument> captor =
                org.mockito.ArgumentCaptor.forClass(TrainerWorkloadDocument.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }
}
