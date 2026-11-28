package com.group4.kaoyan.platform.ai.vectorstore;

import java.util.List;

/**
 * 向量库抽象。业务侧只依赖这个接口，未来换 Qdrant/PGVector 不影响上层。
 *
 * <p>数一知识库升级（契约第 5 章）后，向量记录带上科目、知识点、页码、章节、
 * 内容类型这些元数据，检索时先按元数据过滤再算余弦相似度。</p>
 */
public interface VectorStore {

    /**
     * 一条向量记录。
     *
     * <p>Milvus 的标量字段不支持 null，约定：knowledgePointId 为空用 0，
     * pageNo 为空用 -1，字符串为空用空串。</p>
     */
    record VectorRecord(long id, float[] vector, long chunkId, long docId,
                        long kbId, long userId, String content, String sourceFilename,
                        String subject, long knowledgePointId, int pageNo,
                        String chapter, String contentType) {
    }

    record Hit(long chunkId, long docId, long kbId, String content,
               String sourceFilename, float score, String subject,
               long knowledgePointId, int pageNo, String chapter, String contentType) {
    }

    void ensureCollection();

    void upsert(List<VectorRecord> records);

    /** expr 为 Milvus 布尔表达式，例如 doc_id in [1, 2] && knowledge_point_id in [3] */
    List<Hit> search(float[] query, String expr, int topK);

    void deleteByDocId(long docId);

    void deleteByKbId(long kbId);

    /** 按切片 id 批量删除：重新解析时先写新向量、再精确删除旧向量，避免新旧同时被清空 */
    void deleteByChunkIds(List<Long> chunkIds);
}
