package com.group4.kaoyan.platform.ai.vision;

import com.group4.kaoyan.common.config.AiProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Mock 视觉识别的确定性场景：只允许 408 四门课，不得出现数学/英语。 */
class MockQuestionVisionClientTest {

    private static final List<String> SUBJECTS_408 =
            List.of("数据结构", "计算机组成原理", "操作系统", "计算机网络");

    private static MockQuestionVisionClient client(String scenario) {
        AiProperties props = new AiProperties();
        props.getAi().setVisionScenario(scenario);
        return new MockQuestionVisionClient(props);
    }

    private static QuestionVisionClient.Input input(String extra) {
        return new QuestionVisionClient.Input(1L, "bucket", "object", "image/jpeg", 1024L, extra);
    }

    @Test
    void defaultSceneShouldBeDataStructure() {
        QuestionVisionClient.Recognition r = client(null).recognize(input(null));
        assertEquals("数据结构", r.subject());
        assertEquals(0.93, r.confidence(), 0.0001);
        assertFalse(r.questionText().isBlank());
        assertFalse(r.knowledgePoints().isEmpty());
    }

    @Test
    void everySceneShouldStayInside408() {
        for (String scene : List.of(MockQuestionVisionClient.SCENE_DS, MockQuestionVisionClient.SCENE_CO,
                MockQuestionVisionClient.SCENE_OS, MockQuestionVisionClient.SCENE_CN,
                MockQuestionVisionClient.SCENE_LOW_CONFIDENCE)) {
            QuestionVisionClient.Recognition r = client(scene).recognize(input(null));
            assertTrue(SUBJECTS_408.contains(r.subject()), "场景 " + scene + " 返回了非 408 科目：" + r.subject());
        }
    }

    @Test
    void legacySceneNamesShouldMapTo408InsteadOfMathOrEnglish() {
        QuestionVisionClient.Recognition math = client("MathNormal").recognize(input(null));
        assertEquals("数据结构", math.subject());

        QuestionVisionClient.Recognition english = client("EnglishNormal").recognize(input(null));
        assertEquals("计算机网络", english.subject());
    }

    @Test
    void lowConfidenceShouldStaySucceededButFlagUser() {
        QuestionVisionClient.Recognition r = client(MockQuestionVisionClient.SCENE_LOW_CONFIDENCE)
                .recognize(input(null));
        assertEquals(0.42, r.confidence(), 0.0001);
        assertEquals("数据结构", r.subject());
    }

    @Test
    void timeoutShouldBeRetryable() {
        QuestionVisionClient.VisionException e = assertThrows(QuestionVisionClient.VisionException.class,
                () -> client(MockQuestionVisionClient.SCENE_TIMEOUT).recognize(input(null)));
        assertTrue(e.isRetryable());
    }

    @Test
    void unsupportedShouldNotBeRetryable() {
        QuestionVisionClient.VisionException e = assertThrows(QuestionVisionClient.VisionException.class,
                () -> client(MockQuestionVisionClient.SCENE_UNSUPPORTED).recognize(input(null)));
        assertFalse(e.isRetryable());
        assertTrue(e.getMessage().contains("更清晰"));
    }

    @Test
    void markerInExtraQuestionShouldOverrideConfig() {
        QuestionVisionClient.Recognition r = client(MockQuestionVisionClient.SCENE_DS)
                .recognize(input("求解 #mock:NetworkNormal"));
        assertEquals("计算机网络", r.subject());
    }
}