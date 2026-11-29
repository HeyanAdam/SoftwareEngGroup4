package com.group4.kaoyan.platform.ai.vectorstore;

import io.milvus.grpc.DataType;
import io.milvus.grpc.FieldSchema;
import io.milvus.grpc.KeyValuePair;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Milvus v2 Collection 兼容性")
class MilvusVectorStoreSchemaTest {

    @Test
    @DisplayName("完整字段和 1024 维向量通过检查")
    void compatibleSchemaAccepted() {
        assertTrue(MilvusVectorStore.hasCompatibleFields(compatibleFields(1024), 1024));
    }

    @Test
    @DisplayName("缺少知识点字段或维度不一致都拒绝复用")
    void incompatibleSchemaRejected() {
        List<FieldSchema> missingField = new ArrayList<>(compatibleFields(1024));
        missingField.removeIf(field -> "knowledge_point_id".equals(field.getName()));
        assertFalse(MilvusVectorStore.hasCompatibleFields(missingField, 1024));
        assertFalse(MilvusVectorStore.hasCompatibleFields(compatibleFields(768), 1024));
    }

    private List<FieldSchema> compatibleFields(int dimension) {
        List<FieldSchema> fields = new ArrayList<>();
        for (String name : List.of("id", "chunk_id", "doc_id", "kb_id", "user_id",
                "subject", "knowledge_point_id", "page_no", "chapter", "content_type")) {
            fields.add(FieldSchema.newBuilder()
                    .setName(name)
                    .setDataType(DataType.Int64)
                    .build());
        }
        fields.add(FieldSchema.newBuilder()
                .setName("content")
                .setDataType(DataType.VarChar)
                .build());
        fields.add(FieldSchema.newBuilder()
                .setName("source_filename")
                .setDataType(DataType.VarChar)
                .build());
        fields.add(FieldSchema.newBuilder()
                .setName("vector")
                .setDataType(DataType.FloatVector)
                .addTypeParams(KeyValuePair.newBuilder()
                        .setKey("dim")
                        .setValue(String.valueOf(dimension))
                        .build())
                .build());
        return fields;
    }
}
