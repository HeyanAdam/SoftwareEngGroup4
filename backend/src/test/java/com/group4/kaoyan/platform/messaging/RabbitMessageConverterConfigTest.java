package com.group4.kaoyan.platform.messaging;

import com.group4.kaoyan.dto.ChatAnswerTaskDTO;
import com.group4.kaoyan.modules.chat.stream.ChatAnswerConsumer;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class RabbitMessageConverterConfigTest {

    @Test
    void chatFactoryNeverAutoScalesBeyondOneConsumerPerInstance() {
        RabbitMessageConverterConfig config = new RabbitMessageConverterConfig();
        SimpleRabbitListenerContainerFactory factory = config.chatOrderedRabbitListenerContainerFactory(
                mock(SimpleRabbitListenerContainerFactoryConfigurer.class),
                mock(ConnectionFactory.class),
                mock(MessageConverter.class));

        assertEquals(1, ReflectionTestUtils.getField(factory, "concurrentConsumers"));
        assertEquals(1, ReflectionTestUtils.getField(factory, "maxConcurrentConsumers"));
    }

    @Test
    void chatConsumerExplicitlyUsesOrderedFactory() throws Exception {
        Method consume = ChatAnswerConsumer.class.getMethod(
                "consume", ChatAnswerTaskDTO.class, Message.class, Channel.class);
        RabbitListener annotation = consume.getAnnotation(RabbitListener.class);

        assertEquals(RabbitMessageConverterConfig.CHAT_ORDERED_FACTORY, annotation.containerFactory());
    }
}
