package com.group4.kaoyan.modules.mockexam.support;

import com.group4.kaoyan.common.StudyTimeUtils;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 模考接口的时间输出格式，与《共同契约》一致：yyyy-MM-dd'T'HH:mm:ss+08:00。
 *
 * <p>直接格式化成字符串下发，不依赖全局 Jackson 配置，也不复用 today 模块的
 * 自定义序列化器，避免模块间耦合。</p>
 */
public final class MockTimeFormat {

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private MockTimeFormat() {
    }

    public static String format(LocalDateTime time) {
        OffsetDateTime offset = StudyTimeUtils.toOffset(time);
        return offset == null ? null : FORMATTER.format(offset);
    }
}