package com.group4.kaoyan.stream;

import com.group4.kaoyan.stream.function.LearningEventParser;
import com.group4.kaoyan.stream.function.LearningProfileProcessFunction;
import com.group4.kaoyan.stream.function.ProfileScoring;
import com.group4.kaoyan.stream.model.LearningEvent;
import com.group4.kaoyan.stream.model.UserLearningProfile;
import com.group4.kaoyan.stream.sink.RedisProfileSink;
import org.apache.flink.api.common.eventtime.WatermarkStrategy;
import org.apache.flink.connector.kafka.source.KafkaSource;
import org.apache.flink.connector.kafka.source.enumerator.initializer.OffsetsInitializer;
import org.apache.flink.streaming.api.CheckpointingMode;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.environment.CheckpointConfig;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.streaming.api.functions.sink.SinkFunction;

import java.time.Duration;

public final class LearningEventJob {

    private LearningEventJob() {
    }

    public static void main(String[] args) throws Exception {
        String bootstrap = env("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092");
        String learningTopic = env("KAFKA_LEARNING_TOPIC", "kaoyan.learning-events.v1");
        String profileTopic = env("KAFKA_PROFILE_TOPIC", "kaoyan.profile-updated.v1");
        String checkpointPath = env("FLINK_CHECKPOINT_PATH", "file:///opt/flink/checkpoints");
        String redisHost = env("REDIS_HOST", "localhost");
        int redisPort = Integer.parseInt(env("REDIS_PORT", "6379"));
        String redisPassword = env("REDIS_PASSWORD", "");
        int redisTtl = Integer.parseInt(env("PROFILE_REDIS_TTL_SECONDS", "2592000"));
        String dbUrl = env("DB_URL",
                "jdbc:mysql://localhost:3306/kaoyan_ai?useUnicode=true&characterEncoding=utf8"
                        + "&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false");
        String dbUser = env("DB_USERNAME", "kaoyan");
        String dbPassword = env("DB_PASSWORD", "kaoyan123");

        StreamExecutionEnvironment env = StreamExecutionEnvironment.getExecutionEnvironment();
        env.enableCheckpointing(30_000, CheckpointingMode.EXACTLY_ONCE);
        CheckpointConfig checkpoint = env.getCheckpointConfig();
        checkpoint.setCheckpointTimeout(60_000);
        checkpoint.setMinPauseBetweenCheckpoints(10_000);
        checkpoint.setMaxConcurrentCheckpoints(1);
        checkpoint.setExternalizedCheckpointCleanup(
                CheckpointConfig.ExternalizedCheckpointCleanup.RETAIN_ON_CANCELLATION);
        checkpoint.setCheckpointStorage(checkpointPath);
        env.setParallelism(2);

        KafkaSource<String> source = KafkaSource.<String>builder()
                .setBootstrapServers(bootstrap)
                .setTopics(learningTopic)
                .setGroupId("kaoyan-flink-realtime-profile")
                .setStartingOffsets(OffsetsInitializer.committedOffsets(
                        org.apache.kafka.clients.consumer.OffsetResetStrategy.EARLIEST))
                .setProperty("enable.auto.commit", "false")
                .setValueOnlyDeserializer(
                        new org.apache.flink.api.common.serialization.SimpleStringSchema())
                .build();

        DataStream<LearningEvent> events = env.fromSource(
                        source, WatermarkStrategy.noWatermarks(), "learning-events-kafka")
                .flatMap(new LearningEventParser())
                .filter(event -> event.getKnowledgePointId() != null)
                .assignTimestampsAndWatermarks(
                        WatermarkStrategy.<LearningEvent>forBoundedOutOfOrderness(Duration.ofSeconds(5))
                                .withTimestampAssigner((event, previous) ->
                                        ProfileScoring.eventMillis(event, System.currentTimeMillis())));

        DataStream<UserLearningProfile> profiles = events
                .keyBy(LearningEvent::key)
                .process(new LearningProfileProcessFunction(5_000L))
                .name("profile-scoring-5m-30m-7d");

        SinkFunction<UserLearningProfile> sink = new RedisProfileSink(
                redisHost, redisPort, redisPassword, redisTtl,
                dbUrl, dbUser, dbPassword, bootstrap, profileTopic);
        profiles.addSink(sink).name("redis-mysql-kafka-profile").setParallelism(2);

        env.execute("kaoyan-realtime-recommendation-profile");
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
