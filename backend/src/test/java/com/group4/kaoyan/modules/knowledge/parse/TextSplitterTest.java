package com.group4.kaoyan.modules.knowledge.parse;

import com.group4.kaoyan.common.config.AiProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 切片器单元测试：章节标题识别、页码继承、内容类型推断、旧签名兼容。
 */
@DisplayName("文档切片")
class TextSplitterTest {

    private TextSplitter splitter;

    @BeforeEach
    void setUp() {
        AiProperties props = new AiProperties();
        props.getRag().setChunkSize(400);
        props.getRag().setChunkOverlap(80);
        splitter = new TextSplitter(props);
    }

    @Test
    @DisplayName("旧签名 split(String) 仍返回纯文本块，块大小受控")
    void legacySplitStillWorks() {
        List<String> chunks = splitter.split("一".repeat(1200));
        assertFalse(chunks.isEmpty());
        for (String c : chunks) {
            assertFalse(c.isBlank());
            // 块大小 400 + 重叠 80，允许少量换行余量
            assertTrue(c.length() <= 400 + 80 + 2, "块过长：" + c.length());
        }
    }

    @Test
    @DisplayName("markdown 标题识别为章节，内容类型按关键词推断")
    void markdownHeadings() {
        String text = "# 第一章 函数与极限\n"
                + "### 拉格朗日中值定理\n"
                + "定理：若函数在闭区间连续、开区间可导，则存在一点导数为零。".repeat(6) + "\n"
                + "## 第二章 导数\n"
                + "定义：导数描述函数变化率。".repeat(8);

        List<TextSplitter.Segment> segments = splitter.splitStructured(
                List.of(new TextSplitter.Page(null, text)));

        assertFalse(segments.isEmpty());
        assertEquals("第一章 函数与极限", segments.get(0).chapter());
        assertEquals("THEOREM", segments.get(0).contentType());
        assertNull(segments.get(0).pageNo());
        // 后面的块应识别到第二章
        assertTrue(segments.stream().anyMatch(s -> "第二章 导数".equals(s.chapter())));
    }

    @Test
    @DisplayName("小节标题作为 heading 落到切片")
    void headingCaptured() {
        String text = "### 定义\n" + "定义：函数在一点连续是指极限等于函数值。".repeat(30);
        List<TextSplitter.Segment> segments = splitter.splitStructured(
                List.of(new TextSplitter.Page(1, text)));
        assertFalse(segments.isEmpty());
        assertEquals("定义", segments.get(0).heading());
        assertEquals("DEFINITION", segments.get(0).contentType());
    }

    @Test
    @DisplayName("PDF 页码随页继承到切片")
    void pageNoInherited() {
        String page1 = "第一页内容。".repeat(60);
        String page2 = "第二页内容。".repeat(60);
        List<TextSplitter.Segment> segments = splitter.splitStructured(List.of(
                new TextSplitter.Page(1, page1), new TextSplitter.Page(2, page2)));

        assertTrue(segments.stream().anyMatch(s -> Integer.valueOf(1).equals(s.pageNo())));
        assertTrue(segments.stream().anyMatch(s -> Integer.valueOf(2).equals(s.pageNo())));
    }

    @Test
    @DisplayName("内容类型关键词推断")
    void contentTypeKeywords() {
        assertEquals("EXAMPLE", TextSplitter.guessContentType("例题 1：求极限", null));
        assertEquals("EXERCISE", TextSplitter.guessContentType("课后练习 3.2", null));
        assertEquals("THEOREM", TextSplitter.guessContentType("由该定理可得", null));
        assertEquals("DEFINITION", TextSplitter.guessContentType("定义：连续是指…", null));
        assertEquals("OTHER", TextSplitter.guessContentType("这里是一段普通说明。", null));
    }

    @Test
    @DisplayName("超长无换行文本也能终止并产出切片")
    void longTextWithoutNewlineTerminates() {
        List<TextSplitter.Segment> segments = splitter.splitStructured(
                List.of(new TextSplitter.Page(null, "无换行".repeat(900))));
        assertFalse(segments.isEmpty());
    }

    @Test
    @DisplayName("空页返回空列表")
    void emptyPage() {
        assertTrue(splitter.splitStructured(List.of(new TextSplitter.Page(1, "   "))).isEmpty());
        assertNotNull(splitter.split(""));
    }
}
