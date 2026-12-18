package com.group4.kaoyan.modules.today.support;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 把 {@link OffsetDateTime} 固定序列化成带 {@code +08:00} 的字符串。
 *
 * <p>为什么不用 {@code @JsonFormat}：Jackson 默认开启
 * {@code ADJUST_DATES_TO_CONTEXT_TIME_ZONE}，会先把时间折算到 UTC 再格式化，
 * 结果变成 {@code 2026-12-16T01:00Z}，不满足「新接口时间带 +08:00」。
 * 这里直接对原值格式化，保留 {@link com.group4.kaoyan.common.StudyTimeUtils} 给出的偏移量。</p>
 */
public class IsoOffsetDateTimeSerializer extends JsonSerializer<OffsetDateTime> {

    /** 契约 §5.3：{@code yyyy-MM-dd'T'HH:mm:ss+08:00}。 */
    public static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    @Override
    public void serialize(OffsetDateTime value, JsonGenerator gen, SerializerProvider serializers)
            throws IOException {
        if (value == null) {
            gen.writeNull();
            return;
        }
        gen.writeString(value.format(FORMATTER));
    }
}