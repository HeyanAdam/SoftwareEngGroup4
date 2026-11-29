package com.group4.kaoyan.modules.knowledge.parse;

import com.group4.kaoyan.common.config.AiProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文档切片器。
 *
 * <p>v1 只是按字符窗口切；数一知识库要求“按章节切片 + 标题识别 + 页码”，
 * 所以新增 {@link #splitStructured}：按页读入，识别章/节标题，块内携带
 * {@code pageNo / chapter / heading / contentType}，供 Milvus 元数据过滤使用。</p>
 *
 * <p>{@link #split(String)} 保留原签名和行为，聊天/旧调用方不受影响。</p>
 */
@Component
@RequiredArgsConstructor
public class TextSplitter {

    /** Markdown 一级/二级标题、以及“第X章/第X节”这类中文标题 */
    private static final Pattern CHAPTER_PATTERN = Pattern.compile(
            "^(?:#{1,2}\\s+(.+)|第[一二三四五六七八九十百零〇\\d]+\\s*[章节篇部分]\\s*[^\\n]{0,40})$");
    /** Markdown 三到六级标题、以及“1.2 标题”这种带序号的节标题 */
    private static final Pattern HEADING_PATTERN = Pattern.compile(
            "^(?:#{3,6}\\s+(.+)|(\\d+(?:\\.\\d+)+)\\s+\\S.{0,40})$");

    private static final Pattern DEFINITION_HINT = Pattern.compile("定义|定义\\s|概念|称为|是指");
    private static final Pattern THEOREM_HINT = Pattern.compile("定理|推论|性质|引理|公式");
    private static final Pattern EXAMPLE_HINT = Pattern.compile("例题|例\\s*\\d|【例】|解析");
    private static final Pattern EXERCISE_HINT = Pattern.compile("练习|习题|作业|真题");

    private final AiProperties props;

    /** 切片结果，{@code pageNo} 可能为 null（txt/md 没有页码概念）。 */
    public record Segment(String content, Integer pageNo, String chapter, String heading,
                          String contentType) {
    }

    /** 兼容旧调用：只要文本内容。 */
    public List<String> split(String raw) {
        List<String> chunks = new ArrayList<>();
        for (Segment s : splitStructured(raw == null ? List.of() : List.of(new Page(null, raw)))) {
            chunks.add(s.content());
        }
        return chunks;
    }

    /** 一页文本，{@code pageNo} 从 1 开始；非分页文档传 null。 */
    public record Page(Integer pageNo, String text) {
    }

    /**
     * 结构化切片：按页处理，识别章节标题，块大小仍取 {@code kaoyan.rag.chunk-size}，
     * 相邻块保留 {@code kaoyan.rag.chunk-overlap} 字符重叠。
     */
    public List<Segment> splitStructured(List<Page> pages) {
        List<Segment> segments = new ArrayList<>();
        if (pages == null || pages.isEmpty()) {
            return segments;
        }
        int size = Math.max(100, props.getRag().getChunkSize());
        int overlap = Math.max(0, Math.min(props.getRag().getChunkOverlap(), size / 4));

        for (Page page : pages) {
            if (page.text() == null || page.text().isBlank()) {
                continue;
            }
            String normalized = page.text().replace("\r\n", "\n").replaceAll("\n{3,}", "\n\n");
            String chapter = null;
            String heading = null;
            StringBuilder buffer = new StringBuilder();
            String bufferChapter = null;
            String bufferHeading = null;

            for (String line : normalized.split("\n", -1)) {
                String trimmed = line.strip();
                if (isChapter(trimmed)) {
                    // 换章先落盘上一章内容，保证切片不跨章混杂
                    if (!buffer.isEmpty()) {
                        segments.add(buildSegment(buffer.toString(), page.pageNo(),
                                bufferChapter, bufferHeading));
                        buffer = new StringBuilder();
                    }
                    chapter = trimmed.replaceAll("^#+\\s*", "");
                    heading = null;
                } else if (isHeading(trimmed)) {
                    heading = trimmed.replaceAll("^#+\\s*", "");
                }
                for (String piece : sliceLine(line, size)) {
                    if (buffer.length() == 0) {
                        bufferChapter = chapter;
                        bufferHeading = heading;
                    }
                    buffer.append(piece).append('\n');
                    if (buffer.length() >= size) {
                        segments.add(buildSegment(buffer.toString(), page.pageNo(),
                                bufferChapter, bufferHeading));
                        buffer = keepOverlap(buffer, overlap, chapter, heading);
                        bufferChapter = chapter;
                        bufferHeading = heading;
                    }
                }
            }
            if (!buffer.toString().isBlank()) {
                segments.add(buildSegment(buffer.toString(), page.pageNo(),
                        bufferChapter, bufferHeading));
            }
        }
        return segments;
    }

    /** 单行超过块大小时按字符硬切，避免出现超长切片 */
    private static List<String> sliceLine(String line, int size) {
        if (line.length() <= size) {
            return List.of(line);
        }
        List<String> pieces = new ArrayList<>();
        for (int from = 0; from < line.length(); from += size) {
            pieces.add(line.substring(from, Math.min(line.length(), from + size)));
        }
        return pieces;
    }

    private static StringBuilder keepOverlap(StringBuilder buffer, int overlap,
                                             String chapter, String heading) {
        StringBuilder next = new StringBuilder();
        if (overlap > 0 && buffer.length() > overlap * 2) {
            String tail = buffer.substring(buffer.length() - overlap);
            int firstBreak = tail.indexOf('\n');
            if (firstBreak >= 0 && firstBreak < tail.length() - 1) {
                tail = tail.substring(firstBreak + 1);
            }
            next.append(tail).append('\n');
        }
        return next;
    }

    private static Segment buildSegment(String raw, Integer pageNo, String chapter, String heading) {
        String content = raw.strip();
        return new Segment(content, pageNo, blankToNull(chapter), blankToNull(heading),
                guessContentType(content, heading));
    }

    private static boolean isChapter(String line) {
        if (line.isEmpty() || line.length() > 60) {
            return false;
        }
        Matcher m = CHAPTER_PATTERN.matcher(line);
        return m.matches();
    }

    private static boolean isHeading(String line) {
        if (line.isEmpty()) {
            return false;
        }
        return HEADING_PATTERN.matcher(line).matches();
    }

    /** 依据块内关键词猜内容类型，猜不到按段落处理 */
    static String guessContentType(String content, String heading) {
        String probe = (heading == null ? "" : heading) + "\n" + content;
        if (EXAMPLE_HINT.matcher(probe).find()) {
            return "EXAMPLE";
        }
        if (EXERCISE_HINT.matcher(probe).find()) {
            return "EXERCISE";
        }
        if (THEOREM_HINT.matcher(probe).find()) {
            return "THEOREM";
        }
        if (DEFINITION_HINT.matcher(probe).find()) {
            return "DEFINITION";
        }
        return "OTHER";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
