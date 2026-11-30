package com.gym.workload.messaging;

import com.gym.workload.dto.request.TrainerWorkloadRequest;
import com.gym.workload.service.WorkloadService;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Path;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.core.MessageCreator;
import org.springframework.jms.support.converter.MessageConverter;

import java.time.LocalDate;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

        WorkloadMessageListener listener = new WorkloadMessageListener(
                workloadService,
                messageConverter,
                validator,
                jmsTemplate,
                "trainer.workload.dlq"
        );

        listener.receive(message);

        verify(workloadService).processWorkload(request);
    }

    @Test
    void routesMessagesWithValidationErrorsToDeadLetterQueue() throws Exception {
        WorkloadService workloadService = mock(WorkloadService.class);
        MessageConverter messageConverter = mock(MessageConverter.class);
        Validator validator = mock(Validator.class);
        JmsTemplate jmsTemplate = mock(JmsTemplate.class);
        TextMessage message = mock(TextMessage.class);
        TrainerWorkloadRequest invalidRequest = new TrainerWorkloadRequest(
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
}
