package com.group4.kaoyan.platform.realtime.cluster;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.platform.realtime.config.RealtimeProperties;
import com.group4.kaoyan.platform.realtime.delivery.RealtimeDeliveryService;
import com.group4.kaoyan.platform.realtime.protocol.RealtimeMessageWriter;
import com.group4.kaoyan.platform.realtime.session.RealtimeConnectionRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.AnnotatedBeanDefinitionReader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ConfigurationClassPostProcessor;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.env.MockEnvironment;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 开关装配测试。
 *
 * <p>关闭那一路是线上默认状态，用真实上下文跑：必须能启动、投递端拿到空的
 * {@code Optional<RealtimeClusterBroadcaster>}。打开那一路只跑条件解析、查 bean 定义，
 * 不实例化订阅容器——没有真 Redis 它永远起不来，不该为测试在生产代码上开后门。</p>
 */
class RealtimeClusterConfigTest {

    /** 开关键名，写错前缀或拼法条件就不命中。 */
    private static final String SWITCH_KEY = "kaoyan.realtime.cluster-enabled";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(RealtimeClusterConfig.class, DeliveryConfig.class)
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(RealtimeProperties.class, RealtimeProperties::new)
            .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
            .withBean(RedisConnectionFactory.class, () -> {
                RedisConnectionFactory factory = mock(RedisConnectionFactory.class);
                when(factory.getConnection()).thenReturn(mock(RedisConnection.class));
                return factory;
            });

    @Test
    @DisplayName("默认关闭：上下文照常启动，不注册广播端")
    void disabledByDefault() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(RealtimeClusterBroadcaster.class);
            assertThat(context).hasSingleBean(RealtimeDeliveryService.class);
        });
    }

    @Test
    @DisplayName("开关打开：广播端与订阅容器成对注册，不会只通一半")
    void enabledRegistersBothSides() {
        assertThat(definitionNames(SWITCH_KEY, "true"))
                .contains("realtimeClusterNode", "realtimeClusterBroadcaster",
                        "realtimeClusterListenerContainer");
    }

    @Test
    @DisplayName("开关写 false：条件把整个配置类挡掉")
    void disabledPropertyRegistersNothing() {
        assertThat(definitionNames(SWITCH_KEY, "false")).isEmpty();
    }

    @Test
    @DisplayName("开关只认 kaoyan.realtime 下的 cluster-enabled，驼峰写法静默失效")
    void switchReadsTheDocumentedKey() {
        // 防止有人把键名改成 clusterEnabled 而广播永远不生效
        assertThat(definitionNames("kaoyan.realtime.clusterEnabled", "true")).isEmpty();
    }

    @Test
    @DisplayName("频道与开关的默认值")
    void clusterDefaults() {
        RealtimeProperties properties = new RealtimeProperties();
        assertThat(properties.getClusterChannel()).isEqualTo("realtime:push:broadcast");
        assertThat(properties.isClusterEnabled()).isFalse();
    }

    /**
     * 只跑条件解析，看这个开关下配置类会注册出哪些 bean 定义。
     *
     * <p>配置类要以 bean definition 方式注册（{@code register(Class)}）而不是注册单例对象——
     * 注册单例会绕过 {@code @ConditionalOnProperty}，也就测不到开关本身。手动跑
     * {@link ConfigurationClassPostProcessor} 后直接读 bean 定义名，不调 {@code refresh}、
     * 不实例化订阅容器。</p>
     */
    private List<String> definitionNames(String key, String value) {
        DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty(key, value);

        new AnnotatedBeanDefinitionReader(beanFactory, environment).register(RealtimeClusterConfig.class);
        ConfigurationClassPostProcessor processor = new ConfigurationClassPostProcessor();
        processor.setEnvironment(environment);
        processor.postProcessBeanDefinitionRegistry(beanFactory);

        return Arrays.stream(beanFactory.getBeanDefinitionNames())
                .filter(name -> name.startsWith("realtimeCluster"))
                .toList();
    }

    /** 生产里这三个 bean 由组件扫描提供，这里手工装配以便验证 Optional 依赖能否解析。 */
    @Configuration(proxyBeanMethods = false)
    static class DeliveryConfig {

        @Bean
        RealtimeConnectionRegistry realtimeConnectionRegistry() {
            return new RealtimeConnectionRegistry(3);
        }

        @Bean
        RealtimeMessageWriter realtimeMessageWriter(ObjectMapper objectMapper) {
            return new RealtimeMessageWriter(objectMapper);
        }

        @Bean
        RealtimeDeliveryService realtimeDeliveryService(
                RealtimeConnectionRegistry registry,
                RealtimeMessageWriter writer,
                Optional<RealtimeClusterBroadcaster> broadcaster) {
            return new RealtimeDeliveryService(registry, writer, broadcaster);
        }
    }
}
