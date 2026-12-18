package com.group4.kaoyan.platform.security.web;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 富文本 HTML 白名单清洗（安全策略第 5 条 XSS 的补充）。
 *
 * <p><b>和 {@link XssGuard#stripTags} 的分工</b>：stripTags 用于"只该是纯文本"的字段
 * （昵称、标题），直接剥干净；本类用于"必须保留排版"的字段（资讯正文以后要是改成富文本编辑、
 * 公告、站内信），要保留 p/b/a 这些标签但**只保留安全的那部分**。</p>
 *
 * <p><b>为什么是"重建"而不是"删黑名单"</b>：黑名单永远删不全——
 * {@code <img onerror>}、{@code <svg onload>}、{@code <a href="javascript:">}、
 * {@code <scr<script>ipt>} 这类变形写法层出不穷。这里的策略是：</p>
 * <ol>
 *   <li>只**输出**白名单里的标签，且只输出白名单里的属性；</li>
 *   <li>其它标签整段丢弃，内部文本保留；</li>
 *   <li>所有事件属性（on*）、style、src、class 一律不输出；</li>
 *   <li>href 只允许 http/https/mailto/站内相对路径/锚点。</li>
 * </ol>
 * <p>凡是不在白名单里的东西都不会出现在输出里，所以不需要"猜攻击者会怎么写"。</p>
 */
public final class HtmlSanitizer {

    /** 允许保留的标签：只覆盖正文排版需要的，不含 img/video/iframe/script/style/form。 */
    private static final Set<String> ALLOWED_TAGS = Set.of(
            "p", "br", "hr", "div", "span",
            "b", "strong", "i", "em", "u", "s", "del", "mark", "small",
            "ul", "ol", "li", "blockquote", "code", "pre",
            "h1", "h2", "h3", "h4", "h5", "h6",
            "a", "table", "thead", "tbody", "tr", "td", "th");

    /** 允许保留的属性：href 会在下面单独校验协议，其余都是纯展示属性。 */
    private static final Set<String> ALLOWED_ATTRS = Set.of("href", "title", "colspan", "rowspan");

    /** 匹配一个标签：group1=斜杠，group2=标签名，group3=属性串。 */
    private static final Pattern TAG = Pattern.compile("<\\s*(/?)\\s*([a-zA-Z][a-zA-Z0-9]*)([^>]*)>");

    /** 匹配一个属性：name="v" / name='v' / name=v。 */
    private static final Pattern ATTR = Pattern.compile(
            "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");

    private HtmlSanitizer() {
    }

    /**
     * 清洗一段 HTML，返回只含白名单标签的安全 HTML。
     *
     * @param html 原始 HTML，可为 null
     * @return 清洗后的 HTML；输入 null 时返回 null
     */
    public static String sanitize(String html) {
        if (html == null || html.isEmpty()) {
            return html;
        }
        StringBuilder out = new StringBuilder(html.length());
        Matcher matcher = TAG.matcher(html);
        int cursor = 0;
        while (matcher.find()) {
            // 标签之间的文本：转义尖括号，避免出现"不闭合标签"被浏览器容错解析
            out.append(escapeText(html.substring(cursor, matcher.start())));
            cursor = matcher.end();

            boolean closing = !matcher.group(1).isEmpty();
            String tag = matcher.group(2).toLowerCase(Locale.ROOT);
            if (!ALLOWED_TAGS.contains(tag)) {
                // 不在白名单：标签本身丢弃，里面的文字保留（否则会把正文内容吃掉）
                continue;
            }
            if (closing) {
                out.append("</").append(tag).append('>');
                continue;
            }
            String attrs = filterAttributes(tag, matcher.group(3));
            out.append('<').append(tag).append(attrs);
            if ("a".equals(tag)) {
                // 外链加 rel，防止 window.opener 被反向控制
                out.append(" rel=\"noopener noreferrer\"");
            }
            out.append('>');
        }
        out.append(escapeText(html.substring(cursor)));
        return out.toString();
    }

    /** 只保留白名单属性；href 额外做协议校验。 */
    private static String filterAttributes(String tag, String rawAttrs) {
        if (rawAttrs == null || rawAttrs.isBlank()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        Matcher matcher = ATTR.matcher(rawAttrs);
        while (matcher.find()) {
            String name = matcher.group(1).toLowerCase(Locale.ROOT);
            if (!ALLOWED_ATTRS.contains(name)) {
                continue;
            }
            String value = matcher.group(3) != null ? matcher.group(3)
                    : matcher.group(4) != null ? matcher.group(4) : matcher.group(5);
            if (value == null) {
                continue;
            }
            value = value.trim();
            if ("href".equals(name)) {
                // 先解掉常见编码再判断，防止 "java&#115;cript:" 这类绕过
                String decoded = value.replace("&#x6a;", "j").replace("&#106;", "j")
                        .replace("&#x3a;", ":").replace("&#58;", ":")
                        .replaceAll("[\\s\\u0000-\\u001F]", "");
                String lower = decoded.toLowerCase(Locale.ROOT);
                // 协议相对 URL（//evil.com）会借用当前页面的协议外跳，必须先拦，
                // 否则会被下面的 "/" 开头的站内路径规则误放行
                if (lower.startsWith("//")) {
                    continue;
                }
                // 白名单：http/https/mailto、站内绝对路径、锚点、相对路径
                boolean safe = lower.startsWith("http://")
                        || lower.startsWith("https://")
                        || lower.startsWith("mailto:")
                        || lower.startsWith("/")
                        || lower.startsWith("#")
                        || lower.startsWith("./")
                        || lower.startsWith("../")
                        // 不含冒号的裸相对路径（如 report/schools）也算站内
                        || !lower.contains(":");
                if (!safe) {
                    continue;
                }
            }
            result.append(' ').append(name).append("=\"")
                    .append(value.replace("&", "&amp;").replace("\"", "&quot;")
                            .replace("<", "&lt;").replace(">", "&gt;"))
                    .append('"');
        }
        return result.toString();
    }

    /** 文本区转义：只处理尖括号，不动 {@code &} 以免破坏已有实体（如 &nbsp;）。 */
    private static String escapeText(String text) {
        if (text.isEmpty()) {
            return text;
        }
        return text.replace("<", "&lt;").replace(">", "&gt;");
    }
}
