// [精读] 所属任务：全文检索（已收录科目查询）。
// [精读] 文件定位：GET /search/subjects 的数据来源；直接查 MySQL（kb_document，条件 publish_status=PUBLISHED 且 active_content_version>0，按 subject 分组 count），不是查 ES；科目名称映射 MATH1→数学一、CS408→计算机 408，无资料的科目也返回 documentCount=0 让前端置灰。
package com.group4.kaoyan.modules.search.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.dto.SearchSubjectsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 已收录科目：以“已发布且有对外切片版本”的资料为准，而不是前端写死。
 *
 * <p>408 资料没导入时 {@code documentCount=0}，前端据此把入口置灰；导入并发布后自动开放，
 * 不需要再改前端代码。</p>
 */
@Service
@RequiredArgsConstructor
public class SearchSubjectService {

    private static final String SUBJECT_MATH1_NAME = "数学一";
    private static final String SUBJECT_CS408 = "CS408";
    private static final String SUBJECT_CS408_NAME = "计算机 408";

    private final DocumentMapper documentMapper;

    public SearchSubjectsResponse subjects() {
        Map<String, Long> counted = new LinkedHashMap<>();
        QueryWrapper<KbDocument> wrapper = new QueryWrapper<>();
        wrapper.select("subject AS subject", "COUNT(*) AS doc_count")
                .eq("publish_status", KnowledgeConstants.PUBLISH_PUBLISHED)
                .gt("active_content_version", 0)
                .groupBy("subject");
        for (Map<String, Object> row : documentMapper.selectMaps(wrapper)) {
            String code = codeOf(row.get("subject"));
            if (code == null) {
                continue;
            }
            Object count = row.get("doc_count");
            counted.merge(code, count instanceof Number n ? n.longValue() : 0L, Long::sum);
        }

        List<SearchSubjectsResponse.SubjectOption> subjects = new ArrayList<>();
        subjects.add(new SearchSubjectsResponse.SubjectOption(SearchConstants.SUBJECT_MATH1,
                SUBJECT_MATH1_NAME, counted.getOrDefault(SearchConstants.SUBJECT_MATH1, 0L)));
        subjects.add(new SearchSubjectsResponse.SubjectOption(SUBJECT_CS408, SUBJECT_CS408_NAME,
                counted.getOrDefault(SUBJECT_CS408, 0L)));
        counted.forEach((code, count) -> {
            if (subjects.stream().noneMatch(option -> option.code().equals(code))) {
                subjects.add(new SearchSubjectsResponse.SubjectOption(code, code, count));
            }
        });
        return new SearchSubjectsResponse(subjects);
    }

    private static String codeOf(Object subject) {
        if (subject == null) {
            return null;
        }
        String code = SearchConstants.toSubjectCode(subject.toString());
        return code.isEmpty() ? null : code;
    }
}
