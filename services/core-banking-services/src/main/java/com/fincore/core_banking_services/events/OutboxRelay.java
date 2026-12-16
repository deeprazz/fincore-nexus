package com.fincore.core_banking_services.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final String TOPIC_TRANSACTION_COMPLETED = "transaction.completed";
    private static final String TOPIC_CUSTOMER_LOGGED_IN = "customer.logged_in";
    private static final String TOPIC_CUSTOMER_LOGIN_OTP = "customer.login_otp.requested";
    private static final String TOPIC_STATEMENT_EMAIL = "statement.email.requested";

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, TransactionCompletedEvent> kafkaTemplate;
    private final KafkaTemplate<String, Object> genericKafkaTemplate;
    private final ObjectMapper objectMapper;

    public OutboxRelay(OutboxEventRepository outboxEventRepository,
                       KafkaTemplate<String, TransactionCompletedEvent> kafkaTemplate,
                       ObjectMapper objectMapper) {
        this(outboxEventRepository, kafkaTemplate, null, objectMapper);
    }

    @Autowired
    public OutboxRelay(OutboxEventRepository outboxEventRepository,
                       KafkaTemplate<String, TransactionCompletedEvent> kafkaTemplate,
                       KafkaTemplate<String, Object> genericKafkaTemplate,
                       ObjectMapper objectMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.genericKafkaTemplate = genericKafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void relayEvents() {
        List<OutboxEvent> unsent = outboxEventRepository.findUnsentEvents();
        if (unsent.isEmpty()) {
            return;
        }

        for (OutboxEvent event : unsent) {
            try {
                String topic = event.getEventType();
                if (TOPIC_TRANSACTION_COMPLETED.equals(topic)) {
                    TransactionCompletedEvent payload = objectMapper.readValue(
                            event.getPayload(), TransactionCompletedEvent.class);
                    kafkaTemplate.send(TOPIC_TRANSACTION_COMPLETED, event.getAggregateId(), payload).get(5, TimeUnit.SECONDS);
                } else if (TOPIC_CUSTOMER_LOGGED_IN.equals(topic) && genericKafkaTemplate != null) {
                    CustomerLoggedInEvent payload = objectMapper.readValue(
                            event.getPayload(), CustomerLoggedInEvent.class);
                    genericKafkaTemplate.send(TOPIC_CUSTOMER_LOGGED_IN, event.getAggregateId(), payload).get(5, TimeUnit.SECONDS);
                } else if (TOPIC_CUSTOMER_LOGIN_OTP.equals(topic) && genericKafkaTemplate != null) {
                    LoginOtpRequestedEvent payload = objectMapper.readValue(
                            event.getPayload(), LoginOtpRequestedEvent.class);
                    genericKafkaTemplate.send(TOPIC_CUSTOMER_LOGIN_OTP, event.getAggregateId(), payload).get(5, TimeUnit.SECONDS);
                } else if (TOPIC_STATEMENT_EMAIL.equals(topic) && genericKafkaTemplate != null) {
                    StatementEmailRequestedEvent payload = objectMapper.readValue(
                            event.getPayload(), StatementEmailRequestedEvent.class);
                    genericKafkaTemplate.send(TOPIC_STATEMENT_EMAIL, event.getAggregateId(), payload).get(5, TimeUnit.SECONDS);
                } else if (genericKafkaTemplate != null) {
                    genericKafkaTemplate.send(topic, event.getAggregateId(), event.getPayload()).get(5, TimeUnit.SECONDS);
                } else {
                    continue;
                }

                event.setSentAt(Instant.now());
                outboxEventRepository.save(event);
                log.info("Relayed outbox event {} to Kafka topic {}", event.getId(), topic);
            } catch (Exception e) {
                log.error("Failed to relay outbox event {}: {}", event.getId(), e.getMessage());
                break;
            }
        }
    }
}
