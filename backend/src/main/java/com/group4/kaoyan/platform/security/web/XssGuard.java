package com.group4.kaoyan.platform.security.web;

import java.util.regex.Pattern;

/**
 * 防 XSS 的文本处理工具（安全策略第 5 条）。
 *
 * <p><b>先讲清楚本项目的防线在哪</b>：前端 Vue 插值默认会转义 HTML，
 * 所以"接口返回什么就渲染成文本"本身不会执行脚本。真正的 XSS 风险在两类地方：
 * 一是"能被浏览器直接当页面打开的文件"（上传的 .html/.svg）——已由扩展名白名单
 * + 魔数校验 + 服务端定 MIME 堵住；二是"用户输入被拼进 HTML 里"的场景
 * （页面标题、昵称、导出报表、邮件正文等）。</p>
 *
 * <p>所以后端这里做的是**纵深防御的第二层**：把人写进去的纯文本字段里的标签剥掉，
 * 即使将来某个页面用 {@code v-html} 渲染，也拿不到可执行的内容。</p>
 *
 * <p>注意：不做"完整 HTML 清洗"，那需要 jsoup 这类库且要维护标签白名单；
 * 本项目的资讯正文是纯文本，不承接富文本，剥标签已经够用。</p>
 */
public final class XssGuard {

    /** 匹配任意 HTML 标签，包括带属性的和自闭合的。 */
    private static final Pattern TAG = Pattern.compile("<[^>]*>");

    /** 脚本/协议片段：发生在"标签已被剥掉但残留了危险协议"的情况。 */
    private static final Pattern DANGEROUS_PROTOCOL =
            Pattern.compile("(?i)\\b(?:javascript|vbscript|data)\\s*:");

    private XssGuard() {
    }

    /**
     * 纯文本字段用：剥掉 HTML 标签，并把残留的尖括号转义。
     *
     * <p>为什么剥完还要转义残留的 {@code <}：{@code <img src=x onerror=alert(1)}
     * 这种不闭合的标签正则匹配不到，但浏览器会"容错"把它当标签解析。</p>
     */
    public static String stripTags(String input) {
        if (input == null) {
            return null;
        }
        String cleaned = TAG.matcher(input).replaceAll("");
        cleaned = DANGEROUS_PROTOCOL.matcher(cleaned).replaceAll("");
        return cleaned.replace("<", "&lt;").replace(">", "&gt;");
    }

    /**
     * 需要输出到 HTML 上下文（导出报表、邮件模板）时用：完整转义 5 个特殊字符。
     *
     * <p>{@code &} 必须第一个替换，否则会把后面生成的实体二次转义。</p>
     */
    public static String escapeHtml(String input) {
        if (input == null) {
            return null;
        }
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
