// [精读] 所属任务：全文检索（kaoyan.search 配置项）。
// [精读] 关键字段：enabled 总开关；materialAlias/questionAlias 是读别名，*WriteAlias 是写别名；indexPrefix 生成版本化索引名前缀；autoInit/autoInitRetryAttempts 控制启动自举重试；maxSuggestions 默认 8。
package com.group4.kaoyan.modules.search;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** kaoyan.search 配置：连接、别名、超时和联想上限。 */
@Data
@Component
@ConfigurationProperties(prefix = "kaoyan.search")
public class SearchProperties {

    private boolean enabled = true;
    private String uris = "http://localhost:9200";
    private String username;
    private String password;
    private String materialAlias = "kaoyan_material_read";
    private String materialWriteAlias = "kaoyan_material_write";
    private String questionAlias = "kaoyan_question_read";
    private String questionWriteAlias = "kaoyan_question_write";
    private String materialIndexPrefix = "kaoyan_material";
    private String questionIndexPrefix = "kaoyan_question";
    private int connectTimeoutMs = 1000;
    private int socketTimeoutMs = 3000;
    private int maxSuggestions = 8;
    private int maxSnippetFragments = 2;
    /** 启动后若读别名缺失，是否自动全量重建一次索引（一人一套本地环境时开箱即用）。 */
    private boolean autoInit = true;
    /** 启动时 Elasticsearch 可能还在拉容器，允许在后台等待重试。 */
    private int autoInitRetryAttempts = 60;
    private long autoInitRetryDelayMs = 2000;
}
