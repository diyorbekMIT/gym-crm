package com.gym.workload.messaging;

import com.gym.workload.dto.request.TrainerWorkloadRequest;
import com.gym.workload.service.InvalidWorkloadEventException;
import com.gym.workload.service.WorkloadService;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.support.converter.MessageConversionException;
import org.springframework.jms.support.converter.MessageConverter;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class WorkloadMessageListener {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(WorkloadMessageListener.class);
    private static final String TRANSACTION_ID_PROPERTY = "X_Transaction_Id";

    private final WorkloadService workloadService;
    private final MessageConverter messageConverter;
    private final Validator validator;
    private final JmsTemplate jmsTemplate;
    private final String deadLetterQueue;

    public WorkloadMessageListener(
            WorkloadService workloadService,
            MessageConverter messageConverter,
            Validator validator,
            JmsTemplate jmsTemplate,
            @Value("${workload.queue.dlq}") String deadLetterQueue
    ) {
        this.workloadService = workloadService;
        this.messageConverter = messageConverter;
        this.validator = validator;
        this.jmsTemplate = jmsTemplate;
        this.deadLetterQueue = deadLetterQueue;
    }

    @JmsListener(destination = "${workload.queue.name}")
    public void receive(Message message) throws JMSException {
        String transactionId = UUID.randomUUID().toString();
        String previousTransactionId = MDC.get("transactionId");
        MDC.put("transactionId", transactionId);
        long startTime = System.currentTimeMillis();

        try {
            String propagatedTransactionId = message.getStringProperty(TRANSACTION_ID_PROPERTY);
            if (propagatedTransactionId != null && !propagatedTransactionId.isBlank()) {
                transactionId = propagatedTransactionId;
                MDC.put("transactionId", transactionId);
            }
            LOGGER.info(
                    "Transaction START | transactionId={} | destination={}",
                    transactionId,
                    message.getJMSDestination()
            );
            String outcome = processMessage(message, transactionId);
            LOGGER.info(
                    "Transaction END | transactionId={} | outcome={} | durationMs={}",
                    transactionId,
                    outcome,
                    System.currentTimeMillis() - startTime
            );
        } catch (JMSException | RuntimeException exception) {
            LOGGER.error(
                    "Transaction ERROR | transactionId={} | message={}",
                    transactionId,
                    exception.getMessage(),
                    exception
            );
            throw exception;
        } finally {
            if (previousTransactionId == null) {
                MDC.remove("transactionId");
            } else {
                MDC.put("transactionId", previousTransactionId);
            }
        }
    }

    private String processMessage(Message message, String transactionId) throws JMSException {
        Object converted;
        try {
            converted = messageConverter.fromMessage(message);
        } catch (MessageConversionException exception) {
            routeToDeadLetterQueue(
                    message,
                    transactionId,
                    "Message conversion failed: " + exception.getMessage()
            );
            return "routed-to-dlq";
        }

        if (!(converted instanceof TrainerWorkloadRequest request)) {
            routeToDeadLetterQueue(message, transactionId, "Message body is not a workload request");
            return "routed-to-dlq";
        }

        Set<ConstraintViolation<TrainerWorkloadRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            String reason = violations.stream()
                    .map(violation -> violation.getPropertyPath() + " " + violation.getMessage())
                    .collect(Collectors.joining("; "));
            routeToDeadLetterQueue(message, transactionId, "Validation failed: " + reason);
            return "routed-to-dlq";
        }

        try {
            workloadService.processWorkload(request);
        } catch (InvalidWorkloadEventException exception) {
            routeToDeadLetterQueue(
                    message,
                    transactionId,
                    "Workload event rejected: " + exception.getMessage()
            );
            return "routed-to-dlq";
        }
        return "processed";
    }

    private void routeToDeadLetterQueue(
            Message message,
            String transactionId,
            String reason
    ) throws JMSException {
        String payload = message instanceof TextMessage textMessage
                ? textMessage.getText()
                : "Unsupported JMS message type: " + message.getClass().getName();

        jmsTemplate.send(deadLetterQueue, session -> {
            TextMessage deadLetter = session.createTextMessage(payload);
            deadLetter.setStringProperty("dlqReason", reason);
            if (transactionId != null && !transactionId.isBlank()) {
                deadLetter.setStringProperty(TRANSACTION_ID_PROPERTY, transactionId);
            }
            String correlationId = message.getJMSCorrelationID();
            if (correlationId != null) {
                deadLetter.setJMSCorrelationID(correlationId);
            }
            return deadLetter;
        });

        LOGGER.warn(
                "Routed invalid workload message to {} | transactionId={} | reason={}",
                deadLetterQueue,
                transactionId,
                reason
        );
    }
}
