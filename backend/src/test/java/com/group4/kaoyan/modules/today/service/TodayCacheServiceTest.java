package com.group4.kaoyan.modules.today.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.today.dto.TodayOverviewVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("今日页缓存降级")
class TodayCacheServiceTest {

    private static final Long USER_ID = 10001L;

    @Test
    @DisplayName("Key 固定 today:overview:{userId}，TTL 60 秒")
    void keyAndTtlFollowContract() {
        assertEquals("today:overview:10001", TodayCacheService.keyOf(USER_ID));
        assertEquals(60, TodayCacheService.TTL.getSeconds());
    }

    @Test
    @DisplayName("Redis 不可用：读取返回空、写入不抛，接口回退数据库聚合")
    void redisFailureFallsBackToDatabase() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("redis down"));
        TodayCacheService service = new TodayCacheService(redis, new ObjectMapper().findAndRegisterModules());

        assertTrue(service.get(USER_ID).isEmpty());
        assertDoesNotThrow(() -> service.put(USER_ID, emptyOverview()));
        assertDoesNotThrow(() -> service.evict(USER_ID));

        service.shutdown();
    }

    @Test
    @DisplayName("命中时按 JSON 反序列化返回")
    @SuppressWarnings("unchecked")
    void returnsDeserializedOverview() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);

        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        when(ops.get("today:overview:10001"))
                .thenReturn(mapper.writeValueAsString(emptyOverview()));

        TodayCacheService service = new TodayCacheService(redis, mapper);
        Optional<TodayOverviewVO> cached = service.get(USER_ID);

        assertTrue(cached.isPresent());
        assertEquals("2026-12-16T09:00+08:00", cached.get().serverTime().toString());
        service.shutdown();
    }

    private TodayOverviewVO emptyOverview() {
        return new TodayOverviewVO(
                OffsetDateTime.of(2026, 12, 16, 9, 0, 0, 0, ZoneOffset.ofHours(8)),
                null, null, null, null, List.of(), List.of(), List.of(), null, List.of(),
                new TodayOverviewVO.Badges(0, 0, 0), List.of());
    }
}