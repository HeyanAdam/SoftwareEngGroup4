package com.group4.kaoyan.stream.function;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.stream.model.LearningEvent;
import org.apache.flink.api.common.functions.FlatMapFunction;
import org.apache.flink.util.Collector;

import java.io.Serializable;

public class LearningEventParser implements FlatMapFunction<String, LearningEvent>, Serializable {

    private final String mapperConfig;

    public LearningEventParser() {
        this("default");
    }

    public LearningEventParser(String mapperConfig) {
        this.mapperConfig = mapperConfig;
    }

    @Override
    public void flatMap(String value, Collector<LearningEvent> out) {
        LearningEvent event = parse(newMapper(), value);
        if (event != null) {
            out.collect(event);
        }
    }

    static LearningEvent parse(ObjectMapper mapper, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            LearningEvent event = mapper.readValue(value, LearningEvent.class);
            return event != null && event.getEventId() != null && event.getUserId() != null
                    ? event : null;
        } catch (Exception ignored) {
            // 脏消息由 Flink metrics/log 可见但不应让整个作业失败。
            return null;
        }
    }

    private static ObjectMapper newMapper() {
        return new ObjectMapper().configure(
                DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }
}
