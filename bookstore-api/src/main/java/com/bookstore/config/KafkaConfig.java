package com.bookstore.config;

import com.bookstore.exception.ConflictException;
import com.bookstore.exception.ResourceNotFoundException;
import com.bookstore.messaging.InvalidOrderEventException;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Topics and error handling for the Kafka listeners.
 * <p>
 * A message whose processing fails is retried 3 times, one second apart, then published unchanged to
 * {@code <topic>.DLT} (dead-letter topic) so the next messages aren't blocked. Failures that a retry can't fix
 * (invalid event, unknown order, status change not allowed) go to the dead-letter topic straight away.
 */
@Configuration
public class KafkaConfig {

    static final int PARTITIONS = 3;

    @Bean
    NewTopic orderStatusTopic(@Value("${app.kafka.order-status-topic}") String topic) {
        return TopicBuilder.name(topic).partitions(PARTITIONS).build();
    }

    /** Same partition count as the source topic: a dead letter is published to the partition it came from. */
    @Bean
    NewTopic orderStatusDeadLetterTopic(@Value("${app.kafka.order-status-topic}") String topic) {
        return TopicBuilder.name(topic + ".DLT").partitions(PARTITIONS).build();
    }

    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<?, ?> kafkaTemplate) {
        DefaultErrorHandler handler = new DefaultErrorHandler(
                new DeadLetterPublishingRecoverer(kafkaTemplate), new FixedBackOff(1000L, 3));
        handler.addNotRetryableExceptions(
                InvalidOrderEventException.class, ResourceNotFoundException.class, ConflictException.class);
        return handler;
    }
}
