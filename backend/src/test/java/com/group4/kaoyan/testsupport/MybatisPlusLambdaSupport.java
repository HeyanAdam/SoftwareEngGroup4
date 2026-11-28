package com.group4.kaoyan.testsupport;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;

/**
 * 单元测试里的 MyBatis-Plus lambda 缓存初始化。
 *
 * <p>业务代码用 {@code Wrappers.lambdaQuery()} 需要实体元数据缓存；纯 Mockito 测试不会启动
 * Spring，也不会扫描 Mapper，所以这里手工调用 {@link TableInfoHelper#initTableInfo} 把实体注册进去，
 * 否则会出现 "can not find lambda cache for this entity"。</p>
 */
public final class MybatisPlusLambdaSupport {

    private MybatisPlusLambdaSupport() {
    }

    public static void init(Class<?>... entities) {
        MybatisConfiguration configuration = new MybatisConfiguration();
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(configuration, "");
        for (Class<?> entity : entities) {
            if (TableInfoHelper.getTableInfo(entity) == null) {
                TableInfoHelper.initTableInfo(assistant, entity);
            }
        }
    }
}
