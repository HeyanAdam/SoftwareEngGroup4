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
    private int hotSearchDays = 7;
}
