package com.group4.kaoyan.modules.noticecalendar.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeDetailVO;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanNotice;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanNoticeMapper;
import com.group4.kaoyan.modules.school.entity.School;
import com.group4.kaoyan.modules.school.entity.SchoolMajor;
import com.group4.kaoyan.modules.school.mapper.SchoolMajorMapper;
import com.group4.kaoyan.modules.school.mapper.SchoolMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 学生端通知详情：未发布按契约给 404，deepLink 只给契约六种里的 SCHOOL，且路径与 ID 自洽。
 */
class NoticeQueryServiceTest {

    private KaoyanNoticeMapper noticeMapper;
    private SchoolMapper schoolMapper;
    private SchoolMajorMapper schoolMajorMapper;
    private NoticeQueryService service;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, SchoolMajor.class);

        noticeMapper = mock(KaoyanNoticeMapper.class);
        schoolMapper = mock(SchoolMapper.class);
        schoolMajorMapper = mock(SchoolMajorMapper.class);
        service = new NoticeQueryService(noticeMapper, schoolMapper, schoolMajorMapper);
    }

    @Test
    @DisplayName("草稿通知对学生返回 404，不暴露「存在一条草稿」")
    void draftNoticeReturns404() {
        when(noticeMapper.selectById(3L)).thenReturn(notice(3L, "DRAFT", null));

        BizException error = assertThrows(BizException.class, () -> service.detail(3L));

        assertEquals(404, error.getCode());
    }

    @Test
    @DisplayName("通知不存在也返回 404")
    void missingNoticeReturns404() {
        when(noticeMapper.selectById(99L)).thenReturn(null);

        assertEquals(404, assertThrows(BizException.class, () -> service.detail(99L)).getCode());
    }

    @Test
    @DisplayName("政策类通知没有关联院校时 deepLink 为 null")
    void policyNoticeHasNoDeepLink() {
        when(noticeMapper.selectById(7L)).thenReturn(notice(7L, "PUBLISHED", null));

        NoticeDetailVO detail = service.detail(7L);

        assertNull(detail.deepLink(), "没有院校就不要硬编一个跳转");
        assertNull(detail.schoolName());
    }

    @Test
    @DisplayName("关联院校的通知给 SCHOOL deepLink，路径与专业 ID 自洽")
    void schoolNoticeReturnsConsistentDeepLink() {
        when(noticeMapper.selectById(8L)).thenReturn(notice(8L, "PUBLISHED", 71L));
        when(schoolMapper.selectById(71L)).thenReturn(school(71L, "四川师范大学", "PUBLISHED", 0));
        when(schoolMajorMapper.selectOne(any())).thenReturn(major(158L, 71L));

        NoticeDetailVO detail = service.detail(8L);

        assertNotNull(detail.deepLink());
        assertEquals("SCHOOL", detail.deepLink().type(), "只能是契约六种之一");
        assertEquals(158L, detail.deepLink().id());
        assertEquals("/report/schools/158", detail.deepLink().path(), "路径里的 ID 必须与 id 一致");
        assertEquals("查看四川师范大学", detail.deepLink().label());
    }

    @Test
    @DisplayName("院校下线或没有专业时不给 deepLink，避免跳到空页面")
    void unpublishedOrEmptySchoolHasNoDeepLink() {
        when(noticeMapper.selectById(9L)).thenReturn(notice(9L, "PUBLISHED", 71L));
        when(schoolMapper.selectById(71L)).thenReturn(school(71L, "四川师范大学", "DRAFT", 0));
        assertNull(service.detail(9L).deepLink(), "院校未发布就不该给跳转");

        when(schoolMapper.selectById(71L)).thenReturn(school(71L, "四川师范大学", "PUBLISHED", 0));
        when(schoolMajorMapper.selectOne(any())).thenReturn(null);
        assertNull(service.detail(9L).deepLink(), "学校一个专业都没有时跳过去也是空页");
    }

    private KaoyanNotice notice(Long id, String status, Long schoolId) {
        KaoyanNotice notice = new KaoyanNotice();
        notice.setId(id);
        notice.setTitle("测试通知");
        notice.setCategory("SCHOOL");
        notice.setSummary("摘要");
        notice.setContent("正文");
        notice.setPublishStatus(status);
        notice.setSchoolId(schoolId);
        notice.setPublishAt(LocalDateTime.of(2026, 3, 1, 9, 0));
        notice.setUpdateTime(LocalDateTime.of(2026, 3, 1, 9, 0));
        return notice;
    }

    private School school(Long id, String name, String status, Integer deleted) {
        School school = new School();
        school.setId(id);
        school.setName(name);
        school.setPublishStatus(status);
        school.setDeleted(deleted);
        return school;
    }

    private SchoolMajor major(Long id, Long schoolId) {
        SchoolMajor major = new SchoolMajor();
        major.setId(id);
        major.setSchoolId(schoolId);
        major.setMajorCode("081200");
        major.setMajorName("计算机科学与技术");
        major.setDeleted(0);
        return major;
    }
}
