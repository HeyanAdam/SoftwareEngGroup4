package com.group4.kaoyan.modules.admin.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.admin.knowledge.service.KnowledgePointAdminService;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointAliasMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.testsupport.MybatisPlusLambdaSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 知识点管理单元测试：code 格式、重复 code、非法科目、父子成环、导入幂等。
 */
@DisplayName("知识点管理")
class KnowledgePointAdminServiceTest {

    private KnowledgePointMapper kpMapper;
    private KnowledgePointAliasMapper aliasMapper;
    private KnowledgePointAdminService service;

    @BeforeEach
    void setUp() {
        MybatisPlusLambdaSupport.init(KnowledgePoint.class, KnowledgePointAlias.class);
        kpMapper = mock(KnowledgePointMapper.class);
        aliasMapper = mock(KnowledgePointAliasMapper.class);
        service = new KnowledgePointAdminService(kpMapper, aliasMapper, new ObjectMapper());
    }

    private KnowledgePoint point(Long id, String code, Long parentId, String name) {
        KnowledgePoint p = new KnowledgePoint();
        p.setId(id);
        p.setCode(code);
        p.setSubject("数学一");
        p.setParentId(parentId);
        p.setName(name);
        p.setStatus(1);
        p.setSort(0);
        p.setVersion(0);
        return p;
    }

    @Test
    @DisplayName("code 不符合 KP_MATH1_<MODULE>_<3位> 直接拒绝")
    void invalidCodeRejected() {
        BizException e = assertThrows(BizException.class, () -> service.create(
                new KnowledgePointAdminService.CreateReq("MATH-001", "数学一", null, null,
                        "极限", null, null, null, 0, 1, null)));
        assertTrue(e.getMessage().contains("code 格式非法"));
        verify(kpMapper, never()).insert(any(KnowledgePoint.class));
    }

    @Test
    @DisplayName("重复 code 返回 409")
    void duplicateCodeConflict() {
        when(kpMapper.selectOne(any())).thenReturn(point(7L, "KP_MATH1_CALC_007", null, "拉格朗日"));
        BizException e = assertThrows(BizException.class, () -> service.create(
                new KnowledgePointAdminService.CreateReq("KP_MATH1_CALC_007", "数学一", null, null,
                        "极限", null, null, null, 0, 1, null)));
        assertEquals(409, e.getCode());
    }

    @Test
    @DisplayName("非法 subject 拒绝")
    void invalidSubjectRejected() {
        BizException e = assertThrows(BizException.class, () -> service.create(
                new KnowledgePointAdminService.CreateReq("KP_MATH1_CALC_001", "数学二", null, null,
                        "极限", null, null, null, 0, 1, null)));
        assertTrue(e.getMessage().contains("不支持的科目"));
    }

    @Test
    @DisplayName("父知识点不能是自己，也不能是自己的子孙，避免成环")
    void cycleRejected() {
        when(kpMapper.selectOne(any())).thenReturn(null);
        when(kpMapper.selectById(1L)).thenReturn(point(1L, "KP_MATH1_CALC_001", null, "根"));
        BizException self = assertThrows(BizException.class, () -> service.update(1L,
                new KnowledgePointAdminService.UpdateReq(null, 1L, null, null, null, null, null, null, null)));
        assertTrue(self.getMessage().contains("不能是自己"));

        // 2 -> parent 1；把 1 的 parent 设成 2，就会成环
        when(kpMapper.selectById(2L)).thenReturn(point(2L, "KP_MATH1_CALC_002", 1L, "子"));
        when(kpMapper.selectById(1L)).thenReturn(point(1L, "KP_MATH1_CALC_001", null, "根"));
        BizException cycle = assertThrows(BizException.class, () -> service.update(1L,
                new KnowledgePointAdminService.UpdateReq(null, 2L, null, null, null, null, null, null, null)));
        assertTrue(cycle.getMessage().contains("成环"));
    }

    @Test
    @DisplayName("导入相同内容第二次全部 skipped（幂等）")
    void importIsIdempotent() {
        KnowledgePoint exist = point(7L, "KP_MATH1_CALC_007", null, "拉格朗日中值定理");
        exist.setDifficulty("MEDIUM");
        exist.setDescription("d");
        exist.setExamRequirement("r");
        when(kpMapper.selectOne(any())).thenReturn(exist);
        when(aliasMapper.selectList(any())).thenReturn(List.of());

        String body = "[{\"code\":\"KP_MATH1_CALC_007\",\"subject\":\"数学一\","
                + "\"name\":\"拉格朗日中值定理\",\"description\":\"d\",\"examRequirement\":\"r\","
                + "\"difficulty\":\"MEDIUM\",\"sort\":0,\"status\":1,\"aliases\":[]}]";

        KnowledgePointAdminService.ImportResult first = service.importItems(body);
        assertEquals(0, first.created());
        assertEquals(0, first.updated());
        assertEquals(1, first.skipped());
        assertTrue(first.errors().isEmpty());
        verify(kpMapper, never()).update(any(), any());
    }

    @Test
    @DisplayName("导入未提供 aliases 时保留库里已有别名，不清空")
    void importKeepsExistingAliasesWhenOmitted() {
        KnowledgePoint exist = point(7L, "KP_MATH1_CALC_007", null, "拉格朗日中值定理");
        when(kpMapper.selectOne(any())).thenReturn(exist);
        KnowledgePointAlias alias = new KnowledgePointAlias();
        alias.setKnowledgePointId(7L);
        alias.setAlias("拉氏定理");
        when(aliasMapper.selectList(any())).thenReturn(List.of(alias));

        String body = "[{\"code\":\"KP_MATH1_CALC_007\",\"subject\":\"数学一\","
                + "\"name\":\"拉格朗日中值定理\"}]";

        KnowledgePointAdminService.ImportResult result = service.importItems(body);
        assertEquals(1, result.skipped());
        verify(aliasMapper, never()).delete(any());
        verify(aliasMapper, never()).insert(any(KnowledgePointAlias.class));
    }

    @Test
    @DisplayName("导入新 code 会创建；非法 code 计入 errors 而不是整批失败")
    void importCreatesAndCollectsErrors() {
        when(kpMapper.selectOne(any())).thenReturn(null);
        when(aliasMapper.selectList(any())).thenReturn(List.of());
        KnowledgePoint saved = point(9L, "KP_MATH1_CALC_009", null, "连续");
        when(kpMapper.selectOne(any())).thenReturn(null, saved);

        String body = "items:\n"
                + "  - code: KP_MATH1_CALC_009\n"
                + "    subject: 数学一\n"
                + "    name: 连续\n"
                + "  - code: BAD_CODE\n"
                + "    subject: 数学一\n"
                + "    name: 错误条目\n";

        KnowledgePointAdminService.ImportResult result = service.importItems(body);
        assertEquals(1, result.created());
        assertEquals(1, result.errors().size());
        assertTrue(result.errors().get(0).contains("code 格式非法"));
    }
}
