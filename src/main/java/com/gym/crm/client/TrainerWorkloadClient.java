package com.gym.crm.client;

import com.gym.crm.dto.request.TrainerWorkloadRequest;
import com.gym.crm.entity.Training;
import com.gym.crm.entity.User;
import com.gym.crm.logging.TransactionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.jms.core.MessagePostProcessor;
import org.springframework.stereotype.Component;

@Component
public class TrainerWorkloadClient {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(TrainerWorkloadClient.class);
    private static final String TRANSACTION_ID_PROPERTY = "X_Transaction_Id";

    private final JmsTemplate jmsTemplate;
    private final String workloadQueue;

    public TrainerWorkloadClient(
            JmsTemplate jmsTemplate,
            @Value("${workload.queue.name:trainer.workload.queue}") String workloadQueue
    ) {
        this.jmsTemplate = jmsTemplate;
        this.workloadQueue = workloadQueue;
    }

    public void notifyWorkload(Training training, TrainerWorkloadRequest.ActionType actionType) {
        User trainerUser = training.getTrainer().getUser();

        TrainerWorkloadRequest request = new TrainerWorkloadRequest(
                training.getId(),
                trainerUser.getUsername(),
                trainerUser.getFirstName(),
                trainerUser.getLastName(),
                trainerUser.getActive(),
                training.getTrainingDate(),
                training.getTrainingDuration(),
                actionType
        );

        String transactionId = TransactionContext.current();
        MessagePostProcessor transactionHeader = message -> {
            if (transactionId != null && !transactionId.isBlank()) {
                message.setStringProperty(TRANSACTION_ID_PROPERTY, transactionId);
            }
            return message;
        };
        jmsTemplate.convertAndSend(workloadQueue, request, transactionHeader);

        LOGGER.info(
                "Queued {} workload update for trainer={}, date={}, duration={}.",
                request.actionType(),
                request.trainerUsername(),
                training.getTrainingDate(),
                training.getTrainingDuration()
        );
    }
}