package com.group4.kaoyan.modules.interview;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.interview.controller.InterviewController;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 复试训练接口的权限码与路径守卫：读接口只要 interview:view，写接口必须 interview:create，
 * 且任何新增映射方法都不允许漏掉 @SaCheckPermission。
 *
 * <p>只做注解与映射的反射校验，不启动 Spring 上下文；运行时拦截（无权限账号拿到 403）
 * 仍需联调实测，注解存在只是前置条件。</p>
 */
class InterviewControllerPermissionTest {

    private static final Map<String, String> EXPECTED_PERMISSIONS = Map.of(
            "questions", PermissionConstants.INTERVIEW_VIEW,
            "createSession", PermissionConstants.INTERVIEW_CREATE,
            "bindMedia", PermissionConstants.INTERVIEW_CREATE,
            "analyze", PermissionConstants.INTERVIEW_CREATE,
            "detail", PermissionConstants.INTERVIEW_VIEW,
            "list", PermissionConstants.INTERVIEW_VIEW);

    private static final Map<String, String> EXPECTED_ENDPOINTS = Map.of(
            "questions", "GET /api/v1/interview/questions",
            "createSession", "POST /api/v1/interview/sessions",
            "bindMedia", "POST /api/v1/interview/sessions/{id}/media",
            "analyze", "POST /api/v1/interview/sessions/{id}/analyze",
            "detail", "GET /api/v1/interview/sessions/{id}",
            "list", "GET /api/v1/interview/sessions");

    private static Method endpoint(String name) {
        return Arrays.stream(InterviewController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("接口方法不存在：" + name));
    }

    private static List<Method> mappedEndpoints() {
        return Arrays.stream(InterviewController.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(GetMapping.class) || m.isAnnotationPresent(PostMapping.class))
                .toList();
    }

    @Test
    void endpointPermissionsShouldMatchContract() {
        for (Map.Entry<String, String> expected : EXPECTED_PERMISSIONS.entrySet()) {
            Method method = endpoint(expected.getKey());
            SaCheckPermission annotation = method.getAnnotation(SaCheckPermission.class);
            assertNotNull(annotation, expected.getKey() + " 缺少 @SaCheckPermission");
            assertArrayEquals(new String[]{expected.getValue()}, annotation.value(),
                    expected.getKey() + " 的权限码应与契约一致");
        }
    }

    @Test
    void everyMappedEndpointShouldCarryPermissionCheck() {
        List<Method> mapped = mappedEndpoints();
        assertEquals(EXPECTED_PERMISSIONS.size(), mapped.size(), "接口数量与契约不符");
        for (Method method : mapped) {
            assertTrue(method.isAnnotationPresent(SaCheckPermission.class),
                    method.getName() + " 缺少权限校验");
        }
    }

    @Test
    void endpointPathsShouldMatchFrozenContract() {
        String base = InterviewController.class.getAnnotation(RequestMapping.class).value()[0];
        for (Map.Entry<String, String> expected : EXPECTED_ENDPOINTS.entrySet()) {
            Method method = endpoint(expected.getKey());
            PostMapping post = method.getAnnotation(PostMapping.class);
            String verb = post != null ? "POST" : "GET";
            String path = post != null ? post.value()[0] : method.getAnnotation(GetMapping.class).value()[0];
            assertEquals(expected.getValue(), verb + " " + base + path);
        }
    }
}
