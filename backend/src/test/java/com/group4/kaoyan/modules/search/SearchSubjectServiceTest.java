package com.group4.kaoyan.modules.search;

import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.search.dto.SearchSubjectsResponse;
import com.group4.kaoyan.modules.search.service.SearchSubjectService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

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
        when(documentMapper.selectMaps(any()))
                .thenReturn(List.of(Map.of("subject", "数学一", "doc_count", 5L)));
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
        when(documentMapper.selectMaps(any())).thenReturn(List.of(
                Map.of("subject", "MATH1", "doc_count", 2L),
                Map.of("subject", "数学一", "doc_count", 3L),
                Map.of("subject", "408", "doc_count", 4L),
                Map.of("subject", "数据结构", "doc_count", 2L),
                Map.of("subject", "专业课", "doc_count", 1L)));
        SearchSubjectService service = new SearchSubjectService(documentMapper);

        SearchSubjectsResponse response = service.subjects();

        assertEquals(2, response.subjects().size());
        assertEquals(5L, response.subjects().get(0).documentCount());
        assertEquals(SearchConstants.SUBJECT_CS408, response.subjects().get(1).code());
        assertEquals(7L, response.subjects().get(1).documentCount());
    }
}