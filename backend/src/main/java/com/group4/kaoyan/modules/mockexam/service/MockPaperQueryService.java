package com.group4.kaoyan.modules.mockexam.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.mybatis.PageQuery;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.mockexam.constant.MockExamConstants;
import com.group4.kaoyan.modules.mockexam.constant.MockPaperStatus;
import com.group4.kaoyan.modules.mockexam.dto.MockReportVO;
import com.group4.kaoyan.modules.mockexam.dto.PaperDetailVO;
import com.group4.kaoyan.modules.mockexam.dto.PaperListItemVO;
import com.group4.kaoyan.modules.mockexam.entity.MockPaper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaperQuestion;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperMapper;
import com.group4.kaoyan.modules.mockexam.mapper.MockPaperQuestionMapper;
import com.group4.kaoyan.modules.mockexam.support.MockTimeFormat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 试卷查询与报告（手册 §8）。
 *
 * <p>详情与列表都按登录用户过滤：他人试卷返回无权访问，不存在的试卷返回 404。
 * 未交卷时不下发答案、解析与报告。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MockPaperQueryService {

    private final MockPaperMapper paperMapper;
    private final MockPaperQuestionMapper paperQuestionMapper;
    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final ObjectMapper objectMapper;

    public PageResult<PaperListItemVO> page(Long userId, Integer page, Integer size) {
        int pageNum = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1
                ? MockExamConstants.DEFAULT_PAGE_SIZE
                : Math.min(size, PageQuery.MAX_PAGE_SIZE);

        long total = paperMapper.countByUser(userId);
        if (total == 0) {
            return PageResult.empty();
        }
        PageQuery query = new PageQuery(pageNum, pageSize);
        List<PaperListItemVO> items = paperMapper
                .selectPageByUser(userId, query.getOffset(), query.getLimit())
                .stream()
                .map(this::toListItem)
                .toList();
        return PageResult.of(items, total);
    }

    public PaperDetailVO detail(Long userId, Long paperId) {
        MockPaper paper = requireOwned(userId, paperId);
        List<MockPaperQuestion> rows = paperQuestionMapper.selectByPaperId(paperId);
        boolean scored = MockPaperStatus.SCORED.name().equals(paper.getStatus());

        List<PaperDetailVO.PaperQuestionVO> questions = new ArrayList<>(rows.size());
        for (MockPaperQuestion row : rows) {
            Question question = questionMapper.selectById(row.getQuestionId());
            if (question == null) {
                // 题目被删除时跳过该行，不让整张卷子查询失败
                continue;
            }
            questions.add(toQuestionVO(row, question, scored));
        }

        MockReportVO report = scored ? buildReport(paper, rows, questions) : null;
        return new PaperDetailVO(paper.getId(), paper.getTitle(), paper.getSubject(),
                paper.getQuestionCount(), paper.getTotalScore(), paper.getStatus(),
                paper.getScore(), paper.getCorrectCount(),
                MockTimeFormat.format(paper.getStartedAt()),
                MockTimeFormat.format(paper.getSubmittedAt()),
                questions, report);
    }

    /** 试卷读取入口：不存在 404，非本人 无权访问。 */
    public MockPaper requireOwned(Long userId, Long paperId) {
        MockPaper paper = paperId == null ? null : paperMapper.selectById(paperId);
        if (paper == null) {
            throw new BizException(404, "试卷不存在");
        }
        if (!paper.getUserId().equals(userId)) {
            throw new BizException(ErrorCode.NO_DATA_ACCESS, "无权访问该试卷");
        }
        return paper;
    }

    private PaperListItemVO toListItem(MockPaper paper) {
        return new PaperListItemVO(paper.getId(), paper.getTitle(), paper.getSubject(),
                paper.getQuestionCount(), paper.getTotalScore(), paper.getStatus(), paper.getScore(),
                paper.getCorrectCount(), MockTimeFormat.format(paper.getStartedAt()),
                MockTimeFormat.format(paper.getSubmittedAt()),
                MockTimeFormat.format(paper.getCreateTime()));
    }

    private PaperDetailVO.PaperQuestionVO toQuestionVO(MockPaperQuestion row, Question question,
                                                       boolean scored) {
        if (!scored) {
            return new PaperDetailVO.PaperQuestionVO(row.getSeq(), question.getId(), question.getType(),
                    question.getStem(), parseOptions(question.getOptionsJson()), row.getScore(),
                    row.getUserAnswer(), null, null, null, null);
        }
        return new PaperDetailVO.PaperQuestionVO(row.getSeq(), question.getId(), question.getType(),
                question.getStem(), parseOptions(question.getOptionsJson()), row.getScore(),
                row.getUserAnswer(), row.getCorrect(), question.getAnswer(),
                question.getExplanation(), knowledgePoints(question.getId()));
    }

    /** 按主知识点聚合错题数，只聚合 ID，不按名称匹配。 */
    private MockReportVO buildReport(MockPaper paper, List<MockPaperQuestion> rows,
                                     List<PaperDetailVO.PaperQuestionVO> questions) {
        Map<Long, int[]> counter = new LinkedHashMap<>();
        for (MockPaperQuestion row : rows) {
            Long kpId = primaryKpId(row.getQuestionId());
            if (kpId == null) {
                continue;
            }
            int[] stat = counter.computeIfAbsent(kpId, key -> new int[2]);
            stat[0]++;
            if (row.getCorrect() != null && row.getCorrect() == 0) {
                stat[1]++;
            }
        }

        List<MockReportVO.WeakPointVO> weakPoints = new ArrayList<>();
        for (Map.Entry<Long, int[]> entry : counter.entrySet()) {
            if (entry.getValue()[1] == 0) {
                continue;
            }
            KnowledgePoint kp = knowledgePointMapper.selectById(entry.getKey());
            weakPoints.add(new MockReportVO.WeakPointVO(entry.getKey(),
                    kp == null ? null : kp.getName(), entry.getValue()[1], entry.getValue()[0],
                    new MockReportVO.DeepLink("KNOWLEDGE_POINT", entry.getKey(),
                            "/learn/qa?kp=" + entry.getKey())));
        }
        weakPoints.sort((a, b) -> Integer.compare(b.wrongCount(), a.wrongCount()));

        return new MockReportVO(paper.getScore(), paper.getTotalScore(), paper.getCorrectCount(),
                paper.getQuestionCount(), weakPoints);
    }

    private List<PaperDetailVO.KpBrief> knowledgePoints(Long questionId) {
        List<PaperDetailVO.KpBrief> briefs = new ArrayList<>();
        for (Long kpId : questionKpMapper.selectPrimaryKpIds(questionId)) {
            KnowledgePoint kp = knowledgePointMapper.selectById(kpId);
            if (kp != null) {
                briefs.add(new PaperDetailVO.KpBrief(kp.getId(), kp.getName()));
            }
        }
        return briefs;
    }

    private Long primaryKpId(Long questionId) {
        List<Long> ids = questionKpMapper.selectPrimaryKpIds(questionId);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private Map<String, String> parseOptions(String optionsJson) {
        if (optionsJson == null || optionsJson.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(optionsJson,
                    new TypeReference<LinkedHashMap<String, String>>() { });
            return parsed == null ? Map.of() : parsed;
        } catch (Exception e) {
            log.debug("题目选项 JSON 解析失败，按空选项返回");
            return Map.of();
        }
    }
}