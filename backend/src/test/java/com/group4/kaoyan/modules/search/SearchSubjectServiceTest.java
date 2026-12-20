package com.group4.kaoyan.modules.search;

import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.search.dto.SearchSubjectsResponse;
import com.group4.kaoyan.modules.search.service.SearchSubjectService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("已收录科目")
class SearchSubjectServiceTest {

    @Test
    @DisplayName("408 没有已发布资料时计数为 0，导入后自动大于 0")
    void subjectsComeFromPublishedDocuments() {
        DocumentMapper documentMapper = mock(DocumentMapper.class);
        when(documentMapper.selectList(any())).thenReturn(docsOf("数学一", 5));
        SearchSubjectService service = new SearchSubjectService(documentMapper);

        SearchSubjectsResponse response = service.subjects();

        assertEquals(2, response.subjects().size());
        SearchSubjectsResponse.SubjectOption math1 = response.subjects().get(0);
        assertEquals(SearchConstants.SUBJECT_MATH1, math1.code());
        assertEquals("数学一", math1.name());
        assertEquals(5L, math1.documentCount());
        SearchSubjectsResponse.SubjectOption cs408 = response.subjects().get(1);
        assertEquals(SearchConstants.SUBJECT_CS408, cs408.code());
        assertEquals(0L, cs408.documentCount());
    }

    @Test
    @DisplayName("科目值既可能是中文名也可能是编码，408 子科目与专业课统一归到 CS408")
    void subjectValuesNormalized() {
        DocumentMapper documentMapper = mock(DocumentMapper.class);
        List<KbDocument> documents = new ArrayList<>();
        documents.addAll(docsOf("MATH1", 2));
        documents.addAll(docsOf("数学一", 3));
        documents.addAll(docsOf("408", 4));
        documents.addAll(docsOf("数据结构", 2));
        documents.addAll(docsOf("专业课", 1));
        when(documentMapper.selectList(any())).thenReturn(documents);
        SearchSubjectService service = new SearchSubjectService(documentMapper);

        SearchSubjectsResponse response = service.subjects();

        assertEquals(2, response.subjects().size());
        assertEquals(5L, response.subjects().get(0).documentCount());
        assertEquals(SearchConstants.SUBJECT_CS408, response.subjects().get(1).code());
        assertEquals(7L, response.subjects().get(1).documentCount());
    }

    private static List<KbDocument> docsOf(String subject, int count) {
        List<KbDocument> documents = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            KbDocument document = new KbDocument();
            document.setSubject(subject);
            documents.add(document);
        }
        return documents;
    }
}