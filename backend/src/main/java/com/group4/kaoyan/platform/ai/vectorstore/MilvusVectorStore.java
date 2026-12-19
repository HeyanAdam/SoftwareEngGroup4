package com.group4.kaoyan.platform.ai.vectorstore;

import com.group4.kaoyan.common.config.AiProperties;
import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.DataType;
import io.milvus.grpc.DescribeCollectionResponse;
import io.milvus.grpc.FieldSchema;
import io.milvus.param.ConnectParam;
import io.milvus.param.IndexType;
import io.milvus.param.MetricType;
import io.milvus.param.R;
import io.milvus.param.collection.CollectionSchemaParam;
import io.milvus.param.collection.CreateCollectionParam;
import io.milvus.param.collection.DescribeCollectionParam;
import io.milvus.param.collection.DropCollectionParam;
import io.milvus.param.collection.FieldType;
import io.milvus.param.collection.FlushParam;
import io.milvus.param.collection.LoadCollectionParam;
import io.milvus.param.dml.DeleteParam;
import io.milvus.param.dml.InsertParam;
import io.milvus.param.dml.SearchParam;
import io.milvus.param.dml.UpsertParam;
import io.milvus.param.index.DescribeIndexParam;
import io.milvus.param.index.CreateIndexParam;
import io.milvus.response.SearchResultsWrapper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/**
 * Milvus 向量库实现（数一知识库 v2 Collection）。
 *
 * <p>字段：id / vector / chunk_id / doc_id / kb_id / user_id / content / source_filename
 * / subject / knowledge_point_id / page_no / chapter / content_type。</p>
 *
 * <p>升级策略：启动时校验 collection 是否含 v2 元数据字段；若为旧版（只有 v1 字段），
 * 直接删除重建并提示重灌向量——向量数据可由 MySQL 切片完整重建，不做原地 schema 迁移。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MilvusVectorStore implements VectorStore, InitializingBean, DisposableBean {

    private static final List<String> REQUIRED_FIELDS = List.of(
            "id", "vector", "chunk_id", "doc_id", "kb_id", "user_id", "content",
            "source_filename", "subject", "knowledge_point_id", "page_no", "chapter", "content_type");

    private final AiProperties props;
    private MilvusServiceClient client;

    @Override
    public void afterPropertiesSet() {
        AiProperties.Milvus cfg = props.getMilvus();
        try {
            client = new MilvusServiceClient(ConnectParam.newBuilder()
                    .withHost(cfg.getHost())
                    .withPort(cfg.getPort())
                    .build());
            ensureCollection();
            log.info("Milvus 已连接 {}:{}，collection={}，维度={}",
                    cfg.getHost(), cfg.getPort(), cfg.getCollection(), cfg.getDimension());
        } catch (Exception e) {
            log.warn("Milvus 初始化失败，向量检索暂不可用：{}", e.getMessage());
        }
    }

    @Override
    public void destroy() {
        if (client != null) {
            client.close();
        }
    }

    @Override
    public void ensureCollection() {
        if (client == null) {
            return;
        }
        String collection = props.getMilvus().getCollection();
        if (exists(collection)) {
            if (isCompatibleCollection(collection)) {
                load(collection);
                return;
            }
            log.warn("collection {} 字段、维度或索引与契约不一致，向量可由切片重建，执行删除后重建",
                    collection);
            client.dropCollection(DropCollectionParam.newBuilder()
                    .withCollectionName(collection).build());
        }
        create(collection);
    }

    private void create(String collection) {
        AiProperties.Milvus cfg = props.getMilvus();
        CollectionSchemaParam schema = CollectionSchemaParam.newBuilder()
                .addFieldType(field("id", DataType.Int64, true))
                .addFieldType(FieldType.newBuilder().withName("vector")
                        .withDataType(DataType.FloatVector).withDimension(cfg.getDimension()).build())
                .addFieldType(field("chunk_id", DataType.Int64, false))
                .addFieldType(field("doc_id", DataType.Int64, false))
                .addFieldType(field("kb_id", DataType.Int64, false))
                .addFieldType(field("user_id", DataType.Int64, false))
                .addFieldType(FieldType.newBuilder().withName("content")
                        .withDataType(DataType.VarChar).withMaxLength(4096).build())
                .addFieldType(FieldType.newBuilder().withName("source_filename")
                        .withDataType(DataType.VarChar).withMaxLength(512).build())
                .addFieldType(FieldType.newBuilder().withName("subject")
                        .withDataType(DataType.VarChar).withMaxLength(64).build())
                .addFieldType(field("knowledge_point_id", DataType.Int64, false))
                .addFieldType(field("page_no", DataType.Int64, false))
                .addFieldType(FieldType.newBuilder().withName("chapter")
                        .withDataType(DataType.VarChar).withMaxLength(255).build())
                .addFieldType(FieldType.newBuilder().withName("content_type")
                        .withDataType(DataType.VarChar).withMaxLength(32).build())
                .build();
        client.createCollection(CreateCollectionParam.newBuilder()
                .withCollectionName(collection)
                .withSchema(schema)
                .withShardsNum(1)
                .build());
        client.createIndex(CreateIndexParam.newBuilder()
                .withCollectionName(collection)
                .withFieldName("vector")
                .withIndexType(IndexType.HNSW)
                .withMetricType(MetricType.COSINE)
                .withExtraParam("{\"M\":16,\"efConstruction\":200}")
                .build());
        load(collection);
        log.info("已创建 Milvus collection {}（维度 {}，v2 元数据字段齐全）",
                collection, cfg.getDimension());
    }

    private FieldType field(String name, DataType type, boolean pk) {
        return FieldType.newBuilder().withName(name).withDataType(type).withPrimaryKey(pk).build();
    }

    private DescribeCollectionResponse describe(String collection) {
        R<DescribeCollectionResponse> resp = client.describeCollection(
                DescribeCollectionParam.newBuilder().withCollectionName(collection).build());
        return resp == null ? null : resp.getData();
    }

    private boolean exists(String collection) {
        try {
            DescribeCollectionResponse data = describe(collection);
            return data != null && data.getSchema() != null;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isCompatibleCollection(String collection) {
        try {
            DescribeCollectionResponse data = describe(collection);
            if (data == null || data.getSchema() == null) {
                return false;
            }
            if (!hasCompatibleFields(data.getSchema().getFieldsList(),
                    props.getMilvus().getDimension())) {
                return false;
            }
            return hasExpectedIndex(collection);
        } catch (Exception e) {
            log.warn("collection {} 兼容性检查失败：{}", collection, e.getMessage());
            return false;
        }
    }

    static boolean hasCompatibleFields(List<FieldSchema> fields, int expectedDimension) {
        List<String> names = fields.stream().map(FieldSchema::getName).toList();
        if (!names.containsAll(REQUIRED_FIELDS)) {
            return false;
        }
        FieldSchema vector = fields.stream()
                .filter(field -> "vector".equals(field.getName()))
                .findFirst().orElse(null);
        if (vector == null || vector.getDataType() != DataType.FloatVector) {
            return false;
        }
        int dimension = vector.getTypeParamsList().stream()
                .filter(param -> "dim".equals(param.getKey()))
                .map(param -> parseInt(param.getValue(), -1))
                .findFirst().orElse(-1);
        return dimension == expectedDimension;
    }

    private boolean hasExpectedIndex(String collection) {
        R<io.milvus.grpc.DescribeIndexResponse> response = client.describeIndex(
                DescribeIndexParam.newBuilder().withCollectionName(collection).build());
        if (response == null || response.getData() == null) {
            return false;
        }
        return response.getData().getIndexDescriptionsList().stream().anyMatch(index -> {
            String indexType = "", metricType = "";
            for (var param : index.getParamsList()) {
                if ("index_type".equals(param.getKey())) {
                    indexType = param.getValue();
                } else if ("metric_type".equals(param.getKey())) {
                    metricType = param.getValue();
                }
            }
            return "HNSW".equalsIgnoreCase(indexType) && "COSINE".equalsIgnoreCase(metricType);
        });
    }

    private void load(String collection) {
        try {
            client.loadCollection(LoadCollectionParam.newBuilder()
                    .withCollectionName(collection).build());
        } catch (Exception e) {
            log.warn("Milvus load collection 失败：{}", e.getMessage());
        }
    }

    @Override
    public void upsert(List<VectorRecord> records) {
        if (records == null || records.isEmpty() || client == null) {
            return;
        }
        String collection = props.getMilvus().getCollection();
        List<Long> ids = new ArrayList<>();
        List<List<Float>> vectors = new ArrayList<>();
        List<Long> chunkIds = new ArrayList<>();
        List<Long> docIds = new ArrayList<>();
        List<Long> kbIds = new ArrayList<>();
        List<Long> userIds = new ArrayList<>();
        List<String> contents = new ArrayList<>();
        List<String> filenames = new ArrayList<>();
        List<String> subjects = new ArrayList<>();
        List<Long> kpIds = new ArrayList<>();
        List<Long> pageNos = new ArrayList<>();
        List<String> chapters = new ArrayList<>();
        List<String> contentTypes = new ArrayList<>();

        for (VectorRecord r : records) {
            ids.add(r.id());
            vectors.add(toList(r.vector()));
            chunkIds.add(r.chunkId());
            docIds.add(r.docId());
            kbIds.add(r.kbId());
            userIds.add(r.userId());
            contents.add(truncate(r.content(), 4000));
            filenames.add(truncate(r.sourceFilename(), 500));
            subjects.add(truncate(r.subject(), 60));
            kpIds.add(r.knowledgePointId());
            pageNos.add((long) r.pageNo());
            chapters.add(truncate(r.chapter(), 250));
            contentTypes.add(truncate(r.contentType(), 30));
        }

        List<InsertParam.Field> fields = new ArrayList<>();
        fields.add(new InsertParam.Field("id", ids));
        fields.add(new InsertParam.Field("vector", vectors));
        fields.add(new InsertParam.Field("chunk_id", chunkIds));
        fields.add(new InsertParam.Field("doc_id", docIds));
        fields.add(new InsertParam.Field("kb_id", kbIds));
        fields.add(new InsertParam.Field("user_id", userIds));
        fields.add(new InsertParam.Field("content", contents));
        fields.add(new InsertParam.Field("source_filename", filenames));
        fields.add(new InsertParam.Field("subject", subjects));
        fields.add(new InsertParam.Field("knowledge_point_id", kpIds));
        fields.add(new InsertParam.Field("page_no", pageNos));
        fields.add(new InsertParam.Field("chapter", chapters));
        fields.add(new InsertParam.Field("content_type", contentTypes));

        client.upsert(UpsertParam.newBuilder()
                .withCollectionName(collection)
                .withFields(fields)
                .build());
        client.flush(FlushParam.newBuilder()
                .withCollectionNames(List.of(collection))
                .build());
    }

    @Override
    public List<Hit> search(float[] query, String expr, int topK) {
        if (client == null || query == null || query.length == 0) {
            return List.of();
        }
        try {
            SearchParam.Builder builder = SearchParam.newBuilder()
                    .withCollectionName(props.getMilvus().getCollection())
                    .withMetricType(MetricType.COSINE)
                    .withOutFields(Arrays.asList("chunk_id", "doc_id", "kb_id", "content",
                            "source_filename", "subject", "knowledge_point_id", "page_no",
                            "chapter", "content_type"))
                    .withTopK(topK)
                    .withVectors(List.of(toList(query)))
                    .withVectorFieldName("vector");
            if (expr != null && !expr.isBlank()) {
                builder.withExpr(expr);
            }
            R<io.milvus.grpc.SearchResults> resp = client.search(builder.build());
            if (resp == null || resp.getData() == null) {
                return List.of();
            }
            return parseHits(new SearchResultsWrapper(resp.getData().getResults()));
        } catch (Exception e) {
            log.warn("Milvus 检索失败（expr={}）：{}", expr, e.getMessage());
            return List.of();
        }
    }

    private List<Hit> parseHits(SearchResultsWrapper wrapper) {
        List<Hit> hits = new ArrayList<>();
        List<SearchResultsWrapper.IDScore> scores = wrapper.getIDScore(0);
        List<?> chunkIdCol = wrapper.getFieldData("chunk_id", 0);
        List<?> docIdCol = wrapper.getFieldData("doc_id", 0);
        List<?> kbIdCol = wrapper.getFieldData("kb_id", 0);
        List<?> contentCol = wrapper.getFieldData("content", 0);
        List<?> nameCol = wrapper.getFieldData("source_filename", 0);
        List<?> subjectCol = wrapper.getFieldData("subject", 0);
        List<?> kpIdCol = wrapper.getFieldData("knowledge_point_id", 0);
        List<?> pageNoCol = wrapper.getFieldData("page_no", 0);
        List<?> chapterCol = wrapper.getFieldData("chapter", 0);
        List<?> contentTypeCol = wrapper.getFieldData("content_type", 0);
        for (int i = 0; i < scores.size(); i++) {
            hits.add(new Hit(
                    toLong(chunkIdCol, i),
                    toLong(docIdCol, i),
                    toLong(kbIdCol, i),
                    toStringValue(contentCol, i),
                    toStringValue(nameCol, i),
                    scores.get(i).getScore(),
                    toStringValue(subjectCol, i),
                    toLong(kpIdCol, i),
                    (int) toLong(pageNoCol, i),
                    toStringValue(chapterCol, i),
                    toStringValue(contentTypeCol, i)));
        }
        return hits;
    }

    @Override
    public void deleteByDocId(long docId) {
        deleteByExpr("doc_id == " + docId, true);
    }

    @Override
    public void deleteByKbId(long kbId) {
        deleteByExpr("kb_id == " + kbId, true);
    }

    @Override
    public void deleteByChunkIds(List<Long> chunkIds) {
        if (chunkIds == null || chunkIds.isEmpty()) {
            return;
        }
        String ids = chunkIds.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", "));
        deleteByExpr("chunk_id in [" + ids + "]", false);
    }

    private void deleteByExpr(String expr, boolean failWhenUnavailable) {
        if (client == null) {
            if (failWhenUnavailable) {
                throw new IllegalStateException("Milvus 客户端未就绪，无法确认向量已删除");
            }
            return;
        }
        try {
            client.delete(DeleteParam.newBuilder()
                    .withCollectionName(props.getMilvus().getCollection())
                    .withExpr(expr)
                    .build());
        } catch (Exception e) {
            log.warn("Milvus 删除失败（{}）：{}", expr, e.getMessage());
        }
    }

    private static List<Float> toList(float[] vector) {
        List<Float> list = new ArrayList<>(vector.length);
        for (float v : vector) {
            list.add(v);
        }
        return list;
    }

    private static long toLong(List<?> col, int i) {
        if (col == null || i >= col.size() || col.get(i) == null) {
            return 0L;
        }
        Object v = col.get(i);
        return v instanceof Number n ? n.longValue() : Long.parseLong(v.toString());
    }

    private static String toStringValue(List<?> col, int i) {
        if (col == null || i >= col.size() || col.get(i) == null) {
            return "";
        }
        return col.get(i).toString();
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (Exception e) {
            return fallback;
        }
    }
}
