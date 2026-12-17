package com.group4.kaoyan.modules.today.support;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 反序列化时保留原偏移量。
 *
 * <p>Jackson 自带 {@code OffsetDateTimeDeserializer} 会把值归一到 UTC，
 * 今日页写缓存再读出来就变成 {@code 01:00Z}，命中缓存的响应会丢 {@code +08:00}。
 * 这里直接 {@link OffsetDateTime#parse} 保留 {@code +08:00}。</p>
 */
public class IsoOffsetDateTimeDeserializer extends JsonDeserializer<OffsetDateTime> {

    @Override
    public OffsetDateTime deserialize(JsonParser parser, DeserializationContext context)
            throws IOException {
        String text = parser.getValueAsString();
        if (text == null || text.isBlank()) {
            return null;
        }
        return OffsetDateTime.parse(text, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}