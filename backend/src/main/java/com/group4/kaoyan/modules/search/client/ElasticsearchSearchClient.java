// [精读] 所属任务：全文检索（ES 低层客户端封装）。
// [精读] 文件定位：用 Spring RestClient 直发 HTTP 调 ES（不引官方 Java Client）；封装 ping/createIndex/deleteIndex/refresh/search/count/bulk/deleteByTerm/aliases 操作；所有异常统一转 SearchUnavailableException，上层只感知“可用/不可用”。
// [精读] 答辩要点：索引读写都通过别名而非物理索引名；bulk 错误处理需看 request(...) 内部实现。
package com.group4.kaoyan.modules.search.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.search.SearchProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.entity.ContentType;
import org.apache.http.nio.entity.NStringEntity;
import org.elasticsearch.client.Request;
import org.elasticsearch.client.Response;
import org.elasticsearch.client.ResponseException;
import org.elasticsearch.client.RestClient;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * ES 低层 HTTP 封装。所有异常统一转成 {@link SearchUnavailableException}，
 * 上层只处理“搜索可用/不可用”，不关心 RestClient 细节。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ElasticsearchSearchClient {

    private final RestClient restClient;
    private final SearchProperties properties;
    private final ObjectMapper objectMapper;

    public boolean isEnabled() {
        return properties.isEnabled();
    }

    public void requireEnabled() {
        if (!properties.isEnabled()) {
            throw new SearchUnavailableException("全文搜索未启用（kaoyan.search.enabled=false）");
        }
    }

    public boolean ping() {
        try {
            Response response = restClient.performRequest(new Request("HEAD", "/"));
            return response.getStatusLine().getStatusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    public void createIndex(String index, String mappingJson) {
        request("PUT", "/" + index, mappingJson, false);
    }

    public void deleteIndex(String index) {
        request("DELETE", "/" + index, null, true);
    }

    public void refresh(String index) {
        request("POST", "/" + index + "/_refresh", null, false);
    }

    public JsonNode search(String indices, Map<String, Object> body) {
        return request("POST", "/" + indices + "/_search", body, false);
    }

    public long count(String index) {
        JsonNode node = request("GET", "/" + index + "/_count", null, false);
        return node == null ? 0 : node.path("count").asLong(0);
    }

    public record BulkDoc(String id, Map<String, Object> source) {
    }

    /** bulk 中只要有一条 item 失败就抛异常，让消费者进入重试而不是静默丢数据。 */
    public void bulk(String defaultIndex, List<BulkDoc> documents, List<String> deleteIds) {
        StringBuilder ndjson = new StringBuilder();
        for (BulkDoc doc : documents) {
            ndjson.append(toJson(Map.of("index", Map.of(
                    "_index", defaultIndex, "_id", doc.id())))).append('\n');
            ndjson.append(toJson(doc.source())).append('\n');
        }
        if (deleteIds != null) {
            for (String id : deleteIds) {
                ndjson.append(toJson(Map.of("delete", Map.of(
                        "_index", defaultIndex, "_id", id)))).append('\n');
            }
        }
        if (ndjson.length() == 0) {
            return;
        }
        JsonNode result = requestRaw("POST", "/_bulk", ndjson.toString(), false);
        if (result != null && result.path("errors").asBoolean(false)) {
            List<String> failures = new ArrayList<>();
            for (JsonNode item : result.path("items")) {
                JsonNode error = item.elements().next().path("error");
                if (!error.isMissingNode()) {
                    failures.add(error.path("type").asText("unknown") + ":"
                            + error.path("reason").asText(""));
                    if (failures.size() >= 5) {
                        break;
                    }
                }
            }
            throw new SearchUnavailableException("ES bulk 部分失败：" + String.join(" | ", failures));
        }
    }

    /** 删除某个 term 命中的全部文档；索引/别名未初始化时视为没有旧数据。 */
    public void deleteByTerm(String index, String field, Object value) {
        Map<String, Object> body = Map.of("query", Map.of("term", Map.of(field, value)));
        requestRaw("POST", "/" + index + "/_delete_by_query?refresh=true&conflicts=proceed",
                toJson(body), true);
    }

    /** 同 {@link #deleteByTerm}，但跳过另一个 term 命中的文档。 */
    public void deleteByTermExcluding(String index, String field, Object value,
                                      String excludeField, Object excludeValue) {
        Map<String, Object> body = Map.of("query", Map.of("bool", Map.of(
                "must", List.of(Map.of("term", Map.of(field, value))),
                "must_not", List.of(Map.of("term", Map.of(excludeField, excludeValue))))));
        requestRaw("POST", "/" + index + "/_delete_by_query?refresh=true&conflicts=proceed",
                toJson(body), true);
    }

    public Set<String> aliasIndices(String alias) {
        JsonNode node = request("GET", "/_alias/" + alias, null, true);
        Set<String> indices = new LinkedHashSet<>();
        if (node == null) {
            return indices;
        }
        node.fieldNames().forEachRemaining(indices::add);
        return indices;
    }

    /**
     * 读取别名指向索引的 mapping 字段名集合（properties 的第一层 key）。
     * 用于启动自举时判断现有索引是否还是当前代码对应的 mapping；别名不存在返回空集。
     */
    public Set<String> aliasMappingFields(String alias) {
        JsonNode node = request("GET", "/" + alias + "/_mapping", null, true);
        Set<String> fields = new LinkedHashSet<>();
        if (node == null) {
            return fields;
        }
        for (JsonNode index : node) {
            JsonNode properties = index.path("mappings").path("properties");
            if (properties.isObject()) {
                properties.fieldNames().forEachRemaining(fields::add);
            }
        }
        return fields;
    }

    /** 一次 _aliases 请求原子切换读写别名；旧索引保留，便于回滚和排查。 */
    public void switchAliases(String readAlias, String writeAlias, String newIndex,
                              Set<String> oldReadIndices, Set<String> oldWriteIndices) {
        List<Map<String, Object>> actions = new ArrayList<>();
        for (String old : oldReadIndices) {
            actions.add(Map.of("remove", Map.of("index", old, "alias", readAlias)));
        }
        for (String old : oldWriteIndices) {
            actions.add(Map.of("remove", Map.of("index", old, "alias", writeAlias)));
        }
        actions.add(Map.of("add", Map.of("index", newIndex, "alias", readAlias)));
        actions.add(Map.of("add", Map.of("index", newIndex, "alias", writeAlias)));
        request("POST", "/_aliases", Map.of("actions", actions), false);
    }

    private JsonNode request(String method, String endpoint, Object body, boolean allow404) {
        String json = body == null ? null : (body instanceof String s ? s : toJson(body));
        return requestRaw(method, endpoint, json, allow404);
    }

    private JsonNode requestRaw(String method, String endpoint, String json, boolean allow404) {
        requireEnabled();
        Request request = new Request(method, endpoint);
        if (json != null) {
            request.setEntity(new NStringEntity(json, ContentType.APPLICATION_JSON));
        }
        try {
            Response response = restClient.performRequest(request);
            int status = response.getStatusLine().getStatusCode();
            if (status == 404 && allow404) {
                return null;
            }
            String responseBody = response.getEntity() == null ? ""
                    : new String(response.getEntity().getContent().readAllBytes(), StandardCharsets.UTF_8);
            if (status >= 300) {
                throw new SearchUnavailableException("ES " + method + " " + endpoint
                        + " 返回 " + status + "：" + brief(responseBody));
            }
            if (responseBody.isBlank()) {
                return objectMapper.createObjectNode();
            }
            return objectMapper.readTree(responseBody);
        } catch (SearchUnavailableException e) {
            throw e;
        } catch (ResponseException e) {
            // 低层 RestClient 对 4xx/5xx 直接抛 ResponseException，不会把 Response 交给调用方；
            // 别名/索引首次不存在时 404 是正常状态，必须在这里识别，否则首屏搜索会被误判为 ES 挂了。
            int status = e.getResponse().getStatusLine().getStatusCode();
            if (status == 404 && allow404) {
                return null;
            }
            String body;
            try {
                body = e.getResponse().getEntity() == null ? ""
                        : new String(e.getResponse().getEntity().getContent().readAllBytes(),
                        StandardCharsets.UTF_8);
            } catch (IOException ignored) {
                body = "";
            }
            throw new SearchUnavailableException("ES " + method + " " + endpoint
                    + " 返回 " + status + "：" + brief(body), e);
        } catch (IOException e) {
            throw new SearchUnavailableException("无法连接 Elasticsearch：" + e.getMessage(), e);
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("搜索请求序列化失败", e);
        }
    }

    private static String brief(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 300 ? value : value.substring(0, 300);
    }
}
