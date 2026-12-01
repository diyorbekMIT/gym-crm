package com.gym.workload.messaging;

import com.gym.workload.dto.request.TrainerWorkloadRequest;
import com.gym.workload.service.InvalidWorkloadEventException;
import com.gym.workload.service.WorkloadService;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Path;
import jakarta.validation.Validator;
import org.slf4j.MDC;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.core.MessageCreator;
import org.springframework.jms.support.converter.MessageConverter;

import java.time.LocalDate;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkloadMessageListenerTest {

    @ParameterizedTest
    @EnumSource(TrainerWorkloadRequest.ActionType.class)
    void processesValidWorkloadActions(TrainerWorkloadRequest.ActionType actionType) throws Exception {
        WorkloadService workloadService = mock(WorkloadService.class);
        MessageConverter messageConverter = mock(MessageConverter.class);
        Validator validator = mock(Validator.class);
        JmsTemplate jmsTemplate = mock(JmsTemplate.class);
        Message message = mock(Message.class);
        TrainerWorkloadRequest request = new TrainerWorkloadRequest(
                123L,
                "trainer",
                "First",
                "Last",
                true,
                LocalDate.of(2026, 1, 15),
                60,
                actionType
        );
        when(message.getStringProperty("X_Transaction_Id")).thenReturn("transaction-123");
        when(messageConverter.fromMessage(message)).thenReturn(request);
        when(validator.validate(request)).thenReturn(Set.of());
        AtomicReference<String> observedTransactionId = new AtomicReference<>();
        doAnswer(invocation -> {
            observedTransactionId.set(MDC.get("transactionId"));
            return null;
        }).when(workloadService).processWorkload(request);

        WorkloadMessageListener listener = new WorkloadMessageListener(
                workloadService,
                messageConverter,
                validator,
                jmsTemplate,
                "trainer.workload.dlq"
        );

        listener.receive(message);

        org.junit.jupiter.api.Assertions.assertEquals(
                "transaction-123",
                observedTransactionId.get()
        );
        org.junit.jupiter.api.Assertions.assertNull(MDC.get("transactionId"));
        verify(workloadService).processWorkload(request);
    }

    @Test
    void restoresPreviousTransactionIdAfterProcessing() throws Exception {
        WorkloadService workloadService = mock(WorkloadService.class);
        MessageConverter messageConverter = mock(MessageConverter.class);
        Validator validator = mock(Validator.class);
        JmsTemplate jmsTemplate = mock(JmsTemplate.class);
        Message message = mock(Message.class);
        TrainerWorkloadRequest request = new TrainerWorkloadRequest(
                124L,
                "trainer",
                "First",
                "Last",
                true,
                LocalDate.of(2026, 1, 15),
                60,
                TrainerWorkloadRequest.ActionType.ADD
        );
        when(message.getStringProperty("X_Transaction_Id")).thenReturn("message-transaction");
        when(messageConverter.fromMessage(message)).thenReturn(request);
        when(validator.validate(request)).thenReturn(Set.of());

        WorkloadMessageListener listener = new WorkloadMessageListener(
                workloadService,
                messageConverter,
                validator,
                jmsTemplate,
                "trainer.workload.dlq"
        );

        MDC.put("transactionId", "previous-transaction");
        try {
            listener.receive(message);
            org.junit.jupiter.api.Assertions.assertEquals(
                    "previous-transaction",
                    MDC.get("transactionId")
            );
        } finally {
            MDC.remove("transactionId");
        }
    }

    @Test
    void routesMessagesWithValidationErrorsToDeadLetterQueue() throws Exception {
        WorkloadService workloadService = mock(WorkloadService.class);
        MessageConverter messageConverter = mock(MessageConverter.class);
        Validator validator = mock(Validator.class);
        JmsTemplate jmsTemplate = mock(JmsTemplate.class);
        TextMessage message = mock(TextMessage.class);
        TrainerWorkloadRequest invalidRequest = new TrainerWorkloadRequest(
                125L,
                "",
                "First",
                "Last",
                true,
                LocalDate.of(2026, 1, 15),
                60,
                TrainerWorkloadRequest.ActionType.ADD
        );
        @SuppressWarnings("unchecked")
        ConstraintViolation<TrainerWorkloadRequest> violation = mock(ConstraintViolation.class);
        Path propertyPath = mock(Path.class);
        when(message.getStringProperty("X_Transaction_Id")).thenReturn("transaction-123");
        when(message.getText()).thenReturn("{\"trainerUsername\":\"\"}");
        when(messageConverter.fromMessage(message)).thenReturn(invalidRequest);
        when(violation.getPropertyPath()).thenReturn(propertyPath);
        when(violation.getMessage()).thenReturn("must not be blank");
        when(propertyPath.toString()).thenReturn("trainerUsername");
        when(validator.validate(invalidRequest)).thenReturn(Set.of(violation));

        WorkloadMessageListener listener = new WorkloadMessageListener(
                workloadService,
                messageConverter,
                validator,
                jmsTemplate,
                "trainer.workload.dlq"
        );

        listener.receive(message);

        verify(jmsTemplate).send(eq("trainer.workload.dlq"), any(MessageCreator.class));
        verify(workloadService, org.mockito.Mockito.never()).processWorkload(any());
    }

    @Test
    void routesRejectedWorkloadEventsToDeadLetterQueue() throws Exception {
        WorkloadService workloadService = mock(WorkloadService.class);
        MessageConverter messageConverter = mock(MessageConverter.class);
        Validator validator = mock(Validator.class);
        JmsTemplate jmsTemplate = mock(JmsTemplate.class);
        TextMessage message = mock(TextMessage.class);
        TrainerWorkloadRequest request = new TrainerWorkloadRequest(
                126L,
                "trainer",
                "First",
                "Last",
                true,
                LocalDate.of(2026, 1, 15),
                60,
                TrainerWorkloadRequest.ActionType.DELETE
        );
        when(message.getStringProperty("X_Transaction_Id")).thenReturn("transaction-123");
        when(message.getText()).thenReturn("{\"trainingId\":126}");
        when(messageConverter.fromMessage(message)).thenReturn(request);
        when(validator.validate(request)).thenReturn(Set.of());
        org.mockito.Mockito.doThrow(new InvalidWorkloadEventException("duration exceeds total"))
                .when(workloadService).processWorkload(request);

        WorkloadMessageListener listener = new WorkloadMessageListener(
                workloadService,
                messageConverter,
                validator,
                jmsTemplate,
                "trainer.workload.dlq"
        );

        listener.receive(message);

        verify(jmsTemplate).send(eq("trainer.workload.dlq"), any(MessageCreator.class));
    }
}
