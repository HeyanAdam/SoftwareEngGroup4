package com.group4.kaoyan.modules.mockexam.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.security.PermissionConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模考接口的权限与路由口径（手册 §10.1 第 7 项）。
 *
 * <p>只做注解级校验，不启动 Spring 上下文：任何缺少 {@code @SaCheckPermission}
 * 的接口都会在测试里直接失败，避免上线后被越权访问。</p>
 */
@DisplayName("模考接口权限与路由")
class MockPaperControllerTest {

    private static Method method(String name, Class<?>... params) throws NoSuchMethodException {
        return MockPaperController.class.getMethod(name, params);
    }

    private static void assertPermission(Method method, String expected) {
        SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
        assertNotNull(annotation, method.getName() + " 缺少 @SaCheckPermission");
        assertArrayEquals(new String[]{expected}, annotation.value());
    }

    @Test
    @DisplayName("列表与详情只要求 mock:view")
    void listAndDetailRequireView() throws NoSuchMethodException {
        Method list = method("list", Integer.class, Integer.class);
        Method detail = method("detail", Long.class);
        assertPermission(list, PermissionConstants.MOCK_VIEW);
        assertPermission(detail, PermissionConstants.MOCK_VIEW);
        assertTrue(list.isAnnotationPresent(GetMapping.class));
        assertTrue(detail.isAnnotationPresent(GetMapping.class));
        assertEquals("/mock-papers/{paperId}", detail.getAnnotation(GetMapping.class).value()[0]);
    }

    @Test
    @DisplayName("生成与交卷要求 mock:create")
    void createAndSubmitRequireCreate() throws NoSuchMethodException {
        Method create = method("create", com.group4.kaoyan.modules.mockexam.dto.CreatePaperRequest.class);
        Method submit = method("submit", Long.class,
                com.group4.kaoyan.modules.mockexam.dto.SubmitPaperRequest.class);
        assertPermission(create, PermissionConstants.MOCK_CREATE);
        assertPermission(submit, PermissionConstants.MOCK_CREATE);
        assertTrue(create.isAnnotationPresent(PostMapping.class));
        assertTrue(submit.isAnnotationPresent(PostMapping.class));
        assertEquals("/mock-papers/{paperId}/submit", submit.getAnnotation(PostMapping.class).value()[0]);
    }

    @Test
    @DisplayName("权限码取值与契约一致，且四个接口没有重复的权限配置")
    void permissionCodesMatchContract() throws NoSuchMethodException {
        assertEquals("mock:view", PermissionConstants.MOCK_VIEW);
        assertEquals("mock:create", PermissionConstants.MOCK_CREATE);
        long annotationCount = Arrays.stream(MockPaperController.class.getDeclaredMethods())
                .filter(item -> item.isAnnotationPresent(SaCheckPermission.class))
                .count();
        assertEquals(4, annotationCount);
    }
}