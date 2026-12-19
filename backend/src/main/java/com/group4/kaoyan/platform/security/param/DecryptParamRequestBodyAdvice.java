package com.group4.kaoyan.platform.security.param;

import com.group4.kaoyan.common.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdvice;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 请求体字段的解密 + 校验（安全策略第 4 条"使用自定义注解对接口参数进行解密后校验"）。
 *
 * <p><b>为什么用 {@link RequestBodyAdvice}</b>：它在"JSON 已反序列化成对象、
 * 但 Bean Validation 还没执行"这个时间点被调用，正好可以先把密文换成明文，
 * 后面的 {@code @NotBlank}/{@code @Size} 以及业务校验看到的都是明文。
 * 反过来，如果在 Controller 里手工解密，就得每个接口都写一遍，容易漏。</p>
 *
 * <p><b>只处理标了 {@link DecryptParam} 的 String 字段</b>，不做全局字符串扫描，
 * 避免把正常文本误当密文。</p>
 */
@Slf4j
@ControllerAdvice
@RequiredArgsConstructor
public class DecryptParamRequestBodyAdvice implements RequestBodyAdvice {

    private final RsaParamCipher rsaParamCipher;

    /** 反射字段缓存：按类缓存，避免每次请求都遍历一遍所有字段。 */
    private static final Map<Class<?>, List<Field>> FIELD_CACHE = new ConcurrentHashMap<>();

    @Override
    public boolean supports(MethodParameter methodParameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        // 对所有 @RequestBody 生效，真正是否处理由字段上的注解决定
        return true;
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage inputMessage, MethodParameter parameter, Type targetType,
                                           Class<? extends HttpMessageConverter<?>> converterType) {
        return inputMessage;
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter, Type targetType,
                                Class<? extends HttpMessageConverter<?>> converterType) {
        if (body == null) {
            return null;
        }
        for (Field field : decryptableFields(body.getClass())) {
            // 只支持字符串参数：密文本身就是文本
            if (field.getType() != String.class) {
                continue;
            }
            DecryptParam rule = field.getAnnotation(DecryptParam.class);
            String text = (String) readField(field, body);

            // 1. 解密（明文原样返回，null 也原样返回）
            String plain = rsaParamCipher.decryptIfEncrypted(text);

            // 2. 解密后再校验：必填、长度下限/上限
            validate(field, rule, plain);

            // 3. 写回，后续的 @Valid 与业务层拿到的都是明文
            writeField(field, body, plain);
        }
        return body;
    }

    @Override
    public Object handleEmptyBody(Object body, HttpInputMessage inputMessage, MethodParameter parameter, Type targetType,
                                  Class<? extends HttpMessageConverter<?>> converterType) {
        return body;
    }

    /**
     * 校验规则。
     *
     * <p>提示语只带字段名和规则，不回显参数值——否则错误响应本身就成了敏感信息泄露点。</p>
     */
    private void validate(Field field, DecryptParam rule, String plain) {
        String name = field.getName();
        if (rule.required() && (plain == null || plain.isBlank())) {
            throw new BizException(400, "参数 " + name + " 不能为空");
        }
        if (plain == null) {
            return;
        }
        if (plain.length() < rule.minLength()) {
            throw new BizException(400, "参数 " + name + " 长度不能小于 " + rule.minLength());
        }
        if (plain.length() > rule.maxLength()) {
            throw new BizException(400, "参数 " + name + " 长度不能超过 " + rule.maxLength());
        }
    }

    /** 收集当前类（含父类）里所有标了注解的实例字段。 */
    private List<Field> decryptableFields(Class<?> type) {
        return FIELD_CACHE.computeIfAbsent(type, key -> {
            List<Field> fields = new ArrayList<>();
            for (Class<?> current = key; current != null && current != Object.class; current = current.getSuperclass()) {
                for (Field field : current.getDeclaredFields()) {
                    if (field.isAnnotationPresent(DecryptParam.class)
                            && !Modifier.isStatic(field.getModifiers())) {
                        field.setAccessible(true);
                        fields.add(field);
                    }
                }
            }
            return List.copyOf(fields);
        });
    }

    private Object readField(Field field, Object target) {
        try {
            return field.get(target);
        } catch (IllegalAccessException e) {
            throw new BizException(500, "参数解密失败");
        }
    }

    private void writeField(Field field, Object target, Object value) {
        try {
            field.set(target, value);
        } catch (IllegalAccessException e) {
            throw new BizException(500, "参数解密失败");
        }
    }
}
