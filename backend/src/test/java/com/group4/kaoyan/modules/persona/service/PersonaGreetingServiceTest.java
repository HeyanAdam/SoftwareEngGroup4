package com.group4.kaoyan.modules.persona.service;

import com.group4.kaoyan.modules.persona.dto.PersonaGreetingVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 问候语测试：三种模式文案不同、时段前缀覆盖四档、场景优先级。
 */
@DisplayName("问候语 Service")
class PersonaGreetingServiceTest {

    private final PersonaGreetingService service = new PersonaGreetingService();

    private static final LocalTime AFTERNOON = LocalTime.of(14, 0);

    @Test
    @DisplayName("三种模式在同一场景下文案明显不同")
    void threeModesDiffer() {
        PersonaGreetingVO scholar = service.greeting("SCHOLAR", 3, 0, 0, false, AFTERNOON);
        PersonaGreetingVO gentle = service.greeting("GENTLE", 3, 0, 0, false, AFTERNOON);
        PersonaGreetingVO strict = service.greeting("STRICT", 3, 0, 0, false, AFTERNOON);

        assertNotEquals(scholar.greeting(), gentle.greeting());
        assertNotEquals(gentle.greeting(), strict.greeting());
        assertNotEquals(scholar.greeting(), strict.greeting());
        assertTrue(gentle.greeting().startsWith("下午好，"));
        assertTrue(gentle.greeting().contains("先记录今天的状态"));
        assertTrue(strict.greeting().contains("请立即完成打卡"));
        assertTrue(scholar.greeting().contains("先打卡"));
    }

    @Test
    @DisplayName("时段前缀按 05-11 / 12-17 / 18-22 / 其余 分档")
    void periodPrefixBoundaries() {
        assertEquals("早上好", service.periodOf(LocalTime.of(5, 0)));
        assertEquals("早上好", service.periodOf(LocalTime.of(11, 59)));
        assertEquals("下午好", service.periodOf(LocalTime.of(12, 0)));
        assertEquals("下午好", service.periodOf(LocalTime.of(17, 59)));
        assertEquals("晚上好", service.periodOf(LocalTime.of(18, 0)));
        assertEquals("晚上好", service.periodOf(LocalTime.of(22, 59)));
        assertEquals("今天也辛苦了", service.periodOf(LocalTime.of(23, 0)));
        assertEquals("今天也辛苦了", service.periodOf(LocalTime.of(4, 59)));
    }

    @Test
    @DisplayName("无任务时三种模式各给各的起步建议")
    void noTaskScenario() {
        assertEquals("今天先制定 3 个高价值任务。", body(service.greeting("SCHOLAR", 0, 0, 0, false, AFTERNOON)));
        assertEquals("今天没有任务也没关系，先定一个小目标。", body(service.greeting("GENTLE", 0, 0, 0, false, AFTERNOON)));
        assertEquals("今日任务为空，先补齐计划再开始学习。", body(service.greeting("STRICT", 0, 0, 0, true, AFTERNOON)));
    }

    @Test
    @DisplayName("有逾期时优先提示清逾期，而不是先打卡")
    void overdueTakesPrecedence() {
        assertEquals("别急，我们先一起解决最紧迫的一项。",
                body(service.greeting("GENTLE", 3, 0, 1, false, AFTERNOON)));
        assertEquals("已有任务逾期，立即完成后再开新任务。",
                body(service.greeting("STRICT", 3, 1, 2, true, AFTERNOON)));
    }

    @Test
    @DisplayName("任务全部完成后提示复盘或休息")
    void allDoneScenario() {
        assertEquals("今天完成了，建议再复盘 15 分钟。",
                body(service.greeting("SCHOLAR", 3, 3, 0, true, AFTERNOON)));
        assertEquals("今天已经做得很好，可以安心休息。",
                body(service.greeting("GENTLE", 3, 3, 0, false, AFTERNOON)));
        assertEquals("任务已完成，提交复盘并确认明日安排。",
                body(service.greeting("STRICT", 3, 3, 0, true, AFTERNOON)));
    }

    @Test
    @DisplayName("已打卡且仍在推进时不再催打卡")
    void inProgressScenario() {
        assertEquals("已经打卡了，按自己的节奏继续就好。",
                body(service.greeting("GENTLE", 3, 1, 0, true, LocalTime.of(9, 0))));
    }

    @Test
    @DisplayName("未知模式回退温柔模式")
    void unknownModeFallsBackToGentle() {
        assertEquals(body(service.greeting("GENTLE", 3, 0, 0, false, AFTERNOON)),
                body(service.greeting(null, 3, 0, 0, false, AFTERNOON)));
    }

    /** 去掉「前缀，」只留场景文案，断言更好写。 */
    private static String body(PersonaGreetingVO vo) {
        String greeting = vo.greeting();
        int index = greeting.indexOf('，');
        return index < 0 ? greeting : greeting.substring(index + 1);
    }
}