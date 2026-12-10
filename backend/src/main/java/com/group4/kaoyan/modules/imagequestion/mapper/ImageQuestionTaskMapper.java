package com.group4.kaoyan.modules.imagequestion.mapper;

import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 图片题任务读取/重排队。
 *
 * <p>任务本身复用通用表 {@code sys_async_task}，这里不重复定义实体，
 * 只补两条通用 Service 没有的语句：按用户+类型精确取任务、失败任务重新排队。</p>
 */
@Mapper
public interface ImageQuestionTaskMapper {

    /** 越权场景一律返回 null，调用方统一按 404 处理，不泄露资源是否存在。 */
    AsyncTask selectOwned(@Param("id") Long id,
                          @Param("userId") Long userId,
                          @Param("taskType") String taskType);

    /** 失败任务重新排队：只允许 FAILED → PENDING，重复点击第二次不会生效。 */
    int requeue(@Param("id") Long id);
}